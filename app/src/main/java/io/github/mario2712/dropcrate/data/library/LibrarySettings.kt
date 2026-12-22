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
    private val dropboxRootKey = stringPreferencesKey("dropbox_root")
    private val cacheSizeKey = intPreferencesKey("cache_size_mb")
    private val prefetchKey = intPreferencesKey("prefetch_count")

    val dropboxRoot: Flow<String> = context.libraryDataStore.data.map { it[dropboxRootKey] ?: BuildConfig.DEFAULT_DROPBOX_ROOT }
    suspend fun currentDropboxRoot(): String = dropboxRoot.first()
    suspend fun setDropboxRoot(path: String) { context.libraryDataStore.edit { it[dropboxRootKey] = "/" + path.trim().trim('/') } }

    /** Größe des Streaming-Caches in MB (DBX-04), wirksam nach Neustart der App. */
    val cacheSizeMb: Flow<Int> = context.libraryDataStore.data.map { it[cacheSizeKey] ?: DEFAULT_CACHE_MB }
    suspend fun setCacheSizeMb(value: Int) { context.libraryDataStore.edit { it[cacheSizeKey] = value.coerceIn(256, 5120) } }

    /** Anzahl vorausgeladener Titel der aktiven Queue (DBX-05). */
    val prefetchCount: Flow<Int> = context.libraryDataStore.data.map { it[prefetchKey] ?: DEFAULT_PREFETCH }
    suspend fun setPrefetchCount(value: Int) { context.libraryDataStore.edit { it[prefetchKey] = value.coerceIn(0, 5) } }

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
    private val compilationNamesKey = stringPreferencesKey("compilation_names")
    private val singlesPrefixesKey = stringPreferencesKey("singles_prefixes")
    private val soundtrackFoldersKey = stringPreferencesKey("soundtrack_folders")
    private val libraryAreaKey = androidx.datastore.preferences.core.intPreferencesKey("library_area")

    /** Oberste Ordner unter dem Musikordner, deren Titel als Soundtracks gelten (z. B. „Scores“). */
    val soundtrackFolders: Flow<List<String>> = context.libraryDataStore.data.map { prefs ->
        prefs[soundtrackFoldersKey]?.let(::decode) ?: DEFAULT_SOUNDTRACK_FOLDERS
    }
    suspend fun setSoundtrackFolders(folders: List<String>) {
        context.libraryDataStore.edit { it[soundtrackFoldersKey] = encode(folders) }
    }

    /** Bereich der Tabs Alben, Interpreten und Genres: 0 = Alle, 1 = Soundtracks, 2 = Musik (ohne Soundtracks). */
    val libraryArea: Flow<Int> = context.libraryDataStore.data.map { it[libraryAreaKey] ?: 0 }
    suspend fun setLibraryArea(area: Int) { context.libraryDataStore.edit { it[libraryAreaKey] = area } }

    /** Albumtitel-Präfixe für Einzeltitel-Hüllen (z. B. „Non-Album Tracks“). */
    val singlesPrefixes: Flow<List<String>> = context.libraryDataStore.data.map { prefs ->
        prefs[singlesPrefixesKey]?.let(::decode) ?: SingleTracks.DEFAULT_PREFIXES
    }

    suspend fun setSinglesPrefixes(prefixes: List<String>) {
        context.libraryDataStore.edit { it[singlesPrefixesKey] = encode(prefixes) }
    }

    private val albumInMediaControlsKey = androidx.datastore.preferences.core.booleanPreferencesKey("album_in_media_controls")

    /** Album in der System-Mediensteuerung an den Interpreten anhängen („Paramore · Riot!“). Standard: aus. */
    val albumInMediaControls: Flow<Boolean> = context.libraryDataStore.data.map { it[albumInMediaControlsKey] ?: false }
    suspend fun setAlbumInMediaControls(enabled: Boolean) { context.libraryDataStore.edit { it[albumInMediaControlsKey] = enabled } }

    private fun skippedKey(source: String, kind: String) = stringPreferencesKey("skipped_${source}_$kind")

    /** Übersprungene Dateien je Quelle („LOCAL“ / „DROPBOX“), beim letzten Scan bzw. Sync ermittelt. */
    fun skipped(source: String): Flow<SkippedList> = context.libraryDataStore.data.map { p ->
        SkippedList(
            unsupported = p[skippedKey(source, "unsupported")]?.let(::decode).orEmpty(),
            unreadable = p[skippedKey(source, "unreadable")]?.let(::decode).orEmpty(),
        )
    }

    suspend fun setSkipped(source: String, list: SkippedList) {
        context.libraryDataStore.edit {
            it[skippedKey(source, "unsupported")] = list.unsupported.joinToString(SEP.toString())
            it[skippedKey(source, "unreadable")] = list.unreadable.joinToString(SEP.toString())
        }
    }

    private val hideGuestOnlyKey = androidx.datastore.preferences.core.booleanPreferencesKey("hide_guest_only_artists")
    private val guestSplitDoneKey = androidx.datastore.preferences.core.booleanPreferencesKey("guest_split_v3")

    /** Interpreten, die nur als Gast (feat.) vorkommen, in der Interpretenliste ausblenden. Standard: aus. */
    val hideGuestOnlyArtists: Flow<Boolean> = context.libraryDataStore.data.map { it[hideGuestOnlyKey] ?: false }
    suspend fun setHideGuestOnlyArtists(hide: Boolean) { context.libraryDataStore.edit { it[hideGuestOnlyKey] = hide } }

    private val markFavoritesKey = androidx.datastore.preferences.core.booleanPreferencesKey("mark_favorites_in_lists")

    /** Favoriten in Song-Listen mit einem kleinen Herz markieren. Standard: an. */
    val markFavoritesInLists: Flow<Boolean> = context.libraryDataStore.data.map { it[markFavoritesKey] ?: true }
    suspend fun setMarkFavoritesInLists(on: Boolean) { context.libraryDataStore.edit { it[markFavoritesKey] = on } }

    /** Einmaliges Neu-Aufteilen nach Einführung der Gastmusiker-Erkennung erledigt? */
    val guestSplitDone: Flow<Boolean> = context.libraryDataStore.data.map { it[guestSplitDoneKey] ?: false }
    suspend fun setGuestSplitDone() { context.libraryDataStore.edit { it[guestSplitDoneKey] = true } }

    /** Album-Künstler, die eine Kompilation kennzeichnen (z. B. „Various Artists“). */
    val compilationNames: Flow<List<String>> = context.libraryDataStore.data.map { prefs ->
        prefs[compilationNamesKey]?.let(::decode) ?: Compilations.DEFAULT_NAMES
    }

    suspend fun setCompilationNames(names: List<String>) {
        context.libraryDataStore.edit { it[compilationNamesKey] = encode(names) }
    }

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
        val DEFAULT_SOUNDTRACK_FOLDERS = listOf("Scores")
        const val DEFAULT_CACHE_MB = 1024
        const val DEFAULT_PREFETCH = 2
        const val DEFAULT_QUEUE_CLEANUP_DAYS = 7
        private const val SEP = '\u001F'
        fun encode(list: List<String>) = list.map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString(SEP.toString())
        fun decode(value: String) = if (value.isEmpty()) emptyList() else value.split(SEP)

        /** Eingabeformat in den Einstellungen: Trennzeichen durch Leerzeichen getrennt, z. B. ", ; / | & ft. feat." */
        fun parseUserInput(input: String): List<String> = input.split(Regex("\\s+")).map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        fun formatForUser(list: List<String>): String = list.joinToString(" ")
    }
}
