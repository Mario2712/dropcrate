package io.github.mario2712.dropcrate.ui.library

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Mehrfachauswahl in Song-Listen (lang drücken startet sie, Antippen markiert). Gilt für die gerade sichtbare Liste;
 * die Liste meldet ihre Song-IDs über [visibleIds] (für „Alle auswählen“ und die Reihenfolge der Aktionen).
 */
@Stable
class SongSelection {
    var selected by mutableStateOf<Set<String>>(emptySet())
        private set

    /** Song-IDs (bzw. Schlüssel) der aktuell angezeigten Liste in Anzeigereihenfolge. */
    var visibleIds: List<String> = emptyList()

    /** Anzeigenamen der Schlüssel (für die Benennung der Warteschlange bei Kombinationen). */
    var labels: Map<String, String> = emptyMap()

    val active: Boolean get() = selected.isNotEmpty()
    val count: Int get() = selected.size

    fun isSelected(songId: String) = songId in selected

    fun toggle(songId: String) {
        selected = if (songId in selected) selected - songId else selected + songId
    }

    fun selectAll() { selected = selected + visibleIds }

    fun clear() { if (selected.isNotEmpty()) selected = emptySet() }

    /** Markierte Songs in der Reihenfolge der Liste (nicht angezeigte ans Ende). */
    fun orderedIds(): List<String> {
        val order = visibleIds.withIndex().associate { it.value to it.index }
        return selected.sortedBy { order[it] ?: Int.MAX_VALUE }
    }

    companion object {
        /** Reine Hilfsfunktion (testbar): Reihenfolge der Auswahl nach Liste. */
        fun order(selected: Set<String>, visible: List<String>): List<String> {
            val order = visible.withIndex().associate { it.value to it.index }
            return selected.sortedBy { order[it] ?: Int.MAX_VALUE }
        }
    }
}

val LocalSongSelection = staticCompositionLocalOf { SongSelection() }

/**
 * Mehrfachauswahl von Interpreten, Genres, Sammlungen, Alben und Ordnern (Kombinationen abspielen).
 * Schlüssel: „p:ROLLE:id“, „g:id“, „c:id“, „a:id“, „f:pfad“ – siehe [GroupKeys].
 */
val LocalGroupSelection = staticCompositionLocalOf { SongSelection() }

object GroupKeys {
    fun person(role: io.github.mario2712.dropcrate.data.db.PersonRole, id: Long) = "p:${role.name}:$id"
    fun genre(id: Long) = "g:$id"
    fun collection(id: Long) = "c:$id"
    fun album(id: Long) = "a:$id"
    fun folder(path: String) = "f:$path"

    /** Name der Warteschlange: „A + B + C“, bei mehr als drei „A + B + C + 2 weitere“. */
    fun queueLabel(labels: List<String>): String =
        if (labels.size <= 3) labels.joinToString(" + ") else labels.take(3).joinToString(" + ") + " + ${labels.size - 3} weitere"
}
