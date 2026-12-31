package io.github.mario2712.dropcrate.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

// Datenmodell laut Spezifikation Kap. 4 und 5.6.
// Kernidee: Song = logische Identität (trägt Benutzerdaten), SongFile = physische Datei (lokal/Dropbox).
// Songs werden nie automatisch gelöscht, damit Favoriten/Playlists das Löschen einer Datei überleben.

@Entity(
    tableName = "album",
    indices = [Index(value = ["title", "albumArtistDisplay"], unique = true)],
)
data class AlbumEntity(
    @PrimaryKey(autoGenerate = true) val albumId: Long = 0,
    val title: String,
    /** Gruppierungsschlüssel: Album-Künstler, ersatzweise erster Interpret, sonst "" (nie null, wegen Unique-Index). */
    val albumArtistDisplay: String,
    val coverKey: String?,
)

@Entity(
    tableName = "song",
    foreignKeys = [
        ForeignKey(
            entity = AlbumEntity::class,
            parentColumns = ["albumId"],
            childColumns = ["albumId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index("albumId"),
        Index("dropcrateId"),
        Index("audioFingerprint"),
        Index("metadataKey"),
    ],
)
data class SongEntity(
    /** Stabile UUID, wird nie neu vergeben. */
    @PrimaryKey val songId: String,
    /** Optional aus dem Tag TXXX:DROPCRATE_ID gelesen (Kap. 4.2, Stufe 2). */
    val dropcrateId: String?,
    /** SHA-1 über die Audiodaten ohne Tags (Kap. 4.2, Stufe 3). */
    val audioFingerprint: String?,
    /** Normalisierter Metadaten-Schlüssel als Fallback (Kap. 4.2, Stufe 4). */
    val metadataKey: String?,
    val title: String?,
    val albumId: Long?,
    val year: Int?,
    val trackNo: Int?,
    val trackTotal: Int?,
    val discNo: Int?,
    val discTotal: Int?,
    val durationMs: Long,
    val hasLyrics: Boolean,
    val dateAdded: Long,
    val coverKey: String?,
    /** Anzeige-Text der Interpreten, z. B. "A; B" (bereits aufgeteilt und normalisiert). */
    val artistDisplay: String?,
    // Rohwerte aus den Tags (mit U+001F verbunden), damit nach Änderung der Trennzeichen
    // ohne erneutes Lesen der Dateien neu aufgeteilt werden kann.
    val rawArtists: String,
    val rawAlbumArtists: String,
    val rawComposers: String,
    val rawLyricists: String,
    val rawGenres: String,
    val rawGroupings: String,
)

@Entity(
    tableName = "song_file",
    foreignKeys = [
        ForeignKey(
            entity = SongEntity::class,
            parentColumns = ["songId"],
            childColumns = ["songId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["source", "relativePath"], unique = true),
        Index("songId"),
        // Für die Listen-Abfragen (je Song: vorhandene Datei, nur Dropbox, im Cache)
        Index(value = ["songId", "status", "source"]),
        Index("dropboxId"),
        Index("audioFingerprint"),
    ],
)
data class SongFileEntity(
    @PrimaryKey(autoGenerate = true) val fileId: Long = 0,
    val songId: String?,
    val source: FileSource,
    /** Pfad relativ zum jeweiligen Wurzelordner, z. B. "2012_The Avengers/01 - Arrival.mp3". */
    val relativePath: String,
    val dropboxId: String?,
    val rev: String?,
    val contentHash: String?,
    val size: Long,
    val mtime: Long,
    val bitrate: Int?,
    val sampleRate: Int?,
    /** Fingerabdruck der Audiodaten dieser Datei (Kap. 4.2). */
    val audioFingerprint: String?,
    val status: FileStatus,
    val lastSeen: Long,
    val cacheState: CacheState = CacheState.NONE,
)

@Entity(tableName = "person", indices = [Index(value = ["name"], unique = true)])
data class PersonEntity(
    @PrimaryKey(autoGenerate = true) val personId: Long = 0,
    val name: String,
    val sortName: String?,
)

@Entity(
    tableName = "song_person",
    primaryKeys = ["songId", "personId", "role"],
    foreignKeys = [
        ForeignKey(entity = SongEntity::class, parentColumns = ["songId"], childColumns = ["songId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = PersonEntity::class, parentColumns = ["personId"], childColumns = ["personId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("personId")],
)
data class SongPersonCrossRef(
    val songId: String,
    val personId: Long,
    val role: PersonRole,
    /** Reihenfolge innerhalb des Tags (erster Interpret = primär). */
    val position: Int,
    /** true = nicht aus dem Tag, sondern abgeleitet (Album-Künstler fehlt → Interpret). Wird nie in Dateien geschrieben. */
    val inferred: Boolean = false,
    /** true = Gastmusiker (im Tag nach „feat.“/„ft.“). */
    @ColumnInfo(defaultValue = "0") val guest: Boolean = false,
)

@Entity(tableName = "genre", indices = [Index(value = ["name"], unique = true)])
data class GenreEntity(
    @PrimaryKey(autoGenerate = true) val genreId: Long = 0,
    val name: String,
)

@Entity(
    tableName = "song_genre",
    primaryKeys = ["songId", "genreId"],
    foreignKeys = [
        ForeignKey(entity = SongEntity::class, parentColumns = ["songId"], childColumns = ["songId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = GenreEntity::class, parentColumns = ["genreId"], childColumns = ["genreId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("genreId")],
)
data class SongGenreCrossRef(
    val songId: String,
    val genreId: Long,
)

/** Sammlungen (Kap. 2.3b), gespeichert im Tag "Grouping" (ID3 TIT1). */
@Entity(tableName = "collection", indices = [Index(value = ["name"], unique = true)])
data class CollectionEntity(
    @PrimaryKey(autoGenerate = true) val collectionId: Long = 0,
    val name: String,
)

@Entity(
    tableName = "song_collection",
    primaryKeys = ["songId", "collectionId"],
    foreignKeys = [
        ForeignKey(entity = SongEntity::class, parentColumns = ["songId"], childColumns = ["songId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = CollectionEntity::class, parentColumns = ["collectionId"], childColumns = ["collectionId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("collectionId")],
)
data class SongCollectionCrossRef(
    val songId: String,
    val collectionId: Long,
)

@Entity(
    tableName = "user_song_state",
    foreignKeys = [
        ForeignKey(entity = SongEntity::class, parentColumns = ["songId"], childColumns = ["songId"], onDelete = ForeignKey.CASCADE),
    ],
)
data class UserSongStateEntity(
    @PrimaryKey val songId: String,
    val favorite: Boolean = false,
    val favoritedAt: Long? = null,
    /** Reserviert für eine spätere Sterne-Bewertung (FAV-02). */
    val rating: Int? = null,
    val playCount: Int = 0,
    val skipCount: Int = 0,
    val lastPlayed: Long? = null,
)

@Entity(tableName = "playlist")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val playlistId: Long = 0,
    val name: String,
    val created: Long,
    val updated: Long,
)

@Entity(
    tableName = "playlist_entry",
    primaryKeys = ["playlistId", "position"],
    foreignKeys = [
        ForeignKey(entity = PlaylistEntity::class, parentColumns = ["playlistId"], childColumns = ["playlistId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = SongEntity::class, parentColumns = ["songId"], childColumns = ["songId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("songId")],
)
data class PlaylistEntryEntity(
    val playlistId: Long,
    val position: Int,
    /** Verweis auf die Song-Identität, nicht auf eine Datei (PLS-02). */
    val songId: String,
)

@Entity(tableName = "queue")
data class QueueEntity(
    @PrimaryKey(autoGenerate = true) val queueId: Long = 0,
    val name: String,
    val sourceType: QueueSourceType,
    /** Kennung der Quelle (z. B. Album-ID, Ordnerpfad, Playlist-ID), um bestehende Queues wiederzuverwenden. */
    val sourceRef: String?,
    val positionIndex: Int = 0,
    val positionMs: Long = 0,
    val shuffle: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val lastPlayedAt: Long,
    /** Reihenfolge im Warteschlangen-Dialog. */
    val orderIdx: Int,
)

@Entity(
    tableName = "queue_entry",
    primaryKeys = ["queueId", "position"],
    foreignKeys = [
        ForeignKey(entity = QueueEntity::class, parentColumns = ["queueId"], childColumns = ["queueId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = SongEntity::class, parentColumns = ["songId"], childColumns = ["songId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("songId")],
)
data class QueueEntryEntity(
    val queueId: Long,
    val position: Int,
    val songId: String,
    /** Ursprüngliche Position vor dem Mischen (Unshuffle, PLY-03b). */
    val originalPosition: Int,
)

/** Gemerkte Sortierung pro Ordner (NAV-05). */
@Entity(tableName = "folder_sort_pref")
data class FolderSortPrefEntity(
    @PrimaryKey val relativePath: String,
    val sortMode: String,
)

/** Namen, die trotz Trennzeichen nicht aufgeteilt werden, z. B. "AC/DC" (TAG-03). */
@Entity(tableName = "split_exception")
data class SplitExceptionEntity(
    @PrimaryKey val value: String,
)

/**
 * Wiedergabe-Protokoll (Grundlage für Statistiken, Kap. 2.16): ein Eintrag je gehörtem Titel.
 * [counted] = als „gespielt“ gezählt (≥ 50 % bzw. 4 min), [skipped] = vorher weitergeschaltet.
 */
@Entity(tableName = "play_event", indices = [Index("songId"), Index("startedAt")])
data class PlayEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val songId: String,
    val startedAt: Long,
    val listenedMs: Long,
    val counted: Boolean,
    val skipped: Boolean,
)

enum class TransferType { DOWNLOAD, UPLOAD, REMOVE_LOCAL }
enum class TransferState { PENDING, DONE, FAILED }

/** Auftrag für „Aufs Handy laden“, „In Dropbox hochladen“ bzw. „Nur in Dropbox behalten“ (LIB-08/11/12). */
@Entity(tableName = "transfer_job")
data class TransferJobEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: TransferType,
    val songId: String,
    val state: TransferState = TransferState.PENDING,
    val error: String? = null,
    val createdAt: Long,
)

enum class OutboxState { PENDING, CONFLICT, FAILED }

/**
 * Ausgang für Tag-Änderungen an Dropbox-Dateien (EDT-05/06/07): ein Eintrag je Song, weitere Änderungen werden
 * zusammengeführt. [fromLocal] = die (bereits geänderte) lokale Kopie wird hochgeladen; sonst werden [fieldsJson]
 * und Cover auf die heruntergeladene Dropbox-Datei angewendet. [baseRev] = Revision zum Zeitpunkt der Änderung
 * (Konflikterkennung), [overwrite] = Benutzer hat „meine Änderung übernehmen“ gewählt.
 */
@Entity(tableName = "tag_outbox")
data class TagOutboxEntity(
    @PrimaryKey val songId: String,
    val dropboxId: String,
    val relativePath: String,
    val baseRev: String?,
    val fromLocal: Boolean,
    val fieldsJson: String,
    /** null = unverändert, "REMOVE" oder "SET" (Bild liegt in der Outbox-Ablage). */
    val cover: String?,
    val overwrite: Boolean,
    val state: OutboxState,
    val error: String?,
    val updatedAt: Long,
)


/**
 * Weiteres Album eines Titels („Auch auf Album“, aus TXXX:DROPCRATE_ALSO_ON), z. B. derselbe Main Title auf den
 * Soundtracks mehrerer Staffeln. Der Titel bleibt ein Song; er erscheint zusätzlich mit eigener CD-/Titelnummer im Album.
 */
@Entity(
    tableName = "song_album_extra",
    primaryKeys = ["songId", "albumId"],
    indices = [Index("albumId")],
)
data class SongAlbumExtraEntity(
    val songId: String,
    val albumId: Long,
    val discNo: Int?,
    val trackNo: Int?,
)


/**
 * Album-Infos für Alben ohne eigene Datei (nur aus „Auch auf Album“-Einträgen, z. B. eine Best-of-Compilation):
 * Jahr und Cover, die sonst von den Studioalben übernommen würden. Zugeordnet über Albumtitel und Album-Künstler,
 * damit sie ein Neu-Einlesen überstehen; Teil der Sicherung.
 */
@Entity(tableName = "album_info", primaryKeys = ["title", "albumArtist"])
data class AlbumInfoEntity(
    val title: String,
    val albumArtist: String,
    val year: Int?,
    val coverKey: String?,
    /** Bereich: null = Musik und Soundtracks, 1 = nur Soundtracks, 2 = nur Musik (wie LibraryArea.code). */
    val area: Int? = null,
)
