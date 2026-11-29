package io.github.mario2712.dropcrate.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.mario2712.dropcrate.data.network.Decision
import io.github.mario2712.dropcrate.data.network.NetAction
import io.github.mario2712.dropcrate.data.network.NetworkClass
import io.github.mario2712.dropcrate.data.network.NetworkPolicy
import io.github.mario2712.dropcrate.data.network.SourceMode

/** Auswahl des Quellenmodus (SRC-01). */
@Composable
fun SourceModeDialog(current: SourceMode, onSelect: (SourceMode) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Quellenmodus") },
        text = {
            Column {
                SourceMode.entries.forEach { mode ->
                    Row(
                        Modifier.fillMaxWidth().selectable(selected = mode == current, role = Role.RadioButton) { onSelect(mode) }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = mode == current, onClick = null)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(mode.label, style = MaterialTheme.typography.bodyLarge)
                            Text(sourceModeHint(mode), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Schließen") } },
    )
}

fun sourceModeHint(mode: SourceMode) = when (mode) {
    SourceMode.LOCAL_ONLY -> "Nur Dateien auf dem Handy. Dropbox ist komplett aus."
    SourceMode.LOCAL_AND_CACHE -> "Handy + bereits zwischengespeicherte Dropbox-Titel, kein Streaming."
    SourceMode.LOCAL_AND_DROPBOX -> "Handy + Dropbox (Streaming nach Netzwerk-Regeln)."
}

/** Netzwerk-Matrix (SRC-03): Tippen wechselt Erlaubt → Fragen → Gesperrt. */
@Composable
fun NetworkRulesDialog(
    policy: NetworkPolicy,
    current: NetworkClass,
    onChange: (NetworkClass, NetAction, Decision) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    val networks = NetworkClass.entries.filter { it != NetworkClass.OFFLINE }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Netzwerk-Regeln") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "Aktuell: ${current.label}. Tippe auf ein Feld: ✓ erlaubt · ? nachfragen (nur Streamen) · ✕ gesperrt.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    Column {
                        Row {
                            Spacer(Modifier.width(120.dp))
                            networks.forEach { n ->
                                Text(
                                    n.label, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center,
                                    fontWeight = if (n == current) FontWeight.Bold else FontWeight.Normal,
                                    color = if (n == current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.width(64.dp),
                                )
                            }
                        }
                        NetAction.entries.forEach { action ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(action.label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(120.dp))
                                networks.forEach { n ->
                                    val d = policy.decide(n, action)
                                    Text(
                                        when (d) { Decision.ALLOW -> "✓"; Decision.ASK -> "?"; Decision.DENY -> "✕" },
                                        color = when (d) {
                                            Decision.ALLOW -> MaterialTheme.colorScheme.primary
                                            Decision.ASK -> Color(0xFFE0A030)
                                            Decision.DENY -> MaterialTheme.colorScheme.error
                                        },
                                        style = MaterialTheme.typography.titleMedium,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.width(64.dp).clickable { onChange(n, action, nextDecision(action, d)) }.padding(vertical = 10.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fertig") } },
        dismissButton = { TextButton(onClick = onReset) { Text("Standard") } },
    )
}

/** „Fragen“ gibt es nur beim Streamen; sonst wechselt es zwischen Erlaubt und Gesperrt. */
fun nextDecision(action: NetAction, d: Decision): Decision = when (d) {
    Decision.ALLOW -> if (action == NetAction.STREAM) Decision.ASK else Decision.DENY
    Decision.ASK -> Decision.DENY
    Decision.DENY -> Decision.ALLOW
}

