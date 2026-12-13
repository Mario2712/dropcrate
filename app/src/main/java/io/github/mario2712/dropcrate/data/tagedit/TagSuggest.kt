package io.github.mario2712.dropcrate.data.tagedit

import io.github.mario2712.dropcrate.data.tags.MultiValueSplitter
import io.github.mario2712.dropcrate.data.tags.TagField
import java.util.Locale

/**
 * Vorschläge beim Tippen im Tag-Editor (EDT-01). Bei Mehrfachfeldern gilt das Stück nach dem letzten Trennzeichen
 * (alle konfigurierten, nicht nur „;“) als das gerade getippte; nur dieses wird vorgeschlagen und ersetzt.
 */
object TagSuggest {
    const val MIN_CHARS = 2
    const val LIMIT = 8

    /** Felder mit Vorschlägen. */
    val FIELDS = setOf(
        TagField.ARTIST, TagField.ALBUM_ARTIST, TagField.COMPOSER, TagField.LYRICIST,
        TagField.GENRE, TagField.GROUPING, TagField.ALBUM,
    )

    private val SEMICOLON_ONLY = MultiValueSplitter(listOf(";"))

    /**
     * Mögliche Anfänge des gerade getippten Eintrags: der Feldanfang und jede Stelle direkt hinter einem Trennzeichen
     * (alle konfigurierten, z. B. „;“, „,“, „&“, „/“, „feat.“). Frühere Anfänge zuerst – so gewinnt „Simon & Gar“ →
     * „Simon & Garfunkel“ vor „Gar“ → „Art Garfunkel“.
     */
    private fun starts(text: String, multi: Boolean, splitter: MultiValueSplitter?): List<Int> =
        if (!multi) listOf(0) else (listOf(0) + (splitter ?: SEMICOLON_ONLY).separatorEnds(text)).distinct()

    private fun matchScore(candidateLower: String, q: String): Int? = when {
        candidateLower.startsWith(q) -> 0
        candidateLower.split(' ', '-', '.', '/', '(').any { it.startsWith(q) } -> 1
        candidateLower.contains(q) -> 2
        else -> null
    }

    /** Vorschlag samt Anfangsposition des Textstücks, das er ersetzt. */
    private data class Hit(val value: String, val start: Int, val rank: Int)

    private fun hits(text: String, candidates: List<String>, multi: Boolean, splitter: MultiValueSplitter?): List<Hit> {
        val starts = starts(text, multi, splitter)
        val last = starts.last()
        val done = text.substring(0, last)
        val existing = if (!multi || last == 0) emptySet() else
            (splitter ?: SEMICOLON_ONLY).split(done).map { it.lowercase(Locale.ROOT) }.toSet()
        val currentLower = text.substring(last).trim().lowercase(Locale.ROOT)
        val best = LinkedHashMap<String, Hit>()
        starts.forEachIndexed { order, start ->
            val token = text.substring(start).trim()
            if (token.length < MIN_CHARS) return@forEachIndexed
            val q = token.lowercase(Locale.ROOT)
            candidates.forEachIndexed { index, c ->
                if (c.isBlank()) return@forEachIndexed
                val l = c.lowercase(Locale.ROOT)
                if (l in existing || l == currentLower || l == q) return@forEachIndexed
                val score = matchScore(l, q) ?: return@forEachIndexed
                val rank = (order * 3 + score) * 1_000_000 + index
                val old = best[l]
                if (old == null || rank < old.rank) best[l] = Hit(c, start, rank)
            }
        }
        return best.values.sortedBy { it.rank }
    }

    fun suggest(text: String, candidates: List<String>, multi: Boolean, splitter: MultiValueSplitter? = null, limit: Int = LIMIT): List<String> =
        hits(text, candidates, multi, splitter).take(limit).map { it.value }

    /** Ersetzt das gerade getippte Stück durch [suggestion]; das Trennzeichen davor bleibt erhalten. */
    fun apply(text: String, suggestion: String, multi: Boolean, splitter: MultiValueSplitter? = null): String {
        val start = hits(text, listOf(suggestion), multi, splitter).firstOrNull()?.start ?: starts(text, multi, splitter).last()
        val prefix = text.substring(0, start)
        return if (prefix.isBlank()) suggestion else prefix.trimEnd() + " " + suggestion
    }

    /**
     * Kandidaten je Feld: bei Personenfeldern zuerst Namen in der passenden Rolle, danach alle übrigen Personen
     * (z. B. ein Komponist, der bisher nur als Interpret vorkommt).
     */
    fun candidates(
        personsByRole: Map<String, List<String>>,
        genres: List<String>,
        collections: List<String>,
        albums: List<String>,
    ): Map<TagField, List<String>> {
        val all = personsByRole.values.flatten().distinct().sortedWith(String.CASE_INSENSITIVE_ORDER)
        fun persons(vararg roles: String): List<String> {
            val preferred = roles.flatMap { personsByRole[it].orEmpty() }.distinct().sortedWith(String.CASE_INSENSITIVE_ORDER)
            return (preferred + all).distinct()
        }
        return mapOf(
            TagField.ARTIST to persons("ARTIST", "ALBUM_ARTIST"),
            TagField.ALBUM_ARTIST to persons("ALBUM_ARTIST", "ARTIST"),
            TagField.COMPOSER to persons("COMPOSER"),
            TagField.LYRICIST to persons("LYRICIST", "COMPOSER"),
            TagField.GENRE to genres.sortedWith(String.CASE_INSENSITIVE_ORDER),
            TagField.GROUPING to collections.sortedWith(String.CASE_INSENSITIVE_ORDER),
            TagField.ALBUM to albums.distinct().sortedWith(String.CASE_INSENSITIVE_ORDER),
        )
    }
}
