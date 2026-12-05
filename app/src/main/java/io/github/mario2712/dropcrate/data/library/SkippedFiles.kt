package io.github.mario2712.dropcrate.data.library

import java.util.Locale

/** Audiodateien, die Dropcrate nicht verarbeiten kann (nur MP3 wird unterstützt). */
object SkippedFiles {
    /** Bekannte Audioformate außer MP3. */
    val OTHER_AUDIO = setOf("wma", "m4a", "m4b", "mp4", "aac", "flac", "ogg", "oga", "opus", "wav", "aif", "aiff", "ape", "wv", "mpc", "mp2", "amr", "alac", "dsf")

    fun isUnsupportedAudio(name: String): Boolean {
        if (name.startsWith(".")) return false
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext in OTHER_AUDIO
    }
}

/** Übersprungene Dateien einer Quelle: anderes Format bzw. MP3, die nicht gelesen werden konnten. */
data class SkippedList(val unsupported: List<String> = emptyList(), val unreadable: List<String> = emptyList()) {
    val isEmpty: Boolean get() = unsupported.isEmpty() && unreadable.isEmpty()
    val size: Int get() = unsupported.size + unreadable.size
}
