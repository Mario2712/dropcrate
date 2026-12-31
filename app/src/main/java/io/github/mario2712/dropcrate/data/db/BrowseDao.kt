package io.github.mario2712.dropcrate.data.db

import androidx.room.Dao
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** Song-Zeile für Listen. [available] = mindestens eine Datei ist vorhanden. */
data class SongRow(
    val songId: String,
    val title: String?,
    val artistDisplay: String?,
    val albumTitle: String?,
    val year: Int?,
    val trackNo: Int?,
    val discNo: Int?,
    val durationMs: Long,
    val coverKey: String?,
    /** Dateiname ohne Pfad, als grauer Platzhalter für fehlende Titel (TAG-05). */
    val relativePath: String?,
    val available: Boolean,
    /** true = keine lokale Datei, nur Dropbox (LIB-07). */
    val onlyDropbox: Boolean = false,
    /** Dropbox-Datei vollständig im Cache (offline abspielbar, SRC-07). */
    val cached: Boolean = false,
)

data class AlbumRow(
    val albumId: Long,
    val title: String,
    val albumArtistDisplay: String,
    val year: Int?,
    val songCount: Int,
    val coverKey: String?,
)

/** Eintrag der Interpretenliste; [guestOnly] = kommt nur als Gastmusiker (feat.) vor. */
data class PersonListRow(
    val id: Long,
    val name: String,
    val songCount: Int,
    val guestOnly: Boolean,
)

data class NamedCountRow(
    val id: Long,
    val name: String,
    val songCount: Int,
)

/** Datei mit Song-Infos für die Ordneransicht. */
data class FolderSongRow(
    val songId: String,
    val relativePath: String,
    val title: String?,
    val artistDisplay: String?,
    val trackNo: Int?,
    val discNo: Int?,
    val durationMs: Long,
    val coverKey: String?,
    /** true = nur in der Dropbox vorhanden (LIB-07). */
    val onlyDropbox: Boolean = false,
    val cached: Boolean = false,
)

/** Alles, was für die Wiedergabe eines Songs nötig ist: beste verfügbare Datei (lokal vor Dropbox). */
data class PlayableRow(
    val songId: String,
    val title: String?,
    val artistDisplay: String?,
    val albumTitle: String?,
    val coverKey: String?,
    val durationMs: Long,
    val relativePath: String,
    val source: FileSource,
    val dropboxId: String?,
    val rev: String?,
    val size: Long,
    val cacheState: CacheState,
)

/** Alle Infos für das Song-Aktionsblatt (Kopf, Navigation, Details). */
data class SongDetails(
    val songId: String,
    val title: String?,
    val artistDisplay: String?,
    val albumTitle: String?,
    val albumId: Long?,
    val coverKey: String?,
    val durationMs: Long,
    val year: Int?,
    val dateAdded: Long,
    val relativePath: String?,
    val fileStatus: String?,
    val bitrate: Int?,
    val sampleRate: Int?,
    val size: Long?,
    val favorite: Boolean,
    val playCount: Int,
    val skipCount: Int,
    val lastPlayed: Long?,
    val artistId: Long?,
    val artistName: String?,
    val hasLocal: Boolean,
    val hasDropbox: Boolean,
    val albumArtist: String? = null,
    val composers: String? = null,
    val lyricists: String? = null,
    val genres: String? = null,
    val collections: String? = null,
    val trackNo: Int? = null,
    val trackTotal: Int? = null,
    val discNo: Int? = null,
    val discTotal: Int? = null,
    val hasLyrics: Boolean = false,
    /** Dropbox-Kopie vollständig im Cache (offline abspielbar). */
    val cached: Boolean = false,
    val dropboxPath: String? = null,
    val favoritedAt: Long? = null,
)

data class PersonRoleNameRow(val name: String, val role: PersonRole)

/** Datei eines Songs (für die Liste mehrfach vorhandener Dateien). */
data class SongFileRow(val songId: String, val source: FileSource, val relativePath: String)

data class SongPlayCountRow(val songId: String, val playCount: Int)

/** Verwandte Person („Mit anderen“): gemeinsame Titel und ein Cover als Bild. */
data class CollaboratorRow(val id: Long, val name: String, val songCount: Int, val coverKey: String?)

data class AlsoOnRow(val albumId: Long, val title: String, val discNo: Int?, val trackNo: Int?)

data class QueueSourceRow(val sourceType: QueueSourceType, val sourceRef: String?)

data class AlbumContextRow(val title: String, val coverKey: String?)

data class FileSourceRow(val songId: String, val source: FileSource)

/** Lesende Abfragen für die Bibliotheks-Tabs. Es werden nur Songs mit vorhandener Datei gezeigt. */
@Dao
interface BrowseDao {

    // ---------- Interpretenseite ----------

    @Query(
        """SELECT u.songId AS songId, u.playCount AS playCount FROM user_song_state u
           WHERE u.playCount > 0 AND u.songId IN (SELECT songId FROM song_person WHERE personId = :personId AND role = :role)""",
    )
    fun observePlayCountsOfPerson(personId: Long, role: PersonRole): Flow<List<SongPlayCountRow>>

    /** Alben, auf denen [personId] bei mindestens einem Titel Hauptinterpret ist (nicht nur „feat.“). */
    @Query(
        """SELECT DISTINCT s.albumId FROM song s JOIN song_person sp ON sp.songId = s.songId
           WHERE sp.personId = :personId AND sp.role = 'ARTIST' AND sp.guest = 0 AND s.albumId IS NOT NULL""",
    )
    fun observeMainArtistAlbumIds(personId: Long): Flow<List<Long>>

    /** Personen, die mit [personId] gemeinsame Titel haben (Features, Bands, gemeinsame Alben). */
    @Query(
        """SELECT p.personId AS id, p.name AS name, COUNT(DISTINCT sp2.songId) AS songCount,
                  (SELECT s.coverKey FROM song s JOIN song_person x ON x.songId = s.songId
                    WHERE x.personId = p.personId AND s.coverKey IS NOT NULL LIMIT 1) AS coverKey
           FROM song_person sp1
           JOIN song_person sp2 ON sp2.songId = sp1.songId AND sp2.personId != sp1.personId
           JOIN person p ON p.personId = sp2.personId
           WHERE sp1.personId = :personId AND sp1.role IN (:roles) AND sp2.role IN (:roles)
             AND EXISTS (SELECT 1 FROM song_file f WHERE f.songId = sp1.songId AND f.status = 'OK')
           GROUP BY p.personId
           ORDER BY songCount DESC, p.name COLLATE NOCASE
           LIMIT 15""",
    )
    fun observeCollaborators(personId: Long, roles: List<String>): Flow<List<CollaboratorRow>>


    // ---------- Mehrfach vorhandene Dateien (mehrere Dateien derselben Quelle für einen Song) ----------

    @Query(
        """$SONG_SELECT WHERE s.songId IN (
            SELECT songId FROM song_file WHERE status = 'OK' AND songId IS NOT NULL GROUP BY songId, source HAVING COUNT(*) > 1
        ) ORDER BY s.title COLLATE NOCASE""",
    )
    fun observeDuplicateSongs(): Flow<List<SongRow>>

    @Query(
        """SELECT songId, source, relativePath FROM song_file WHERE status = 'OK' AND songId IN (
            SELECT songId FROM song_file WHERE status = 'OK' AND songId IS NOT NULL GROUP BY songId, source HAVING COUNT(*) > 1
        ) ORDER BY source, relativePath""",
    )
    fun observeDuplicateFiles(): Flow<List<SongFileRow>>


    /** Alle abspielbaren Songs (für „Alle Titel zufällig“). */
    @Query("SELECT s.songId FROM song s WHERE EXISTS (SELECT 1 FROM song_file f WHERE f.songId = s.songId AND f.status = 'OK') ORDER BY s.title COLLATE NOCASE")
    suspend fun availableSongIds(): List<String>


    // ---------- Vorschläge im Tag-Editor (EDT-01) ----------

    @Query("SELECT DISTINCT p.name AS name, sp.role AS role FROM person p JOIN song_person sp ON sp.personId = p.personId")
    suspend fun personNamesWithRole(): List<PersonRoleNameRow>

    @Query("SELECT name FROM genre")
    suspend fun genreNames(): List<String>

    @Query("SELECT name FROM collection")
    suspend fun collectionNames(): List<String>

    @Query("SELECT DISTINCT title FROM album")
    suspend fun albumTitles(): List<String>


    /** Vorhandene Dateiquellen je Song (für Transfer-Aktionen). */
    @Query("SELECT DISTINCT songId, source FROM song_file WHERE status = 'OK' AND songId IN (:songIds)")
    suspend fun fileSources(songIds: List<String>): List<FileSourceRow>


    @Query("SELECT COUNT(*) FROM song WHERE EXISTS (SELECT 1 FROM song_file f WHERE f.songId = song.songId AND f.status = 'OK')")
    fun observeAvailableSongCount(): Flow<Int>

    @Query(
        """
        SELECT s.songId, f.relativePath, s.title, s.artistDisplay, s.trackNo, s.discNo, s.durationMs, s.coverKey,
               MIN(f.source = 'DROPBOX') AS onlyDropbox, MAX(f.cacheState = 'COMPLETE') AS cached
        FROM song_file f JOIN song s ON s.songId = f.songId
        WHERE f.status = 'OK'
        GROUP BY f.relativePath, s.songId
        """,
    )
    fun observeFolderSongs(): Flow<List<FolderSongRow>>

    @Query(
        """
        SELECT a.albumId, a.title, a.albumArtistDisplay, $ALBUM_YEAR AS year, COUNT(*) AS songCount, $ALBUM_COVER AS coverKey
        $ALBUM_FROM
        WHERE EXISTS (SELECT 1 FROM song_file f WHERE f.songId = s.songId AND f.status = 'OK')
        GROUP BY a.albumId
        HAVING :area = 0
            OR (MAX(m.extra = 0) = 0 AND (MAX(ai.area) IS NULL OR MAX(ai.area) = :area))
            OR MAX(CASE WHEN m.extra = 0 THEN $IN_SOUNDTRACK_FOLDER END) = (:area = 1)
        """,
    )
    /**
     * Bereich nach den eigenen Dateien des Albums; „Auch auf Album“-Titel zählen mit, egal wo ihre Datei liegt.
     * Alben ganz ohne eigene Datei (reine „Auch auf Album“-Alben) erscheinen in beiden Bereichen, da ihre Titel aus
     * beiden stammen können (z. B. „Face Your Fear“ mit einem Song, dessen Datei auf einem Score liegt).
     */
    /** [area]: 0 = alles, 1 = nur Soundtracks, 2 = ohne Soundtracks; [folders] = „|scores|…|“ (oberste Ordner, klein). */
    fun observeAlbums(area: Int, folders: String): Flow<List<AlbumRow>>

    @Query(
        """
        SELECT p.personId AS id, p.name AS name, COUNT(DISTINCT sp.songId) AS songCount, MIN(sp.guest) AS guestOnly
        FROM person p JOIN (
            SELECT songId, personId, role, guest, 0 AS viaExtra, NULL AS extraArea FROM song_person
            UNION ALL
            SELECT x.songId, ep.personId, 'ALBUM_ARTIST' AS role, 0 AS guest, 1 AS viaExtra, eai.area AS extraArea
            FROM song_album_extra x JOIN album ea ON ea.albumId = x.albumId
            JOIN person ep ON instr('; ' || ea.albumArtistDisplay || '; ', '; ' || ep.name || '; ') > 0
            LEFT JOIN album_info eai ON eai.title = ea.title AND eai.albumArtist = ea.albumArtistDisplay
        ) sp ON sp.personId = p.personId
        WHERE sp.role = :role
          AND EXISTS (SELECT 1 FROM song_file f WHERE f.songId = sp.songId AND f.status = 'OK')
          AND (:area = 0
               OR (sp.viaExtra = 1 AND (sp.extraArea IS NULL OR sp.extraArea = :area))
               OR (sp.viaExtra = 0 AND (EXISTS (SELECT 1 FROM song_file af WHERE af.songId = sp.songId AND af.status = 'OK'
                   AND instr(:folders, '|' || lower(substr(af.relativePath, 1, instr(af.relativePath, '/') - 1)) || '|') > 0)) = (:area = 1)))
        GROUP BY p.personId
        ORDER BY p.name COLLATE NOCASE
        """,
    )
    fun observePersons(role: PersonRole, area: Int, folders: String): Flow<List<PersonListRow>>

    @Query(
        """
        SELECT g.genreId AS id, g.name AS name, COUNT(DISTINCT sg.songId) AS songCount
        FROM genre g JOIN song_genre sg ON sg.genreId = g.genreId
        WHERE EXISTS (SELECT 1 FROM song_file f WHERE f.songId = sg.songId AND f.status = 'OK')
          AND (:area = 0 OR (EXISTS (SELECT 1 FROM song_file af WHERE af.songId = sg.songId AND af.status = 'OK'
               AND instr(:folders, '|' || lower(substr(af.relativePath, 1, instr(af.relativePath, '/') - 1)) || '|') > 0)) = (:area = 1))
        GROUP BY g.genreId
        ORDER BY g.name COLLATE NOCASE
        """,
    )
    fun observeGenres(area: Int, folders: String): Flow<List<NamedCountRow>>

    @Query(
        """
        SELECT c.collectionId AS id, c.name AS name, COUNT(DISTINCT sc.songId) AS songCount
        FROM collection c JOIN song_collection sc ON sc.collectionId = c.collectionId
        WHERE EXISTS (SELECT 1 FROM song_file f WHERE f.songId = sc.songId AND f.status = 'OK')
          AND (:area = 0 OR (EXISTS (SELECT 1 FROM song_file af WHERE af.songId = sc.songId AND af.status = 'OK'
               AND instr(:folders, '|' || lower(substr(af.relativePath, 1, instr(af.relativePath, '/') - 1)) || '|') > 0)) = (:area = 1))
        GROUP BY c.collectionId
        ORDER BY c.name COLLATE NOCASE
        """,
    )
    fun observeCollections(area: Int, folders: String): Flow<List<NamedCountRow>>

    // ---------- Songlisten ----------

    @Query("$SONG_SELECT WHERE s.albumId = :albumId $AVAILABLE ORDER BY COALESCE(s.discNo, 1), s.trackNo IS NULL, s.trackNo, s.title COLLATE NOCASE")
    fun observeSongsOfAlbum(albumId: Long): Flow<List<SongRow>>

    /** Titel, die per „Auch auf Album“ zusätzlich in diesem Album stehen – mit der dort gültigen CD-/Titelnummer. */
    @Query(
        """
        SELECT s.songId, s.title, s.artistDisplay, al.title AS albumTitle, s.year, x.trackNo AS trackNo, x.discNo AS discNo,
               s.durationMs, s.coverKey,
               (SELECT f.relativePath FROM song_file f WHERE f.songId = s.songId ORDER BY f.status = 'OK' DESC, f.source LIMIT 1) AS relativePath,
               EXISTS (SELECT 1 FROM song_file f WHERE f.songId = s.songId AND f.status = 'OK') AS available,
               NOT EXISTS (SELECT 1 FROM song_file f WHERE f.songId = s.songId AND f.status = 'OK' AND f.source = 'LOCAL') AS onlyDropbox,
               EXISTS (SELECT 1 FROM song_file f WHERE f.songId = s.songId AND f.status = 'OK' AND f.cacheState = 'COMPLETE') AS cached
        FROM song_album_extra x JOIN song s ON s.songId = x.songId JOIN album al ON al.albumId = x.albumId
        WHERE x.albumId = :albumId AND s.albumId IS NOT :albumId $AVAILABLE
        """,
    )
    fun observeExtraSongsOfAlbum(albumId: Long): Flow<List<SongRow>>

    // ---------- Wiedergabe im Album-Kontext ----------

    @Query("SELECT sourceType, sourceRef FROM queue WHERE queueId = :queueId")
    suspend fun queueSource(queueId: Long): QueueSourceRow?

    /** Weitere Alben eines Songs („Auch auf Album“) für die Song-Details. */
    @Query(
        """SELECT a.albumId AS albumId, a.title AS title, x.discNo AS discNo, x.trackNo AS trackNo
           FROM song_album_extra x JOIN album a ON a.albumId = x.albumId
           WHERE x.songId = :songId ORDER BY a.title COLLATE NOCASE""",
    )
    fun observeAlsoOnOfSong(songId: String): Flow<List<AlsoOnRow>>

    /** Titel, die per „Auch auf Album“ in [albumId] stehen. */
    @Query("SELECT songId FROM song_album_extra WHERE albumId = :albumId")
    suspend fun extraSongIdsOfAlbum(albumId: Long): List<String>

    /** Titel und Cover eines Albums wie in der Albumansicht (inkl. Album-Infos). */
    @Query("SELECT a.title AS title, $ALBUM_COVER AS coverKey $ALBUM_FROM WHERE a.albumId = :albumId GROUP BY a.albumId")
    suspend fun albumContext(albumId: Long): AlbumContextRow?

    @Query(
        """$SONG_SELECT WHERE (s.songId IN (SELECT songId FROM song_person WHERE personId = :personId AND role = :role)
            OR (:role = 'ALBUM_ARTIST' AND s.songId IN (
                SELECT x.songId FROM song_album_extra x JOIN album ea ON ea.albumId = x.albumId
                WHERE $ALBUM_ARTIST_MATCH_EA))) $AVAILABLE
        ORDER BY s.year, al.title COLLATE NOCASE, COALESCE(s.discNo, 1), s.trackNo IS NULL, s.trackNo""",
    )
    fun observeSongsOfPerson(personId: Long, role: PersonRole): Flow<List<SongRow>>

    @Query(
        """
        SELECT a.albumId, a.title, a.albumArtistDisplay, $ALBUM_YEAR AS year, COUNT(*) AS songCount, $ALBUM_COVER AS coverKey
        $ALBUM_FROM
        WHERE EXISTS (SELECT 1 FROM song_file f WHERE f.songId = s.songId AND f.status = 'OK')
          AND (
            (s.songId IN (SELECT songId FROM song_person WHERE personId = :personId AND role = :role) AND (m.extra = 0 OR :role != 'ALBUM_ARTIST'))
            OR (:role = 'ALBUM_ARTIST' AND m.extra = 1
                AND instr('; ' || a.albumArtistDisplay || '; ', '; ' || (SELECT name FROM person WHERE personId = :personId) || '; ') > 0)
          )
        GROUP BY a.albumId
        """,
    )
    /**
     * Bei Album-Künstlern zählen „Auch auf Album“-Alben nur, wenn sie selbst Album-Künstler dieses Albums sind
     * (sonst stünde z. B. „Face Your Fear“ von Curtis Harding bei Henry Jackman, nur weil der Song auf dessen Score liegt).
     */
    fun observeAlbumsOfPerson(personId: Long, role: PersonRole): Flow<List<AlbumRow>>

    @Query(
        """$SONG_SELECT WHERE s.songId IN (SELECT songId FROM song_genre WHERE genreId = :genreId) $AVAILABLE
        ORDER BY s.artistDisplay COLLATE NOCASE, s.year, COALESCE(s.discNo, 1), s.trackNo IS NULL, s.trackNo""",
    )
    fun observeSongsOfGenre(genreId: Long): Flow<List<SongRow>>

    @Query(
        """$SONG_SELECT WHERE s.songId IN (SELECT songId FROM song_collection WHERE collectionId = :collectionId) $AVAILABLE
        ORDER BY s.year, al.title COLLATE NOCASE, COALESCE(s.discNo, 1), s.trackNo IS NULL, s.trackNo""",
    )
    fun observeSongsOfCollection(collectionId: Long): Flow<List<SongRow>>

    @Query(
        """
        SELECT a.albumId, a.title, a.albumArtistDisplay, MIN(s.year) AS year, COUNT(*) AS songCount,
               COALESCE(a.coverKey, MAX(s.coverKey)) AS coverKey
        FROM album a JOIN song s ON s.albumId = a.albumId
        WHERE s.songId IN (SELECT songId FROM song_collection WHERE collectionId = :collectionId)
          AND EXISTS (SELECT 1 FROM song_file f WHERE f.songId = s.songId AND f.status = 'OK')
        GROUP BY a.albumId
        """,
    )
    fun observeAlbumsOfCollection(collectionId: Long): Flow<List<AlbumRow>>

    // ---------- Automatische Listen (PLS-06) ----------

    @Query("$SONG_SELECT WHERE 1 = 1 $AVAILABLE ORDER BY s.title COLLATE NOCASE")
    fun observeAllSongs(): Flow<List<SongRow>>

    @Query(
        """$SONG_SELECT JOIN user_song_state u ON u.songId = s.songId WHERE u.favorite = 1 $AVAILABLE
        ORDER BY u.favoritedAt DESC""",
    )
    fun observeFavorites(): Flow<List<SongRow>>

    @Query("$SONG_SELECT WHERE 1 = 1 $AVAILABLE ORDER BY s.dateAdded DESC LIMIT :limit")
    fun observeRecentlyAdded(limit: Int): Flow<List<SongRow>>

    @Query(
        """$SONG_SELECT JOIN user_song_state u ON u.songId = s.songId WHERE u.lastPlayed IS NOT NULL $AVAILABLE
        ORDER BY u.lastPlayed DESC LIMIT :limit""",
    )
    fun observeRecentlyPlayed(limit: Int): Flow<List<SongRow>>

    @Query(
        """$SONG_SELECT JOIN user_song_state u ON u.songId = s.songId WHERE u.playCount > 0 $AVAILABLE
        ORDER BY u.playCount DESC, u.lastPlayed DESC LIMIT :limit""",
    )
    fun observeMostPlayed(limit: Int): Flow<List<SongRow>>

    @Query(
        """$SONG_SELECT WHERE NOT EXISTS (SELECT 1 FROM user_song_state u WHERE u.songId = s.songId AND u.playCount > 0) $AVAILABLE
        ORDER BY s.title COLLATE NOCASE""",
    )
    fun observeNeverPlayed(): Flow<List<SongRow>>

    // ---------- Zusätzliche automatische Listen (STA-06) ----------

    @Query(
        """$SONG_SELECT JOIN user_song_state u ON u.songId = s.songId WHERE u.playCount >= 3 AND u.lastPlayed < :before $AVAILABLE
        ORDER BY u.playCount DESC""",
    )
    fun observeForgotten(before: Long): Flow<List<SongRow>>

    @Query(
        """$SONG_SELECT JOIN user_song_state u ON u.songId = s.songId WHERE u.skipCount >= 3 AND u.skipCount >= u.playCount $AVAILABLE
        ORDER BY u.skipCount DESC""",
    )
    fun observeOftenSkipped(): Flow<List<SongRow>>

    @Query(
        """$SONG_SELECT WHERE s.songId IN (SELECT songId FROM play_event GROUP BY songId HAVING MIN(startedAt) >= :since) $AVAILABLE
        ORDER BY s.title COLLATE NOCASE""",
    )
    fun observeNewDiscoveries(since: Long): Flow<List<SongRow>>

    // ---------- Tag-Qualität (STA-05) ----------

    @Query("$SONG_SELECT WHERE s.coverKey IS NULL $AVAILABLE ORDER BY s.artistDisplay COLLATE NOCASE, s.title COLLATE NOCASE")
    fun observeWithoutCover(): Flow<List<SongRow>>

    @Query("$SONG_SELECT WHERE s.year IS NULL $AVAILABLE ORDER BY s.artistDisplay COLLATE NOCASE, s.title COLLATE NOCASE")
    fun observeWithoutYear(): Flow<List<SongRow>>

    @Query(
        "$SONG_SELECT WHERE NOT EXISTS (SELECT 1 FROM song_genre g WHERE g.songId = s.songId) $AVAILABLE " +
            "ORDER BY s.artistDisplay COLLATE NOCASE, s.title COLLATE NOCASE",
    )
    fun observeWithoutGenre(): Flow<List<SongRow>>

    @Query("$SONG_SELECT WHERE s.hasLyrics = 0 $AVAILABLE ORDER BY s.artistDisplay COLLATE NOCASE, s.title COLLATE NOCASE")
    fun observeWithoutLyrics(): Flow<List<SongRow>>

    // ---------- Suche (NAV-06) ----------

    /** Suche über Titel, Interpreten, Album, Komponisten, Genres, Sammlungen und Dateiname. [pattern] im LIKE-Format, z. B. "%abc%". */
    @Query(
        """$SONG_SELECT WHERE (
            s.title LIKE :pattern ESCAPE '\' OR s.artistDisplay LIKE :pattern ESCAPE '\' OR al.title LIKE :pattern ESCAPE '\'
            OR s.rawComposers LIKE :pattern ESCAPE '\' OR s.rawGenres LIKE :pattern ESCAPE '\' OR s.rawGroupings LIKE :pattern ESCAPE '\'
            OR EXISTS (SELECT 1 FROM song_file f3 WHERE f3.songId = s.songId AND f3.relativePath LIKE :pattern ESCAPE '\')
        ) $AVAILABLE ORDER BY s.title COLLATE NOCASE LIMIT :limit""",
    )
    suspend fun searchSongs(pattern: String, limit: Int): List<SongRow>

    @Query(
        """
        SELECT a.albumId, a.title, a.albumArtistDisplay, MIN(s.year) AS year, COUNT(*) AS songCount,
               COALESCE(a.coverKey, MAX(s.coverKey)) AS coverKey
        FROM album a JOIN song s ON s.albumId = a.albumId
        WHERE (a.title LIKE :pattern ESCAPE '\' OR a.albumArtistDisplay LIKE :pattern ESCAPE '\')
          AND EXISTS (SELECT 1 FROM song_file f WHERE f.songId = s.songId AND f.status = 'OK')
        GROUP BY a.albumId ORDER BY a.title COLLATE NOCASE LIMIT :limit
        """,
    )
    suspend fun searchAlbums(pattern: String, limit: Int): List<AlbumRow>

    @Query(
        """
        SELECT p.personId AS id, p.name AS name, COUNT(DISTINCT sp.songId) AS songCount
        FROM person p JOIN song_person sp ON sp.personId = p.personId
        WHERE p.name LIKE :pattern ESCAPE '\' AND sp.role = :role
          AND EXISTS (SELECT 1 FROM song_file f WHERE f.songId = sp.songId AND f.status = 'OK')
        GROUP BY p.personId ORDER BY p.name COLLATE NOCASE LIMIT :limit
        """,
    )
    suspend fun searchPersons(pattern: String, role: PersonRole, limit: Int): List<NamedCountRow>

    @Query(
        """
        SELECT s.songId, s.title, s.artistDisplay, al.title AS albumTitle, s.albumId, s.coverKey, s.durationMs, s.year, s.dateAdded,
               f.relativePath, f.status AS fileStatus, f.bitrate, f.sampleRate, f.size,
               COALESCE(u.favorite, 0) AS favorite, COALESCE(u.playCount, 0) AS playCount, COALESCE(u.skipCount, 0) AS skipCount,
               u.lastPlayed,
               (SELECT sp.personId FROM song_person sp WHERE sp.songId = s.songId AND sp.role = 'ARTIST' ORDER BY sp.position LIMIT 1) AS artistId,
               (SELECT p.name FROM song_person sp JOIN person p ON p.personId = sp.personId
                 WHERE sp.songId = s.songId AND sp.role = 'ARTIST' ORDER BY sp.position LIMIT 1) AS artistName,
               EXISTS (SELECT 1 FROM song_file x WHERE x.songId = s.songId AND x.status = 'OK' AND x.source = 'LOCAL') AS hasLocal,
               EXISTS (SELECT 1 FROM song_file x WHERE x.songId = s.songId AND x.status = 'OK' AND x.source = 'DROPBOX') AS hasDropbox,
               al.albumArtistDisplay AS albumArtist,
               (SELECT GROUP_CONCAT(p.name, '; ') FROM song_person sp JOIN person p ON p.personId = sp.personId
                 WHERE sp.songId = s.songId AND sp.role = 'COMPOSER') AS composers,
               (SELECT GROUP_CONCAT(p.name, '; ') FROM song_person sp JOIN person p ON p.personId = sp.personId
                 WHERE sp.songId = s.songId AND sp.role = 'LYRICIST') AS lyricists,
               (SELECT GROUP_CONCAT(g.name, '; ') FROM song_genre sg JOIN genre g ON g.genreId = sg.genreId WHERE sg.songId = s.songId) AS genres,
               (SELECT GROUP_CONCAT(c.name, '; ') FROM song_collection sc JOIN collection c ON c.collectionId = sc.collectionId
                 WHERE sc.songId = s.songId) AS collections,
               s.trackNo, s.trackTotal, s.discNo, s.discTotal, s.hasLyrics,
               EXISTS (SELECT 1 FROM song_file x WHERE x.songId = s.songId AND x.status = 'OK' AND x.source = 'DROPBOX'
                       AND x.cacheState = 'COMPLETE') AS cached,
               (SELECT x.relativePath FROM song_file x WHERE x.songId = s.songId AND x.status = 'OK' AND x.source = 'DROPBOX' LIMIT 1) AS dropboxPath,
               u.favoritedAt
        FROM song s
        LEFT JOIN album al ON al.albumId = s.albumId
        LEFT JOIN song_file f ON f.fileId = (
            SELECT f2.fileId FROM song_file f2 WHERE f2.songId = s.songId ORDER BY f2.status = 'OK' DESC, f2.source LIMIT 1)
        LEFT JOIN user_song_state u ON u.songId = s.songId
        WHERE s.songId = :songId
        """,
    )
    fun observeSongDetails(songId: String): Flow<SongDetails?>

    @Query("SELECT songId FROM song_genre WHERE genreId = :genreId")
    suspend fun songIdsOfGenre(genreId: Long): List<String>

    @Query("$SONG_SELECT WHERE s.songId IN (:songIds)")
    suspend fun songsByIds(songIds: List<String>): List<SongRow>

    @Query(
        """
        SELECT s.songId, s.title, s.artistDisplay, al.title AS albumTitle, s.coverKey, s.durationMs,
               f.relativePath, f.source, f.dropboxId, f.rev, f.size, f.cacheState
        FROM song s
        LEFT JOIN album al ON al.albumId = s.albumId
        JOIN song_file f ON f.fileId = (
            SELECT f2.fileId FROM song_file f2 WHERE f2.songId = s.songId AND f2.status = 'OK'
            ORDER BY f2.source = 'LOCAL' DESC, f2.relativePath LIMIT 1)
        WHERE s.songId IN (:songIds)
        """,
    )
    suspend fun playable(songIds: List<String>): List<PlayableRow>

    companion object {
        const val SONG_SELECT = """
            SELECT s.songId, s.title, s.artistDisplay, al.title AS albumTitle, s.year, s.trackNo, s.discNo,
                   s.durationMs, s.coverKey,
                   (SELECT f.relativePath FROM song_file f WHERE f.songId = s.songId ORDER BY f.status = 'OK' DESC, f.source LIMIT 1) AS relativePath,
                   EXISTS (SELECT 1 FROM song_file f WHERE f.songId = s.songId AND f.status = 'OK') AS available,
                   NOT EXISTS (SELECT 1 FROM song_file f WHERE f.songId = s.songId AND f.status = 'OK' AND f.source = 'LOCAL') AS onlyDropbox,
                   EXISTS (SELECT 1 FROM song_file f WHERE f.songId = s.songId AND f.status = 'OK' AND f.cacheState = 'COMPLETE') AS cached
            FROM song s LEFT JOIN album al ON al.albumId = s.albumId
        """
        const val AVAILABLE = "AND EXISTS (SELECT 1 FROM song_file f2 WHERE f2.songId = s.songId AND f2.status = 'OK')"

        /** Alben samt „Auch auf Album“-Titeln (m.extra = 1) und optionalen Album-Infos (ai). */
        const val ALBUM_FROM = """
            FROM album a
            JOIN (SELECT songId, albumId, 0 AS extra FROM song WHERE albumId IS NOT NULL
                  UNION ALL SELECT songId, albumId, 1 AS extra FROM song_album_extra) m ON m.albumId = a.albumId
            JOIN song s ON s.songId = m.songId
            LEFT JOIN album_info ai ON ai.title = a.title AND ai.albumArtist = a.albumArtistDisplay
        """

        /** 1, wenn eine vorhandene Datei des Songs s in einem Soundtrack-Ordner (:folders) liegt, sonst 0. */
        const val IN_SOUNDTRACK_FOLDER = """EXISTS (SELECT 1 FROM song_file af WHERE af.songId = s.songId AND af.status = 'OK'
            AND instr(:folders, '|' || lower(substr(af.relativePath, 1, instr(af.relativePath, '/') - 1)) || '|') > 0)"""

        /** Album ea (eines „Auch auf Album“-Eintrags) hat die Person :personId als Album-Künstler. */
        const val ALBUM_ARTIST_MATCH_EA =
            "instr('; ' || ea.albumArtistDisplay || '; ', '; ' || (SELECT name FROM person WHERE personId = :personId) || '; ') > 0"

        /** Hat das Album a eigene Dateien (nicht nur „Auch auf Album“-Einträge)? */
        const val ALBUM_HAS_OWN = "EXISTS (SELECT 1 FROM song os WHERE os.albumId = a.albumId)"

        /** Jahr: bei eigenen Dateien deren Jahr, sonst Album-Info, sonst „Auch auf“-Titel. */
        const val ALBUM_YEAR = "CASE WHEN $ALBUM_HAS_OWN THEN COALESCE(MIN(CASE WHEN m.extra = 0 THEN s.year END), MIN(s.year)) " +
            "ELSE COALESCE(MAX(ai.year), MIN(s.year)) END"

        /** Cover: bei eigenen Dateien Album/eigene Titel, sonst Album-Info, sonst „Auch auf“-Titel. */
        const val ALBUM_COVER = "CASE WHEN $ALBUM_HAS_OWN THEN COALESCE(a.coverKey, MAX(CASE WHEN m.extra = 0 THEN s.coverKey END), MAX(s.coverKey)) " +
            "ELSE COALESCE(MAX(ai.coverKey), a.coverKey, MAX(s.coverKey)) END"
    }
}
