package io.github.mario2712.dropcrate.data.lookup

import io.github.mario2712.dropcrate.data.library.MetadataKey
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URLEncoder
import kotlin.math.abs

/** Ein Cover-Vorschlag aus einer Online-Quelle (ART-02). */
data class CoverCandidate(
    val source: String,
    val title: String,
    val artist: String?,
    val year: String?,
    val thumbnailUrl: String,
    val fullUrl: String,
    val sizeLabel: String,
)

/** Ein Songtext-Vorschlag von LRCLIB (LYR-05). */
data class LyricsCandidate(
    val id: Long,
    val track: String,
    val artist: String,
    val album: String?,
    val durationSec: Double?,
    val plainLyrics: String?,
    val syncedLyrics: String?,
    val instrumental: Boolean,
) {
    /** Unsynchronisierter Text; fehlt er, werden die Zeitstempel aus dem synchronisierten entfernt (LYR-02). */
    fun plainText(): String? = plainLyrics?.takeIf { it.isNotBlank() }
        ?: syncedLyrics?.takeIf { it.isNotBlank() }?.let(::stripTimestamps)

    companion object {
        fun stripTimestamps(text: String): String =
            text.lines().joinToString("\n") { it.replace(Regex("""\[\d{1,2}:\d{2}(?:[.:]\d{1,3})?]"""), "").trimStart() }.trim()
    }
}

private val json = Json { ignoreUnknownKeys = true }

private fun enc(s: String) = URLEncoder.encode(s.trim(), "UTF-8")
private fun JsonElement?.str(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }
private fun JsonObject.str(key: String) = this[key].str()

/** iTunes Search API (ohne Schlüssel). Liefert Cover bis zu sehr hohen Auflösungen. */
object ItunesCovers {
    const val SOURCE = "iTunes"

    fun searchUrl(query: String, limit: Int = 25) =
        "https://itunes.apple.com/search?media=music&entity=album&limit=$limit&term=${enc(query)}"

    fun parse(body: String): List<CoverCandidate> = runCatching {
        json.parseToJsonElement(body).jsonObject["results"]?.jsonArray.orEmpty().mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val art = o.str("artworkUrl100") ?: return@mapNotNull null
            CoverCandidate(
                source = SOURCE,
                title = o.str("collectionName") ?: "?",
                artist = o.str("artistName"),
                year = o.str("releaseDate")?.take(4),
                thumbnailUrl = art.replace("100x100bb", "400x400bb"),
                fullUrl = art.replace("100x100bb", "1200x1200bb"),
                sizeLabel = "1200 px",
            )
        }
    }.getOrDefault(emptyList())
}

/** MusicBrainz-Suche + Cover Art Archive (ohne Schlüssel). */
object CoverArtArchive {
    const val SOURCE = "Cover Art Archive"

    fun searchUrl(album: String, artist: String?, limit: Int = 15): String {
        val q = buildString {
            append("release:\"").append(album.replace("\"", "")).append('"')
            if (!artist.isNullOrBlank()) append(" AND artist:\"").append(artist.replace("\"", "")).append('"')
        }
        return "https://musicbrainz.org/ws/2/release/?fmt=json&limit=$limit&query=${enc(q)}"
    }

    fun parse(body: String): List<CoverCandidate> = runCatching {
        json.parseToJsonElement(body).jsonObject["releases"]?.jsonArray.orEmpty().mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val id = o.str("id") ?: return@mapNotNull null
            val artist = (o["artist-credit"] as? JsonArray)?.firstOrNull()?.let { (it as? JsonObject)?.str("name") }
            CoverCandidate(
                source = SOURCE,
                title = o.str("title") ?: "?",
                artist = artist,
                year = o.str("date")?.take(4),
                thumbnailUrl = "https://coverartarchive.org/release/$id/front-250",
                fullUrl = "https://coverartarchive.org/release/$id/front-1200",
                sizeLabel = "bis 1200 px",
            )
        }
    }.getOrDefault(emptyList())
}

/** LRCLIB – freie Songtext-Datenbank ohne Schlüssel. */
object Lrclib {
    fun searchUrl(title: String, artist: String?, album: String?): String = buildString {
        append("https://lrclib.net/api/search?track_name=").append(enc(title))
        if (!artist.isNullOrBlank()) append("&artist_name=").append(enc(artist))
        if (!album.isNullOrBlank()) append("&album_name=").append(enc(album))
    }

    fun parse(body: String): List<LyricsCandidate> = runCatching {
        json.parseToJsonElement(body).jsonArray.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            LyricsCandidate(
                id = (o["id"] as? JsonPrimitive)?.content?.toLongOrNull() ?: 0,
                track = o.str("trackName") ?: return@mapNotNull null,
                artist = o.str("artistName") ?: "",
                album = o.str("albumName"),
                durationSec = (o["duration"] as? JsonPrimitive)?.doubleOrNull,
                plainLyrics = o.str("plainLyrics"),
                syncedLyrics = o.str("syncedLyrics"),
                instrumental = (o["instrumental"] as? JsonPrimitive)?.booleanOrNull ?: false,
            )
        }
    }.getOrDefault(emptyList())

    /** Sortiert: mit Text vor ohne, passender Titel/Interpret, Dauer nahe der Songdauer. */
    fun rank(candidates: List<LyricsCandidate>, title: String, artist: String?, durationMs: Long?): List<LyricsCandidate> {
        val t = MetadataKey.normalize(title)
        val a = MetadataKey.normalize(artist)
        return candidates.sortedWith(
            compareBy<LyricsCandidate> { if (it.plainText() == null) 1 else 0 }
                .thenBy { if (MetadataKey.normalize(it.track) == t) 0 else 1 }
                .thenBy { if (a != null && MetadataKey.normalize(it.artist)?.contains(a) == true) 0 else 1 }
                .thenBy { c ->
                    val d = c.durationSec
                    if (durationMs == null || durationMs <= 0 || d == null) Double.MAX_VALUE else abs(d * 1000 - durationMs)
                },
        )
    }
}

/** Bündelt die Online-Quellen (SRCH-02: nur Interpret, Titel, Album werden gesendet). */
class MetadataLookupService(private val http: HttpFetcher) {

    suspend fun covers(artist: String?, album: String?, freeQuery: String? = null): List<CoverCandidate> {
        val query = freeQuery?.takeIf { it.isNotBlank() } ?: listOfNotNull(artist, album).joinToString(" ")
        if (query.isBlank()) return emptyList()
        val itunes = runCatching { ItunesCovers.parse(http.text(ItunesCovers.searchUrl(query))) }.getOrDefault(emptyList())
        val caa = if (!album.isNullOrBlank() && freeQuery.isNullOrBlank()) {
            runCatching { CoverArtArchive.parse(http.text(CoverArtArchive.searchUrl(album, artist))) }.getOrDefault(emptyList())
        } else emptyList()
        return itunes + caa
    }

    suspend fun lyrics(title: String, artist: String?, album: String?, durationMs: Long? = null): List<LyricsCandidate> {
        if (title.isBlank()) return emptyList()
        val withAlbum = runCatching { Lrclib.parse(http.text(Lrclib.searchUrl(title, artist, album))) }.getOrDefault(emptyList())
        val results = if (withAlbum.isEmpty() && !album.isNullOrBlank()) {
            runCatching { Lrclib.parse(http.text(Lrclib.searchUrl(title, artist, null))) }.getOrDefault(emptyList())
        } else withAlbum
        return Lrclib.rank(results.filter { !it.instrumental || it.plainText() != null }, title, artist, durationMs)
    }

    suspend fun download(url: String): ByteArray = http.bytes(url)
}
