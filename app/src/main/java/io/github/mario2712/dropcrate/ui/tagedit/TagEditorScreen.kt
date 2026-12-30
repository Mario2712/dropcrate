package io.github.mario2712.dropcrate.ui.tagedit

import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.focus.onFocusChanged
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mario2712.dropcrate.data.tagedit.SaveResult
import io.github.mario2712.dropcrate.data.tags.TagField

/** Vollbild-Tag-Editor im Stil von Musicolet (Spezifikation 2.10). */
@Composable
fun TagEditorScreen(vm: TagEditorViewModel, onSaved: (SaveResult) -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    if (!state.open) return
    var lyricsOpen by remember { mutableStateOf(false) }
    var coverDialog by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    val context = LocalContext.current

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let(vm::setCover) }
    fun requestClose() { if (state.dirty) confirmDiscard = true else vm.close() }

    Dialog(onDismissRequest = ::requestClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
                // Kopfzeile
                Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = ::requestClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Zurück") }
                    Text(
                        if (state.session?.isBatch == true) "Tag-Editor (${state.session?.songIds?.size} Titel)" else "Tag-Editor",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f),
                    )
                    if (state.saving) {
                        CircularProgressIndicator(Modifier.size(24.dp).padding(end = 8.dp))
                    } else {
                        IconButton(onClick = { vm.save(onSaved) }, enabled = state.session?.songIds?.isNotEmpty() == true) {
                            Icon(Icons.Filled.Check, contentDescription = "Speichern", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                when {
                    state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    else -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 16.dp)) {
                        state.error?.let {
                            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.height(12.dp))
                        }
                        CoverEditor(
                            bytes = state.coverPreview,
                            mixed = state.session?.coverMixed == true && state.coverChange == null,
                            onEdit = { coverDialog = true },
                            onDelete = vm::removeCover,
                        )
                        Spacer(Modifier.height(12.dp))
                        TextButton(onClick = { lyricsOpen = true }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                            Text("EINGEBETTETEN SONGTEXT BEARBEITEN")
                        }
                        FIELDS.forEach { row ->
                            if (row.size == 1) {
                                TagInput(row[0], state, vm)
                                if (row[0] == TagField.ALBUM_ARTIST) {
                                    val isComp = state.text(TagField.COMPILATION) == "1" && !state.isMixed(TagField.COMPILATION)
                                    TextButton(onClick = vm::markCompilation, enabled = !isComp) {
                                        Text(if (isComp) "Als Kompilation markiert" else "Als Kompilation markieren")
                                    }
                                }
                            } else {
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    row.forEach { f -> Box(Modifier.weight(1f)) { TagInput(f, state, vm) } }
                                }
                            }
                        }
                        if (state.session != null && state.session?.isBatch != true) AlsoOnEditor(state, vm)
                        if (state.session?.isBatch == true) BatchAlsoOnEditor(state, vm)
                        if (state.session?.isBatch == true) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "Nur geänderte Felder werden in alle Titel geschrieben. Mehrere Werte mit „;“ trennen.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
        BackHandler(enabled = !lyricsOpen) { requestClose() }
    }

    if (lyricsOpen) {
        LyricsEditor(
            initial = state.text(TagField.LYRICS),
            mixed = state.isMixed(TagField.LYRICS),
            searchQuery = listOf(state.text(TagField.ARTIST), state.text(TagField.TITLE)).filter { it.isNotBlank() }.joinToString(" ") + " lyrics",
            onlineEnabled = state.onlineEnabled,
            results = state.lyricsResults,
            searching = state.searching,
            onOnlineSearch = vm::searchLyrics,
            onCloseResults = vm::closeLyricsResults,
            onDismiss = { lyricsOpen = false; vm.closeLyricsResults() },
            onSave = { vm.edit(TagField.LYRICS, it); lyricsOpen = false },
        )
    }

    state.coverResults?.let { results ->
        val coverArtist = state.text(TagField.ALBUM_ARTIST).ifBlank { state.text(TagField.ARTIST) }.substringBefore(";").trim()
            .takeUnless { io.github.mario2712.dropcrate.data.lookup.CompilationArtists.isCompilation(it) }.orEmpty()
        val q = listOf(coverArtist, state.text(TagField.ALBUM)).filter { it.isNotBlank() }.joinToString(" ")
        CoverResultsDialog(
            results = results,
            searching = state.searching,
            initialQuery = q,
            onSearch = vm::searchCovers,
            onPick = { vm.setCoverFromUrl(it.fullUrl) },
            onBrowser = { vm.closeCoverResults(); openWebSearch(context, "$q cover", images = true) },
            onDismiss = vm::closeCoverResults,
        )
    }

    if (coverDialog) {
        val query = listOf(state.text(TagField.ALBUM_ARTIST).ifBlank { state.text(TagField.ARTIST) }, state.text(TagField.ALBUM))
            .filter { it.isNotBlank() }.joinToString(" ") + " cover"
        AlertDialog(
            onDismissRequest = { coverDialog = false },
            title = { Text("Album-Cover ändern") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.onlineEnabled) {
                        OutlinedButton(onClick = { coverDialog = false; vm.searchCovers(null) }, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Filled.Search, null); Spacer(Modifier.width(8.dp)); Text("Online suchen")
                        }
                    }
                    OutlinedButton(onClick = {
                        coverDialog = false
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Filled.Image, null); Spacer(Modifier.width(8.dp)); Text("Vom Gerät auswählen")
                    }
                    OutlinedButton(onClick = {
                        coverDialog = false
                        clipboardImageUri(context)?.let(vm::setCover)
                    }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Filled.ContentPaste, null); Spacer(Modifier.width(8.dp)); Text("Aus Zwischenablage")
                    }
                    OutlinedButton(onClick = {
                        coverDialog = false
                        openWebSearch(context, query, images = true)
                    }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Filled.Language, null); Spacer(Modifier.width(8.dp)); Text("Im Browser suchen")
                    }
                    Text(
                        "Tipp für den Browser: Bild herunterladen und dann „Vom Gerät auswählen“.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = { TextButton(onClick = { coverDialog = false }) { Text("Abbrechen") } },
        )
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Änderungen verwerfen?") },
            confirmButton = { TextButton(onClick = { confirmDiscard = false; vm.close() }) { Text("Verwerfen") } },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Weiter bearbeiten") } },
        )
    }
}

/** Feldreihenfolge wie in Musicolet; Nummer/Gesamt jeweils in einer Zeile. */
private val FIELDS: List<List<TagField>> = listOf(
    listOf(TagField.TITLE),
    listOf(TagField.ALBUM),
    listOf(TagField.ARTIST),
    listOf(TagField.ALBUM_ARTIST),
    listOf(TagField.COMPOSER),
    listOf(TagField.GENRE),
    listOf(TagField.GROUPING),
    listOf(TagField.LYRICIST),
    listOf(TagField.TRACK, TagField.TRACK_TOTAL),
    listOf(TagField.DISC, TagField.DISC_TOTAL),
    listOf(TagField.YEAR),
    listOf(TagField.COMMENT),
)

private val NUMBER_FIELDS = setOf(TagField.TRACK, TagField.TRACK_TOTAL, TagField.DISC, TagField.DISC_TOTAL, TagField.YEAR)

@Composable
private fun TagInput(field: TagField, state: TagEditorState, vm: TagEditorViewModel) {
    val mixed = state.isMixed(field)
    val text = state.text(field)
    // Eigener TextFieldValue, damit der Cursor nach dem Übernehmen eines Vorschlags ans Ende springt
    var value by remember(field) { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(text, androidx.compose.ui.text.TextRange(text.length))) }
    // Änderungen von außen (z. B. „Als Kompilation markieren“) übernehmen
    androidx.compose.runtime.LaunchedEffect(text) {
        if (value.text != text) value = androidx.compose.ui.text.input.TextFieldValue(text, androidx.compose.ui.text.TextRange(text.length))
    }
    var focused by remember(field) { mutableStateOf(false) }
    val multi = field.multiValue
    val suggestions = remember(text, focused, state.suggestions, state.splitter) {
        val candidates = state.suggestions[field]
        if (!focused || candidates == null || field !in io.github.mario2712.dropcrate.data.tagedit.TagSuggest.FIELDS) emptyList()
        else io.github.mario2712.dropcrate.data.tagedit.TagSuggest.suggest(text, candidates, multi, state.splitter)
    }
    Column(Modifier.padding(top = 12.dp)) {
        Text(field.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextField(
            value = value,
            onValueChange = { value = it; vm.edit(field, it.text) },
            placeholder = {
                // Ohne Titel-Tag: Dateiname (ohne Endung) als Anhaltspunkt
                val fileTitle = state.session?.fileTitle?.takeIf { field == TagField.TITLE && !mixed }
                Text(
                    when {
                        mixed -> "<mehrere Werte>"
                        fileTitle != null -> fileTitle
                        else -> field.label
                    },
                    fontStyle = if (mixed || fileTitle != null) FontStyle.Italic else FontStyle.Normal,
                )
            },
            singleLine = field != TagField.COMMENT,
            keyboardOptions = if (field in NUMBER_FIELDS) KeyboardOptions(keyboardType = KeyboardType.Number) else KeyboardOptions.Default,
            colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent),
            modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused },
        )
        val fileTitle = state.session?.fileTitle
        if (field == TagField.TITLE && text.isBlank() && !mixed && fileTitle != null) {
            androidx.compose.material3.SuggestionChip(
                onClick = {
                    value = androidx.compose.ui.text.input.TextFieldValue(fileTitle, androidx.compose.ui.text.TextRange(fileTitle.length))
                    vm.edit(field, fileTitle)
                },
                label = { Text("Dateiname als Titel übernehmen", maxLines = 1) },
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        if (suggestions.isNotEmpty()) {
            // Vorschläge aus vorhandenen Werten; bei Mehrfachfeldern für den gerade getippten Eintrag (nach dem letzten Trennzeichen)
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                suggestions.forEach { s ->
                    androidx.compose.material3.SuggestionChip(
                        onClick = {
                            val newText = io.github.mario2712.dropcrate.data.tagedit.TagSuggest.apply(text, s, multi, state.splitter)
                            value = androidx.compose.ui.text.input.TextFieldValue(newText, androidx.compose.ui.text.TextRange(newText.length))
                            vm.edit(field, newText)
                        },
                        label = { Text(s, maxLines = 1) },
                    )
                }
            }
        }
    }
}

@Composable
private fun CoverEditor(bytes: ByteArray?, mixed: Boolean, onEdit: () -> Unit, onDelete: () -> Unit) {
    val bitmap = remember(bytes) { bytes?.let { runCatching { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }.getOrNull() } }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(Modifier.size(220.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
            if (bitmap != null) {
                Image(bitmap, contentDescription = "Cover", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Text(if (mixed) "<mehrere Cover>" else "Kein Cover", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp), modifier = Modifier.align(Alignment.Center)) {
                IconButton(onClick = onEdit, modifier = Modifier.background(Color.Black.copy(alpha = 0.6f), CircleShape)) {
                    Icon(Icons.Filled.Edit, contentDescription = "Cover ändern", tint = Color.White)
                }
                if (bitmap != null || mixed) {
                    IconButton(onClick = onDelete, modifier = Modifier.background(Color.Black.copy(alpha = 0.6f), CircleShape)) {
                        Icon(Icons.Filled.Delete, contentDescription = "Cover entfernen", tint = Color.White)
                    }
                }
            }
        }
    }
}

/** Vollbild-Songtext-Editor (LYR-03): Suche im Browser, alles markieren, aus Zwischenablage einfügen. */
@Composable
private fun LyricsEditor(
    initial: String,
    mixed: Boolean,
    searchQuery: String,
    onlineEnabled: Boolean,
    results: List<io.github.mario2712.dropcrate.data.lookup.LyricsCandidate>?,
    searching: Boolean,
    onOnlineSearch: () -> Unit,
    onCloseResults: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    val context = LocalContext.current
    var value by remember { mutableStateOf(TextFieldValue(initial)) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Abbrechen") }
                    Text("Songtext", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    IconButton(onClick = { onSave(value.text) }) {
                        Icon(Icons.Filled.Check, contentDescription = "Übernehmen", tint = MaterialTheme.colorScheme.primary)
                    }
                }
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    placeholder = { Text(if (mixed) "<mehrere Werte>" else "Eingebetteter Songtext") },
                    modifier = Modifier.fillMaxWidth().weight(1f),
                )
                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = Color.Transparent)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { if (onlineEnabled) onOnlineSearch() else openWebSearch(context, searchQuery, images = false) }) {
                        Icon(Icons.Filled.Search, null); Spacer(Modifier.width(6.dp)); Text("Suche")
                    }
                    OutlinedButton(onClick = { value = value.copy(selection = TextRange(0, value.text.length)) }) {
                        Icon(Icons.Filled.SelectAll, contentDescription = "Alles markieren")
                    }
                    OutlinedButton(onClick = {
                        clipboardText(context)?.let { pasted ->
                            val text = value.text.replaceRange(value.selection.min, value.selection.max, pasted)
                            value = TextFieldValue(text, TextRange(value.selection.min + pasted.length))
                        }
                    }) { Icon(Icons.Filled.ContentPaste, contentDescription = "Einfügen") }
                }
            }
        }
        results?.let { list ->
            LyricsResultsDialog(
                results = list,
                searching = searching,
                onPick = { text -> value = TextFieldValue(text, TextRange(0)); onCloseResults() },
                onBrowser = { onCloseResults(); openWebSearch(context, searchQuery, images = false) },
                onDismiss = onCloseResults,
            )
        }
    }
}

private fun openWebSearch(context: Context, query: String, images: Boolean) {
    val q = Uri.encode(query.trim())
    val url = if (images) "https://www.google.com/search?tbm=isch&q=$q" else "https://www.google.com/search?q=$q"
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

private fun clipboardText(context: Context): String? {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    return cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
}

private fun clipboardImageUri(context: Context): Uri? {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    return cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
}


/**
 * „Auch auf Album“: weitere Alben, auf denen derselbe Titel erscheint (z. B. Main Title auf allen Staffel-Soundtracks).
 * Gespeichert in TXXX:DROPCRATE_ALSO_ON; nur bei Einzelbearbeitung.
 */
@Composable
private fun AlsoOnEditor(state: TagEditorState, vm: TagEditorViewModel) {
    val entries = remember(state.text(TagField.ALSO_ON)) {
        state.text(TagField.ALSO_ON).lines().mapNotNull { io.github.mario2712.dropcrate.data.tags.AlsoOnAlbum.parse(it) }
    }
    // Eingabezeilen lokal halten (auch halb ausgefüllte), geschrieben wird nur, was ein Album hat
    var rows by remember { mutableStateOf(entries.map { Row4(it.album, it.albumArtist.orEmpty(), it.disc?.toString().orEmpty(), it.track?.toString().orEmpty()) }) }
    fun commit(new: List<Row4>) {
        rows = new
        val encoded = new.mapNotNull { r ->
            r.album.trim().takeIf { it.isNotEmpty() }?.let {
                io.github.mario2712.dropcrate.data.tags.AlsoOnAlbum(it, r.artist.trim().ifEmpty { null }, r.disc.toIntOrNull(), r.track.toIntOrNull()).encode()
            }
        }.joinToString("\n")
        if (encoded != state.text(TagField.ALSO_ON)) vm.edit(TagField.ALSO_ON, encoded)
    }
    val albumSuggestions = state.suggestions[TagField.ALBUM].orEmpty()
    Column(Modifier.padding(top = 16.dp)) {
        Text("Auch auf Album", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            "Derselbe Titel erscheint zusätzlich in diesen Alben, mit eigener CD- und Titelnummer. Album-Künstler leer = wie oben. " +
                "Nur Dropcrate wertet das aus; andere Apps ignorieren es.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        rows.forEachIndexed { i, r ->
            Column(Modifier.padding(top = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextField(
                        value = r.album, onValueChange = { v -> commit(rows.toMutableList().also { it[i] = r.copy(album = v) }) },
                        placeholder = { Text("Album") }, singleLine = true, modifier = Modifier.weight(1f),
                        colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent),
                    )
                    androidx.compose.material3.IconButton(onClick = { commit(rows.toMutableList().also { it.removeAt(i) }) }) {
                        androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Filled.Close, contentDescription = "Album entfernen")
                    }
                }
                val hits = remember(r.album, albumSuggestions) {
                    if (r.album.length < 2) emptyList()
                    else io.github.mario2712.dropcrate.data.tagedit.TagSuggest.suggest(r.album, albumSuggestions, multi = false).take(5)
                }
                if (hits.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        hits.forEach { h ->
                            androidx.compose.material3.SuggestionChip(
                                onClick = { commit(rows.toMutableList().also { it[i] = r.copy(album = h) }) },
                                label = { Text(h, maxLines = 1) },
                            )
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextField(
                        value = r.artist, onValueChange = { v -> commit(rows.toMutableList().also { it[i] = r.copy(artist = v) }) },
                        placeholder = { Text("Album-Künstler") }, singleLine = true, modifier = Modifier.weight(2f),
                        colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent),
                    )
                    TextField(
                        value = r.disc, onValueChange = { v -> commit(rows.toMutableList().also { it[i] = r.copy(disc = v.filter(Char::isDigit)) }) },
                        placeholder = { Text("CD") }, singleLine = true, modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent),
                    )
                    TextField(
                        value = r.track, onValueChange = { v -> commit(rows.toMutableList().also { it[i] = r.copy(track = v.filter(Char::isDigit)) }) },
                        placeholder = { Text("Nr.") }, singleLine = true, modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent),
                    )
                }
            }
        }
        TextButton(onClick = { commit(rows + Row4("", "", "", "")) }) { Text("+ Album hinzufügen") }
    }
}

private data class Row4(val album: String, val artist: String, val disc: String, val track: String)


/** Mehrfachbearbeitung: alle Titel zusätzlich in ein Album aufnehmen, fortlaufend nummeriert (Markier-Reihenfolge). */
@Composable
private fun BatchAlsoOnEditor(state: TagEditorState, vm: TagEditorViewModel) {
    val b = state.batchAlsoOn
    val count = state.session?.songIds?.size ?: 0
    val albumSuggestions = state.suggestions[TagField.ALBUM].orEmpty()
    val colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent)
    Column(Modifier.padding(top = 16.dp)) {
        Text("Auch auf Album (alle $count Titel)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            "Nimmt alle Titel zusätzlich in dieses Album auf, z. B. eine Best-of-Compilation. Die Nummern werden fortlaufend " +
                "in der Reihenfolge vergeben, in der du die Titel markiert hast. Andere „Auch auf Album“-Einträge bleiben erhalten.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextField(
            value = b.album, onValueChange = { vm.setBatchAlsoOn(b.copy(album = it)) },
            placeholder = { Text("Album") }, singleLine = true, modifier = Modifier.fillMaxWidth(), colors = colors,
        )
        val hits = remember(b.album, albumSuggestions) {
            if (b.album.length < 2) emptyList()
            else io.github.mario2712.dropcrate.data.tagedit.TagSuggest.suggest(b.album, albumSuggestions, multi = false).take(5)
        }
        if (hits.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                hits.forEach { h -> androidx.compose.material3.SuggestionChip(onClick = { vm.setBatchAlsoOn(b.copy(album = h)) }, label = { Text(h, maxLines = 1) }) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextField(
                value = b.albumArtist, onValueChange = { vm.setBatchAlsoOn(b.copy(albumArtist = it)) },
                placeholder = { Text("Album-Künstler") }, singleLine = true, modifier = Modifier.weight(2f), colors = colors,
            )
            TextField(
                value = b.disc, onValueChange = { vm.setBatchAlsoOn(b.copy(disc = it.filter(Char::isDigit))) },
                placeholder = { Text("CD") }, singleLine = true, modifier = Modifier.weight(1f), colors = colors,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
            TextField(
                value = b.firstTrack, onValueChange = { vm.setBatchAlsoOn(b.copy(firstTrack = it.filter(Char::isDigit))) },
                label = { Text("ab Nr.") }, singleLine = true, modifier = Modifier.weight(1f), colors = colors,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
        }
    }
}
