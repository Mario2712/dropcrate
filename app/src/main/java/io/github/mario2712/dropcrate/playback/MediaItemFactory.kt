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
        return items.mapNotNull { id -> rows[id.songId]?.let { toMediaItem(id, it, root, withAlbum, singles) } }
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
