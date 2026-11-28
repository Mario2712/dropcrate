package io.github.mario2712.dropcrate.ui.library

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.mario2712.dropcrate.BuildConfig
import io.github.mario2712.dropcrate.data.library.ScanState

/** Zeigt über den Bibliotheks-Tabs fehlende Berechtigung, fehlenden Ordner oder Scan-Fortschritt an. */
@Composable
fun StatusBanner(state: ScanState, hasPermission: Boolean, onOpenSettings: () -> Unit) {
    val context = LocalContext.current
    when {
        !hasPermission || state is ScanState.PermissionMissing -> Banner(
            text = "Dropcrate braucht „Zugriff auf alle Dateien“, um deinen Musikordner zu lesen und Tags zu bearbeiten.",
            action = "Erlauben",
        ) {
            val intent = Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.fromParts("package", BuildConfig.APPLICATION_ID, null),
            )
            runCatching { context.startActivity(intent) }
                .onFailure { context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
        }
        state is ScanState.RootMissing -> Banner(
            text = "Musikordner nicht gefunden: ${state.path}",
            action = "Ändern",
            onAction = onOpenSettings,
        )
        state is ScanState.Running -> {
            if (state.total > 0) {
                LinearProgressIndicator(progress = { state.done.toFloat() / state.total }, modifier = Modifier.fillMaxWidth())
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }
        state is ScanState.Failed -> Banner(text = "Scan fehlgeschlagen: ${state.message}", action = "Details", onAction = onOpenSettings)
        else -> Unit
    }
}

@Composable
private fun Banner(text: String, action: String, onAction: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
    ) {
        Text(text, style = MaterialTheme.typography.bodyMedium)
        TextButton(onClick = onAction, modifier = Modifier.padding(top = 0.dp)) { Text(action) }
    }
}
