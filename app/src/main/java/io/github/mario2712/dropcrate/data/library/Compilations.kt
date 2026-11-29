package io.github.mario2712.dropcrate.data.library

import java.util.Locale

/**
 * Erkennung von Kompilationen (Sampler, Soundtracks, Tribute-Alben) am Album-Künstler, z. B. „Various Artists“.
 * Vergleich ohne Groß-/Kleinschreibung und ohne umgebende Leerzeichen.
 */
class Compilations(names: Collection<String>) {
    private val normalized = names.map(::norm).filter { it.isNotEmpty() }.toSet()

    fun isCompilationArtist(albumArtist: String?): Boolean = albumArtist != null && norm(albumArtist) in normalized

    /** Name, der beim Markieren als Album-Künstler gesetzt wird. */
    val preferredName: String = names.firstOrNull { it.isNotBlank() }?.trim() ?: DEFAULT_NAMES.first()

    companion object {
        val DEFAULT_NAMES = listOf(
            "Various Artists", "Various", "VA", "V.A.", "V/A", "Diverse", "Diverse Interpreten", "Verschiedene Interpreten", "Sampler",
        )
        const val DISPLAY = "Verschiedene Interpreten"
        private fun norm(s: String) = s.trim().lowercase(Locale.ROOT)
    }
}
