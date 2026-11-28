package io.github.mario2712.dropcrate.data.library

import java.text.Normalizer
import java.util.Locale

/**
 * Normalisierter Metadaten-Schlüssel als letzte Stufe der Song-Wiedererkennung (Kap. 4.2):
 * `titel | primärer Album-Künstler (sonst Interpret) | album | track`. Die Dauer (±2 s) wird separat verglichen.
 */
object MetadataKey {

    fun of(title: String?, primaryArtist: String?, album: String?, trackNo: Int?): String? {
        val t = normalize(title) ?: return null
        return listOf(t, normalize(primaryArtist).orEmpty(), normalize(album).orEmpty(), trackNo?.toString().orEmpty())
            .joinToString("|")
    }

    /** Kleinbuchstaben, Unicode-Kompatibilitätsform, Akzente entfernt, Leerzeichen zusammengefasst. */
    fun normalize(value: String?): String? {
        if (value.isNullOrBlank()) return null
        val decomposed = Normalizer.normalize(value, Normalizer.Form.NFKD)
        val withoutMarks = decomposed.replace(Regex("\\p{M}+"), "")
        return withoutMarks.lowercase(Locale.ROOT).replace(Regex("\\s+"), " ").trim().ifEmpty { null }
    }

    /** Toleranz beim Dauer-Vergleich. */
    const val DURATION_TOLERANCE_MS = 2_000L
}
