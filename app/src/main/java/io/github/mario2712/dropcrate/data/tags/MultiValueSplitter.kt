package io.github.mario2712.dropcrate.data.tags

import java.util.Locale

/**
 * Teilt mehrwertige Tag-Felder (Interpret, Album-Künstler, Komponist, Songtexter, Genre, Sammlung)
 * anhand konfigurierbarer Trennzeichen auf (Spezifikation TAG-01 bis TAG-03).
 *
 * - Symbol-Trennzeichen (z. B. `;` `/` `&`) trennen überall.
 * - Wort-Trennzeichen (z. B. `ft.` `feat.`) trennen nur als eigenes Wort ("A ft. B", nicht "Craft.").
 * - Namen aus der Ausnahmeliste (z. B. "AC/DC", "Simon & Garfunkel") werden nie zerlegt.
 * - Leerzeichen werden getrimmt, leere Einträge verworfen, Duplikate (ohne Beachtung der Groß-/Kleinschreibung) entfernt.
 */
class MultiValueSplitter(
    separators: List<String> = DEFAULT_SEPARATORS,
    exceptions: Collection<String> = emptyList(),
) {
    private val exceptions: List<String> = exceptions
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinctBy { it.lowercase(Locale.ROOT) }
        .sortedByDescending { it.length } // längere zuerst, damit "Earth, Wind & Fire" vor "Earth" greift

    private val splitRegex: Regex? = separators
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinct()
        .sortedByDescending { it.length }
        .map { sep ->
            val quoted = Regex.escape(sep)
            if (sep.first().isLetterOrDigit()) """(?<=^|\s)$quoted(?=\s|$)""" else quoted
        }
        .takeIf { it.isNotEmpty() }
        ?.let { Regex(it.joinToString("|"), RegexOption.IGNORE_CASE) }

    /** Teilt alle Rohwerte auf und liefert die bereinigte, eindeutige Werteliste in Originalreihenfolge. */
    fun split(rawValues: List<String>): List<String> {
        val result = LinkedHashMap<String, String>()
        for (raw in rawValues) {
            for (part in splitOne(raw)) {
                result.putIfAbsent(part.lowercase(Locale.ROOT), part)
            }
        }
        return result.values.toList()
    }

    fun split(raw: String): List<String> = split(listOf(raw))

    private fun splitOne(raw: String): List<String> {
        if (raw.isBlank()) return emptyList()
        // 1. Ausnahmen durch Platzhalter schützen
        val protected = mutableListOf<String>()
        var text = raw
        for (exception in exceptions) {
            var index = text.indexOf(exception, ignoreCase = true)
            while (index >= 0) {
                val end = index + exception.length
                val boundaryBefore = index == 0 || !text[index - 1].isLetterOrDigit()
                val boundaryAfter = end == text.length || !text[end].isLetterOrDigit()
                if (!boundaryBefore || !boundaryAfter) {
                    index = text.indexOf(exception, startIndex = index + 1, ignoreCase = true)
                    continue
                }
                val original = text.substring(index, index + exception.length)
                val placeholder = "\u0000${protected.size}\u0000"
                protected += original
                text = text.substring(0, index) + placeholder + text.substring(index + exception.length)
                index = text.indexOf(exception, startIndex = index + placeholder.length, ignoreCase = true)
            }
        }
        // 2. Trennen
        val parts = splitRegex?.split(text) ?: listOf(text)
        // 3. Platzhalter zurücksetzen, bereinigen
        return parts.map { part ->
            var restored = part
            protected.forEachIndexed { i, original -> restored = restored.replace("\u0000$i\u0000", original) }
            restored.trim()
        }.filter { it.isNotEmpty() }
    }

    companion object {
        /** Standard laut Spezifikation (entspricht der Musicolet-Konfiguration des Benutzers). */
        val DEFAULT_SEPARATORS = listOf(",", ";", "/", "|", "&", "ft.", "feat.")

        /** Werte, die beim Schreiben als Trennzeichen verwendet werden (TAG-04). */
        const val WRITE_SEPARATOR = "; "
    }
}
