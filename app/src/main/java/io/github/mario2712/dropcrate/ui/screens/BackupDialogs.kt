package io.github.mario2712.dropcrate.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.mario2712.dropcrate.data.backup.BackupArea
import io.github.mario2712.dropcrate.data.backup.BackupData
import io.github.mario2712.dropcrate.data.backup.ImportMode
import io.github.mario2712.dropcrate.data.backup.ImportReport
import java.text.DateFormat
import java.util.Date

@Composable
private fun AreaChecks(available: Collection<BackupArea>, selected: Set<BackupArea>, onChange: (Set<BackupArea>) -> Unit, detail: (BackupArea) -> String? = { null }) {
    available.forEach { area ->
        Row(
            Modifier.fillMaxWidth().toggleable(value = area in selected, role = Role.Checkbox) {
                onChange(if (it) selected + area else selected - area)
            }.padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = area in selected, onCheckedChange = null)
            Spacer(Modifier.width(8.dp))
            Column {
                Text(area.label, style = MaterialTheme.typography.bodyLarge)
                detail(area)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
}

/** Bereichsauswahl vor dem Export (BAK-01). */
@Composable
fun ExportDialog(onExport: (Set<BackupArea>) -> Unit, onDismiss: () -> Unit) {
    var selected by remember { mutableStateOf(BackupArea.entries.toSet()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Exportieren") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "Die Sicherung enthält keine Musikdateien, keine Dropbox-Zugangsdaten und keine Ordnerpfade.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                AreaChecks(BackupArea.entries, selected, { selected = it })
            }
        },
        confirmButton = { TextButton(onClick = { onExport(selected) }, enabled = selected.isNotEmpty()) { Text("Datei wählen …") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

/** Vorschau mit Bereichsauswahl und Modus (BAK-02/03). */
@Composable
fun ImportDialog(data: BackupData, onImport: (Set<BackupArea>, ImportMode) -> Unit, onDismiss: () -> Unit) {
    val available = BackupArea.entries.filter { it in data.manifest.areas }
    var selected by remember(data) { mutableStateOf(available.toSet()) }
    var mode by remember(data) { mutableStateOf(ImportMode.MERGE) }
    val m = data.manifest
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Sicherung importieren") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "Erstellt am ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(m.createdAt))} " +
                        "mit Version ${m.appVersion} (${m.variant}).",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                AreaChecks(available, selected, { selected = it }) { area ->
                    when (area) {
                        BackupArea.SETTINGS -> "${data.settings.size} Werte"
                        BackupArea.SONGS -> "${data.states.size} Titel, davon ${data.states.count { it.favorite }} Favoriten"
                        BackupArea.PLAYLISTS -> "${data.playlists.size} Playlists"
                        BackupArea.QUEUES -> "${data.queues.size} Warteschlangen"
                        BackupArea.HISTORY -> "${data.history.size} Einträge"
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text("Modus", style = MaterialTheme.typography.titleSmall)
                ImportMode.entries.forEach { option ->
                    Row(
                        Modifier.fillMaxWidth().selectable(selected = mode == option, role = Role.RadioButton) { mode = option }.padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = mode == option, onClick = null)
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(option.label, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                when (option) {
                                    ImportMode.MERGE -> "Favoriten vereinigen, höhere Zähler behalten, gleichnamige Playlists ergänzen."
                                    ImportMode.REPLACE -> "Werte der Sicherung übernehmen, gleichnamige Playlists und alle Warteschlangen ersetzen. Vorher wird automatisch gesichert."
                                },
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onImport(selected, mode) }, enabled = selected.isNotEmpty()) { Text("Importieren") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

/** Import-Bericht (BAK-05). */
@Composable
fun ImportReportDialog(report: ImportReport, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Import abgeschlossen") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                val lines = buildList {
                    if (report.settingsApplied) add("Einstellungen übernommen")
                    if (report.states > 0) add("${report.states} Titel: Favoriten/Zähler")
                    if (report.playlistsCreated > 0) add("${report.playlistsCreated} Playlists neu")
                    if (report.playlistsUpdated > 0) add("${report.playlistsUpdated} Playlists ergänzt/ersetzt")
                    if (report.queues > 0) add("${report.queues} Warteschlangen")
                    if (report.events > 0) add("${report.events} Protokoll-Einträge")
                    if (isEmpty()) add("Keine Änderungen nötig.")
                }
                lines.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
                if (report.unmatched > 0) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "${report.unmatched} Titel der Sicherung wurden hier nicht gefunden und übersprungen" +
                            (if (report.unmatchedExamples.isNotEmpty()) ", z. B.:" else "."),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    report.unmatchedExamples.forEach { Text("– $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                report.safetyBackup?.let {
                    Spacer(Modifier.height(8.dp))
                    Text("Vorheriger Stand gesichert: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
    )
}
