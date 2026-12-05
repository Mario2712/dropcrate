package io.github.mario2712.dropcrate.data.library

import java.io.File

/** Durchsucht den lokalen Musikordner rekursiv nach MP3-Dateien. Versteckte Ordner/Dateien (".") werden übersprungen. */
object LocalFileWalker {

    private val EXTENSIONS = setOf("mp3")

    fun walk(root: File): List<DiscoveredFile> {
        if (!root.isDirectory) return emptyList()
        return root.walkTopDown()
            .onEnter { it == root || !it.name.startsWith(".") }
            .filter { it.isFile && !it.name.startsWith(".") && it.extension.lowercase() in EXTENSIONS }
            .map { DiscoveredFile(it.relativeTo(root).invariantSeparatorsPath, it.length(), it.lastModified()) }
            .sortedBy { it.relativePath }
            .toList()
    }

    /** Audiodateien in anderen Formaten (z. B. WMA, FLAC), die nicht verarbeitet werden. */
    fun unsupported(root: File): List<String> {
        if (!root.isDirectory) return emptyList()
        return root.walkTopDown()
            .onEnter { it == root || !it.name.startsWith(".") }
            .filter { it.isFile && SkippedFiles.isUnsupportedAudio(it.name) }
            .map { it.relativeTo(root).invariantSeparatorsPath }
            .sorted()
            .toList()
    }
}
