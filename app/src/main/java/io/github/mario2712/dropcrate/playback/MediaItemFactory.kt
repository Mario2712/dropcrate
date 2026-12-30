package io.github.mario2712.dropcrate.playback

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import io.github.mario2712.dropcrate.data.db.BrowseDao
import io.github.mario2712.dropcrate.data.db.FileSource
import io.github.mario2712.dropcrate.data.dropbox.DropboxUris
import io.github.mario2712.dropcrate.data.db.PlayableRow
import io.github.mario2712.dropcrate.data.library.CoverStore
import io.github.mario2712.dropcrate.data.library.FolderTree
import io.github.mario2712.dropcrate.data.library.LibrarySettings
import io.github.mario2712.dropcrate.data.queue.QueueItemId
import java.io.File
import kotlinx.coroutines.flow.first

/**
 * Baut Media3-[MediaItem]s für Queue-Einträge: lokale Datei bevorzugt, sonst Dropbox-Streaming.
 * Songs ganz ohne verfügbare Datei werden übersprungen.
 */
@OptIn(markerClass = [UnstableApi::class])
class MediaItemFactory(
    private val browse: BrowseDao,
    private val settings: LibrarySettings,
    private val coverStore: CoverStore,
) {
    suspend fun build(items: List<QueueItemId>): List<MediaItem> {
        if (items.isEmpty()) return emptyList()
        val root = File(settings.currentLocalRoot())
        val withAlbum = settings.albumInMediaControls.first()
        val singles = io.github.mario2712.dropcrate.data.library.SingleTracks(settings.singlesPrefixes.first())
        val rows = items.map { it.songId }.distinct().chunked(500).flatMap { browse.playable(it) }.associateBy { it.songId }
        val contexts = albumContexts(items.map { it.queueId }.distinct())
        return items.mapNotNull { id ->
            rows[id.songId]?.let { row ->
                // Kontextabhängig: Steht der Titel nur per „Auch auf Album“ im gespielten Album, dessen Name und Cover zeigen
                val ctx = contexts[id.queueId]?.takeIf { id.songId in it.songIds }
                val shown = if (ctx == null) row else row.copy(albumTitle = ctx.title, coverKey = ctx.coverKey ?: row.coverKey)
                toMediaItem(id, shown, root, withAlbum, singles)
            }
        }
    }

    private class AlbumContext(val title: String, val coverKey: String?, val songIds: Set<String>)

    /** Für Warteschlangen eines Albums: Titel, die dort nur per „Auch auf Album“ stehen, samt Album-Name und -Cover. */
    private suspend fun albumContexts(queueIds: List<Long>): Map<Long, AlbumContext> = buildMap {
        for (q in queueIds) {
            val src = browse.queueSource(q) ?: continue
            if (src.sourceType != io.github.mario2712.dropcrate.data.db.QueueSourceType.ALBUM) continue
            val albumId = src.sourceRef?.toLongOrNull() ?: continue
            val extras = browse.extraSongIdsOfAlbum(albumId).toSet()
            if (extras.isEmpty()) continue
            val album = browse.albumContext(albumId) ?: continue
            put(q, AlbumContext(album.title, album.coverKey, extras))
        }
    }

    /** Pfad der lokalen Datei eines Songs, oder null. */
    suspend fun localFile(songId: String): File? {
        val row = browse.playable(listOf(songId)).firstOrNull()?.takeIf { it.source == FileSource.LOCAL } ?: return null
        return File(settings.currentLocalRoot(), row.relativePath).takeIf { it.isFile }
    }

    /** Dropbox-Datei eines Songs (ID, Größe), falls keine lokale Datei existiert. */
    suspend fun dropboxFile(songId: String): Pair<String, Long>? {
        val row = browse.playable(listOf(songId)).firstOrNull()?.takeIf { it.source == FileSource.DROPBOX } ?: return null
        return (row.dropboxId ?: return null) to row.size
    }

    private fun toMediaItem(
        id: QueueItemId,
        row: PlayableRow,
        root: File,
        withAlbum: Boolean,
        singles: io.github.mario2712.dropcrate.data.library.SingleTracks,
    ): MediaItem {
        val uri = if (row.source == FileSource.DROPBOX && row.dropboxId != null) {
            DropboxUris.create(row.dropboxId, row.rev)
        } else {
            Uri.fromFile(File(root, row.relativePath))
        }
        val metadata = MediaMetadata.Builder()
            .setTitle(FolderTree.displayTitle(row.title, row.relativePath))
            .setArtist(mediaArtist(row.artistDisplay, row.albumTitle, withAlbum, singles))
            .setAlbumTitle(row.albumTitle)
            .setArtworkUri(row.coverKey?.let { coverStore.fileFor(it) }?.let { Uri.fromFile(it) })
            .setDurationMs(row.durationMs.takeIf { it > 0 })
            .setIsPlayable(true)
            .setIsBrowsable(false)
            .setExtras(android.os.Bundle().apply {
                putLong(EXTRA_SIZE, row.size)
                // Interpret ohne Album-Zusatz für die Anzeige in der App
                putString(EXTRA_ARTIST, row.artistDisplay)
            })
            .build()
        return MediaItem.Builder()
            .setMediaId(id.encode())
            .setUri(uri)
            .setMediaMetadata(metadata)
            .build()
    }

    companion object {
        const val EXTRA_SIZE = "dropcrate.size"
        const val EXTRA_ARTIST = "dropcrate.artist"

        /**
         * Interpret für die System-Mediensteuerung: optional mit Album („Paramore · Riot!“), außer bei
         * Einzeltitel-Hüllen („Non-Album Tracks …“) oder fehlendem Album.
         */
        fun mediaArtist(
            artist: String?,
            album: String?,
            withAlbum: Boolean,
            singles: io.github.mario2712.dropcrate.data.library.SingleTracks,
        ): String? {
            val a = album?.trim()?.takeIf { it.isNotEmpty() }
            if (!withAlbum || a == null || singles.isSinglesAlbum(a)) return artist
            return if (artist.isNullOrBlank()) a else "$artist · $a"
        }
    }
}
