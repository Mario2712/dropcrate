package io.github.mario2712.dropcrate.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.mario2712.dropcrate.BuildConfig

/** „Mehr“-Tab. Vorerst nur App-Info, damit Debug- und Release-Build eindeutig erkennbar sind. */
@Composable
fun MoreScreen() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        Text("Mehr", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(16.dp))
        Text(
            "Einstellungen, Export/Import und Bibliotheksverwaltung folgen in späteren Phasen.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(24.dp))
        Text("Über diese App", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(8.dp))
        InfoRow("Version", "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        InfoRow("Variante", if (BuildConfig.DEBUG) "Debug" else "Release")
        InfoRow("Paket", BuildConfig.APPLICATION_ID)
        InfoRow("Lokaler Musikordner (Standard)", BuildConfig.DEFAULT_LOCAL_ROOT)
        InfoRow("Dropbox-Ordner (Standard)", BuildConfig.DEFAULT_DROPBOX_ROOT)
        InfoRow("Dropbox-App-Key", if (BuildConfig.DROPBOX_APP_KEY.isBlank()) "nicht konfiguriert" else "konfiguriert")
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Column(Modifier.padding(vertical = 8.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outline, thickness = 0.5.dp)
}
