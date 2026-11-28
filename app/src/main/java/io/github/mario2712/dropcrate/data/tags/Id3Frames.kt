package io.github.mario2712.dropcrate.data.tags

/** Ein gelesener ID3v2-Tag mit seinen Frames (bereits auf v2.3/v2.4-Frame-IDs normalisiert). */
data class Id3v2Tag(
    /** Hauptversion: 2, 3 oder 4. */
    val majorVersion: Int,
    /** Gesamtgröße inkl. Header und ggf. Footer in Bytes. */
    val totalSize: Int,
    val frames: List<Id3Frame>,
) {
    fun text(id: String): List<String> =
        frames.filterIsInstance<Id3Frame.Text>().filter { it.id == id }.flatMap { it.values }

    fun firstText(id: String): String? = text(id).firstOrNull { it.isNotBlank() }

    fun userText(description: String): List<String> =
        frames.filterIsInstance<Id3Frame.UserText>()
            .filter { it.description.equals(description, ignoreCase = true) }
            .flatMap { it.values }
}

sealed interface Id3Frame {
    val id: String

    /** Textframes (T***), Werte bereits an Null-Separatoren getrennt. */
    data class Text(override val id: String, val values: List<String>) : Id3Frame

    /** Benutzerdefinierter Text (TXXX). */
    data class UserText(val description: String, val values: List<String>) : Id3Frame {
        override val id: String get() = "TXXX"
    }

    /** Kommentar (COMM) oder unsynchronisierte Lyrics (USLT). */
    data class LanguageText(
        override val id: String,
        val language: String,
        val description: String,
        val text: String,
    ) : Id3Frame

    /** Eingebettetes Bild (APIC bzw. PIC in v2.2). */
    class Picture(
        val mimeType: String,
        /** 3 = Front-Cover laut ID3-Spezifikation. */
        val pictureType: Int,
        val description: String,
        val data: ByteArray,
    ) : Id3Frame {
        override val id: String get() = "APIC"
    }

    /** Nicht ausgewerteter Frame (wird beim späteren Schreiben unverändert übernommen). */
    class Unknown(override val id: String, val data: ByteArray) : Id3Frame
}
