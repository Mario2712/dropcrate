package io.github.mario2712.dropcrate.data.library

import java.util.Locale

/**
 * Erkennung von „Hüllen“ für Einzeltitel am Albumtitel, z. B. „Non-Album Tracks 2010“ (pro Künstler und Jahr).
 * Ein Titel passt, wenn er mit einem der Präfixe beginnt und danach nichts oder kein Buchstabe folgt.
 */
class SingleTracks(prefixes: Collection<String>) {
    private val normalized = prefixes.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotEmpty() }

    fun isSinglesAlbum(title: String?): Boolean {
        val t = title?.trim()?.lowercase(Locale.ROOT) ?: return false
        return normalized.any { p -> t.startsWith(p) && (t.length == p.length || !t[p.length].isLetter()) }
    }

    /** Anzeigename der zusammengefassten Kachel. */
    val label: String = prefixes.firstOrNull { it.isNotBlank() }?.trim() ?: DEFAULT_PREFIXES.first()

    companion object {
        val DEFAULT_PREFIXES = listOf("Non-Album Tracks")
        private val YEAR = Regex("""(?<!\d)(1[89]\d{2}|20\d{2})(?!\d)""")

        /** Jahr aus dem Albumtitel („Non-Album Tracks 2010“), sonst [fallback]. */
        fun yearOf(title: String?, fallback: Int?): Int? = title?.let { YEAR.find(it)?.value?.toInt() } ?: fallback

        /** „2010“ bzw. „2010–2023“. */
        fun yearRange(years: Collection<Int>): String? {
            if (years.isEmpty()) return null
            val min = years.min()
            val max = years.max()
            return if (min == max) "$min" else "$min–$max"
        }
    }
}
