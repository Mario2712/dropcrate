package io.github.mario2712.dropcrate.data.library

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.mario2712.dropcrate.BuildConfig
import io.github.mario2712.dropcrate.data.tags.MultiValueSplitter
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.libraryDataStore by preferencesDataStore(name = "library_settings")

/** Bibliotheks-Einstellungen (Musikordner, Trennzeichen). Die Ausnahmeliste liegt in der Datenbank. */
class LibrarySettings(private val context: Context) {

    private val localRootKey = stringPreferencesKey("local_root")
    private val separatorsKey = stringPreferencesKey("separators")

    val localRoot: Flow<String> = context.libraryDataStore.data.map { it[localRootKey] ?: BuildConfig.DEFAULT_LOCAL_ROOT }

    val separators: Flow<List<String>> = context.libraryDataStore.data.map { prefs ->
        prefs[separatorsKey]?.let(::decode) ?: MultiValueSplitter.DEFAULT_SEPARATORS
    }

    suspend fun currentLocalRoot(): String = localRoot.first()
    suspend fun currentSeparators(): List<String> = separators.first()

    suspend fun setLocalRoot(path: String) {
        context.libraryDataStore.edit { it[localRootKey] = path.trim().trimEnd('/') }
    }

    suspend fun setSeparators(separators: List<String>) {
        context.libraryDataStore.edit { it[separatorsKey] = encode(separators) }
    }

    companion object {
        private const val SEP = '\u001F'
        fun encode(list: List<String>) = list.map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString(SEP.toString())
        fun decode(value: String) = if (value.isEmpty()) emptyList() else value.split(SEP)

        /** Eingabeformat in den Einstellungen: Trennzeichen durch Leerzeichen getrennt, z. B. ", ; / | & ft. feat." */
        fun parseUserInput(input: String): List<String> = input.split(Regex("\\s+")).map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        fun formatForUser(list: List<String>): String = list.joinToString(" ")
    }
}
