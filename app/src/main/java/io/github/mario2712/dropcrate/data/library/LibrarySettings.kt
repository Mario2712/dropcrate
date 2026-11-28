package io.github.mario2712.dropcrate.data.library

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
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
    private val maxQueuesKey = intPreferencesKey("max_queues")
    private val onlineSearchKey = androidx.datastore.preferences.core.booleanPreferencesKey("online_search")
    private val jumpToNowPlayingKey = androidx.datastore.preferences.core.booleanPreferencesKey("jump_to_now_playing")

    /** Nach dem Starten einer Wiedergabe direkt in den Wiedergabe-Tab wechseln (wie Musicolet). */
    val jumpToNowPlaying: Flow<Boolean> = context.libraryDataStore.data.map { it[jumpToNowPlayingKey] ?: true }

    suspend fun setJumpToNowPlaying(enabled: Boolean) {
        context.libraryDataStore.edit { it[jumpToNowPlayingKey] = enabled }
    }

    /** Integrierte Cover-/Songtext-Suche (SRCH-02), global abschaltbar. */
    val onlineSearchEnabled: Flow<Boolean> = context.libraryDataStore.data.map { it[onlineSearchKey] ?: true }

    suspend fun setOnlineSearchEnabled(enabled: Boolean) {
        context.libraryDataStore.edit { it[onlineSearchKey] = enabled }
    }
    private val queueCleanupDaysKey = intPreferencesKey("queue_cleanup_days")

    /** Maximale Anzahl Warteschlangen (QUE-01), 1–10. */
    val maxQueues: Flow<Int> = context.libraryDataStore.data.map { it[maxQueuesKey] ?: DEFAULT_MAX_QUEUES }

    /** Queues ohne Wiedergabe seit so vielen Tagen werden entfernt (QUE-11), 0 = nie. */
    val queueCleanupDays: Flow<Int> = context.libraryDataStore.data.map { it[queueCleanupDaysKey] ?: DEFAULT_QUEUE_CLEANUP_DAYS }

    suspend fun setMaxQueues(value: Int) {
        context.libraryDataStore.edit { it[maxQueuesKey] = value.coerceIn(1, 10) }
    }

    suspend fun setQueueCleanupDays(value: Int) {
        context.libraryDataStore.edit { it[queueCleanupDaysKey] = value.coerceIn(0, 365) }
    }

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
        const val DEFAULT_MAX_QUEUES = 5
        const val DEFAULT_QUEUE_CLEANUP_DAYS = 7
        private const val SEP = '\u001F'
        fun encode(list: List<String>) = list.map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString(SEP.toString())
        fun decode(value: String) = if (value.isEmpty()) emptyList() else value.split(SEP)

        /** Eingabeformat in den Einstellungen: Trennzeichen durch Leerzeichen getrennt, z. B. ", ; / | & ft. feat." */
        fun parseUserInput(input: String): List<String> = input.split(Regex("\\s+")).map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        fun formatForUser(list: List<String>): String = list.joinToString(" ")
    }
}
