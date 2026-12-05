package io.github.mario2712.dropcrate.data.library

import java.io.File

/** Ergebnis eines Durchlaufs: MP3-Dateien und Audiodateien in anderen Formaten (werden übersprungen). */
data class WalkResult(val mp3: List<DiscoveredFile>, val unsupported: List<String>)

/** Durchsucht den lokalen Musikordner rekursiv nach MP3-Dateien. Versteckte Ordner/Dateien (".") werden übersprungen. */
object LocalFileWalker {

    private val EXTENSIONS = setOf("mp3")

    /** Ein einziger Durchlauf über den Ordner: MP3s und nicht unterstützte Audiodateien zugleich. */
    fun scan(root: File): WalkResult {
        if (!root.isDirectory) return WalkResult(emptyList(), emptyList())
        val mp3 = mutableListOf<DiscoveredFile>()
        val unsupported = mutableListOf<String>()
        root.walkTopDown()
            .onEnter { it == root || !it.name.startsWith(".") }
            .filter { it.isFile && !it.name.startsWith(".") }
            .forEach { f ->
                when {
                    f.extension.lowercase() in EXTENSIONS ->
                        mp3 += DiscoveredFile(f.relativeTo(root).invariantSeparatorsPath, f.length(), f.lastModified())
                    SkippedFiles.isUnsupportedAudio(f.name) -> unsupported += f.relativeTo(root).invariantSeparatorsPath
                }
            }
        return WalkResult(mp3.sortedBy { it.relativePath }, unsupported.sorted())
    }

    fun walk(root: File): List<DiscoveredFile> = scan(root).mp3

    /** Audiodateien in anderen Formaten (z. B. WMA, FLAC), die nicht verarbeitet werden. */
    fun unsupported(root: File): List<String> = scan(root).unsupported
}
