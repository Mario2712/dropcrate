package io.github.mario2712.dropcrate.ui.stats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mario2712.dropcrate.data.db.PersonRole
import io.github.mario2712.dropcrate.data.db.QueueSourceType
import io.github.mario2712.dropcrate.data.queue.QueueSource
import io.github.mario2712.dropcrate.data.stats.StatCategory
import io.github.mario2712.dropcrate.data.stats.StatMetric
import io.github.mario2712.dropcrate.data.stats.StatPeriod
import io.github.mario2712.dropcrate.data.stats.StatsEngine
import io.github.mario2712.dropcrate.data.stats.StatsEngine.Companion.formatListening
import io.github.mario2712.dropcrate.data.stats.TopEntry
import io.github.mario2712.dropcrate.ui.library.DetailHeader
import io.github.mario2712.dropcrate.ui.library.EmptyHint
import io.github.mario2712.dropcrate.ui.library.LibDest
import io.github.mario2712.dropcrate.ui.library.LibraryActions
import io.github.mario2712.dropcrate.ui.library.LibraryViewModel
import io.github.mario2712.dropcrate.ui.library.SectionTitle
import io.github.mario2712.dropcrate.ui.library.SongList
import io.github.mario2712.dropcrate.ui.library.TagIssue
import io.github.mario2712.dropcrate.ui.library.formatDuration
import io.github.mario2712.dropcrate.ui.library.songCountLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

private enum class StatsSection(val label: String) { OVERVIEW("Überblick"), TOP("Top"), HISTORY("Verlauf"), LIBRARY("Bibliothek"), TAGS("Tags") }

/** Statistiken (Kap. 2.16), erreichbar ganz oben im Playlists-Tab. */
@Composable
fun StatsScreen(vm: LibraryViewModel, actions: LibraryActions) {
    LaunchedEffect(Unit) { vm.refreshStats() }
    val input by vm.statsInput.collectAsStateWithLifecycle()
    var section by rememberSaveable { mutableStateOf(StatsSection.OVERVIEW) }
    var period by rememberSaveable { mutableStateOf(StatPeriod.MONTH) }
    var category by rememberSaveable { mutableStateOf(StatCategory.SONGS) }
    var metric by rememberSaveable { mutableStateOf(StatMetric.COUNT) }
    val engine = remember(input) { input?.let { StatsEngine(it, ZoneId.systemDefault(), System.currentTimeMillis()) } }

    Column(Modifier.fillMaxSize()) {
        DetailHeader("Statistiken", onBack = actions.back)
        Chips(StatsSection.entries, section, { it.label }) { section = it }
        if (engine == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return
        }
        when (section) {
            StatsSection.OVERVIEW -> {
                WrappedEntry { actions.navigate(LibDest.Wrapped) }
                Overview(engine)
            }
            StatsSection.TOP -> {
                Chips(StatPeriod.entries, period, { it.label }) { period = it }
                Chips(StatCategory.entries, category, { it.label }) { category = it }
                Chips(StatMetric.entries, metric, { it.label }) { metric = it }
                val top by produceState<List<TopEntry>?>(null, engine, period, category, metric) {
                    value = withContext(Dispatchers.Default) { engine.top(period, category, metric) }
                }
                TopList(top, metric) { index, entry -> openTop(actions, category, top.orEmpty(), index, entry) }
            }
            StatsSection.HISTORY -> History(engine)
            StatsSection.LIBRARY -> Library(engine, vm, onSkipped = { actions.navigate(LibDest.Skipped) }) { actions.navigate(LibDest.Duplicates) }
            StatsSection.TAGS -> Tags(engine) { actions.navigate(LibDest.TagIssueList(it)) }
        }
    }
}

private fun openTop(actions: LibraryActions, category: StatCategory, all: List<TopEntry>, index: Int, e: TopEntry) {
    val id = e.key.toLongOrNull()
    when (category) {
        StatCategory.SONGS -> actions.onPlay(QueueSource(QueueSourceType.SMART_LIST, "stats-top", "Top-Titel"), all.map { it.key }, index)
        StatCategory.ARTISTS -> id?.let { actions.navigate(LibDest.Person(it, e.label, PersonRole.ARTIST)) }
        StatCategory.COMPOSERS -> id?.let { actions.navigate(LibDest.Person(it, e.label, PersonRole.COMPOSER)) }
        StatCategory.ALBUMS -> id?.let { actions.navigate(LibDest.Album(it, e.label)) }
        StatCategory.GENRES -> id?.let { actions.navigate(LibDest.Genre(it, e.label)) }
        StatCategory.COLLECTIONS -> id?.let { actions.navigate(LibDest.Collection(it, e.label)) }
    }
}

@Composable
private fun <T> Chips(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { o ->
            FilterChip(
                selected = o == selected,
                onClick = { onSelect(o) },
                label = { Text(label(o)) },
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Color.Transparent, selectedLabelColor = MaterialTheme.colorScheme.primary),
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true, selected = o == selected,
                    selectedBorderColor = MaterialTheme.colorScheme.primary, borderColor = MaterialTheme.colorScheme.outline,
                ),
            )
        }
    }
}

@Composable
private fun Tile(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceVariant, modifier = modifier) {
        Column(Modifier.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun TileRow(vararg tiles: Pair<String, String>) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        tiles.forEach { (l, v) -> Tile(l, v, Modifier.weight(1f)) }
    }
}

@Composable
private fun Overview(engine: StatsEngine) {
    val o = remember(engine) { engine.overview() }
    LazyColumn(Modifier.fillMaxSize()) {
        item { SectionTitle("Hörzeit") }
        item { TileRow("Heute" to formatListening(o.todayMs), "Diese Woche" to formatListening(o.weekMs)) }
        item { TileRow("Dieser Monat" to formatListening(o.monthMs), "Dieses Jahr" to formatListening(o.yearMs)) }
        item { TileRow("Gesamt" to formatListening(o.totalMs), "Ø pro Tag" to formatListening(o.avgPerDayMs)) }
        item { SectionTitle("Wiedergaben") }
        item { TileRow("Gespielt" to "${o.plays}×", "Verschiedene Titel" to o.distinctSongs.toString()) }
        item { TileRow("Serie" to if (o.streakDays == 1) "1 Tag" else "${o.streakDays} Tage in Folge") }
        item {
            Text(
                o.firstPlay?.let { "Aufgezeichnet seit " + DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(it)) + "." }
                    ?: "Noch keine Wiedergaben aufgezeichnet.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
        }
    }
}

@Composable
private fun TopList(entries: List<TopEntry>?, metric: StatMetric, onClick: (Int, TopEntry) -> Unit) {
    when {
        entries == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        entries.isEmpty() -> EmptyHint("In diesem Zeitraum wurde noch nichts gespielt.")
        else -> LazyColumn(Modifier.fillMaxSize()) {
            itemsIndexed(entries, key = { _, e -> e.key }) { i, e ->
                Row(
                    Modifier.fillMaxWidth().clickable { onClick(i, e) }.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("${i + 1}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(36.dp))
                    Column(Modifier.weight(1f)) {
                        Text(e.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        e.subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                    Text(
                        if (metric == StatMetric.COUNT) "${e.plays}×" else formatListening(e.listenedMs),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

@Composable
private fun BarChart(values: List<Long>, labels: List<String>, modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.surfaceVariant
    val max = (values.maxOrNull() ?: 0L).coerceAtLeast(1L)
    Column(modifier.padding(horizontal = 16.dp)) {
        Canvas(Modifier.fillMaxWidth().height(120.dp)) {
            val n = values.size.coerceAtLeast(1)
            val slot = size.width / n
            val barW = slot * 0.7f
            values.forEachIndexed { i, v ->
                val h = size.height * (v.toFloat() / max)
                val x = i * slot + (slot - barW) / 2
                drawRoundRect(track, Offset(x, 0f), Size(barW, size.height), CornerRadius(3f, 3f))
                if (v > 0) drawRoundRect(color, Offset(x, size.height - h), Size(barW, h), CornerRadius(3f, 3f))
            }
        }
        Row(Modifier.fillMaxWidth()) {
            labels.forEach { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun History(engine: StatsEngine) {
    val daily = remember(engine) { engine.daily(30) }
    val weekly = remember(engine) { engine.weekly(12) }
    val heat = remember(engine) { engine.heatmap() }
    val dayFmt = remember { DateTimeFormatter.ofPattern("d.M.", Locale.GERMANY) }
    LazyColumn(Modifier.fillMaxSize()) {
        item { SectionTitle("Hörzeit pro Tag (30 Tage) · max. ${formatListening(daily.maxOf { it.second })}") }
        item { BarChart(daily.map { it.second }, listOf(daily.first().first.format(dayFmt), "", "", "heute").let { it }) }
        item { SectionTitle("Hörzeit pro Woche (12 Wochen) · max. ${formatListening(weekly.maxOf { it.second })}") }
        item { BarChart(weekly.map { it.second }, listOf(weekly.first().first.format(dayFmt), "", "", "diese Woche")) }
        item { SectionTitle("Wann du Musik hörst") }
        item { Heatmap(heat) }
    }
}

@Composable
private fun Heatmap(grid: Array<LongArray>) {
    val max = grid.maxOf { row -> row.maxOrNull() ?: 0L }.coerceAtLeast(1L)
    val color = MaterialTheme.colorScheme.primary
    val empty = MaterialTheme.colorScheme.surfaceVariant
    val days = listOf("Mo", "Di", "Mi", "Do", "Fr", "Sa", "So")
    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        grid.forEachIndexed { d, row ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(days[d], style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(28.dp))
                row.forEach { v ->
                    Box(
                        Modifier.weight(1f).aspectRatio(1f).padding(1.dp)
                            .background(if (v == 0L) empty else color.copy(alpha = 0.2f + 0.8f * (v.toFloat() / max)), RoundedCornerShape(2.dp)),
                    )
                }
            }
        }
        Row {
            Spacer(Modifier.width(28.dp))
            listOf("0", "6", "12", "18").forEach { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun HBars(items: List<Pair<String, Int>>) {
    val max = (items.maxOfOrNull { it.second } ?: 0).coerceAtLeast(1)
    val color = MaterialTheme.colorScheme.primary
    Column(Modifier.padding(horizontal = 16.dp)) {
        items.forEach { (label, count) ->
            Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(label, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(110.dp))
                Box(Modifier.weight(1f).height(14.dp)) {
                    Box(Modifier.fillMaxWidth(count.toFloat() / max).height(14.dp).background(color, RoundedCornerShape(3.dp)))
                }
                Text(count.toString(), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 8.dp).width(40.dp))
            }
        }
    }
}

@Composable
private fun Library(engine: StatsEngine, vm: LibraryViewModel, onSkipped: () -> Unit, onDuplicates: () -> Unit) {
    val duplicates by vm.duplicateSongs.collectAsStateWithLifecycle()
    val skippedLocal by vm.skippedLocal.collectAsStateWithLifecycle()
    val skippedDropbox by vm.skippedDropbox.collectAsStateWithLifecycle()
    val l = remember(engine) { engine.library() }
    fun gb(bytes: Long) = String.format(Locale.GERMANY, "%.1f GB", bytes / 1_073_741_824.0)
    LazyColumn(Modifier.fillMaxSize()) {
        item { SectionTitle("Bibliothek") }
        item { TileRow("Titel" to l.songs.toString(), "Alben" to l.albums.toString()) }
        item { TileRow("Interpreten" to l.artists.toString(), "Spielzeit" to formatDuration(l.totalDurationMs)) }
        item { TileRow("Auf dem Handy" to "${l.localFiles} · ${gb(l.localBytes)}", "In der Dropbox" to "${l.dropboxFiles} · ${gb(l.dropboxBytes)}") }
        item {
            val pct = if (l.songs > 0) l.neverPlayed * 100 / l.songs else 0
            TileRow("Nie gespielt" to "${l.neverPlayed} ($pct %)")
        }
        item {
            // Songs mit mehreren Dateien derselben Quelle (erklärt Abweichungen zwischen Titel- und Dateianzahl)
            Row(
                Modifier.fillMaxWidth().clickable(enabled = duplicates.isNotEmpty(), onClick = onDuplicates).padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Mehrfach vorhandene Dateien", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        if (duplicates.isEmpty()) "Keine – jede Datei gehört zu einem eigenen Song"
                        else "Songs mit mehreren Dateien am Handy bzw. in der Dropbox",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(songCountLabel(duplicates.size), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (duplicates.isNotEmpty()) Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            }
        }
        item {
            val count = skippedLocal.size + skippedDropbox.size
            Row(
                Modifier.fillMaxWidth().clickable(enabled = count > 0, onClick = onSkipped).padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Nicht verarbeitete Dateien", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        if (count == 0) "Keine – alle Audiodateien werden verarbeitet"
                        else "Andere Formate (z. B. WMA) oder nicht lesbare MP3s",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(if (count == 1) "1 Datei" else "$count Dateien", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (count > 0) Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            }
        }
        if (l.genres.isNotEmpty()) {
            item { SectionTitle("Häufigste Genres") }
            item { HBars(l.genres) }
        }
        if (l.decades.isNotEmpty()) {
            item { SectionTitle("Nach Jahrzehnt") }
            item { HBars(l.decades) }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun Tags(engine: StatsEngine, onOpen: (TagIssue) -> Unit) {
    val q = remember(engine) { engine.tagQuality() }
    LazyColumn(Modifier.fillMaxSize()) {
        item { SectionTitle("Fehlende Tags") }
        val rows = listOf(
            TagIssue.NO_COVER to q.withoutCover,
            TagIssue.NO_YEAR to q.withoutYear,
            TagIssue.NO_GENRE to q.withoutGenre,
            TagIssue.NO_LYRICS to q.withoutLyrics,
        )
        rows.forEach { (kind, count) ->
            item(key = kind.name) {
                Row(
                    Modifier.fillMaxWidth().clickable(enabled = count > 0) { onOpen(kind) }.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(kind.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Text(songCountLabel(count), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (count > 0) Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline, thickness = 0.5.dp)
            }
        }
        item {
            Text(
                "Antippen zeigt die Titel; über ⋮ → „Alle Titel bearbeiten“ lassen sich die Lücken im Tag-Editor füllen.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
        }
    }
}

/** Liste der Titel mit einer bestimmten Tag-Lücke (STA-05). */
@Composable
fun TagIssueDetail(vm: LibraryViewModel, dest: LibDest.TagIssueList, actions: LibraryActions) {
    val songs by remember(dest.kind) { vm.tagIssueSongs(dest.kind) }.collectAsStateWithLifecycle(emptyList())
    Column(Modifier.fillMaxSize()) {
        DetailHeader(
            dest.kind.label, subtitle = io.github.mario2712.dropcrate.ui.library.songSummary(songs.size, songs.sumOf { it.durationMs }), onBack = actions.back,
            menu = listOf("Alle Titel bearbeiten" to { actions.onEditTags(songs.map { it.songId }) }),
        )
        SongList(vm, songs, QueueSource(QueueSourceType.SMART_LIST, "tags-${dest.kind.name}", dest.kind.label), actions)
    }
}


/** Songs mit mehreren Dateien derselben Quelle: zeigt alle Dateien und erlaubt das Neu-Zuordnen. */
@Composable
fun DuplicatesDetail(vm: LibraryViewModel, actions: LibraryActions) {
    val songs by vm.duplicateSongs.collectAsStateWithLifecycle()
    val files by vm.duplicateFiles.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        DetailHeader("Mehrfach vorhandene Dateien", subtitle = songCountLabel(songs.size), onBack = actions.back)
        if (songs.isEmpty()) {
            EmptyHint("Keine mehrfach vorhandenen Dateien.")
            return
        }
        Text(
            "Diese Songs haben mehrere Dateien am Handy bzw. in der Dropbox – entweder echte Dubletten (gleiche Aufnahme in " +
                "mehreren Ordnern) oder eine falsche Zuordnung. „Neu einlesen“ ordnet die Dateien neu zu.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        LazyColumn(Modifier.fillMaxSize()) {
            items(songs.size, key = { songs[it].songId }) { i ->
                val s = songs[i]
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Text(
                        io.github.mario2712.dropcrate.data.library.FolderTree.displayTitle(s.title, s.relativePath) ?: "",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    s.artistDisplay?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    files[s.songId].orEmpty().forEach { f ->
                        Text(
                            (if (f.source == io.github.mario2712.dropcrate.data.db.FileSource.LOCAL) "Handy: " else "Dropbox: ") + f.relativePath,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                    Row {
                        androidx.compose.material3.TextButton(onClick = { vm.reidentifySong(s.songId) }) { Text("Neu einlesen") }
                        androidx.compose.material3.TextButton(onClick = actions.songSheet(s.songId)) { Text("Song-Menü") }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline, thickness = 0.5.dp)
            }
        }
    }
}

/** Audiodateien, die beim letzten Scan bzw. Dropbox-Sync übersprungen wurden. */
@Composable
fun SkippedDetail(vm: LibraryViewModel, actions: LibraryActions) {
    val local by vm.skippedLocal.collectAsStateWithLifecycle()
    val dropbox by vm.skippedDropbox.collectAsStateWithLifecycle()
    val sections = listOf(
        "Handy – anderes Format" to local.unsupported,
        "Handy – MP3 nicht lesbar" to local.unreadable,
        "Dropbox – anderes Format" to dropbox.unsupported,
        "Dropbox – MP3 nicht lesbar" to dropbox.unreadable,
    ).filter { it.second.isNotEmpty() }
    Column(Modifier.fillMaxSize()) {
        DetailHeader("Nicht verarbeitete Dateien", subtitle = "${local.size + dropbox.size} Dateien", onBack = actions.back)
        if (sections.isEmpty()) {
            EmptyHint("Keine – alle Audiodateien werden verarbeitet.")
            return
        }
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                Text(
                    "Dropcrate verarbeitet nur MP3-Dateien. Andere Formate werden übersprungen; nicht lesbare MP3s sind meist " +
                        "beschädigt oder unvollständig. Stand: letzter Scan bzw. Dropbox-Sync.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            sections.forEach { (title, paths) ->
                item(key = title) { SectionTitle("$title (${paths.size})") }
                items(paths.size, key = { "$title/${paths[it]}" }) { i ->
                    Text(
                        paths[i], style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
}
