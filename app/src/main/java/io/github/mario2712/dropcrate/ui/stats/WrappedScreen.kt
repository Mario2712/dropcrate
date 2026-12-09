package io.github.mario2712.dropcrate.ui.stats

import android.content.Intent
import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import io.github.mario2712.dropcrate.data.stats.StatsEngine.Companion.formatListening
import io.github.mario2712.dropcrate.data.stats.Wrapped
import io.github.mario2712.dropcrate.data.stats.WrappedData
import io.github.mario2712.dropcrate.data.stats.WrappedItem
import io.github.mario2712.dropcrate.data.stats.WrappedPeriod
import io.github.mario2712.dropcrate.ui.library.LibDest
import io.github.mario2712.dropcrate.ui.library.LibraryActions
import io.github.mario2712.dropcrate.ui.library.LibraryViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.time.Instant
import java.time.ZoneId
import java.util.Date
import java.util.Locale

private val Accent = Color(0xFF5CF2A0)

/** Einstieg oben in den Statistiken: im Dezember groß als Karte, sonst als schlichte Zeile. */
@Composable
fun WrappedEntry(onOpen: () -> Unit) {
    val today = remember { Instant.now().atZone(ZoneId.systemDefault()).toLocalDate() }
    if (today.monthValue == 12) {
        Surface(
            onClick = onOpen,
            shape = RoundedCornerShape(16.dp),
            color = Color.Transparent,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Row(
                Modifier.background(Brush.linearGradient(listOf(Color(0xFF0F5C3A), Color(0xFF1B1B3A), Color(0xFF5A1E4A))))
                    .padding(18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Dein Musikjahr ${today.year} ist da", color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                    Text("Top-Interpreten, Lieblingsalben, Hörtyp und mehr", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall)
                }
                Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = Accent)
            }
        }
    } else {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Text("Rückblick ansehen", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Jahresrückblick als Story: eine Karte nach der anderen, die letzte als teilbares Poster. */
@Composable
fun WrappedScreen(vm: LibraryViewModel, actions: LibraryActions) {
    LaunchedEffect(Unit) { if (vm.statsInput.value == null) vm.refreshStats() }
    val input by vm.statsInput.collectAsStateWithLifecycle()
    val zone = remember { ZoneId.systemDefault() }
    val periods = remember(input) { input?.let { WrappedPeriod.available(it.plays, System.currentTimeMillis(), zone) }.orEmpty() }
    var periodKey by rememberSaveable { mutableStateOf<String?>(null) }
    val period = periods.firstOrNull { it.key == periodKey } ?: periods.firstOrNull()
    val data by produceState<WrappedData?>(null, input, period) {
        value = null
        val i = input ?: return@produceState
        val p = period ?: return@produceState
        value = withContext(Dispatchers.Default) { Wrapped.compute(i, p, zone) }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        val d = data
        if (d == null || period == null) {
            CircularProgressIndicator(Modifier.align(Alignment.Center), color = Accent)
        } else {
            Story(vm, d, periods, period, onPeriod = { periodKey = it.key }, onOpenArtist = { item ->
                item.key.toLongOrNull()?.let { actions.navigate(LibDest.Person(it, item.label, io.github.mario2712.dropcrate.data.db.PersonRole.ARTIST)) }
            }, onBack = actions.back)
        }
    }
}

private class StoryCard(val colors: List<Color>, val content: @Composable BoxScope.(visible: Boolean) -> Unit)

@Composable
private fun Story(
    vm: LibraryViewModel,
    d: WrappedData,
    periods: List<WrappedPeriod>,
    period: WrappedPeriod,
    onPeriod: (WrappedPeriod) -> Unit,
    onOpenArtist: (WrappedItem) -> Unit,
    onBack: () -> Unit,
) {
    val cards = buildList {
        add(StoryCard(listOf(Color(0xFF0B3D2A), Color(0xFF050505))) { IntroCard(d, periods, period, onPeriod) })
        if (!d.isEmpty) {
            d.topArtists.firstOrNull()?.let { top -> add(StoryCard(listOf(Color(0xFF3A1250), Color(0xFF0A0A14))) { TopArtistCard(vm, d, top, it) { onOpenArtist(top) } }) }
            if (d.topSongs.isNotEmpty()) add(StoryCard(listOf(Color(0xFF103A4A), Color(0xFF050A0E))) { TopSongsCard(vm, d) })
            if (d.topAlbums.isNotEmpty()) add(StoryCard(listOf(Color(0xFF4A2A10), Color(0xFF0E0905))) { CrateCard(vm, d, it) })
            if (d.topGenres.isNotEmpty()) add(StoryCard(listOf(Color(0xFF4A1020), Color(0xFF0E0508))) { GenreCard(d, it) })
            if (d.listenerType != null) add(StoryCard(listOf(Color(0xFF101A4A), Color(0xFF05060E))) { ListenerCard(d) })
            add(StoryCard(listOf(Color(0xFF2A4A10), Color(0xFF080E05))) { StreakCard(vm, d) })
            if (d.favoriteMonth != null) add(StoryCard(listOf(Color(0xFF4A3A10), Color(0xFF0E0B05))) { MonthCard(d) })
            add(StoryCard(listOf(Color(0xFF1A1A1A), Color(0xFF050505))) { PosterCard(vm, d) })
        }
    }
    val pager = rememberPagerState { cards.size }
    val scope = rememberCoroutineScope()
    LaunchedEffect(period.key) { pager.scrollToPage(0) }

    Box(Modifier.fillMaxSize()) {
        HorizontalPager(pager, Modifier.fillMaxSize(), key = { it }) { page ->
            val card = cards[page]
            Box(
                Modifier.fillMaxSize()
                    .background(Brush.verticalGradient(card.colors))
                    .pointerInput(cards.size) {
                        detectTapGestures { pos ->
                            scope.launch {
                                if (pos.x < size.width / 3f) pager.animateScrollToPage((page - 1).coerceAtLeast(0))
                                else if (page < cards.size - 1) pager.animateScrollToPage(page + 1)
                            }
                        }
                    }
                    .padding(top = 64.dp, start = 24.dp, end = 24.dp, bottom = 24.dp),
            ) { card.content(this, pager.currentPage == page) }
        }
        // Fortschritt + Zurück
        Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                cards.indices.forEach { i ->
                    Box(
                        Modifier.weight(1f).height(3.dp).clip(RoundedCornerShape(2.dp))
                            .background(if (i <= pager.currentPage) Color.White else Color.White.copy(alpha = 0.25f)),
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Zurück", tint = Color.White) }
                Text("Rückblick ${period.label}", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

// ---------- Karten ----------

@Composable
private fun Kicker(text: String) = Text(text.uppercase(), color = Accent, style = MaterialTheme.typography.labelLarge, letterSpacing = 2.sp)

@Composable
private fun Big(text: String, size: Int = 44) =
    Text(text, color = Color.White, fontSize = size.sp, lineHeight = (size * 1.08).sp, fontWeight = FontWeight.Black)

@Composable
private fun Body(text: String) = Text(text, color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodyLarge)

private fun hours(ms: Long): String {
    val h = ms / 3_600_000.0
    return if (h >= 10) "%,d".format(Locale.GERMANY, h.toLong()) else String.format(Locale.GERMANY, "%.1f", h)
}

private fun minutes(ms: Long) = "%,d".format(Locale.GERMANY, ms / 60_000)

@Composable
private fun BoxScope.IntroCard(d: WrappedData, periods: List<WrappedPeriod>, period: WrappedPeriod, onPeriod: (WrappedPeriod) -> Unit) {
    Column(Modifier.align(Alignment.CenterStart).fillMaxWidth()) {
        Kicker("Dein Musikjahr")
        Big(period.label, 56)
        Spacer(Modifier.height(24.dp))
        if (d.isEmpty) {
            Body("Für diesen Zeitraum gibt es noch keine Wiedergaben im Protokoll.")
        } else {
            Big(minutes(d.totalMs), 64)
            Body("Minuten Musik gehört – ${"%,d".format(Locale.GERMANY, d.plays)} Wiedergaben, ${d.distinctSongs} verschiedene Titel von ${d.distinctArtists} Interpreten.")
            Spacer(Modifier.height(12.dp))
            Body("Tippe rechts für weiter, links für zurück.")
        }
        d.loggingSince?.takeIf { it > period.from }?.let {
            Spacer(Modifier.height(12.dp))
            Text(
                "Das Protokoll läuft seit ${DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.GERMANY).format(Date(it))}.",
                color = Color.White.copy(alpha = 0.55f), style = MaterialTheme.typography.bodySmall,
            )
        }
    }
    Row(Modifier.align(Alignment.BottomStart).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        periods.forEach { p ->
            FilterChip(
                selected = p.key == period.key,
                onClick = { onPeriod(p) },
                label = { Text(p.label) },
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = Color.White.copy(alpha = 0.08f), labelColor = Color.White,
                    selectedContainerColor = Accent, selectedLabelColor = Color.Black,
                ),
                border = null,
            )
        }
    }
}

@Composable
private fun Cover(vm: LibraryViewModel, key: String?, modifier: Modifier, shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(6.dp), fallback: androidx.compose.ui.graphics.vector.ImageVector = Icons.Filled.Album) {
    val file = vm.coverFile(key)
    Box(modifier.clip(shape).background(Color.White.copy(alpha = 0.1f)), contentAlignment = Alignment.Center) {
        if (file != null) AsyncImage(model = file, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        else Icon(fallback, contentDescription = null, tint = Color.White.copy(alpha = 0.6f))
    }
}

@Composable
private fun BoxScope.TopArtistCard(vm: LibraryViewModel, d: WrappedData, top: WrappedItem, visible: Boolean, onOpen: () -> Unit) {
    val scale = remember { Animatable(0.7f) }
    LaunchedEffect(visible) { if (visible) { scale.snapTo(0.7f); scale.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) } }
    Column(Modifier.align(Alignment.Center).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Kicker("Dein Top-Interpret")
        Spacer(Modifier.height(24.dp))
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(260.dp)) {
            Box(
                Modifier.fillMaxSize().graphicsLayer { scaleX = scale.value; scaleY = scale.value }
                    .background(Brush.radialGradient(listOf(Color(0xFFB24BF3).copy(alpha = 0.7f), Color.Transparent)), CircleShape),
            )
            Cover(vm, top.coverKey, Modifier.size(180.dp).border(3.dp, Color.White.copy(alpha = 0.6f), CircleShape), CircleShape, Icons.Filled.Person)
        }
        Spacer(Modifier.height(16.dp))
        Text(top.label, color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.clickable(onClick = onOpen))
        Body("${hours(top.listenedMs)} Stunden · ${top.plays} Wiedergaben")
        val share = if (d.totalMs > 0) (top.listenedMs * 100 / d.totalMs) else 0
        if (share > 0) Body("$share % deiner gesamten Hörzeit")
        Spacer(Modifier.height(20.dp))
        d.topArtists.drop(1).forEachIndexed { i, a ->
            Text("${i + 2}. ${a.label}", color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun BoxScope.TopSongsCard(vm: LibraryViewModel, d: WrappedData) {
    Column(Modifier.align(Alignment.CenterStart).fillMaxWidth()) {
        Kicker("Deine Top-Titel")
        Spacer(Modifier.height(20.dp))
        d.topSongs.forEachIndexed { i, s ->
            Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${i + 1}", color = Accent, fontSize = 28.sp, fontWeight = FontWeight.Black, modifier = Modifier.width(36.dp))
                Cover(vm, s.coverKey, Modifier.size(56.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(s.label, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(listOfNotNull(s.subtitle, "${s.plays}×").joinToString(" · "), color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** Die Lieblingsalben werden wie Platten aus einer Kiste gezogen. */
@Composable
private fun BoxScope.CrateCard(vm: LibraryViewModel, d: WrappedData, visible: Boolean) {
    val albums = d.topAlbums.take(5)
    val anims = remember(albums.size) { List(albums.size) { Animatable(0f) } }
    LaunchedEffect(visible) {
        if (visible) {
            anims.forEach { it.snapTo(0f) }
            anims.indices.reversed().forEach { i -> launch { delay((albums.size - 1 - i) * 220L); anims[i].animateTo(1f, tween(650, easing = FastOutSlowInEasing)) } }
        }
    }
    Column(Modifier.align(Alignment.Center).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Kicker("Aus deiner Plattenkiste")
        Spacer(Modifier.height(8.dp))
        Body("Deine meistgehörten Alben")
        Spacer(Modifier.height(24.dp))
        Box(Modifier.fillMaxWidth().height(300.dp), contentAlignment = Alignment.BottomCenter) {
            // Platten
            albums.forEachIndexed { i, a ->
                val n = albums.size
                val x = (i - (n - 1) / 2f) * 52f
                val lift = anims[i].value
                Cover(
                    vm, a.coverKey,
                    Modifier.offset(x = x.dp, y = (-40 - 150 * lift + i * 4).dp).size(120.dp)
                        .rotate((i - (n - 1) / 2f) * 7f * lift)
                        .border(1.dp, Color.Black.copy(alpha = 0.4f), RoundedCornerShape(4.dp)),
                    RoundedCornerShape(4.dp),
                )
            }
            // Kiste (vorne)
            Canvas(Modifier.fillMaxWidth(0.92f).height(110.dp)) {
                val w = size.width
                val h = size.height
                drawRoundRect(Color(0xFF8A5A2B), size = Size(w, h), cornerRadius = CornerRadius(14f))
                for (k in 1..2) drawLine(Color(0xFF5E3B19), Offset(0f, h * k / 3f), Offset(w, h * k / 3f), strokeWidth = 5f)
                drawRoundRect(Color(0xFF5E3B19), topLeft = Offset(w * 0.38f, h * 0.38f), size = Size(w * 0.24f, h * 0.2f), cornerRadius = CornerRadius(20f))
            }
        }
        Spacer(Modifier.height(20.dp))
        albums.forEachIndexed { i, a ->
            Text("${i + 1}. ${a.label}" + (a.subtitle?.let { " – $it" } ?: ""), color = Color.White.copy(alpha = if (i == 0) 1f else 0.75f),
                fontWeight = if (i == 0) FontWeight.Bold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun BoxScope.GenreCard(d: WrappedData, visible: Boolean) {
    val grow = remember { Animatable(0f) }
    LaunchedEffect(visible) { if (visible) { grow.snapTo(0f); grow.animateTo(1f, tween(900)) } }
    val colors = listOf(Accent, Color(0xFFFFB347), Color(0xFF6FA8FF), Color(0xFFFF6F91), Color(0xFFC39BFF))
    Column(Modifier.align(Alignment.CenterStart).fillMaxWidth()) {
        Kicker("Dein Genre-Mix")
        Spacer(Modifier.height(8.dp))
        Big(d.topGenres.first().first, 40)
        Spacer(Modifier.height(24.dp))
        d.topGenres.forEachIndexed { i, (name, share) ->
            Text("$name · ${(share * 100).toInt()} %", color = Color.White, style = MaterialTheme.typography.bodyMedium)
            Box(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 12.dp).height(14.dp).clip(RoundedCornerShape(7.dp)).background(Color.White.copy(alpha = 0.08f))) {
                Box(Modifier.fillMaxWidth((share * grow.value).coerceIn(0.01f, 1f)).fillMaxHeight().background(colors[i % colors.size]))
            }
        }
    }
}

@Composable
private fun BoxScope.ListenerCard(d: WrappedData) {
    val type = d.listenerType ?: return
    Column(Modifier.align(Alignment.CenterStart).fillMaxWidth()) {
        Kicker("Dein Hörtyp")
        Big(type.title, 48)
        Spacer(Modifier.height(8.dp))
        Body(type.description)
        d.peakHour?.let { Body("Deine Lieblingsstunde: $it–${(it + 1) % 24} Uhr.") }
        Spacer(Modifier.height(24.dp))
        val max = d.heatmap.maxOf { row -> row.max() }.coerceAtLeast(1)
        val days = listOf("Mo", "Di", "Mi", "Do", "Fr", "Sa", "So")
        d.heatmap.forEachIndexed { day, row ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(days[day], color = Color.White.copy(alpha = 0.6f), style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(24.dp))
                Canvas(Modifier.weight(1f).height(14.dp)) {
                    val cw = size.width / 24f
                    row.forEachIndexed { h, v ->
                        drawRoundRect(
                            Accent.copy(alpha = 0.06f + 0.94f * (v.toFloat() / max)),
                            topLeft = Offset(h * cw + 1f, 1f), size = Size(cw - 2f, size.height - 2f), cornerRadius = CornerRadius(3f),
                        )
                    }
                }
            }
            Spacer(Modifier.height(2.dp))
        }
        Row(Modifier.fillMaxWidth().padding(start = 24.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf("0", "6", "12", "18", "24").forEach { Text(it, color = Color.White.copy(alpha = 0.5f), style = MaterialTheme.typography.labelSmall) }
        }
    }
}

@Composable
private fun BoxScope.StreakCard(vm: LibraryViewModel, d: WrappedData) {
    Column(Modifier.align(Alignment.CenterStart).fillMaxWidth()) {
        Kicker("Dranbleiben")
        Big("${d.longestStreak}", 72)
        Body(if (d.longestStreak == 1) "Tag mit Musik am Stück – deine längste Serie." else "Tage in Folge mit Musik – deine längste Serie.")
        Spacer(Modifier.height(32.dp))
        Kicker("Neu entdeckt")
        Big("${d.newDiscoveries}", 56)
        Body("Titel hast du in diesem Zeitraum zum ersten Mal gehört.")
        d.firstDiscovery?.let { s ->
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Cover(vm, s.coverKey, Modifier.size(56.dp))
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("Größte Entdeckung", color = Accent, style = MaterialTheme.typography.labelMedium)
                    Text(s.label, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    s.subtitle?.let { Text(it, color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodySmall, maxLines = 1) }
                }
            }
        }
    }
}

@Composable
private fun BoxScope.MonthCard(d: WrappedData) {
    Column(Modifier.align(Alignment.CenterStart).fillMaxWidth()) {
        Kicker("Dein Lieblingsmonat")
        Big(d.favoriteMonth ?: "", 56)
        Spacer(Modifier.height(8.dp))
        Body("${hours(d.favoriteMonthMs)} Stunden Musik – so viel wie in keinem anderen Monat.")
    }
}

// ---------- Poster ----------

@Composable
private fun BoxScope.PosterCard(vm: LibraryViewModel, d: WrappedData) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val layer = rememberGraphicsLayer()
    Column(Modifier.align(Alignment.Center).fillMaxWidth().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(0.62f).drawWithContent {
                layer.record { this@drawWithContent.drawContent() }
                drawLayer(layer)
            },
        ) { Poster(vm, d) }
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = {
                scope.launch {
                    runCatching {
                        val bitmap = layer.toImageBitmap().asAndroidBitmap()
                        val file = withContext(Dispatchers.IO) {
                            val dir = File(context.cacheDir, "share").apply { mkdirs() }
                            File(dir, "dropcrate-rueckblick-${d.period.key}.png").also { f ->
                                f.outputStream().use { bitmap.copy(Bitmap.Config.ARGB_8888, false).compress(Bitmap.CompressFormat.PNG, 100, it) }
                            }
                        }
                        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
                        val send = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        context.startActivity(Intent.createChooser(send, "Rückblick teilen"))
                    }.onFailure { Toast.makeText(context, "Teilen fehlgeschlagen: ${it.message}", Toast.LENGTH_LONG).show() }
                }
            },
            colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.Black),
        ) {
            Icon(Icons.Filled.Share, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Als Bild teilen")
        }
    }
}

/** Helles, typografisches Poster im Magazin-Stil. */
@Composable
private fun Poster(vm: LibraryViewModel, d: WrappedData) {
    val ink = Color(0xFF151515)
    val paper = Color(0xFFF4F1EA)
    val muted = ink.copy(alpha = 0.6f)
    Column(Modifier.fillMaxSize().background(paper).padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("DROPCRATE", color = ink, fontWeight = FontWeight.Black, letterSpacing = 3.sp, style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.weight(1f))
            Text("RÜCKBLICK", color = muted, letterSpacing = 3.sp, style = MaterialTheme.typography.labelSmall)
        }
        Box(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(2.dp).background(ink))
        Text(d.period.label, color = ink, fontSize = 40.sp, lineHeight = 42.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Serif)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(minutes(d.totalMs), color = ink, fontSize = 34.sp, fontWeight = FontWeight.Black)
            Spacer(Modifier.width(6.dp))
            Text("Minuten · ${d.distinctSongs} Titel", color = muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 6.dp))
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            d.topAlbums.take(4).forEach { a -> Cover(vm, a.coverKey, Modifier.weight(1f).aspectRatio(1f), RoundedCornerShape(2.dp)) }
        }
        Row(Modifier.fillMaxWidth().weight(1f)) {
            PosterList("Interpreten", d.topArtists.map { it.label }, ink, muted, Modifier.weight(1f))
            Spacer(Modifier.width(12.dp))
            PosterList("Titel", d.topSongs.map { it.label }, ink, muted, Modifier.weight(1f))
        }
        Box(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(1.dp).background(ink))
        Row {
            PosterFact("Genre", d.topGenres.firstOrNull()?.first ?: "–", ink, muted, Modifier.weight(1f))
            PosterFact("Hörtyp", d.listenerType?.title ?: "–", ink, muted, Modifier.weight(1f))
            PosterFact("Serie", "${d.longestStreak} Tage", ink, muted, Modifier.weight(1f))
        }
    }
}

@Composable
private fun PosterList(title: String, items: List<String>, ink: Color, muted: Color, modifier: Modifier) {
    Column(modifier) {
        Text(title.uppercase(), color = muted, letterSpacing = 2.sp, style = MaterialTheme.typography.labelSmall)
        items.take(5).forEachIndexed { i, s ->
            Text("${i + 1}  $s", color = ink, style = MaterialTheme.typography.bodySmall, fontWeight = if (i == 0) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun PosterFact(label: String, value: String, ink: Color, muted: Color, modifier: Modifier) {
    Column(modifier) {
        Text(label.uppercase(), color = muted, letterSpacing = 2.sp, style = MaterialTheme.typography.labelSmall)
        Text(value, color = ink, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
