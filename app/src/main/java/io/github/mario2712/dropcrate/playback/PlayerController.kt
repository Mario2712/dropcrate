package io.github.mario2712.dropcrate.playback

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import android.content.ComponentName
import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors
import io.github.mario2712.dropcrate.data.db.RepeatMode
import io.github.mario2712.dropcrate.data.db.UserSongStateEntity
import io.github.mario2712.dropcrate.data.db.UserStateDao
import io.github.mario2712.dropcrate.data.db.QueueSourceType
import io.github.mario2712.dropcrate.data.library.LibrarySettings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import io.github.mario2712.dropcrate.data.queue.QueueItemId
import io.github.mario2712.dropcrate.data.queue.QueueOrder
import io.github.mario2712.dropcrate.data.queue.QueueRepository
import io.github.mario2712.dropcrate.data.queue.QueueSource
import io.github.mario2712.dropcrate.data.tags.FileByteSource
import io.github.mario2712.dropcrate.data.tags.Mp3Analyzer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class QueueItemUi(
    val mediaId: String,
    val songId: String,
    val title: String,
    val artist: String?,
    val durationMs: Long,
)

data class PlayerState(
    val connected: Boolean = false,
    val songId: String? = null,
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val artworkUri: android.net.Uri? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val repeat: RepeatMode = RepeatMode.OFF,
    val shuffle: Boolean = false,
    val queueId: Long? = null,
    val queueName: String? = null,
    val items: List<QueueItemUi> = emptyList(),
    val currentIndex: Int = -1,
) {
    val hasMedia: Boolean get() = songId != null
}

/**
 * App-seitige Steuerung der Wiedergabe über einen Media3-[MediaController].
 * Erstellt Queues (über [QueueRepository]) und überträgt sie an den [PlaybackService].
 */
@OptIn(markerClass = [UnstableApi::class])
class PlayerController(
    private val context: Context,
    private val queues: QueueRepository,
    private val items: MediaItemFactory,
    private val userState: UserStateDao,
    private val settings: LibrarySettings,
    private val dropbox: io.github.mario2712.dropcrate.data.dropbox.DropboxSync,
    private val network: io.github.mario2712.dropcrate.data.network.NetworkMonitor,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) {
    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state.asStateFlow()

    private var controller: MediaController? = null
    private var connecting = false
    private var ticker: Job? = null

    init {
        // Einstellung „Album in der Mediensteuerung“ geändert: Metadaten der Warteschlange neu aufbauen
        scope.launch {
            settings.albumInMediaControls.distinctUntilChanged().drop(1).collect {
                refreshMetadata(_state.value.items.map { item -> item.songId }.toSet())
            }
        }
        // Nach einem Dropbox-Sync (z. B. nach Tag-Upload) die Anzeige des laufenden Titels auffrischen.
        scope.launch {
            dropbox.state.collect { s ->
                if (s is io.github.mario2712.dropcrate.data.dropbox.DropboxSyncState.Finished && (s.result.updated > 0 || s.result.added > 0)) {
                    _state.value.songId?.let { refreshMetadata(listOf(it)) }
                }
            }
        }
        scope.launch {
            queues.observeActiveQueue().collectLatest { q ->
                _state.update { it.copy(shuffle = q?.shuffle ?: false, queueName = q?.name) }
            }
        }
    }

    /** Verbindet sich mit dem Dienst (startet ihn bei Bedarf). Mehrfachaufruf ist unkritisch. */
    fun connect() {
        if (controller != null || connecting) return
        connecting = true
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener({
            connecting = false
            val c = runCatching { future.get() }.getOrNull() ?: return@addListener
            controller = c
            c.addListener(object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) = refresh()
            })
            refresh()
        }, MoreExecutors.directExecutor())
    }

    fun release() {
        controller?.release()
        controller = null
    }

    // ---------- Abspielen ----------

    /** Spielt [songIds] ab [startIndex] aus [source] (neue oder wiederverwendete Queue). */
    fun play(source: QueueSource, songIds: List<String>, startIndex: Int) {
        if (songIds.isEmpty()) return
        scope.launch {
            val opened = queues.open(source, songIds, startIndex, settings.maxQueues.first())
            startQueue(opened.queue.queueId, opened.entries.map { QueueItemId(opened.queue.queueId, it.songId, it.originalPosition) },
                opened.startIndex, 0L, opened.queue.repeatMode)
        }
    }

    /**
     * „Alle abspielen“ bzw. „Zufällig“: spielt die ganze Liste ab dem ersten Titel in Originalreihenfolge oder
     * gemischt (wie das Mischen-Symbol; lässt sich also wieder entmischen).
     */
    fun playAll(source: QueueSource, songIds: List<String>, shuffle: Boolean) {
        if (songIds.isEmpty()) return
        scope.launch {
            val start = if (shuffle) kotlin.random.Random.nextInt(songIds.size) else 0
            val opened = queues.open(source, songIds, start, settings.maxQueues.first())
            val queueId = opened.queue.queueId
            val ids = opened.entries.map { QueueItemId(queueId, it.songId, it.originalPosition) }
            // gemischt: zufälliger Starttitel vorne, Rest zufällig; sonst Originalreihenfolge ab dem ersten Titel
            val ordered = if (shuffle) QueueOrder.shuffled(ids, opened.startIndex) else QueueOrder.unshuffled(ids)
            queues.saveModes(queueId, shuffle = shuffle)
            _state.update { it.copy(shuffle = shuffle) }
            startQueue(queueId, ordered, 0, 0L, opened.queue.repeatMode)
        }
    }

    /** Wechselt zu einer bestehenden Queue und setzt dort fort, wo sie zuletzt war. */
    fun switchTo(queueId: Long) {
        scope.launch {
            savePosition()
            val opened = queues.activate(queueId) ?: return@launch
            startQueue(queueId, opened.entries.map { QueueItemId(queueId, it.songId, it.originalPosition) },
                opened.startIndex, opened.queue.positionMs, opened.queue.repeatMode, autoplay = false)
        }
    }

    private suspend fun startQueue(
        queueId: Long,
        ids: List<QueueItemId>,
        startIndex: Int,
        positionMs: Long,
        repeat: RepeatMode,
        autoplay: Boolean = true,
    ) {
        val c = awaitController() ?: return
        val mediaItems = items.build(ids)
        if (mediaItems.isEmpty()) return
        val wanted = ids.getOrNull(startIndex)?.encode()
        val index = mediaItems.indexOfFirst { it.mediaId == wanted }.takeIf { it >= 0 } ?: 0
        c.setMediaItems(mediaItems, index, positionMs)
        c.repeatMode = repeat.toPlayer()
        c.prepare()
        if (autoplay) c.play()
        queues.savePosition(queueId, index, positionMs)
    }

    fun togglePlayPause() {
        val c = controller ?: return connect()
        if (c.isPlaying) c.pause() else {
            if (c.playbackState == Player.STATE_ENDED) c.seekToDefaultPosition(0)
            if (c.playbackState == Player.STATE_IDLE) c.prepare() // nach „Wiedergabe beenden“
            c.play()
        }
    }

    fun resume() { controller?.let { if (it.playbackState == Player.STATE_IDLE) it.prepare(); it.play() } }
    fun next() { controller?.seekToNext() }
    fun previous() { controller?.seekToPrevious() }
    fun seekTo(positionMs: Long) { controller?.seekTo(positionMs) }

    fun skipTo(index: Int) {
        val c = controller ?: return
        if (index in 0 until c.mediaItemCount) {
            c.seekToDefaultPosition(index)
            c.play()
        }
    }

    fun cycleRepeat() {
        val c = controller ?: return
        c.repeatMode = when (c.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    /** Sichtbares Mischen bzw. Wiederherstellen der Originalreihenfolge (PLY-03b), ohne die Wiedergabe zu unterbrechen. */
    fun toggleShuffle() {
        val c = controller ?: return
        val current = currentIds(c)
        if (current.isEmpty()) return
        val queueId = current.first().queueId
        val turnOn = !_state.value.shuffle
        val target = if (turnOn) QueueOrder.shuffled(current, c.currentMediaItemIndex) else QueueOrder.unshuffled(current)
        QueueOrder.moves(current, target).forEach { (from, to) -> c.moveMediaItem(from, to) }
        scope.launch { queues.saveModes(queueId, shuffle = turnOn) }
        _state.update { it.copy(shuffle = turnOn) }
    }

    fun moveItem(from: Int, to: Int) {
        val c = controller ?: return
        if (from in 0 until c.mediaItemCount && to in 0 until c.mediaItemCount && from != to) c.moveMediaItem(from, to)
    }

    /** Entfernt einen Eintrag und liefert ihn zurück (für „Rückgängig“). */
    fun removeItem(index: Int): MediaItem? {
        val c = controller ?: return null
        if (index !in 0 until c.mediaItemCount) return null
        val item = c.getMediaItemAt(index)
        c.removeMediaItem(index)
        return item
    }

    fun reinsertItem(index: Int, item: MediaItem) {
        val c = controller ?: return
        c.addMediaItem(index.coerceIn(0, c.mediaItemCount), item)
    }

    /**
     * „Als nächstes abspielen“ ([next] = true) bzw. „Zur Warteschlange hinzufügen“ (QUE-04).
     * Läuft nichts, wird daraus eine neue Warteschlange.
     */
    /**
     * „Als nächstes“ / „Anhängen“. Songs, die schon in der Warteschlange sind, kommen nicht doppelt hinzu;
     * ein einzelner bereits vorhandener Song wird bei „Als nächstes“ stattdessen hinter den aktuellen verschoben.
     */
    fun addSongs(songIds: List<String>, next: Boolean, label: String, onDone: (QueueAddResult) -> Unit = {}) {
        if (songIds.isEmpty()) return
        scope.launch {
            val c = awaitController() ?: return@launch
            val current = currentIds(c)
            if (current.isEmpty()) {
                play(QueueSource(QueueSourceType.CUSTOM, null, label), songIds.distinct(), 0)
                onDone(QueueAddResult(added = songIds.distinct().size))
                return@launch
            }
            val plan = QueueAddPlan.plan(current.map { it.songId }, songIds)
            if (plan.toAdd.isEmpty()) {
                // Einzelner, schon vorhandener Song: bei „Als nächstes“ nach vorne holen
                if (next && songIds.distinct().size == 1) {
                    val from = (0 until c.mediaItemCount).firstOrNull { i ->
                        i != c.currentMediaItemIndex && QueueItemId.decode(c.getMediaItemAt(i).mediaId)?.songId == songIds.first()
                    }
                    if (from != null) {
                        val to = if (from > c.currentMediaItemIndex) c.currentMediaItemIndex + 1 else c.currentMediaItemIndex
                        c.moveMediaItem(from, to)
                        onDone(QueueAddResult(moved = true))
                        return@launch
                    }
                }
                onDone(QueueAddResult(skipped = plan.skipped))
                return@launch
            }
            val queueId = current.first().queueId
            val positions = QueueOrder.nextOriginalPositions(current, plan.toAdd.size)
            val newItems = items.build(plan.toAdd.zip(positions) { id, pos -> QueueItemId(queueId, id, pos) })
            if (newItems.isEmpty()) return@launch
            val index = if (next) c.currentMediaItemIndex + 1 else c.mediaItemCount
            c.addMediaItems(index.coerceIn(0, c.mediaItemCount), newItems)
            onDone(QueueAddResult(added = newItems.size, skipped = plan.skipped))
        }
    }

    /**
     * Lädt die Metadaten (Titel, Interpret, Album, Cover) der angegebenen Songs in der laufenden Queue neu,
     * z. B. nach dem Bearbeiten der Tags. Die Wiedergabe wird dabei nicht unterbrochen.
     */
    fun refreshMetadata(songIds: Collection<String>) {
        if (songIds.isEmpty()) return
        val wanted = songIds.toSet()
        scope.launch {
            val c = controller ?: return@launch
            val targets = currentIds(c).withIndex().filter { it.value.songId in wanted }
            if (targets.isEmpty()) return@launch
            val rebuilt = items.build(targets.map { it.value }).associateBy { it.mediaId }
            for ((index, id) in targets) {
                val item = rebuilt[id.encode()] ?: continue
                if (index < c.mediaItemCount && c.getMediaItemAt(index).mediaId == item.mediaId) c.replaceMediaItem(index, item)
            }
        }
    }

    // ---------- Warteschlangen verwalten (QUE-08) ----------

    fun renameQueue(queueId: Long, name: String) {
        scope.launch { queues.rename(queueId, name) }
    }

    /** Löscht eine Queue; ist es die laufende, wird zur zuletzt gespielten anderen gewechselt. */
    fun deleteQueue(queueId: Long) {
        scope.launch {
            if (queueId == _state.value.queueId) {
                val next = queues.mostRecentExcept(queueId)
                if (next != null) {
                    switchTo(next.queueId)
                } else {
                    controller?.stop()
                    controller?.clearMediaItems()
                }
            }
            queues.delete(queueId)
        }
    }

    fun deleteOtherQueues() {
        val current = _state.value.queueId ?: return
        scope.launch { queues.deleteAllExcept(current) }
    }

    fun reorderQueues(queueIds: List<Long>) {
        scope.launch { queues.reorder(queueIds) }
    }

    // ---------- Favoriten & Lyrics ----------

    fun observeUserState(songId: String): Flow<UserSongStateEntity?> = userState.observe(songId)

    /** Favorit für mehrere Songs setzen bzw. entfernen (Mehrfachauswahl). */
    fun setFavorite(songIds: Collection<String>, favorite: Boolean) {
        scope.launch {
            val now = System.currentTimeMillis()
            for (id in songIds) {
                val old = userState.get(id) ?: UserSongStateEntity(id)
                if (old.favorite == favorite) continue
                userState.upsert(old.copy(favorite = favorite, favoritedAt = if (favorite) now else null))
            }
        }
    }

    fun toggleFavorite(songId: String) {
        scope.launch {
            val old = userState.get(songId) ?: UserSongStateEntity(songId)
            val fav = !old.favorite
            userState.upsert(old.copy(favorite = fav, favoritedAt = if (fav) System.currentTimeMillis() else null))
        }
    }

    /**
     * Liest die eingebetteten Lyrics (USLT) aus der Datei – lokal direkt, bei Nur-Dropbox-Titeln per Range-Anfrage
     * (nur der Tag-Bereich, sofern das Netz Streamen oder Sync erlaubt).
     */
    suspend fun lyrics(songId: String): String? = withContext(Dispatchers.IO) {
        items.localFile(songId)?.let { file ->
            return@withContext runCatching { FileByteSource(file).use { Mp3Analyzer.analyze(it).tags.lyrics } }.getOrNull()
        }
        val (id, size) = items.dropboxFile(songId) ?: return@withContext null
        val p = network.permissions.value
        if (!p.canStream && !p.canSync) return@withContext null
        runCatching { dropbox.openRemote(id, size).use { Mp3Analyzer.analyze(it).tags.lyrics } }.getOrNull()
    }

    // ---------- intern ----------

    private suspend fun awaitController(): MediaController? {
        connect()
        repeat(50) {
            controller?.let { return it }
            delay(100)
        }
        return controller
    }

    private suspend fun savePosition() {
        val c = controller ?: return
        val id = c.currentMediaItem?.mediaId?.let(QueueItemId::decode) ?: return
        queues.savePosition(id.queueId, c.currentMediaItemIndex, c.currentPosition)
    }

    private fun currentIds(c: Player): List<QueueItemId> =
        (0 until c.mediaItemCount).mapNotNull { QueueItemId.decode(c.getMediaItemAt(it).mediaId) }

    private fun refresh() {
        val c = controller ?: return
        val item: MediaItem? = c.currentMediaItem
        val id = item?.mediaId?.let(QueueItemId::decode)
        val md = item?.mediaMetadata
        val list = (0 until c.mediaItemCount).map { i ->
            val mi = c.getMediaItemAt(i)
            QueueItemUi(
                mediaId = mi.mediaId,
                songId = QueueItemId.decode(mi.mediaId)?.songId ?: mi.mediaId,
                title = mi.mediaMetadata.title?.toString() ?: "",
                artist = mi.mediaMetadata.extras?.getString(MediaItemFactory.EXTRA_ARTIST) ?: mi.mediaMetadata.artist?.toString(),
                durationMs = mi.mediaMetadata.durationMs ?: 0,
            )
        }
        _state.update {
            it.copy(
                connected = true,
                songId = id?.songId,
                title = md?.title?.toString(),
                artist = md?.extras?.getString(MediaItemFactory.EXTRA_ARTIST) ?: md?.artist?.toString(),
                album = md?.albumTitle?.toString(),
                artworkUri = md?.artworkUri,
                isPlaying = c.isPlaying,
                positionMs = c.currentPosition.coerceAtLeast(0),
                durationMs = c.duration.takeIf { d -> d > 0 } ?: (md?.durationMs ?: 0),
                repeat = c.repeatMode.toRepeatMode(),
                queueId = id?.queueId,
                items = list,
                currentIndex = c.currentMediaItemIndex,
            )
        }
        ticker?.cancel()
        if (c.isPlaying) {
            ticker = scope.launch {
                while (isActive) {
                    delay(500)
                    _state.update { s -> s.copy(positionMs = c.currentPosition.coerceAtLeast(0)) }
                }
            }
        }
    }
}

/** Ergebnis von „Als nächstes“ / „Anhängen“. */
data class QueueAddResult(val added: Int = 0, val skipped: Int = 0, val moved: Boolean = false)

/** Welche Songs neu in die Warteschlange kommen (reine Logik, testbar). */
object QueueAddPlan {
    data class Plan(val toAdd: List<String>, val skipped: Int)

    fun plan(currentSongIds: List<String>, newSongIds: List<String>): Plan {
        val have = currentSongIds.toHashSet()
        val distinct = newSongIds.distinct()
        val toAdd = distinct.filter { it !in have }
        return Plan(toAdd, distinct.size - toAdd.size)
    }
}
