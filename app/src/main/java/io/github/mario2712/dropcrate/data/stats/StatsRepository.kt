package io.github.mario2712.dropcrate.data.stats

import io.github.mario2712.dropcrate.data.db.DropcrateDatabase
import io.github.mario2712.dropcrate.data.db.FileSource
import io.github.mario2712.dropcrate.data.db.PersonRole
import io.github.mario2712.dropcrate.data.db.StatRefRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Lädt die Rohdaten für die Statistiken aus der Datenbank. */
class StatsRepository(private val db: DropcrateDatabase) {
    suspend fun load(): StatsInput = withContext(Dispatchers.IO) {
        val dao = db.statsDao()
        fun group(rows: List<StatRefRow>) = rows.groupBy({ it.songId }, { Ref(it.id, it.name) })
        val storage = dao.storage().associateBy { it.source }
        StatsInput(
            plays = dao.events().map { Play(it.songId, it.startedAt, it.listenedMs, it.counted, it.skipped) },
            songs = dao.songs().associate {
                it.songId to SongInfo(it.songId, io.github.mario2712.dropcrate.data.library.FolderTree.displayTitle(it.title, it.relativePath), it.artistDisplay, it.albumId, it.albumTitle, it.durationMs, it.year,
                    it.coverKey != null, it.hasLyrics, it.available, it.playCount, it.coverKey)
            },
            artists = group(dao.persons(PersonRole.ARTIST)),
            composers = group(dao.persons(PersonRole.COMPOSER)),
            genres = group(dao.genres()),
            collections = group(dao.collections()),
            localFiles = storage[FileSource.LOCAL]?.files ?: 0,
            localBytes = storage[FileSource.LOCAL]?.bytes ?: 0,
            dropboxFiles = storage[FileSource.DROPBOX]?.files ?: 0,
            dropboxBytes = storage[FileSource.DROPBOX]?.bytes ?: 0,
        )
    }
}
