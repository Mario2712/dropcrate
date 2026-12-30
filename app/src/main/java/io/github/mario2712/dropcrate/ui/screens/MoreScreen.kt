package io.github.mario2712.dropcrate.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mario2712.dropcrate.BuildConfig
import io.github.mario2712.dropcrate.data.library.LibrarySettings
import io.github.mario2712.dropcrate.data.library.ScanState
import io.github.mario2712.dropcrate.ui.library.LibraryViewModel
import java.text.DateFormat
import java.util.Date

/** „Mehr“-Tab: Bibliothek (Ordner, Scan, Trennzeichen, Ausnahmen) und App-Info. */
@Composable
fun MoreScreen(vm: LibraryViewModel) {
    val scanState by vm.scanState.collectAsStateWithLifecycle()
    val songCount by vm.songCount.collectAsStateWithLifecycle()
    val localRoot by vm.localRoot.collectAsStateWithLifecycle()
    val separators by vm.separators.collectAsStateWithLifecycle()
    val exceptions by vm.exceptions.collectAsStateWithLifecycle()
    val maxQueues by vm.maxQueues.collectAsStateWithLifecycle()
    val cleanupDays by vm.queueCleanupDays.collectAsStateWithLifecycle()
    val onlineSearch by vm.onlineSearch.collectAsStateWithLifecycle()
    val jumpToNowPlaying by vm.jumpToNowPlaying.collectAsStateWithLifecycle()
    val account by vm.dropboxAccount.collectAsStateWithLifecycle()
    val dbxState by vm.dropboxState.collectAsStateWithLifecycle()
    val dbxRoot by vm.dropboxRoot.collectAsStateWithLifecycle()
    val cacheMb by vm.cacheSizeMb.collectAsStateWithLifecycle()
    val cacheUsed by vm.cacheUsedBytes.collectAsStateWithLifecycle()
    val prefetch by vm.prefetchCount.collectAsStateWithLifecycle()
    var editDbxRoot by rememberSaveable { mutableStateOf(false) }
    var editCache by rememberSaveable { mutableStateOf(false) }
    var editPrefetch by rememberSaveable { mutableStateOf(false) }
    var confirmDisconnect by rememberSaveable { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    // Cache-Belegung regelmäßig aktualisieren, solange der Tab sichtbar ist
    var pageForPolling by androidx.compose.runtime.remember { mutableStateOf<MorePage?>(null) }
    androidx.compose.runtime.LaunchedEffect(pageForPolling) {
        while (pageForPolling == MorePage.DROPBOX) {
            vm.refreshCacheUsage()
            kotlinx.coroutines.delay(3_000)
        }
    }
    val perms by vm.permissions.collectAsStateWithLifecycle()
    val policy by vm.policy.collectAsStateWithLifecycle()
    val hideUnavailable by vm.hideUnavailable.collectAsStateWithLifecycle()
    val transferCounts by vm.transferCounts.collectAsStateWithLifecycle()
    val transferError by vm.transferError.collectAsStateWithLifecycle()
    val outboxCounts by vm.outboxCounts.collectAsStateWithLifecycle()
    val autoBackup by vm.autoBackup.collectAsStateWithLifecycle()
    val lastBackup by vm.lastBackup.collectAsStateWithLifecycle()
    val lastDropboxBackup by vm.lastDropboxBackup.collectAsStateWithLifecycle()
    val dropboxBackupList by vm.dropboxBackupList.collectAsStateWithLifecycle()
    val backupBusy by vm.backupBusy.collectAsStateWithLifecycle()
    val backupMessage by vm.backupMessage.collectAsStateWithLifecycle()
    val importPreview by vm.importPreview.collectAsStateWithLifecycle()
    val importReport by vm.importReport.collectAsStateWithLifecycle()
    var showExport by rememberSaveable { mutableStateOf(false) }
    var exportAreas by androidx.compose.runtime.remember { mutableStateOf(io.github.mario2712.dropcrate.data.backup.BackupArea.entries.toSet()) }
    val exportLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri -> if (uri != null) vm.exportTo(uri, exportAreas) }
    val importLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri != null) vm.readBackup(uri) }
    androidx.compose.runtime.LaunchedEffect(backupMessage) {
        backupMessage?.let {
            android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_LONG).show()
            vm.consumeBackupMessage()
        }
    }
    var showOutbox by rememberSaveable { mutableStateOf(false) }
    var editSourceMode by rememberSaveable { mutableStateOf(false) }
    var editRules by rememberSaveable { mutableStateOf(false) }
    var editMaxQueues by rememberSaveable { mutableStateOf(false) }
    var editCleanup by rememberSaveable { mutableStateOf(false) }

    var page by rememberSaveable { mutableStateOf<MorePage?>(null) }
    androidx.activity.compose.BackHandler(enabled = page != null) { page = null }
    pageForPolling = page
    fun pageSummary(p: MorePage): String = when (p) {
        MorePage.LIBRARY -> "$songCount Titel · Musikordner, Scan, Trennzeichen, Ausnahmen"
        MorePage.DROPBOX -> (if (account.connected) "Verbunden" else "Nicht verbunden") + " · Sync, Cache, Übertragungen, Tag-Änderungen"
        MorePage.NETWORK -> "${perms.network.label} · ${perms.sourceMode.label}"
        MorePage.PLAYBACK -> "Wiedergabe-Tab, Anzahl und Aufräumen der Warteschlangen"
        MorePage.ONLINE -> if (onlineSearch) "Cover- und Songtext-Suche an" else "Cover- und Songtext-Suche aus"
        MorePage.BACKUP -> "Export, Import, wöchentliche Sicherung"
        MorePage.ABOUT -> "Version ${BuildConfig.VERSION_NAME}"
    }

    val compilationNames by vm.compilationNames.collectAsStateWithLifecycle()
    val hideGuestOnly by vm.hideGuestOnlyArtists.collectAsStateWithLifecycle()
    val markFavorites by vm.markFavoritesInLists.collectAsStateWithLifecycle()
    val albumInControls by vm.albumInMediaControls.collectAsStateWithLifecycle()
    val singlesPrefixes by vm.singlesPrefixes.collectAsStateWithLifecycle()
    val soundtrackFolders by vm.soundtrackFolders.collectAsStateWithLifecycle()
    var editSoundtracks by rememberSaveable { mutableStateOf(false) }
    var editSingles by rememberSaveable { mutableStateOf(false) }
    var editCompilations by rememberSaveable { mutableStateOf(false) }
    var confirmReindex by rememberSaveable { mutableStateOf(false) }
    var editRoot by rememberSaveable { mutableStateOf(false) }
    var editSeparators by rememberSaveable { mutableStateOf(false) }
    var newException by rememberSaveable { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        page?.let { PageHeader(it.label) { page = null } }
        when (page) {
            null -> {
                Text("Mehr", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(8.dp))
                MorePage.entries.forEach { p -> PageRow(p, pageSummary(p)) { page = p } }
            }
            MorePage.LIBRARY -> {
                Section("Bibliothek")
                InfoRow("Titel in der Bibliothek", songCount.toString())
                InfoRow("Lokaler Musikordner", localRoot, onClick = { editRoot = true })
                InfoRow("Status", scanStateText(scanState))
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                    Button(onClick = vm::scan, enabled = scanState !is ScanState.Running) { Text("Jetzt scannen") }
                    TextButton(onClick = { confirmReindex = true }, enabled = scanState !is ScanState.Running) { Text("Alles neu einlesen") }
                }

                Section("Trennzeichen für Mehrfachwerte")
                Text(
                    "Gilt für Interpret, Album-Künstler, Komponist, Songtexter, Genre und Sammlung – nicht für Titel und Album.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                InfoRow("Trennzeichen", LibrarySettings.formatForUser(separators), onClick = { editSeparators = true })

                Section("Kompilationen")
                Text(
                    "Alben mit einem dieser Album-Künstler gelten als Kompilation (Sampler, Soundtrack …): eigener Filter im Alben-Tab, " +
                        "„Kompilationen“ bei den Album-Künstlern und „Auf Kompilationen“ auf Interpretenseiten.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                InfoRow("Album-Künstler für Kompilationen", compilationNames.joinToString(", "), onClick = { editCompilations = true })

                Section("Einzeltitel")
                Text(
                    "Alben, deren Titel so beginnt (z. B. „Non-Album Tracks 2010“), werden pro Künstler zu einer Kachel zusammengefasst " +
                        "und erscheinen im Alben-Tab unter „Einzeltitel“.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                InfoRow("Albumtitel beginnt mit", singlesPrefixes.joinToString(", "), onClick = { editSingles = true })

                Section("Soundtracks")
                Text(
                    "Titel in diesen Ordnern (direkt unter dem Musikordner) gelten als Soundtracks. In Alben, Interpreten und Genres " +
                        "schaltest du oben zwischen „Musik“, „Soundtracks“ und „Alle“ um. Ordner, Suche, Playlists und Statistiken zeigen immer alles.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                InfoRow("Soundtrack-Ordner", soundtrackFolders.joinToString(", ").ifEmpty { "keine (Umschalter ausgeblendet)" }, onClick = { editSoundtracks = true })

                Section("Favoriten")
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("Favoriten in Listen markieren", style = MaterialTheme.typography.bodyLarge)
                        Text("Kleines Herz vor der Dauer, in Song-Listen und der Warteschlange.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    androidx.compose.material3.Switch(checked = markFavorites, onCheckedChange = vm::setMarkFavoritesInLists)
                }

                Section("Gastmusiker")
                Text(
                    "Namen nach „feat.“ bzw. „ft.“ im Interpreten-Tag gelten als Gastmusiker: Anzeige „A feat. B“ und auf ihrer Seite " +
                        "der Abschnitt „Gastauftritte“.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("Reine Gastmusiker in der Interpretenliste ausblenden", style = MaterialTheme.typography.bodyLarge)
                        Text("Über die Suche und den Titel bleiben sie erreichbar.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    androidx.compose.material3.Switch(checked = hideGuestOnly, onCheckedChange = vm::setHideGuestOnlyArtists)
                }

                Section("Ausnahmen (werden nie getrennt)")
                if (exceptions.isEmpty()) {
                    Text("Keine Ausnahmen, z. B. \"AC/DC\" oder \"Simon & Garfunkel\".", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                exceptions.forEach { value ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(value, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        IconButton(onClick = { vm.removeException(value) }) { Icon(Icons.Filled.Close, contentDescription = "Entfernen") }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = newException,
                        onValueChange = { newException = it.replace('\n', ' ') },
                        label = { Text("Neue Ausnahme") },
                        singleLine = false,
                        maxLines = 3,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { vm.addException(newException); newException = "" }, enabled = newException.isNotBlank()) {
                        Text("Hinzufügen")
                    }
                }

            }
            MorePage.DROPBOX -> {
                Section("Dropbox")
                when {
                    !vm.dropboxConfigured -> Text(
                        "In diesem Build ist kein Dropbox-App-Key hinterlegt (GitHub Secret fehlt).",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    !account.connected -> {
                        Text("Nicht verbunden.", style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = { vm.connectDropbox(context) }) { Text("Mit Dropbox verbinden") }
                    }
                    else -> {
                        InfoRow("Verbunden als", account.email ?: "Dropbox-Konto")
                        InfoRow("Dropbox-Musikordner", dbxRoot, onClick = { editDbxRoot = true })
                        InfoRow("Status", dropboxStateText(dbxState))
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = vm::syncDropbox,
                                enabled = dbxState !is io.github.mario2712.dropcrate.data.dropbox.DropboxSyncState.Listing &&
                                    dbxState !is io.github.mario2712.dropcrate.data.dropbox.DropboxSyncState.Indexing,
                            ) { Text("Jetzt synchronisieren") }
                            TextButton(onClick = { confirmDisconnect = true }) { Text("Trennen") }
                        }
                    }
                }
                InfoRow("Streaming-Cache", "${cacheUsed / 1_048_576} MB von $cacheMb MB belegt", onClick = { editCache = true })
                InfoRow("Vorausladen", if (prefetch == 0) "aus" else "nächste $prefetch Titel", onClick = { editPrefetch = true })
                TextButton(onClick = vm::clearCache) { Text("Cache leeren") }

                Section("Übertragungen")
                InfoRow(
                    "Übertragungen",
                    when {
                        transferCounts.pending > 0 -> "${transferCounts.pending} offen" + (if (!perms.canDownload && !perms.canUpload) " – warten auf ein erlaubtes Netz" else "")
                        transferCounts.failed > 0 -> "Keine offen"
                        else -> "Keine"
                    } + (if (transferCounts.failed > 0) "\n${transferCounts.failed} fehlgeschlagen" + (transferError?.let { ": $it" } ?: "") else ""),
                )
                if (transferCounts.failed > 0) TextButton(onClick = vm::clearFinishedTransfers) { Text("Fehlerliste leeren") }
                InfoRow(
                    "Tag-Änderungen für die Dropbox",
                    outboxSummary(outboxCounts, perms.canUpload),
                    onClick = if (outboxCounts.pending + outboxCounts.conflicts + outboxCounts.failed > 0) ({ showOutbox = true }) else null,
                )

            }
            MorePage.NETWORK -> {
                Section("Netzwerk & Quellen")
                InfoRow("Aktuelle Verbindung", perms.network.label + if (perms.network == io.github.mario2712.dropcrate.data.network.NetworkClass.ROAMING) " – nur lokale Titel" else "")
                InfoRow("Quellenmodus", perms.sourceMode.label, onClick = { editSourceMode = true })
                InfoRow("Netzwerk-Regeln", "Was bei WLAN, Hotspot, mobil und Roaming erlaubt ist", onClick = { editRules = true })
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("Nicht abspielbare Titel ausblenden", style = MaterialTheme.typography.bodyLarge)
                        Text("Sonst werden sie ausgegraut angezeigt.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    androidx.compose.material3.Switch(checked = hideUnavailable, onCheckedChange = vm::setHideUnavailable)
                }
            }
            MorePage.PLAYBACK -> {
                Section("Wiedergabe")
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) {
                        Text("Nach dem Abspielen zum Wiedergabe-Tab wechseln", style = MaterialTheme.typography.bodyLarge)
                        Text("Beim Antippen eines Titels (nicht bei „Als nächstes“ / „Anhängen“).", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    androidx.compose.material3.Switch(checked = jumpToNowPlaying, onCheckedChange = vm::setJumpToNowPlaying)
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("Album in der Mediensteuerung anzeigen", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Sperrbildschirm und Benachrichtigung zeigen „Interpret · Album“ (nicht bei Einzeltiteln). " +
                                "Auch Autoradio und Smartwatch sehen dann diese Zeile als Interpret.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    androidx.compose.material3.Switch(checked = albumInControls, onCheckedChange = vm::setAlbumInMediaControls)
                }

                Section("Warteschlangen")
                InfoRow("Maximale Anzahl", maxQueues.toString(), onClick = { editMaxQueues = true })
                InfoRow(
                    "Automatisch entfernen nach",
                    if (cleanupDays == 0) "nie" else if (cleanupDays == 1) "1 Tag ohne Wiedergabe" else "$cleanupDays Tagen ohne Wiedergabe",
                    onClick = { editCleanup = true },
                )

            }
            MorePage.ONLINE -> {
                Section("Online-Suche")
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) {
                        Text("Cover- und Songtext-Suche", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Nur auf Knopfdruck im Tag-Editor. Gesendet werden nur Interpret, Titel und Album an iTunes, MusicBrainz/Cover Art Archive und LRCLIB.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    androidx.compose.material3.Switch(checked = onlineSearch, onCheckedChange = vm::setOnlineSearch)
                }

            }
            MorePage.BACKUP -> {
                Section("Sicherung")
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("Wöchentlich automatisch sichern", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Nur bei Änderungen, die letzten 8 bleiben: ${vm.backupFolder}" +
                                (lastBackup?.let { "\nZuletzt: " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(it)) } ?: ""),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    androidx.compose.material3.Switch(checked = autoBackup, onCheckedChange = vm::setAutoBackup)
                }
                Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { showExport = true }, enabled = !backupBusy) { Text("Exportieren") }
                    Button(onClick = { importLauncher.launch(arrayOf("application/zip", "application/octet-stream")) }, enabled = !backupBusy) { Text("Importieren") }
                }
                TextButton(onClick = vm::backupNow, enabled = !backupBusy) { Text("Jetzt in den Sicherungsordner sichern") }
                Text(
                    "Jede Sicherung wird zusätzlich in die Dropbox kopiert (Musikordner/.dropcrate/Sicherungen, die letzten 8), " +
                        "sobald die Netzwerk-Regeln Uploads erlauben.\nZuletzt hochgeladen: " + (lastDropboxBackup ?: "noch keine"),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = vm::openDropboxBackups, enabled = !backupBusy) { Text("Aus der Dropbox wiederherstellen") }
                if (backupBusy) androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())

            }
            MorePage.ABOUT -> {
                Section("Über diese App")
                InfoRow("Version", "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                InfoRow("Variante", if (BuildConfig.IS_DEBUG_VARIANT) "Debug" else "Release")
                InfoRow("Paket", BuildConfig.APPLICATION_ID)
                InfoRow("Dropbox-Ordner (Standard)", BuildConfig.DEFAULT_DROPBOX_ROOT)
                InfoRow("Dropbox-App-Key", if (BuildConfig.DROPBOX_APP_KEY.isBlank()) "nicht konfiguriert" else "konfiguriert")
            }
        }
    }

    if (showExport) {
        ExportDialog(
            onExport = { areas -> showExport = false; exportAreas = areas; exportLauncher.launch(vm.backupFileName()) },
            onDismiss = { showExport = false },
        )
    }
    importPreview?.let { data -> ImportDialog(data, onImport = vm::runImport, onDismiss = vm::cancelImport) }
    importReport?.let { r -> ImportReportDialog(r, onDismiss = vm::closeImportReport) }
    if (showOutbox) {
        val rows by vm.outboxRows.collectAsStateWithLifecycle()
        OutboxDialog(rows, onResolve = vm::resolveOutbox, onRetry = vm::retryOutbox, onDismiss = { showOutbox = false })
    }
    if (editSourceMode) {
        SourceModeDialog(perms.sourceMode, onSelect = { vm.setSourceMode(it); editSourceMode = false }, onDismiss = { editSourceMode = false })
    }
    if (editRules) {
        NetworkRulesDialog(policy, perms.network, onChange = vm::setRule, onReset = vm::resetRules, onDismiss = { editRules = false })
    }
    if (editRoot) {
        TextInputDialog(
            title = "Lokaler Musikordner",
            initial = localRoot,
            hint = "Vollständiger Pfad, z. B. /storage/emulated/0/Musik",
            onDismiss = { editRoot = false },
            onConfirm = { vm.setLocalRoot(it); editRoot = false },
        )
    }
    if (editDbxRoot) {
        TextInputDialog(
            title = "Dropbox-Musikordner",
            initial = dbxRoot,
            hint = "Pfad in deiner Dropbox, z. B. /Medien/Musik",
            onDismiss = { editDbxRoot = false },
            onConfirm = { vm.setDropboxRoot(it); editDbxRoot = false },
        )
    }
    if (editCache) {
        TextInputDialog(
            title = "Größe des Streaming-Caches (MB)",
            initial = cacheMb.toString(),
            hint = "256 bis 5120 MB. Wird nach einem Neustart der App wirksam.",
            onDismiss = { editCache = false },
            onConfirm = { vm.setCacheSizeMb(it); editCache = false },
        )
    }
    if (editPrefetch) {
        TextInputDialog(
            title = "Vorausladen",
            initial = prefetch.toString(),
            hint = "Anzahl der nächsten Dropbox-Titel, die vorab in den Cache geladen werden (0 bis 5).",
            onDismiss = { editPrefetch = false },
            onConfirm = { vm.setPrefetchCount(it); editPrefetch = false },
        )
    }
    if (confirmDisconnect) {
        AlertDialog(
            onDismissRequest = { confirmDisconnect = false },
            title = { Text("Dropbox trennen?") },
            text = { Text("Der Zugang wird von diesem Gerät entfernt. Deine Dateien in der Dropbox bleiben unverändert.") },
            confirmButton = { TextButton(onClick = { confirmDisconnect = false; vm.disconnectDropbox() }) { Text("Trennen") } },
            dismissButton = { TextButton(onClick = { confirmDisconnect = false }) { Text("Abbrechen") } },
        )
    }
    if (editMaxQueues) {
        TextInputDialog(
            title = "Maximale Anzahl Warteschlangen",
            initial = maxQueues.toString(),
            hint = "1 bis 10. Bei Überschreitung wird die am längsten nicht gespielte ersetzt.",
            onDismiss = { editMaxQueues = false },
            onConfirm = { vm.setMaxQueues(it); editMaxQueues = false },
        )
    }
    if (editCleanup) {
        TextInputDialog(
            title = "Warteschlangen automatisch entfernen",
            initial = cleanupDays.toString(),
            hint = "Anzahl Tage ohne Wiedergabe (0 = nie). Die aktive Warteschlange bleibt immer erhalten.",
            onDismiss = { editCleanup = false },
            onConfirm = { vm.setQueueCleanupDays(it); editCleanup = false },
        )
    }
    if (confirmReindex) {
        AlertDialog(
            onDismissRequest = { confirmReindex = false },
            title = { Text("Alles neu einlesen?") },
            text = {
                Text(
                    "Alle Dateien werden neu gelesen und den Songs neu zugeordnet – hilfreich, wenn ein Titel an einer falschen Stelle " +
                        "auftaucht. Favoriten, Playlists und Zähler bleiben erhalten. Lokal dauert das etwa eine halbe Minute, " +
                        "die Dropbox (im Hintergrund) einige Minuten.",
                )
            },
            confirmButton = { TextButton(onClick = { confirmReindex = false; vm.reindexAll() }) { Text("Neu einlesen") } },
            dismissButton = { TextButton(onClick = { confirmReindex = false }) { Text("Abbrechen") } },
        )
    }
    dropboxBackupList?.takeIf { it.isNotEmpty() }?.let { list ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = vm::closeDropboxBackups,
            title = { Text("Sicherung aus der Dropbox") },
            text = {
                androidx.compose.foundation.lazy.LazyColumn {
                    items(list.size) { i ->
                        val b = list[i]
                        Column(Modifier.fillMaxWidth().clickable { vm.restoreFromDropbox(b) }.padding(vertical = 10.dp)) {
                            Text(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(b.modified)), style = MaterialTheme.typography.bodyLarge)
                            Text("${b.name} · ${b.size / 1024} KB", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = vm::closeDropboxBackups) { Text("Abbrechen") } },
        )
    }
    if (editSoundtracks) {
        TextInputDialog(
            title = "Soundtrack-Ordner",
            initial = soundtrackFolders.joinToString(", "),
            hint = "Namen von Ordnern direkt unter dem Musikordner, durch Komma getrennt, z. B. Scores. Leer lassen blendet den Umschalter aus.",
            onDismiss = { editSoundtracks = false },
            onConfirm = { vm.setSoundtrackFolders(it); editSoundtracks = false },
        )
    }
    if (editSingles) {
        TextInputDialog(
            title = "Einzeltitel-Hüllen",
            initial = singlesPrefixes.joinToString(", "),
            hint = "Anfänge von Albumtiteln, durch Komma getrennt, z. B. Non-Album Tracks, Singles. Der erste Eintrag ist der Name der Kachel.",
            onDismiss = { editSingles = false },
            onConfirm = { vm.setSinglesPrefixes(it); editSingles = false },
        )
    }
    if (editCompilations) {
        TextInputDialog(
            title = "Album-Künstler für Kompilationen",
            initial = compilationNames.joinToString(", "),
            hint = "Durch Komma getrennt. Der erste Name wird beim „Als Kompilation markieren“ im Tag-Editor eingetragen.",
            onDismiss = { editCompilations = false },
            onConfirm = { vm.setCompilationNames(it); editCompilations = false },
        )
    }
    if (editSeparators) {
        TextInputDialog(
            title = "Trennzeichen",
            initial = LibrarySettings.formatForUser(separators),
            hint = "Durch Leerzeichen getrennt, z. B. , ; / | & ft. feat.",
            onDismiss = { editSeparators = false },
            onConfirm = { vm.setSeparators(it); editSeparators = false },
        )
    }
}

fun dropboxStateText(state: io.github.mario2712.dropcrate.data.dropbox.DropboxSyncState): String = when (state) {
    io.github.mario2712.dropcrate.data.dropbox.DropboxSyncState.Idle -> "Bereit"
    io.github.mario2712.dropcrate.data.dropbox.DropboxSyncState.NotConnected -> "Nicht verbunden"
    io.github.mario2712.dropcrate.data.dropbox.DropboxSyncState.Listing -> "Lese Dateiliste …"
    is io.github.mario2712.dropcrate.data.dropbox.DropboxSyncState.Indexing ->
        "Indexiere ${state.done} / ${state.total}" + if (state.stats.isNotEmpty()) "\n${state.stats}" else ""
    is io.github.mario2712.dropcrate.data.dropbox.DropboxSyncState.Finished -> {
        val r = state.result
        val time = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(state.finishedAt))
        buildString {
            append("Zuletzt um $time: ${state.files} Dateien")
            if (r.added > 0) append(", ${r.added} neu")
            if (r.updated > 0) append(", ${r.updated} geändert")
            if (r.missing > 0) append(", ${r.missing} fehlen")
            if (r.failed > 0) append(", ${r.failed} nicht lesbar")
            r.errors.firstOrNull()?.let { append("\nErster Fehler: ").append(it) }
            if (state.stats.isNotEmpty()) append("\n").append(state.stats)
        }
    }
    is io.github.mario2712.dropcrate.data.dropbox.DropboxSyncState.Failed -> "Fehler: ${state.message}"
}

fun scanStateText(state: ScanState): String = when (state) {
    ScanState.Idle -> "Bereit"
    is ScanState.Running -> if (state.total == 0) "Suche Dateien …" else "Scanne ${state.done} / ${state.total}"
    is ScanState.Finished -> {
        val r = state.result
        val time = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(state.finishedAt))
        buildString {
            append("Zuletzt gescannt um $time: ${r.total} Dateien")
            if (r.added > 0) append(", ${r.added} neu")
            if (r.updated > 0) append(", ${r.updated} geändert")
            if (r.missing > 0) append(", ${r.missing} fehlen")
            if (r.moved > 0) append(", ${r.moved} verschoben")
            if (r.failed > 0) append(", ${r.failed} nicht lesbar")
        }
    }
    is ScanState.Failed -> "Fehler: ${state.message}"
    ScanState.PermissionMissing -> "Berechtigung „Zugriff auf alle Dateien“ fehlt"
    is ScanState.RootMissing -> "Ordner nicht gefunden: ${state.path}"
}

@Composable
private fun Section(title: String) {
    Spacer(Modifier.height(24.dp))
    Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    Spacer(Modifier.height(4.dp))
}

@Composable
private fun InfoRow(label: String, value: String, onClick: (() -> Unit)? = null) {
    val m = if (onClick != null) Modifier.fillMaxWidth().clickable(onClick = onClick) else Modifier.fillMaxWidth()
    Column(m.padding(vertical = 8.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outline, thickness = 0.5.dp)
}

@Composable
private fun TextInputDialog(title: String, initial: String, hint: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = text, onValueChange = { text = it.replace('\n', ' ') }, singleLine = false, maxLines = 3)
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(text) }) { Text("Speichern") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

/** Unterseiten des „Mehr“-Tabs. */
enum class MorePage(val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector) {
    LIBRARY("Bibliothek", Icons.Filled.LibraryMusic),
    DROPBOX("Dropbox & Speicher", Icons.Filled.Cloud),
    NETWORK("Netzwerk & Quellen", Icons.Filled.Wifi),
    PLAYBACK("Wiedergabe & Warteschlangen", Icons.Filled.PlayCircle),
    ONLINE("Online-Suche", Icons.Filled.TravelExplore),
    BACKUP("Sicherung", Icons.Filled.Backup),
    ABOUT("Über diese App", Icons.Filled.Info),
}

@Composable
private fun PageRow(page: MorePage, summary: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(page.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(20.dp))
        Column(Modifier.weight(1f)) {
            Text(page.label, style = MaterialTheme.typography.bodyLarge)
            Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun PageHeader(title: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Zurück") }
        Text(title, style = MaterialTheme.typography.headlineSmall)
    }
}
