package io.github.mario2712.dropcrate.playback

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.MediaItemsWithStartPosition
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import dagger.hilt.android.AndroidEntryPoint
import io.github.mario2712.dropcrate.MainActivity
import io.github.mario2712.dropcrate.data.db.RepeatMode
import io.github.mario2712.dropcrate.data.db.UserSongStateEntity
import io.github.mario2712.dropcrate.data.db.UserStateDao
import io.github.mario2712.dropcrate.data.db.PlayEventDao
import io.github.mario2712.dropcrate.data.db.PlayEventEntity
import io.github.mario2712.dropcrate.data.playlist.PlayCountTracker
import io.github.mario2712.dropcrate.data.library.LibrarySettings
import io.github.mario2712.dropcrate.data.dropbox.DropboxUris
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import io.github.mario2712.dropcrate.data.dropbox.CacheStateUpdater
import io.github.mario2712.dropcrate.data.network.NetworkMonitor
import kotlinx.coroutines.withContext
import io.github.mario2712.dropcrate.data.queue.QueueItemId
import io.github.mario2712.dropcrate.data.queue.QueueRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Wiedergabe-Dienst (Media3). Liefert Benachrichtigung, Sperrbildschirm- und Bluetooth-Steuerung,
 * pausiert bei getrenntem Kopfhörer und speichert Reihenfolge und Position der aktiven Queue laufend.
 */
@OptIn(markerClass = [UnstableApi::class])
@AndroidEntryPoint
class PlaybackService : MediaSessionService() {

    @Inject lateinit var queues: QueueRepository
    @Inject lateinit var items: MediaItemFactory
    @Inject lateinit var userState: UserStateDao
    @Inject lateinit var playEvents: PlayEventDao
    @Inject lateinit var streaming: StreamingCache
    @Inject lateinit var settings: LibrarySettings
    @Inject lateinit var network: NetworkMonitor
    @Inject lateinit var cacheState: CacheStateUpdater

    /** Aufeinanderfolgende Wiedergabefehler – verhindert endloses Weiterspringen. */
    private var errorStreak = 0

    private var prefetchJob: Job? = null

    /** Zählt Wiedergaben und Skips (FAV-03). */
    private val playCounter = PlayCountTracker(
        clock = System::currentTimeMillis,
        onPlayed = { songId -> ioScope.launch { userState.insertIfMissing(UserSongStateEntity(songId)); userState.incrementPlay(songId, System.currentTimeMillis()) } },
        onSkipped = { songId -> ioScope.launch { userState.insertIfMissing(UserSongStateEntity(songId)); userState.incrementSkip(songId) } },
        onFinished = { songId, startedAt, listenedMs, counted, skipped ->
            ioScope.launch { playEvents.insert(PlayEventEntity(songId = songId, startedAt = startedAt, listenedMs = listenedMs, counted = counted, skipped = skipped)) }
        },
    )

    private val scope: CoroutineScope = MainScope()

    /** Für Datenbank-Schreibvorgänge, die auch beim Beenden des Dienstes noch abgeschlossen werden sollen. */
    private val ioScope: CoroutineScope = CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)
    private var session: MediaSession? = null
    private lateinit var player: ExoPlayer
    private var positionJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        player = ExoPlayer.Builder(this)
            // MP3s ohne Xing/VBRI-Kopf sind sonst nicht spulbar, wenn die Dateigröße unbekannt ist (z. B. beim
            // Dropbox-Stream): Position über die Bitrate schätzen, wie andere Player es tun.
            .setMediaSourceFactory(DefaultMediaSourceFactory(streaming.playerFactory, extractorsFactory()))
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        player.addListener(PersistListener())
        // Nach „Wiedergabe beenden“ (Player im Leerlauf) die Benachrichtigung wirklich entfernen –
        // Media3 lässt sie sonst nach einem Stopp standardmäßig stehen.
        setShowNotificationForIdlePlayer(SHOW_NOTIFICATION_FOR_IDLE_PLAYER_NEVER)

        val openApp = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaSession.Builder(this, player)
            .setCallback(Callback())
            .setMediaButtonPreferences(listOf(stopButton))
            .setSessionActivity(openApp)
            .build()

        // Herz in der Mediensteuerung: folgt dem Favoriten-Status des aktuellen Titels.
        player.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                currentSongId.value = player.currentMediaItem?.mediaId?.let(QueueItemId::decode)?.songId
            }
        })
        scope.launch { favoriteState().collect { fav -> session?.setMediaButtonPreferences(listOf(favoriteButton(fav), stopButton)) } }

        scope.launch { restoreIfEmpty() }
        // Netzwechsel (z. B. ins Roaming): laufenden Stream sofort beenden und zum nächsten abspielbaren Titel (SRC-04).
        scope.launch {
            network.permissions.drop(1).collect { perms ->
                enforceAvailability()
                if (perms.canStream && player.playerError != null) player.prepare()
            }
        }
    }

    /** Ist ein Eintrag mit den aktuellen Netzwerk-Regeln abspielbar? */
    private fun isPlayable(item: MediaItem): Boolean {
        val uri = item.localConfiguration?.uri ?: return true
        if (DropboxUris.idOf(uri) == null) return true
        val perms = network.permissions.value
        return perms.canPlay(hasLocal = false, hasDropbox = true, cached = isCached(item))
    }

    private fun isCached(item: MediaItem): Boolean {
        val uri = item.localConfiguration?.uri ?: return false
        val size = item.mediaMetadata.extras?.getLong(MediaItemFactory.EXTRA_SIZE) ?: 0L
        return streaming.isFullyCached(uri, size)
    }

    private fun nextPlayableIndex(from: Int): Int? {
        val count = player.mediaItemCount
        val candidates = (from + 1 until count) + if (player.repeatMode == Player.REPEAT_MODE_ALL) (0 until from) else emptyList()
        return candidates.firstOrNull { isPlayable(player.getMediaItemAt(it)) }
    }

    /** Springt über nicht abspielbare Titel; beim Hotspot wird stattdessen pausiert und nachgefragt. */
    private fun enforceAvailability() {
        val item = player.currentMediaItem ?: return
        if (isPlayable(item)) return
        val perms = network.permissions.value
        if (perms.streamNeedsConfirmation && !isCached(item)) {
            if (player.playWhenReady) {
                player.pause()
                network.requestStreamConfirmation()
            }
            return
        }
        val next = nextPlayableIndex(player.currentMediaItemIndex)
        if (next == null) {
            player.pause()
        } else {
            player.seekTo(next, 0)
            player.prepare()
        }
    }

    private fun extractorsFactory() = androidx.media3.extractor.DefaultExtractorsFactory()
        .setConstantBitrateSeekingEnabled(true)
        .setConstantBitrateSeekingAlwaysEnabled(true)

    /** „X“ in der Mediensteuerung: Wiedergabe beenden und Benachrichtigung entfernen (Queue bleibt erhalten). */
    private val stopCommand = androidx.media3.session.SessionCommand(ACTION_STOP, android.os.Bundle.EMPTY)
    private val stopButton by lazy {
        androidx.media3.session.CommandButton.Builder(androidx.media3.session.CommandButton.ICON_STOP)
            .setCustomIconResId(io.github.mario2712.dropcrate.R.drawable.ic_notification_close)
            .setDisplayName("Wiedergabe beenden")
            .setSessionCommand(stopCommand)
            .build()
    }

    /** Herz in der Mediensteuerung: Favorit des aktuellen Titels umschalten. */
    private val favoriteCommand = androidx.media3.session.SessionCommand(ACTION_FAVORITE, android.os.Bundle.EMPTY)
    private val currentSongId = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)

    private fun favoriteButton(favorite: Boolean) =
        androidx.media3.session.CommandButton.Builder(
            if (favorite) androidx.media3.session.CommandButton.ICON_HEART_FILLED else androidx.media3.session.CommandButton.ICON_HEART_UNFILLED,
        )
            .setDisplayName(if (favorite) "Aus Favoriten entfernen" else "Zu Favoriten hinzufügen")
            .setSessionCommand(favoriteCommand)
            .build()

    @kotlin.OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private fun favoriteState() = currentSongId
        .flatMapLatest { id -> if (id == null) flowOf(false) else userState.observe(id).map { it?.favorite == true } }
        .distinctUntilChanged()

    private fun toggleCurrentFavorite() {
        val songId = currentSongId.value ?: return
        scope.launch(Dispatchers.IO) {
            val old = userState.get(songId) ?: io.github.mario2712.dropcrate.data.db.UserSongStateEntity(songId)
            val fav = !old.favorite
            userState.upsert(old.copy(favorite = fav, favoritedAt = if (fav) System.currentTimeMillis() else null))
        }
    }

    private fun stopPlayback() {
        player.pause()
        savePositionNow()
        // STATE_IDLE: Media3 entfernt die Benachrichtigung; Queue und Position bleiben für später erhalten.
        player.stop()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        // App aus der Übersicht gewischt: weiterlaufen, solange abgespielt wird; sonst beenden.
        if (!player.playWhenReady || player.mediaItemCount == 0) {
            savePositionNow()
            stopSelf()
        }
    }

    override fun onDestroy() {
        playCounter.flush()
        savePositionNow()
        session?.release()
        session = null
        player.release()
        scope.cancel()
        super.onDestroy()
    }

    /** Stellt nach dem Start des Dienstes die zuletzt aktive Queue wieder her (pausiert, PLY-04). */
    private suspend fun restoreIfEmpty() {
        if (player.mediaItemCount > 0) return
        val restored = loadActive() ?: return
        if (player.mediaItemCount > 0) return
        player.setMediaItems(restored.mediaItems, restored.startIndex, restored.startPositionMs)
        player.prepare()
    }

    private suspend fun loadActive(): MediaItemsWithStartPosition? {
        val active = queues.active() ?: return null
        val ids = active.entries.map { QueueItemId(active.queue.queueId, it.songId, it.originalPosition) }
        val mediaItems = items.build(ids)
        if (mediaItems.isEmpty()) return null
        // Startindex auf die tatsächlich verfügbaren Einträge abbilden
        val wanted = ids.getOrNull(active.startIndex)?.encode()
        val index = mediaItems.indexOfFirst { it.mediaId == wanted }.takeIf { it >= 0 } ?: 0
        val position = if (mediaItems[index].mediaId == wanted) active.queue.positionMs else 0L
        player.repeatMode = active.queue.repeatMode.toPlayer()
        return MediaItemsWithStartPosition(mediaItems, index, position)
    }

    /** Lädt die nächsten N Dropbox-Titel der Queue vollständig in den Cache (DBX-05). */
    private fun schedulePrefetch() {
        prefetchJob?.cancel()
        val start = player.currentMediaItemIndex + 1
        val uris = (start until player.mediaItemCount).map { player.getMediaItemAt(it).localConfiguration?.uri }
        prefetchJob = scope.launch {
            if (!network.permissions.value.canPrefetch) return@launch
            val count = settings.prefetchCount.first()
            val targets = uris.filterNotNull().filter { DropboxUris.idOf(it) != null }.take(count)
            for (uri in targets) {
                if (!isActive) break
                val job = coroutineContext[Job]
                if (!network.permissions.value.canPrefetch) break
                withContext(Dispatchers.IO) {
                    runCatching { streaming.precache(uri) { job?.isActive != true || !network.permissions.value.canPrefetch } }
                }
            }
            withContext(Dispatchers.IO) { runCatching { cacheState.refresh() } }
        }
    }

    private fun currentQueueId(): Long? = player.currentMediaItem?.mediaId?.let(QueueItemId::decode)?.queueId

    private fun savePositionNow() {
        val queueId = currentQueueId() ?: return
        val index = player.currentMediaItemIndex
        val pos = player.currentPosition
        scope.launch { queues.savePosition(queueId, index, pos) }
    }

    private fun saveOrder() {
        val ids = (0 until player.mediaItemCount).mapNotNull { QueueItemId.decode(player.getMediaItemAt(it).mediaId) }
        val queueId = ids.firstOrNull()?.queueId ?: return
        val order = ids.filter { it.queueId == queueId }.map { it.songId to it.originalPosition }
        scope.launch { queues.saveOrder(queueId, order) }
    }

    private inner class PersistListener : Player.Listener {
        override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
            if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) {
                saveOrder()
                schedulePrefetch()
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            enforceAvailability()
            savePositionNow()
            schedulePrefetch()
            playCounter.onTrackChanged(
                newSongId = mediaItem?.mediaId?.let(QueueItemId::decode)?.songId,
                newDurationMs = mediaItem?.mediaMetadata?.durationMs ?: 0,
                userSkip = reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK,
            )
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY) {
                errorStreak = 0
                playCounter.onDurationKnown(player.duration)
            }
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (playWhenReady) enforceAvailability()
        }

        /** Dropbox-Titel nicht ladbar (kein Netz, Regel, Fehler): zum nächsten abspielbaren springen. */
        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
            if (player.currentMediaItem == null) return
            errorStreak++
            if (errorStreak > 5) return
            val next = nextPlayableIndex(player.currentMediaItemIndex)
            if (next != null) {
                player.seekTo(next, 0)
                player.prepare()
                player.play()
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            playCounter.onPlayingChanged(isPlaying)
            savePositionNow()
            positionJob?.cancel()
            if (isPlaying) {
                positionJob = scope.launch {
                    while (isActive) {
                        delay(POSITION_SAVE_INTERVAL_MS)
                        savePositionNow()
                        playCounter.tick()
                    }
                }
            }
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            val queueId = currentQueueId() ?: return
            scope.launch { queues.saveModes(queueId, repeat = repeatMode.toRepeatMode()) }
        }
    }

    private inner class Callback : MediaSession.Callback {
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult =
            MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(
                    MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon().add(stopCommand).add(favoriteCommand).build(),
                )
                .build()

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: androidx.media3.session.SessionCommand,
            args: android.os.Bundle,
        ): ListenableFuture<androidx.media3.session.SessionResult> {
            when (customCommand.customAction) {
                ACTION_STOP -> stopPlayback()
                ACTION_FAVORITE -> toggleCurrentFavorite()
            }
            return com.google.common.util.concurrent.Futures.immediateFuture(
                androidx.media3.session.SessionResult(androidx.media3.session.SessionResult.RESULT_SUCCESS),
            )
        }

        /** Controller übertragen keine Datei-URIs → hier anhand der Media-ID auflösen. */
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> {
            val future = SettableFuture.create<MutableList<MediaItem>>()
            scope.launch {
                runCatching {
                    val ids = mediaItems.mapNotNull { QueueItemId.decode(it.mediaId) }
                    val current = player.currentMediaItem
                    // Ersetzen des laufenden Titels (Metadaten nach Tag-Änderung): Adresse beibehalten, damit nichts neu lädt.
                    items.build(ids).map { item ->
                        val uri = current?.localConfiguration?.uri
                        if (current != null && uri != null && item.mediaId == current.mediaId) item.buildUpon().setUri(uri).build() else item
                    }.toMutableList()
                }.onSuccess(future::set).onFailure(future::setException)
            }
            return future
        }

        /** Fortsetzen über System-Mediensteuerung (z. B. nach Neustart, Bluetooth-Play). */
        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): ListenableFuture<MediaItemsWithStartPosition> {
            val future = SettableFuture.create<MediaItemsWithStartPosition>()
            scope.launch {
                runCatching { loadActive() ?: MediaItemsWithStartPosition(emptyList(), 0, 0) }
                    .onSuccess(future::set).onFailure(future::setException)
            }
            return future
        }
    }

    companion object {
        private const val POSITION_SAVE_INTERVAL_MS = 5_000L
        const val ACTION_STOP = "io.github.mario2712.dropcrate.STOP"
        const val ACTION_FAVORITE = "io.github.mario2712.dropcrate.FAVORITE"
    }
}

@OptIn(markerClass = [UnstableApi::class])
fun RepeatMode.toPlayer(): Int = when (this) {
    RepeatMode.OFF -> Player.REPEAT_MODE_OFF
    RepeatMode.QUEUE -> Player.REPEAT_MODE_ALL
    RepeatMode.SONG -> Player.REPEAT_MODE_ONE
}

@OptIn(markerClass = [UnstableApi::class])
fun Int.toRepeatMode(): RepeatMode = when (this) {
    Player.REPEAT_MODE_ALL -> RepeatMode.QUEUE
    Player.REPEAT_MODE_ONE -> RepeatMode.SONG
    else -> RepeatMode.OFF
}
