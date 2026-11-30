package io.github.mario2712.dropcrate.data.tagedit

import io.github.mario2712.dropcrate.data.tags.TagField
import java.util.Locale

/**
 * Vorschläge beim Tippen im Tag-Editor (EDT-01, IDEA-14). Bei Mehrfachfeldern gilt das Stück nach dem letzten „;“
 * als das gerade getippte; nur dieses wird vorgeschlagen und ersetzt.
 */
object TagSuggest {
    const val MIN_CHARS = 2
    const val LIMIT = 8

    /** Felder mit Vorschlägen. */
    val FIELDS = setOf(
        TagField.ARTIST, TagField.ALBUM_ARTIST, TagField.COMPOSER, TagField.LYRICIST,
        TagField.GENRE, TagField.GROUPING, TagField.ALBUM,
    )

    /** Teilt den Text in bereits fertige Einträge und das gerade getippte Stück. */
    fun split(text: String, multi: Boolean): Pair<String, String> {
        if (!multi) return "" to text
        val i = text.lastIndexOf(';')
        return if (i < 0) "" to text else text.substring(0, i + 1) to text.substring(i + 1)
    }

    fun suggest(text: String, candidates: List<String>, multi: Boolean, limit: Int = LIMIT): List<String> {
        val (done, current) = split(text, multi)
        val token = current.trim()
        if (token.length < MIN_CHARS) return emptyList()
        val q = token.lowercase(Locale.ROOT)
        val existing = done.split(';').map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotEmpty() }.toSet() + q
        return candidates.asSequence()
            .filter { it.isNotBlank() }
            .mapNotNull { c ->
                val l = c.lowercase(Locale.ROOT)
                if (l in existing) return@mapNotNull null
                val score = when {
                    l.startsWith(q) -> 0
                    l.split(' ', '-', '.', '/', '(').any { it.startsWith(q) } -> 1
                    l.contains(q) -> 2
                    else -> return@mapNotNull null
                }
                score to c
            }
            .distinctBy { it.second.lowercase(Locale.ROOT) }
            .sortedBy { it.first } // stabil: innerhalb gleicher Güte bleibt die Reihenfolge der Kandidaten
            .take(limit)
            .map { it.second }
            .toList()
    }

    /** Ersetzt das gerade getippte Stück durch [suggestion]. */
    fun apply(text: String, suggestion: String, multi: Boolean): String {
        val (done, _) = split(text, multi)
        return if (done.isEmpty()) suggestion else done.trimEnd() + " " + suggestion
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
