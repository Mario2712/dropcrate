package io.github.mario2712.dropcrate.data.backup

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/** Bereiche einer Sicherung (BAK-01/02). */
enum class BackupArea(val label: String) {
    SETTINGS("Einstellungen"),
    SONGS("Favoriten & Wiedergabezahlen"),
    PLAYLISTS("Playlists"),
    QUEUES("Warteschlangen"),
    HISTORY("Wiedergabe-Protokoll"),
}

enum class ImportMode(val label: String) { MERGE("Zusammenführen"), REPLACE("Ersetzen") }

data class BackupManifest(
    val schemaVersion: Int,
    val appVersion: String,
    val variant: String,
    val createdAt: Long,
    val areas: Set<BackupArea>,
)

/** Identitätsmerkmale eines Songs (Kap. 4.2) – damit er auch in einer anderen Installation wiedergefunden wird. */
data class SongRef(
    val id: String,
    val dropcrateId: String?,
    val fingerprint: String?,
    val metadataKey: String?,
    val paths: List<String>,
    val title: String?,
    val artist: String?,
)

data class StateB(
    val songId: String,
    val favorite: Boolean,
    val favoritedAt: Long?,
    val playCount: Int,
    val skipCount: Int,
    val lastPlayed: Long?,
)

data class PlaylistB(val name: String, val created: Long, val updated: Long, val songIds: List<String>)

data class QueueEntryB(val songId: String, val originalPosition: Int)

data class QueueB(
    val name: String,
    val sourceType: String,
    val sourceRef: String?,
    val positionIndex: Int,
    val positionMs: Long,
    val shuffle: Boolean,
    val repeat: String,
    val lastPlayedAt: Long,
    val orderIdx: Int,
    val entries: List<QueueEntryB>,
)

data class EventB(val songId: String, val startedAt: Long, val listenedMs: Long, val counted: Boolean, val skipped: Boolean)

data class BackupData(
    val manifest: BackupManifest,
    val settings: Map<String, String> = emptyMap(),
    val songs: List<SongRef> = emptyList(),
    val states: List<StateB> = emptyList(),
    val playlists: List<PlaylistB> = emptyList(),
    val queues: List<QueueB> = emptyList(),
    val history: List<EventB> = emptyList(),
    /** Album-Infos (Jahr/Cover) für Alben ohne eigene Datei; gehört zum Bereich Einstellungen. */
    val albumInfos: List<AlbumInfoB> = emptyList(),
)

/** Album-Info mit eingebettetem Cover (Base64), damit sie auch auf einem neuen Gerät vollständig ist. */
data class AlbumInfoB(val title: String, val albumArtist: String, val year: Int?, val coverBase64: String?, val area: Int? = null)

/** Kodierung der einzelnen Dateien im ZIP (Schema-Version [SCHEMA_VERSION], BAK-08). */
object BackupCodec {
    const val SCHEMA_VERSION = 1

    const val MANIFEST = "manifest.json"
    const val SETTINGS = "settings.json"
    const val SONGS = "songs.json"
    const val PLAYLISTS = "playlists.json"
    const val QUEUES = "queues.json"
    const val HISTORY = "history.json"
    const val ALBUM_INFOS = "albums.json"

    // ---------- Schreiben ----------

    fun encode(data: BackupData): Map<String, String> {
        val out = linkedMapOf<String, String>()
        val m = data.manifest
        out[MANIFEST] = obj(
            "schemaVersion" to JsonPrimitive(m.schemaVersion),
            "appVersion" to JsonPrimitive(m.appVersion),
            "variant" to JsonPrimitive(m.variant),
            "createdAt" to JsonPrimitive(m.createdAt),
            "areas" to JsonArray(m.areas.sortedBy { it.ordinal }.map { JsonPrimitive(it.name) }),
        ).toString()
        if (BackupArea.SETTINGS in m.areas) {
            out[SETTINGS] = JsonObject(data.settings.toSortedMap().mapValues { JsonPrimitive(it.value) }).toString()
        }
        // Songs: Identitäten aller referenzierten Titel + (falls gewählt) Favoriten/Zähler
        out[SONGS] = obj(
            "songs" to JsonArray(data.songs.map { s ->
                obj(
                    "id" to JsonPrimitive(s.id),
                    "dropcrateId" to s.dropcrateId.json(),
                    "fingerprint" to s.fingerprint.json(),
                    "metadataKey" to s.metadataKey.json(),
                    "paths" to JsonArray(s.paths.map(::JsonPrimitive)),
                    "title" to s.title.json(),
                    "artist" to s.artist.json(),
                )
            }),
            "states" to JsonArray(data.states.map { st ->
                obj(
                    "songId" to JsonPrimitive(st.songId),
                    "favorite" to JsonPrimitive(st.favorite),
                    "favoritedAt" to st.favoritedAt.json(),
                    "playCount" to JsonPrimitive(st.playCount),
                    "skipCount" to JsonPrimitive(st.skipCount),
                    "lastPlayed" to st.lastPlayed.json(),
                )
            }),
        ).toString()
        if (BackupArea.PLAYLISTS in m.areas) {
            out[PLAYLISTS] = JsonArray(data.playlists.map { p ->
                obj(
                    "name" to JsonPrimitive(p.name),
                    "created" to JsonPrimitive(p.created),
                    "updated" to JsonPrimitive(p.updated),
                    "songIds" to JsonArray(p.songIds.map(::JsonPrimitive)),
                )
            }).toString()
        }
        if (BackupArea.QUEUES in m.areas) {
            out[QUEUES] = JsonArray(data.queues.map { q ->
                obj(
                    "name" to JsonPrimitive(q.name),
                    "sourceType" to JsonPrimitive(q.sourceType),
                    "sourceRef" to q.sourceRef.json(),
                    "positionIndex" to JsonPrimitive(q.positionIndex),
                    "positionMs" to JsonPrimitive(q.positionMs),
                    "shuffle" to JsonPrimitive(q.shuffle),
                    "repeat" to JsonPrimitive(q.repeat),
                    "lastPlayedAt" to JsonPrimitive(q.lastPlayedAt),
                    "orderIdx" to JsonPrimitive(q.orderIdx),
                    "entries" to JsonArray(q.entries.map { e -> obj("songId" to JsonPrimitive(e.songId), "orig" to JsonPrimitive(e.originalPosition)) }),
                )
            }).toString()
        }
        if (BackupArea.SETTINGS in m.areas && data.albumInfos.isNotEmpty()) {
            out[ALBUM_INFOS] = JsonArray(data.albumInfos.map { a ->
                obj("title" to JsonPrimitive(a.title), "albumArtist" to JsonPrimitive(a.albumArtist), "year" to a.year.json(), "cover" to a.coverBase64.json(), "area" to a.area.json())
            }).toString()
        }
        if (BackupArea.HISTORY in m.areas) {
            out[HISTORY] = JsonArray(data.history.map { e ->
                obj(
                    "songId" to JsonPrimitive(e.songId),
                    "startedAt" to JsonPrimitive(e.startedAt),
                    "listenedMs" to JsonPrimitive(e.listenedMs),
                    "counted" to JsonPrimitive(e.counted),
                    "skipped" to JsonPrimitive(e.skipped),
                )
            }).toString()
        }
        return out
    }

    // ---------- Lesen ----------

    class InvalidBackupException(message: String) : Exception(message)

    fun decode(files: Map<String, String>): BackupData {
        val manifestText = files[MANIFEST] ?: throw InvalidBackupException("Keine Dropcrate-Sicherung (manifest.json fehlt)")
        val mo = parseObject(manifestText)
        val version = mo.int("schemaVersion") ?: throw InvalidBackupException("Schema-Version fehlt")
        if (version > SCHEMA_VERSION) throw InvalidBackupException("Sicherung stammt aus einer neueren App-Version (Schema $version)")
        val manifest = BackupManifest(
            schemaVersion = version,
            appVersion = mo.str("appVersion").orEmpty(),
            variant = mo.str("variant").orEmpty(),
            createdAt = mo.long("createdAt") ?: 0L,
            areas = mo.arr("areas").mapNotNull { e -> BackupArea.entries.firstOrNull { it.name == e.jsonPrimitive.contentOrNull } }.toSet(),
        )
        val settings = files[SETTINGS]?.let { t -> parseObject(t).mapNotNull { (k, v) -> (v as? JsonPrimitive)?.contentOrNull?.let { k to it } }.toMap() }.orEmpty()
        val songsObj = files[SONGS]?.let(::parseObject)
        val songs = songsObj?.arr("songs")?.mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            SongRef(
                id = o.str("id") ?: return@mapNotNull null,
                dropcrateId = o.str("dropcrateId"),
                fingerprint = o.str("fingerprint"),
                metadataKey = o.str("metadataKey"),
                paths = o.arr("paths").mapNotNull { it.jsonPrimitive.contentOrNull },
                title = o.str("title"),
                artist = o.str("artist"),
            )
        }.orEmpty()
        val states = songsObj?.arr("states")?.mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            StateB(
                songId = o.str("songId") ?: return@mapNotNull null,
                favorite = o.bool("favorite") ?: false,
                favoritedAt = o.long("favoritedAt"),
                playCount = o.int("playCount") ?: 0,
                skipCount = o.int("skipCount") ?: 0,
                lastPlayed = o.long("lastPlayed"),
            )
        }.orEmpty()
        val playlists = files[PLAYLISTS]?.let(::parseArray)?.mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            PlaylistB(
                name = o.str("name") ?: return@mapNotNull null,
                created = o.long("created") ?: 0L,
                updated = o.long("updated") ?: 0L,
                songIds = o.arr("songIds").mapNotNull { it.jsonPrimitive.contentOrNull },
            )
        }.orEmpty()
        val queues = files[QUEUES]?.let(::parseArray)?.mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            QueueB(
                name = o.str("name") ?: return@mapNotNull null,
                sourceType = o.str("sourceType") ?: "CUSTOM",
                sourceRef = o.str("sourceRef"),
                positionIndex = o.int("positionIndex") ?: 0,
                positionMs = o.long("positionMs") ?: 0L,
                shuffle = o.bool("shuffle") ?: false,
                repeat = o.str("repeat") ?: "OFF",
                lastPlayedAt = o.long("lastPlayedAt") ?: 0L,
                orderIdx = o.int("orderIdx") ?: 0,
                entries = o.arr("entries").mapNotNull { x ->
                    val eo = x as? JsonObject ?: return@mapNotNull null
                    QueueEntryB(eo.str("songId") ?: return@mapNotNull null, eo.int("orig") ?: 0)
                },
            )
        }.orEmpty()
        val history = files[HISTORY]?.let(::parseArray)?.mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            EventB(
                songId = o.str("songId") ?: return@mapNotNull null,
                startedAt = o.long("startedAt") ?: return@mapNotNull null,
                listenedMs = o.long("listenedMs") ?: 0L,
                counted = o.bool("counted") ?: false,
                skipped = o.bool("skipped") ?: false,
            )
        }.orEmpty()
        val albumInfos = files[ALBUM_INFOS]?.let { t ->
            Json.parseToJsonElement(t).jsonArray.mapNotNull { e ->
                val o = e as? JsonObject ?: return@mapNotNull null
                AlbumInfoB(o.str("title") ?: return@mapNotNull null, o.str("albumArtist").orEmpty(), o.int("year"), o.str("cover"), o.int("area"))
            }
        }.orEmpty()
        return BackupData(manifest, settings, songs, states, playlists, queues, history, albumInfos)
    }

    private fun parseObject(text: String): JsonObject =
        runCatching { Json.parseToJsonElement(text).jsonObject }.getOrElse { throw InvalidBackupException("Datei beschädigt") }

    private fun parseArray(text: String): JsonArray =
        runCatching { Json.parseToJsonElement(text).jsonArray }.getOrElse { throw InvalidBackupException("Datei beschädigt") }

    private fun obj(vararg pairs: Pair<String, JsonElement>) = JsonObject(linkedMapOf(*pairs))
    private fun String?.json(): JsonElement = this?.let(::JsonPrimitive) ?: JsonNull
    private fun Long?.json(): JsonElement = this?.let(::JsonPrimitive) ?: JsonNull
    private fun Int?.json(): JsonElement = this?.let(::JsonPrimitive) ?: JsonNull
    private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.int(k: String) = (this[k] as? JsonPrimitive)?.intOrNull
    private fun JsonObject.long(k: String) = (this[k] as? JsonPrimitive)?.longOrNull
    private fun JsonObject.bool(k: String) = (this[k] as? JsonPrimitive)?.booleanOrNull
    private fun JsonObject.arr(k: String): JsonArray = this[k] as? JsonArray ?: JsonArray(emptyList())
}

/** Ein Song dieser Installation mit seinen Identitätsmerkmalen. */
data class LocalSong(
    val songId: String,
    val dropcrateId: String?,
    val fingerprint: String?,
    val metadataKey: String?,
    val paths: List<String>,
)

/**
 * Ordnet Songs einer Sicherung den Songs dieser Installation zu (BAK-04). Reihenfolge wie beim Scannen (Kap. 4.2):
 * gleiche Song-ID → Dropcrate-ID aus dem Tag → Audio-Fingerabdruck → eindeutiger Metadaten-Schlüssel → gleicher Pfad.
 */
class SongMatcher(local: List<LocalSong>) {
    private val byId = local.associateBy { it.songId }
    private val byDropcrateId = local.filter { it.dropcrateId != null }.groupBy { it.dropcrateId!! }
    private val byFingerprint = local.filter { it.fingerprint != null }.groupBy { it.fingerprint!! }
    private val byMetadataKey = local.filter { it.metadataKey != null }.groupBy { it.metadataKey!! }
    private val byPath = local.flatMap { s -> s.paths.map { it.lowercase() to s } }.groupBy({ it.first }, { it.second })

    fun match(ref: SongRef): String? {
        byId[ref.id]?.let { return it.songId }
        // Die Dropcrate-ID im Tag ist die Song-ID der Installation, die den Tag geschrieben hat.
        listOfNotNull(ref.dropcrateId, ref.id).forEach { key ->
            byDropcrateId[key]?.singleOrNull()?.let { return it.songId }
            byId[key]?.let { return it.songId }
        }
        ref.fingerprint?.let { fp -> byFingerprint[fp]?.firstOrNull()?.let { return it.songId } }
        ref.metadataKey?.let { k -> byMetadataKey[k]?.singleOrNull()?.let { return it.songId } }
        ref.paths.forEach { p -> byPath[p.lowercase()]?.singleOrNull()?.let { return it.songId } }
        return null
    }
}

/** Zusammenführen bzw. Ersetzen (BAK-03), reine Logik. */
object BackupMerge {
    fun state(local: StateB?, backup: StateB, mode: ImportMode): StateB {
        if (local == null || mode == ImportMode.REPLACE) return backup.copy(songId = local?.songId ?: backup.songId)
        val favorite = local.favorite || backup.favorite
        return StateB(
            songId = local.songId,
            favorite = favorite,
            favoritedAt = if (!favorite) null else listOfNotNull(local.favoritedAt.takeIf { local.favorite }, backup.favoritedAt.takeIf { backup.favorite }).minOrNull(),
            playCount = maxOf(local.playCount, backup.playCount),
            skipCount = maxOf(local.skipCount, backup.skipCount),
            lastPlayed = listOfNotNull(local.lastPlayed, backup.lastPlayed).maxOrNull(),
        )
    }

    /** Gleichnamige Playlist: bestehende Reihenfolge bleibt, neue Einträge hinten (Zusammenführen) bzw. Backup-Version. */
    fun playlist(existing: List<String>, backup: List<String>, mode: ImportMode): List<String> = when (mode) {
        ImportMode.REPLACE -> backup
        ImportMode.MERGE -> {
            val have = existing.toHashSet()
            existing + backup.filter { have.add(it) }
        }
    }
}
