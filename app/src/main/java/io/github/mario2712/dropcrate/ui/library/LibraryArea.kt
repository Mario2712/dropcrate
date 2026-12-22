package io.github.mario2712.dropcrate.ui.library

/** Bereich der Tabs Alben, Interpreten und Genres. Soundtracks = Titel in den eingestellten Soundtrack-Ordnern. */
enum class LibraryArea(val code: Int, val label: String) {
    MUSIC(2, "Musik"),
    SOUNDTRACKS(1, "Soundtracks"),
    ALL(0, "Alle");

    companion object {
        fun fromCode(code: Int) = entries.firstOrNull { it.code == code } ?: ALL
    }
}
