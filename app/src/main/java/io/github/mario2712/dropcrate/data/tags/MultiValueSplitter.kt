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

    /** Konfigurierte Trennwörter, die einen Gast einleiten (z. B. „ft.“, „feat.“). */
    private val guestRegex: Regex? = separators
        .map { it.trim() }
        .filter { it.lowercase(Locale.ROOT) in GUEST_MARKERS }
        .distinct()
        .sortedByDescending { it.length }
        .map { """(?<=^|\s|\(|\[)${Regex.escape(it)}(?=\s|$)""" }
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

    /**
     * Interpreten mit Gästen: Namen nach „feat.“/„ft.“ (bzw. den konfigurierten Gast-Trennwörtern) sind Gastmusiker,
     * z. B. „Metallica feat. Marianne Faithfull“ → Haupt: Metallica, Gast: Marianne Faithfull. Klammern wie in
     * „Titel (feat. X)“ werden entfernt. Wer auch als Hauptinterpret vorkommt, zählt nicht als Gast.
     */
    fun splitArtists(rawValues: List<String>): ArtistSplit {
        val main = LinkedHashMap<String, String>()
        val guests = LinkedHashMap<String, String>()
        for (raw in rawValues) {
            val (mainPart, guestPart) = cutAtGuestMarker(raw)
            splitOne(mainPart).forEach { main.putIfAbsent(it.lowercase(Locale.ROOT), it) }
            guestPart?.let { g -> splitOne(g).forEach { guests.putIfAbsent(it.lowercase(Locale.ROOT), it) } }
        }
        main.keys.forEach { guests.remove(it) }
        return ArtistSplit(main.values.toList(), guests.values.toList())
    }

    private fun cutAtGuestMarker(raw: String): Pair<String, String?> {
        val regex = guestRegex ?: return raw to null
        // Gast-Trennwörter innerhalb geschützter Namen (Ausnahmen) ignorieren
        val m = regex.find(maskExceptions(raw)) ?: return raw to null
        val main = raw.substring(0, m.range.first).trim().removeSuffix("(").removeSuffix("[").trim()
        val guest = raw.substring(m.range.last + 1).trim().removeSuffix(")").removeSuffix("]").trim()
        if (main.isEmpty()) return raw to null
        return main to guest.ifEmpty { null }
    }

    /**
     * Positionen direkt hinter jedem Trennzeichen bzw. Trennwort in [raw] (aufsteigend), z. B. für die Vorschläge im
     * Tag-Editor. Trennzeichen innerhalb geschützter Namen (Ausnahmen wie „AC/DC“) zählen nicht.
     */
    fun separatorEnds(raw: String): List<Int> {
        val regex = splitRegex ?: return emptyList()
        return regex.findAll(maskExceptions(raw)).map { it.range.last + 1 }.toList()
    }

    /** Ersetzt Ausnahmen durch gleich lange Platzhalter (Positionen bleiben erhalten). */
    private fun maskExceptions(raw: String): String {
        var text = raw
        for (exception in exceptions) {
            var index = text.indexOf(exception, ignoreCase = true)
            while (index >= 0) {
                text = text.substring(0, index) + "\u0000".repeat(exception.length) + text.substring(index + exception.length)
                index = text.indexOf(exception, startIndex = index + exception.length, ignoreCase = true)
            }
        }
        return text
    }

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

        /** Trennwörter, die einen Gastmusiker einleiten (wenn sie als Trennzeichen konfiguriert sind). */
        val GUEST_MARKERS = setOf("ft.", "ft", "feat.", "feat", "featuring")

        /** Anzeige von Interpreten mit Gästen, z. B. „A & B feat. C“ bzw. „A feat. B, C & D“. */
        fun displayArtists(split: ArtistSplit): String? {
            val main = naturalList(split.main)
            if (split.guests.isEmpty()) return main.ifEmpty { null }
            return (if (main.isEmpty()) "" else "$main feat. ") + naturalList(split.guests)
        }

        /** Gespeicherte Mehrfachwerte („A; B“) für die Anzeige: „A & B“ bzw. „A, B & C“. */
        fun displayNames(stored: String?): String? =
            stored?.split(WRITE_SEPARATOR)?.map { it.trim() }?.filter { it.isNotEmpty() }?.let(::naturalList)?.ifEmpty { null }

        /** „A“, „A & B“, „A, B & C“. */
        fun naturalList(names: List<String>): String = when (names.size) {
            0 -> ""
            1 -> names[0]
            else -> names.dropLast(1).joinToString(", ") + " & " + names.last()
        }

        /** Werte, die beim Schreiben als Trennzeichen verwendet werden (TAG-04). */
        const val WRITE_SEPARATOR = "; "
    }
}

/** Ergebnis von [MultiValueSplitter.splitArtists]: Hauptinterpreten und Gastmusiker. */
data class ArtistSplit(val main: List<String>, val guests: List<String>) {
    val all: List<String> get() = main + guests
}
