package io.github.mario2712.dropcrate.ui.tagedit

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.mario2712.dropcrate.data.tagedit.CoverProcessor
import io.github.mario2712.dropcrate.data.tagedit.EditSession
import io.github.mario2712.dropcrate.data.tagedit.SaveResult
import io.github.mario2712.dropcrate.data.tagedit.TagEditRepository
import io.github.mario2712.dropcrate.data.tags.CoverChange
import io.github.mario2712.dropcrate.data.tags.TagField
import io.github.mario2712.dropcrate.playback.PlayerController
import io.github.mario2712.dropcrate.data.library.LibrarySettings
import io.github.mario2712.dropcrate.data.lookup.CoverCandidate
import io.github.mario2712.dropcrate.data.lookup.LyricsCandidate
import io.github.mario2712.dropcrate.data.lookup.MetadataLookupService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class TagEditorState(
    val open: Boolean = false,
    val loading: Boolean = false,
    val session: EditSession? = null,
    /** Vom Benutzer geänderte Felder (nur diese werden geschrieben). */
    val edited: Map<TagField, String> = emptyMap(),
    val coverPreview: ByteArray? = null,
    val coverChange: CoverChange? = null,
    val saving: Boolean = false,
    val error: String? = null,
    val onlineEnabled: Boolean = true,
    val coverResults: List<CoverCandidate>? = null,
    val lyricsResults: List<LyricsCandidate>? = null,
    val searching: Boolean = false,
    /** Vorhandene Werte je Feld für die Vorschläge beim Tippen. */
    val suggestions: Map<TagField, List<String>> = emptyMap(),
    /** Konfigurierte Trennzeichen, damit Vorschläge auch nach „,“, „&“, „feat.“ usw. greifen. */
    val splitter: io.github.mario2712.dropcrate.data.tags.MultiValueSplitter? = null,
    /** Mehrfachbearbeitung: alle Titel zusätzlich in dieses Album („Auch auf Album“), fortlaufend nummeriert. */
    val batchAlsoOn: BatchAlsoOn = BatchAlsoOn(),
) {
    fun text(field: TagField): String = edited[field] ?: session?.values?.get(field)?.value.orEmpty()
    fun isMixed(field: TagField): Boolean = field !in edited && session?.values?.get(field)?.mixed == true
    val dirty: Boolean get() = edited.isNotEmpty() || coverChange != null || batchAlsoOn.active
}

data class BatchAlsoOn(val album: String = "", val albumArtist: String = "", val disc: String = "", val firstTrack: String = "1") {
    val active: Boolean get() = album.isNotBlank()
}

@HiltViewModel
class TagEditorViewModel @Inject constructor(
    private val repo: TagEditRepository,
    private val covers: CoverProcessor,
    private val player: PlayerController,
    private val lookup: MetadataLookupService,
    private val settings: LibrarySettings,
    private val network: io.github.mario2712.dropcrate.data.network.NetworkMonitor,
) : ViewModel() {

    /** Netzwerk-Regel „Online-Suche“ (SRC-03); liefert false und zeigt einen Hinweis, wenn gesperrt. */
    private fun lookupAllowed(): Boolean {
        val p = network.permissions.value
        if (p.canLookup) return true
        _state.update { it.copy(error = "Online-Suche ist im Netz „${p.network.label}“ nicht erlaubt.") }
        return false
    }

    private val _state = MutableStateFlow(TagEditorState())
    val state: StateFlow<TagEditorState> = _state.asStateFlow()

    fun open(songIds: List<String>) {
        _state.value = TagEditorState(open = true, loading = true)
        viewModelScope.launch {
            _state.update { it.copy(onlineEnabled = settings.onlineSearchEnabled.first()) }
            launch { runCatching { repo.suggestionCandidates() }.onSuccess { c -> _state.update { it.copy(suggestions = c) } } }
            launch { runCatching { repo.splitter() }.onSuccess { sp -> _state.update { it.copy(splitter = sp) } } }
            runCatching { repo.load(songIds) }
                .onSuccess { s ->
                    _state.update {
                        it.copy(
                            loading = false,
                            session = s,
                            coverPreview = s.cover,
                            error = when {
                                s.songIds.isEmpty() -> "Keine bearbeitbare Datei gefunden."
                                s.remoteUnread > 0 && s.files.isEmpty() ->
                                    "Dropbox-Tags konnten nicht gelesen werden (offline oder Netz gesperrt). Geänderte Felder werden trotzdem übernommen."
                                s.notEditable > 0 -> "${s.notEditable} Titel ohne verfügbare Datei werden übersprungen."
                                else -> null
                            },
                        )
                    }
                }
                .onFailure { e -> _state.update { it.copy(loading = false, error = e.message) } }
        }
    }

    fun close() { _state.value = TagEditorState() }

    fun edit(field: TagField, value: String) = _state.update { it.copy(edited = it.edited + (field to value)) }

    /** Album-Künstler auf den Kompilations-Namen (z. B. „Various Artists“) setzen und das Kompilations-Flag (TCMP). */
    fun markCompilation() {
        viewModelScope.launch {
            val name = io.github.mario2712.dropcrate.data.library.Compilations(settings.compilationNames.first()).preferredName
            edit(TagField.ALBUM_ARTIST, name)
            edit(TagField.COMPILATION, "1")
        }
    }

    fun removeCover() = _state.update { it.copy(coverPreview = null, coverChange = CoverChange.Remove) }

    fun setCover(uri: Uri) {
        viewModelScope.launch {
            val bytes = withContext(Dispatchers.IO) { covers.fromUri(uri) }
            if (bytes == null) {
                _state.update { it.copy(error = "Bild konnte nicht gelesen werden.") }
            } else {
                _state.update { it.copy(coverPreview = bytes, coverChange = CoverChange.Set(bytes), error = null) }
            }
        }
    }

    // ---------- Online-Suche (2.14) ----------

    fun searchCovers(query: String?) {
        if (!lookupAllowed()) return
        val s = _state.value
        val albumArtist = s.text(TagField.ALBUM_ARTIST).ifBlank { s.text(TagField.ARTIST) }.substringBefore(";").trim().ifBlank { null }
        val trackArtist = s.text(TagField.ARTIST).substringBefore(";").trim().ifBlank { null }
        val album = s.text(TagField.ALBUM).ifBlank { null }
        // Bei Mehrfachbearbeitung ist der Titel nicht eindeutig → keine Song-Suche
        val title = s.text(TagField.TITLE).takeIf { s.session?.isBatch != true }?.ifBlank { null }
        _state.update { it.copy(searching = true, coverResults = emptyList()) }
        viewModelScope.launch {
            val results = runCatching { lookup.covers(albumArtist, album, query, trackArtist, title) }.getOrDefault(emptyList())
            _state.update { it.copy(searching = false, coverResults = results) }
        }
    }

    fun setCoverFromUrl(url: String) {
        _state.update { it.copy(searching = true) }
        viewModelScope.launch {
            val bytes = runCatching { lookup.download(url) }.getOrNull()
                ?.let { withContext(Dispatchers.Default) { covers.fromBytes(it) } }
            _state.update {
                if (bytes == null) it.copy(searching = false, error = "Cover konnte nicht geladen werden (evtl. nicht vorhanden).")
                else it.copy(searching = false, coverResults = null, coverPreview = bytes, coverChange = CoverChange.Set(bytes), error = null)
            }
        }
    }

    fun closeCoverResults() = _state.update { it.copy(coverResults = null, searching = false) }

    fun searchLyrics() {
        if (!lookupAllowed()) return
        val s = _state.value
        val title = s.text(TagField.TITLE)
        val artist = s.text(TagField.ARTIST).substringBefore(";").trim().ifBlank { null }
        val album = s.text(TagField.ALBUM).ifBlank { null }
        _state.update { it.copy(searching = true, lyricsResults = emptyList()) }
        viewModelScope.launch {
            val results = runCatching { lookup.lyrics(title, artist, album) }.getOrDefault(emptyList())
            _state.update { it.copy(searching = false, lyricsResults = results) }
        }
    }

    fun closeLyricsResults() = _state.update { it.copy(lyricsResults = null, searching = false) }

    fun save(onDone: (SaveResult) -> Unit) {
        val s = _state.value
        val session = s.session ?: return
        if (!s.dirty) { close(); return }
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            var result = if (s.edited.isEmpty() && s.coverChange == null) SaveResult(0, emptyList())
            else runCatching { repo.save(session, s.edited, s.coverChange) }.getOrElse { SaveResult(0, listOf(it.message ?: "Fehler")) }
            val b = s.batchAlsoOn
            if (b.active && session.isBatch) {
                val entry = io.github.mario2712.dropcrate.data.tags.AlsoOnAlbum(b.album.trim(), b.albumArtist.trim().ifEmpty { null }, b.disc.toIntOrNull())
                val r = runCatching { repo.addAlsoOn(session.songIds, entry, b.firstTrack.toIntOrNull()) }
                    .getOrElse { SaveResult(0, listOf(it.message ?: "Fehler")) }
                result = SaveResult(maxOf(result.saved, r.saved), result.failed + r.failed, (result.songIds + r.songIds).distinct(), result.queued + r.queued)
            }
            player.refreshMetadata(result.songIds)
            if (result.failed.isEmpty()) {
                close()
            } else {
                _state.update { it.copy(saving = false, error = result.failed.joinToString("\n")) }
            }
            onDone(result)
        }
    }

    fun setBatchAlsoOn(value: BatchAlsoOn) { _state.update { it.copy(batchAlsoOn = value) } }

    fun genreToCollection(genreId: Long, name: String, onDone: (SaveResult) -> Unit) {
        viewModelScope.launch {
            val result = repo.genreToCollection(genreId, name)
            player.refreshMetadata(result.songIds)
            onDone(result)
        }
    }
}
