package io.github.mario2712.dropcrate.data.network

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.networkDataStore by preferencesDataStore(name = "network_settings")

/** Einstellungen zu Netzwerk-Matrix, Quellenmodus und Anzeige nicht verfügbarer Titel. */
class NetworkSettings(private val context: Context) {
    private val policyKey = stringPreferencesKey("policy")
    private val modeKey = stringPreferencesKey("source_mode")
    private val hideKey = booleanPreferencesKey("hide_unavailable")

    val policy: Flow<NetworkPolicy> = context.networkDataStore.data.map { NetworkPolicy.decode(it[policyKey]) }
    val sourceMode: Flow<SourceMode> = context.networkDataStore.data.map { p ->
        SourceMode.entries.firstOrNull { it.name == p[modeKey] } ?: SourceMode.LOCAL_AND_DROPBOX
    }

    /** SRC-05: nicht abspielbare Titel ausblenden statt ausgrauen. */
    val hideUnavailable: Flow<Boolean> = context.networkDataStore.data.map { it[hideKey] ?: false }

    suspend fun setPolicy(policy: NetworkPolicy) { context.networkDataStore.edit { it[policyKey] = policy.encode() } }
    suspend fun setSourceMode(mode: SourceMode) { context.networkDataStore.edit { it[modeKey] = mode.name } }
    suspend fun setHideUnavailable(hide: Boolean) { context.networkDataStore.edit { it[hideKey] = hide } }
}
