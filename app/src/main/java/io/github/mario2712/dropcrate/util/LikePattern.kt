package io.github.mario2712.dropcrate.util

/** Baut SQL-LIKE-Muster mit Escape-Zeichen '\' (für `LIKE ? ESCAPE '\'`). */
object LikePattern {
    fun escape(text: String): String = text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")

    /** Muster für „enthält“, z. B. "AC/DC" → "%AC/DC%", "100%" → "%100\%%". */
    fun contains(text: String): String = "%" + escape(text) + "%"
}
