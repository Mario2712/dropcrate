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
) {
    fun text(field: TagField): String = edited[field] ?: session?.values?.get(field)?.value.orEmpty()
    fun isMixed(field: TagField): Boolean = field !in edited && session?.values?.get(field)?.mixed == true
    val dirty: Boolean get() = edited.isNotEmpty() || coverChange != null
}

@HiltViewModel
class TagEditorViewModel @Inject constructor(
    private val repo: TagEditRepository,
    private val covers: CoverProcessor,
    private val player: PlayerController,
) : ViewModel() {

    private val _state = MutableStateFlow(TagEditorState())
    val state: StateFlow<TagEditorState> = _state.asStateFlow()

    fun open(songIds: List<String>) {
        _state.value = TagEditorState(open = true, loading = true)
        viewModelScope.launch {
            runCatching { repo.load(songIds) }
                .onSuccess { s ->
                    _state.update {
                        it.copy(
                            loading = false,
                            session = s,
                            coverPreview = s.cover,
                            error = when {
                                s.files.isEmpty() -> "Keine bearbeitbare lokale Datei gefunden (Dropbox-Bearbeitung folgt)."
                                s.notEditable > 0 -> "${s.notEditable} Titel ohne lokale Datei werden übersprungen."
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

    fun save(onDone: (SaveResult) -> Unit) {
        val s = _state.value
        val session = s.session ?: return
        if (!s.dirty) { close(); return }
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            val result = runCatching { repo.save(session, s.edited, s.coverChange) }
                .getOrElse { SaveResult(0, listOf(it.message ?: "Fehler")) }
            player.refreshMetadata(result.songIds)
            if (result.failed.isEmpty()) {
                close()
            } else {
                _state.update { it.copy(saving = false, error = result.failed.joinToString("\n")) }
            }
            onDone(result)
        }
    }

    fun genreToCollection(genreId: Long, name: String, onDone: (SaveResult) -> Unit) {
        viewModelScope.launch {
            val result = repo.genreToCollection(genreId, name)
            player.refreshMetadata(result.songIds)
            onDone(result)
        }
    }
}
