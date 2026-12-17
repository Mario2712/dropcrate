package io.github.mario2712.dropcrate.ui.stats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.border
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlin.math.roundToInt
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.PlayArrow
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
                    value = null
                    value = withContext(Dispatchers.Default) { engine.top(period, category, metric) }
                }
                TopList(top, metric) { index, entry -> openTop(actions, category, top.orEmpty(), index, entry) }
            }
            StatsSection.HISTORY -> History(engine)
            StatsSection.LIBRARY -> Library(
                engine, vm,
                onUnheard = { actions.navigate(LibDest.UnheardAlbums) },
                onSkipped = { actions.navigate(LibDest.Skipped) },
            ) { actions.navigate(LibDest.Duplicates) }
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
    val milestones = remember(engine) { engine.milestones() }
    LazyColumn(Modifier.fillMaxSize()) {
        item { SectionTitle("Hörzeit") }
        item { TileRow("Heute" to formatListening(o.todayMs), "Diese Woche" to formatListening(o.weekMs)) }
        item { TileRow("Dieser Monat" to formatListening(o.monthMs), "Dieses Jahr" to formatListening(o.yearMs)) }
        item { TileRow("Gesamt" to formatListening(o.totalMs), "Ø pro Tag" to formatListening(o.avgPerDayMs)) }
        item { SectionTitle("Wiedergaben") }
        item { TileRow("Gespielt" to "${o.plays}×", "Verschiedene Titel" to o.distinctSongs.toString()) }
        item { TileRow("Serie" to if (o.streakDays == 1) "1 Tag" else "${o.streakDays} Tage in Folge") }
        val (reached, next) = milestones
        if (reached.isNotEmpty() || next.isNotEmpty()) item { SectionTitle("Meilensteine") }
        items(reached.take(8).size) { i -> MilestoneRow(reached[i]) }
        if (next.isNotEmpty()) {
            item {
                Text(
                    "Nächste Ziele: " + next.joinToString(" · ") { "${it.title} (${it.detail})" },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }
        }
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
        entries.isEmpty() -> EmptyHint(
            if (metric == StatMetric.SKIPS) "In diesem Zeitraum wurde nichts übersprungen." else "In diesem Zeitraum wurde noch nichts gespielt.",
        )
        else -> {
          // Jede neue Liste (anderer Zeitraum, Kategorie oder Maß) beginnt oben. Bewusst ohne Item-Schlüssel: IDs
          // verschiedener Kategorien können gleich sein, dann würde die Liste an der „alten“ Stelle stehen bleiben.
          val listState = androidx.compose.foundation.lazy.rememberLazyListState()
          LaunchedEffect(entries) { listState.scrollToItem(0) }
          LazyColumn(Modifier.fillMaxSize(), state = listState) {
            itemsIndexed(entries) { i, e ->
                Row(
                    Modifier.fillMaxWidth().clickable { onClick(i, e) }.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("${i + 1}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(36.dp))
                    Column(Modifier.weight(1f)) {
                        Text(e.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val sub = listOfNotNull(
                            e.subtitle,
                            if (metric == StatMetric.SKIPS) "von ${e.started} Starts · Ø nach ${formatDuration(e.avgSkipAfterMs)}" else null,
                        ).joinToString(" · ")
                        if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(
                        when (metric) {
                            StatMetric.COUNT -> "${e.plays}×"
                            StatMetric.TIME -> formatListening(e.listenedMs)
                            StatMetric.SKIPS -> "${e.skips}× · ${e.skipPercent} %"
                        },
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
    }
}

/** Beschriftungen unter einem Diagramm, jeweils mittig unter der Spalte an [positions] (Anteil 0..1 der Breite). */
@Composable
private fun AxisLabels(positions: List<Pair<Float, String>>, modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    androidx.compose.ui.layout.Layout(
        content = { positions.forEach { (_, label) -> Text(label, style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1) } },
        modifier = modifier.fillMaxWidth(),
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0)
        val placeables = measurables.map { it.measure(loose) }
        val width = constraints.maxWidth
        val height = placeables.maxOfOrNull { it.height } ?: 0
        layout(width, height) {
            placeables.forEachIndexed { i, p ->
                val center = positions[i].first * width
                p.placeRelative((center - p.width / 2f).toInt().coerceIn(0, (width - p.width).coerceAtLeast(0)), 0)
            }
        }
    }
}

/**
 * Säulendiagramm: Antippen einer Säule zeigt Datum und Wert darüber (Standard: letzte Säule = heute bzw. diese Woche).
 * [ticks] sind die Indizes mit Beschriftung unter der Achse, [highlight] färbt z. B. Wochenenden etwas heller hinterlegt.
 */
@Composable
private fun BarChart(
    values: List<Long>,
    describe: (Int) -> String,
    ticks: List<Pair<Int, String>>,
    highlight: (Int) -> Boolean = { false },
    modifier: Modifier = Modifier,
) {
    val color = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.surfaceVariant
    val trackAlt = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    val grid = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f)
    val max = (values.maxOrNull() ?: 0L).coerceAtLeast(1L)
    var selected by remember(values) { mutableStateOf(values.lastIndex) }
    val n = values.size.coerceAtLeast(1)
    Column(modifier.padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(describe(selected), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(formatListening(values.getOrElse(selected) { 0L }), style = MaterialTheme.typography.bodyMedium, color = color, fontWeight = FontWeight.Bold)
        }
        Canvas(
            Modifier.fillMaxWidth().height(120.dp).pointerInput(values) {
                detectTapGestures { pos -> selected = (pos.x / (size.width / n.toFloat())).toInt().coerceIn(0, values.lastIndex) }
            },
        ) {
            val slot = size.width / n
            val barW = slot * 0.7f
            // Hilfslinie bei der Hälfte des Maximums
            drawLine(grid, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), strokeWidth = 1.5f)
            values.forEachIndexed { i, v ->
                val h = size.height * (v.toFloat() / max)
                val x = i * slot + (slot - barW) / 2
                drawRoundRect(if (highlight(i)) trackAlt else track, Offset(x, 0f), Size(barW, size.height), CornerRadius(3f, 3f))
                val c = if (i == selected) color else color.copy(alpha = 0.6f)
                if (v > 0) drawRoundRect(c, Offset(x, size.height - h), Size(barW, h.coerceAtLeast(3f)), CornerRadius(3f, 3f))
                if (i == selected) drawRoundRect(color, Offset(x - 2f, size.height + 4f), Size(barW + 4f, 4f), CornerRadius(2f, 2f))
            }
        }
        Spacer(Modifier.height(8.dp))
        AxisLabels(ticks.map { (i, label) -> (i + 0.5f) / n to label })
    }
}

@Composable
private fun History(engine: StatsEngine) {
    val daily = remember(engine) { engine.daily(30) }
    val weekly = remember(engine) { engine.weekly(12) }
    val heat = remember(engine) { engine.heatmap() }
    val dayFmt = remember { DateTimeFormatter.ofPattern("d.M.", Locale.GERMANY) }
    val longFmt = remember { DateTimeFormatter.ofPattern("EEEE, d. MMMM", Locale.GERMANY) }
    LazyColumn(Modifier.fillMaxSize()) {
        item { SectionTitle("Hörzeit pro Tag – letzte 30 Tage") }
        item {
            val last = daily.lastIndex
            BarChart(
                values = daily.map { it.second },
                describe = { i -> if (i == last) "Heute" else daily[i].first.format(longFmt) },
                // Beschriftung im Wochenabstand, rechts „heute“
                ticks = (last downTo 0 step 7).map { i -> i to if (i == last) "heute" else daily[i].first.format(dayFmt) },
                highlight = { i -> daily[i].first.dayOfWeek.value >= 6 },
            )
        }
        item {
            Text(
                "Antippen zeigt den Tag. Hellere Spalten sind Wochenenden.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        item { SectionTitle("Hörzeit pro Woche – letzte 12 Wochen") }
        item {
            val last = weekly.lastIndex
            BarChart(
                values = weekly.map { it.second },
                describe = { i ->
                    val start = weekly[i].first
                    val kw = start.get(java.time.temporal.IsoFields.WEEK_OF_WEEK_BASED_YEAR)
                    (if (i == last) "Diese Woche" else "KW $kw") + " · ${start.format(dayFmt)}–${start.plusDays(6).format(dayFmt)}"
                },
                ticks = (last downTo 0 step 3).map { i ->
                    i to if (i == last) "diese" else "KW ${weekly[i].first.get(java.time.temporal.IsoFields.WEEK_OF_WEEK_BASED_YEAR)}"
                },
            )
        }
        item { SectionTitle("Wann du Musik hörst – alle Wiedergaben") }
        item { Heatmap(heat) }
    }
}

@Composable
private fun Heatmap(grid: Array<LongArray>) {
    val max = grid.maxOf { row -> row.maxOrNull() ?: 0L }.coerceAtLeast(1L)
    val color = MaterialTheme.colorScheme.primary
    val empty = MaterialTheme.colorScheme.surfaceVariant
    val days = listOf("Mo", "Di", "Mi", "Do", "Fr", "Sa", "So")
    val longDays = listOf("Montag", "Dienstag", "Mittwoch", "Donnerstag", "Freitag", "Samstag", "Sonntag")
    fun shade(v: Long) = if (v == 0L) empty else color.copy(alpha = 0.2f + 0.8f * (v.toFloat() / max))
    // Standard: das Feld mit der meisten Hörzeit
    var selected by remember(grid) {
        var best = 0 to 0
        grid.forEachIndexed { d, row -> row.forEachIndexed { h, v -> if (v > grid[best.first][best.second]) best = d to h } }
        mutableStateOf(best)
    }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        val (sd, sh) = selected
        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
            Text("${longDays[sd]}, $sh–${sh + 1} Uhr", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(formatListening(grid[sd][sh]), style = MaterialTheme.typography.bodyMedium, color = color, fontWeight = FontWeight.Bold)
        }
        grid.forEachIndexed { d, row ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(days[d], style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(28.dp))
                row.forEachIndexed { h, v ->
                    val isSel = d == sd && h == sh
                    Box(
                        Modifier.weight(1f).aspectRatio(1f).padding(1.dp)
                            .then(if (isSel) Modifier.border(1.5.dp, MaterialTheme.colorScheme.onSurface, RoundedCornerShape(2.dp)) else Modifier)
                            .background(shade(v), RoundedCornerShape(2.dp))
                            .clickable { selected = d to h },
                    )
                }
            }
        }
        Row {
            Spacer(Modifier.width(28.dp))
            // Stunden-Beschriftung genau unter der jeweiligen Spalte (Spaltenanfang = volle Stunde)
            AxisLabels(listOf(0, 3, 6, 9, 12, 15, 18, 21).map { h -> (h + 0.5f) / 24f to "$h" }, Modifier.weight(1f))
        }
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.width(28.dp))
            Text("wenig", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            listOf(0f, 0.25f, 0.5f, 0.75f, 1f).forEach { f ->
                Box(Modifier.padding(horizontal = 2.dp).size(12.dp).background(if (f == 0f) empty else color.copy(alpha = 0.2f + 0.8f * f), RoundedCornerShape(2.dp)))
            }
            Text("viel · Antippen zeigt die Stunde", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
private fun Library(engine: StatsEngine, vm: LibraryViewModel, onUnheard: () -> Unit, onSkipped: () -> Unit, onDuplicates: () -> Unit) {
    val unheard = remember(engine) { engine.unheardAlbums().size }
    val decadeShares = remember(engine) { engine.decadeComparison() }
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
            NavRow(
                "Ungehörte Alben",
                if (unheard == 0) "Keine – aus jedem Album lief schon mindestens ein Titel" else "Alben, aus denen du noch keinen Titel gehört hast",
                if (unheard == 1) "1 Album" else "$unheard Alben",
                enabled = unheard > 0, onClick = onUnheard,
            )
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
        if (decadeShares.isNotEmpty()) {
            item { SectionTitle("Zeitreise nach Jahrzehnt") }
            item { DecadeCompare(decadeShares) }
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


@Composable
private fun NavRow(title: String, subtitle: String, value: String, enabled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (enabled) Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun MilestoneRow(m: io.github.mario2712.dropcrate.data.stats.Milestone) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(androidx.compose.material.icons.Icons.Filled.EmojiEvents, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(m.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (m.detail.isNotBlank()) Text(m.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        m.reachedAt?.let {
            Text(DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.GERMANY).format(Date(it)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Je Jahrzehnt zwei Balken: Anteil an der Bibliothek (grau) und an der Hörzeit (Akzent). */
@Composable
private fun DecadeCompare(items: List<io.github.mario2712.dropcrate.data.stats.DecadeShare>) {
    val accent = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
    val max = items.maxOf { maxOf(it.library, it.listened) }.coerceAtLeast(0.01f)
    Column(Modifier.padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
            Box(Modifier.size(10.dp).background(muted, RoundedCornerShape(2.dp)))
            Text(" Bibliothek (Titel)   ", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Box(Modifier.size(10.dp).background(accent, RoundedCornerShape(2.dp)))
            Text(" Gehört (Hörzeit)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items.forEach { d ->
            Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(d.label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(56.dp))
                Column(Modifier.weight(1f)) {
                    Box(Modifier.fillMaxWidth((d.library / max).coerceAtLeast(0.005f)).height(8.dp).background(muted, RoundedCornerShape(2.dp)))
                    Spacer(Modifier.height(2.dp))
                    Box(Modifier.fillMaxWidth((d.listened / max).coerceAtLeast(0.005f)).height(8.dp).background(accent, RoundedCornerShape(2.dp)))
                }
                Text(
                    "${(d.library * 100).roundToInt()} / ${(d.listened * 100).roundToInt()} %",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 8.dp).width(64.dp),
                )
            }
        }
    }
}

private enum class UnheardSort(val label: String) { ARTIST("Interpret"), YEAR("Jahr"), LENGTH("Länge") }

/** Alben, aus denen noch kein Titel gehört wurde – Antippen öffnet das Album, ▶ spielt es ab. */
@Composable
fun UnheardAlbumsDetail(vm: LibraryViewModel, actions: LibraryActions) {
    LaunchedEffect(Unit) { if (vm.statsInput.value == null) vm.refreshStats() }
    val input by vm.statsInput.collectAsStateWithLifecycle()
    var sort by rememberSaveable { mutableStateOf(UnheardSort.ARTIST) }
    val albums = remember(input) {
        input?.let { StatsEngine(it, ZoneId.systemDefault(), System.currentTimeMillis()).unheardAlbums() }
    }
    val sorted = remember(albums, sort) {
        albums.orEmpty().let { list ->
            when (sort) {
                UnheardSort.ARTIST -> list.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.artist.orEmpty() + "\u0000" + it.title })
                UnheardSort.YEAR -> list.sortedWith(compareByDescending<io.github.mario2712.dropcrate.data.stats.UnheardAlbum> { it.year ?: 0 }.thenBy { it.title })
                UnheardSort.LENGTH -> list.sortedByDescending { it.durationMs }
            }
        }
    }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    Column(Modifier.fillMaxSize()) {
        DetailHeader("Ungehörte Alben", subtitle = albums?.let { if (it.size == 1) "1 Album" else "${it.size} Alben" }, onBack = actions.back)
        io.github.mario2712.dropcrate.ui.library.ChipRow(UnheardSort.entries.map { it to it.label }, sort) { sort = it }
        if (albums == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return
        }
        if (sorted.isEmpty()) {
            EmptyHint("Aus jedem Album lief schon mindestens ein Titel.")
            return
        }
        LazyColumn(Modifier.fillMaxSize()) {
            itemsIndexed(sorted, key = { _, a -> a.albumId }) { _, a ->
                Row(
                    Modifier.fillMaxWidth().clickable { actions.navigate(LibDest.Album(a.albumId, a.title)) }
                        .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    io.github.mario2712.dropcrate.ui.library.CoverImage(vm.coverFile(a.coverKey), size = 52.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(a.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOfNotNull(a.artist, a.year?.toString(), songCountLabel(a.songCount), formatDuration(a.durationMs)).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    androidx.compose.material3.IconButton(onClick = {
                        scope.launch {
                            val ids = vm.songsOfAlbum(a.albumId).first().map { it.songId }
                            actions.onPlayAll(QueueSource(QueueSourceType.ALBUM, a.albumId.toString(), a.title), ids, false)
                        }
                    }) {
                        Icon(androidx.compose.material.icons.Icons.Filled.PlayArrow, contentDescription = "Album abspielen", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}
