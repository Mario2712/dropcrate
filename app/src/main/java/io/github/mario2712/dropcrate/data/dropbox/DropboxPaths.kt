package io.github.mario2712.dropcrate.data.dropbox

import android.net.Uri
import java.util.Locale

/** Pfad-Hilfen für die Dropbox (Pfade sind dort unabhängig von Groß-/Kleinschreibung). */
object DropboxPaths {

    /** Normalisiert einen Wurzelordner: führender "/", kein abschließender "/"; "" = gesamte Dropbox. */
    fun normalizeRoot(root: String): String {
        val trimmed = root.trim().trim('/')
        return if (trimmed.isEmpty()) "" else "/$trimmed"
    }

    /**
     * Relativer Pfad einer Datei unterhalb von [root] (mit Originalschreibweise aus [pathDisplay]),
     * oder null, wenn sie nicht darunter liegt.
     */
    fun relativePath(root: String, pathLower: String, pathDisplay: String): String? {
        val r = normalizeRoot(root).lowercase(Locale.ROOT)
        val prefix = "$r/"
        if (!pathLower.startsWith(prefix)) return null
        return pathDisplay.substring(prefix.length).takeIf { it.isNotEmpty() }
    }

    fun absolutePath(root: String, relativePath: String): String = normalizeRoot(root) + "/" + relativePath.trimStart('/')

    /**
     * Schreibschutz (DBX-09): erlaubt Schreibzugriffe nur unterhalb der Wurzel bzw. der zusätzlich erlaubten Ordner.
     * Pfade mit ".."-Segmenten werden immer abgelehnt.
     */
    fun isWriteAllowed(path: String, root: String, extraAllowed: List<String> = emptyList()): Boolean {
        if (path.split('/').any { it == ".." || it == "." }) return false
        val p = path.lowercase(Locale.ROOT)
        return (listOf(root) + extraAllowed).any { allowed ->
            val a = normalizeRoot(allowed).lowercase(Locale.ROOT)
            a.isNotEmpty() && p.startsWith("$a/") && p.length > a.length + 1
        }
    }

    fun isAudioFile(name: String) = name.lowercase(Locale.ROOT).endsWith(".mp3") && !name.startsWith(".")
}

/** URIs für Dropbox-Dateien in Media-Items: "dropcrate-dbx://file/<id>?rev=<rev>". */
object DropboxUris {
    const val SCHEME = "dropcrate-dbx"

    fun create(dropboxId: String, rev: String?): Uri =
        Uri.Builder().scheme(SCHEME).authority("file").appendPath(dropboxId)
            .apply { if (rev != null) appendQueryParameter("rev", rev) }.build()

    fun idOf(uri: Uri): String? = if (uri.scheme == SCHEME) uri.lastPathSegment else null

    /** Stabiler Cache-Schlüssel (DBX-04): neue Revision → neuer Schlüssel, wechselnde Links egal. */
    fun cacheKey(uri: Uri): String? = idOf(uri)?.let { "dbx:$it:${uri.getQueryParameter("rev").orEmpty()}" }
}
