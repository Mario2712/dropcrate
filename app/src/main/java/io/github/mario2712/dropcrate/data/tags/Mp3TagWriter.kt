package io.github.mario2712.dropcrate.data.tags

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile

class TagWriteException(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * Schreibt Tags sicher in eine MP3-Datei (EDT-04, NFR-05):
 * 1. neue Datei = neuer ID3v2.4-Tag + unveränderter Audiobereich (ID3v1 wird entfernt),
 * 2. in eine temporäre Datei im selben Ordner schreiben und auf den Datenträger synchronisieren,
 * 3. prüfen: Audio-Fingerabdruck unverändert, Tag lesbar und mit den erwarteten Werten,
 * 4. erst dann die Originaldatei atomar ersetzen. Bei jedem Fehler bleibt das Original unberührt.
 */
object Mp3TagWriter {

    fun write(file: File, changes: TagChanges, padding: Int = Id3v2Writer.DEFAULT_PADDING) {
        if (!file.isFile) throw TagWriteException("Datei nicht gefunden: ${file.name}")
        val (oldTag, oldAnalysis, size) = FileByteSource(file).use { src ->
            Triple(Id3v2Reader.read(src), Mp3Analyzer.analyze(src), src.size)
        }
        val tagEnd = (oldTag?.totalSize ?: 0).toLong().coerceAtMost(size)
        val v1Size = FileByteSource(file).use { src -> if (Id3v1Reader.read(src) != null) Id3v1Reader.SIZE.toLong() else 0L }
        val copyEnd = (size - v1Size).coerceAtLeast(tagEnd)

        val newFrames = changes.applyTo(oldTag?.frames.orEmpty())
        val newTag = Id3v2Writer.buildTag(newFrames, padding)

        val tmp = File(file.parentFile, ".${file.name}.dropcrate-tmp")
        try {
            FileOutputStream(tmp).use { out ->
                out.write(newTag)
                RandomAccessFile(file, "r").use { raf ->
                    raf.seek(tagEnd)
                    val buffer = ByteArray(64 * 1024)
                    var remaining = copyEnd - tagEnd
                    while (remaining > 0) {
                        val n = raf.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                        if (n < 0) throw TagWriteException("Unerwartetes Dateiende")
                        out.write(buffer, 0, n)
                        remaining -= n
                    }
                }
                out.fd.sync()
            }
            verify(tmp, oldAnalysis, changes)
            if (!tmp.renameTo(file)) throw TagWriteException("Datei konnte nicht ersetzt werden: ${file.name}")
        } catch (e: Exception) {
            tmp.delete()
            throw if (e is TagWriteException) e else TagWriteException("Schreiben fehlgeschlagen: ${e.message}", e)
        }
    }

    private fun verify(tmp: File, before: Mp3Analysis, changes: TagChanges) {
        val after = FileByteSource(tmp).use { Mp3Analyzer.analyze(it) }
        if (before.audioFingerprint != null && after.audioFingerprint != before.audioFingerprint) {
            throw TagWriteException("Prüfung fehlgeschlagen: Audiodaten wurden verändert")
        }
        val title = changes.fields[TagField.TITLE]?.trim()
        if (title != null && (after.tags.title ?: "") != title) {
            throw TagWriteException("Prüfung fehlgeschlagen: Titel wurde nicht korrekt geschrieben")
        }
        if (after.id3v2Version != 4) throw TagWriteException("Prüfung fehlgeschlagen: Tag nicht lesbar")
    }
}
