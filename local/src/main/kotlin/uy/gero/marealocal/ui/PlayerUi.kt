package uy.gero.marealocal.ui

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import uy.gero.marealocal.BitPerfect
import uy.gero.marealocal.Engine
import uy.gero.marealocal.LocalApp
import uy.gero.marealocal.LocalTrack
import uy.gero.marealocal.Lyrics
import uy.gero.marealocal.LyricsSource
import uy.gero.marealocal.PlayerState
import uy.gero.marealocal.Repeat
import uy.gero.marealocal.fmtTime

enum class PTab(val label: String) { NOW("Ahora"), LYRICS("Letra"), QUEUE("Cola"), BOTH("Las dos") }

@Composable
fun SeekBar(st: PlayerState, accent: Color) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    val dur = st.durationSec.coerceAtLeast(1f)
    val live by Engine.position.collectAsState()
    val pos = dragging ?: live.coerceIn(0f, dur)
    Column {
        Slider(
            value = pos, valueRange = 0f..dur, onValueChange = { dragging = it },
            onValueChangeFinished = { dragging?.let { Engine.seekTo(it) }; dragging = null },
            colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent, inactiveTrackColor = Color.White.copy(alpha = 0.18f)),
        )
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
            Text(fmtTime(pos), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.weight(1f))
            Text("-" + fmtTime(dur - pos), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun Controls(st: PlayerState, accent: Color, big: Boolean = true) {
    val haptics = LocalHapticFeedback.current
    fun tick() = haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { Engine.toggleShuffle() }) { Icon(Icons.Default.Shuffle, "Aleatorio", tint = if (st.shuffle) accent else MaterialTheme.colorScheme.onSurfaceVariant) }
        IconButton(onClick = { tick(); Engine.previous() }, modifier = Modifier.size(56.dp)) { Icon(Icons.Default.SkipPrevious, "Anterior", Modifier.size(36.dp)) }
        FilledIconButton(
            onClick = { tick(); Engine.togglePlay() }, modifier = Modifier.size(if (big) 76.dp else 60.dp).pressScale(),
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.White, contentColor = Color.Black),
        ) {
            if (st.isBuffering) CircularProgressIndicator(Modifier.size(28.dp), color = Color.Black, strokeWidth = 2.dp)
            else AnimatedContent(st.isPlaying, transitionSpec = { (scaleIn(initialScale = 0.6f) + fadeIn()) togetherWith (scaleOut(targetScale = 0.6f) + fadeOut()) }, label = "pp") { playing ->
                Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, "Reproducir/Pausa", Modifier.size(if (big) 40.dp else 32.dp))
            }
        }
        IconButton(onClick = { tick(); Engine.next() }, modifier = Modifier.size(56.dp)) { Icon(Icons.Default.SkipNext, "Siguiente", Modifier.size(36.dp)) }
        IconButton(onClick = { Engine.cycleRepeat() }) {
            Icon(if (st.repeat == Repeat.ONE) Icons.Default.RepeatOne else Icons.Default.Repeat, "Repetir", tint = if (st.repeat != Repeat.OFF) accent else MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun TitleBlock(t: LocalTrack, vm: LocalVm) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(t.title, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(t.artistLine, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { vm.open(Screen.Artist(t.mainArtist)) })
            Text(t.album, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { vm.open(Screen.Album(t.albumId)) })
        }
        IconButton(onClick = { vm.addTarget = listOf(t) }) { Icon(Icons.Default.LibraryAdd, "Agregar a una playlist") }
        val cs by vm.colls.state.collectAsState()
        val liked = t.key in cs.likedSet
        IconButton(onClick = { vm.toggleLike(t) }) {
            Icon(if (liked) Icons.Default.Favorite else Icons.Default.FavoriteBorder, if (liked) "Quitar de Me gusta" else "Me gusta", tint = if (liked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
        }
        IconButton(onClick = { vm.sheetPlaylist = null; vm.sheetTrack = t }) { Icon(Icons.Default.MoreVert, "Más opciones") }
    }
}

/** Calidad real del archivo y por dónde sale el sonido. */
@Composable
fun QualityLine(t: LocalTrack) {
    val info by produceState(LocalApp.instance.library.cachedInfo(t), t.id) { value = LocalApp.instance.library.info(t) }
    val out by BitPerfect.status.collectAsState()
    val bp by BitPerfect.active.collectAsState()
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val i = info
            val codec = i?.codec ?: if (t.isFlac) "FLAC" else t.fileName.substringAfterLast('.', "").uppercase()
            QualityBadge(codec, highlight = i?.lossless == true)
            if (i?.hiRes == true) { Spacer(Modifier.width(6.dp)); QualityBadge("HI-RES", highlight = true) }
            if (i?.lossless == false) { Spacer(Modifier.width(6.dp)); QualityBadge("CON PÉRDIDA", warn = true) }
            if (i != null && i.quality.isNotBlank()) { Spacer(Modifier.width(8.dp)); Text(i.quality, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        val o by uy.gero.marealocal.OutputInfo.output.collectAsState()
        val ctx = androidx.compose.ui.platform.LocalContext.current
        val askBt = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { uy.gero.marealocal.OutputInfo.refresh() }
        // con DAC USB se ve el estado del bit-perfect; si no, por dónde sale (y el códec Bluetooth si se puede)
        val line = if (o?.kind == uy.gero.marealocal.OutputInfo.Output.Kind.USB) out?.let { (if (bp) "✓ " else "") + it } else o?.label
        line?.let {
            Text(
                it, style = MaterialTheme.typography.labelSmall,
                color = if (bp && o?.kind == uy.gero.marealocal.OutputInfo.Output.Kind.USB) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp).then(
                    if (o?.needsPermission == true && android.os.Build.VERSION.SDK_INT >= 31) Modifier.clickable { askBt.launch(android.Manifest.permission.BLUETOOTH_CONNECT) } else Modifier,
                ),
            )
        }
    }
}

// ---------- Letra ----------

@Composable
fun LyricsView(t: LocalTrack, st: PlayerState, accent: Color, modifier: Modifier = Modifier) {
    KeepScreenOnWhile(st.isPlaying)
    var lyrics by remember(t.id) { mutableStateOf<Lyrics?>(null) }
    var loading by remember(t.id) { mutableStateOf(true) }
    LaunchedEffect(t.id) { lyrics = runCatching { LyricsSource.find(t) }.getOrNull(); loading = false }
    Box(modifier.fillMaxSize()) {
        val l = lyrics
        when {
            loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
            l == null -> Text("No encontré la letra de este tema", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.align(Alignment.Center).padding(24.dp), textAlign = TextAlign.Center)
            l.synced != null -> SyncedLyrics(l)
            else -> Text(l.plain.orEmpty(), style = MaterialTheme.typography.titleMedium.copy(lineHeight = 30.sp), modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp))
        }
        l?.let { Text("Letra: ${it.source}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f), modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp)) }
    }
}

@Composable
private fun SyncedLyrics(l: Lyrics) {
    val lines = l.synced.orEmpty()
    val live by Engine.position.collectAsState()
    val posMs = (live * 1000).toLong() + 250
    val active = lines.indexOfLast { it.timeMs <= posMs }.coerceAtLeast(0)
    val state = rememberLazyListState()
    LaunchedEffect(active) { state.animateScrollToItem(active) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        LazyColumn(state = state, contentPadding = PaddingValues(top = maxHeight * 0.28f, bottom = maxHeight * 0.6f), modifier = Modifier.fillMaxSize()) {
            items(lines.size) { i ->
                val isActive = i == active
                val alpha by animateFloatAsState(if (isActive) 1f else if (i < active) 0.35f else 0.5f, label = "ly")
                val dist = kotlin.math.abs(i - active).coerceAtMost(4)
                val blurDp by animateFloatAsState(if (isActive) 0f else dist * 0.9f, tween(400), label = "blur")
                val scale by animateFloatAsState(if (isActive) 1f else 0.94f, spring(dampingRatio = 0.7f, stiffness = 300f), label = "lys")
                Text(
                    lines[i].text.ifBlank { "♪" },
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = if (isActive) FontWeight.ExtraBold else FontWeight.Bold, lineHeight = 34.sp),
                    color = Color.White.copy(alpha = alpha),
                    modifier = Modifier.fillMaxWidth()
                        .graphicsLayer { scaleX = scale; scaleY = scale; transformOrigin = TransformOrigin(0f, 0.5f) }
                        .then(if (Build.VERSION.SDK_INT >= 31 && blurDp > 0.1f) Modifier.blur(blurDp.dp) else Modifier)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { Engine.seekTo(lines[i].timeMs / 1000f) }
                        .padding(horizontal = 24.dp, vertical = 8.dp),
                )
            }
        }
    }
}

// ---------- Cola ----------

@Composable
fun QueueView(st: PlayerState, vm: LocalVm, modifier: Modifier = Modifier) {
    val upNext = st.queue
    val haptics = LocalHapticFeedback.current
    val keys = remember(upNext) { val seen = HashMap<Long, Int>(); upNext.map { t -> "${t.id}#${seen.merge(t.id, 1, Int::plus)}" } }
    val latestKeys by rememberUpdatedState(keys)
    var dragKey by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    var rowH by remember { mutableFloatStateOf(1f) }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp)) {
                Text("A continuación", style = MaterialTheme.typography.titleMedium)
                Text(listOfNotNull(st.source?.let { "Desde: $it" }, "${upNext.size} temas").joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row {
                    TextButton(onClick = { Engine.suggest(); vm.message = "Agregué temas parecidos al final" }) { Icon(Icons.Default.AutoAwesome, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Sugeridas") }
                    if (upNext.isNotEmpty()) TextButton(onClick = { Engine.clearQueue() }) { Text("Vaciar") }
                }
            }
        }
        if (upNext.isEmpty()) item { Text("No hay nada más en la cola. Tocá \"Sugeridas\" para seguir escuchando.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(20.dp)) }
        val manual = st.manualCount.coerceAtMost(upNext.size)

        @Composable
        fun androidx.compose.foundation.lazy.LazyItemScope.row(pos: Int) {
            val t = upNext[pos]
            val key = keys[pos]
            val dragging = dragKey == key
            Row(
                (if (dragging) Modifier.zIndex(2f).graphicsLayer { translationY = dragOffset; shadowElevation = 18f; scaleX = 1.02f; scaleY = 1.02f } else Modifier.animateItem())
                    .onSizeChanged { if (it.height > 0) rowH = it.height.toFloat() }
                    // derecha = que suene a continuación · izquierda = quitar
                    .swipeHorizontal(onSwipeLeft = { Engine.removeAt(pos) }, onSwipeRight = { Engine.moveToNext(pos); vm.message = "Suena a continuación" }),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(Modifier.weight(1f).clickable { Engine.jumpTo(pos) }.padding(start = 16.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Cover(t, Modifier.size(46.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(t.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(t.artistLine, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                IconButton(onClick = { Engine.removeAt(pos) }) { Icon(Icons.Default.Close, "Quitar") }
                Icon(
                    Icons.Default.DragHandle, "Mover", tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = 12.dp).size(28.dp).pointerInput(key) {
                        detectDragGestures(
                            onDragStart = { dragKey = key; dragOffset = 0f; haptics.performHapticFeedback(HapticFeedbackType.LongPress) },
                            onDragEnd = { dragKey = null; dragOffset = 0f },
                            onDragCancel = { dragKey = null; dragOffset = 0f },
                            onDrag = { change, amount ->
                                change.consume()
                                dragOffset += amount.y
                                val h = rowH.coerceAtLeast(1f)
                                var cur = latestKeys.indexOf(key)
                                while (cur >= 0 && dragOffset > h * 0.55f && cur < latestKeys.size - 1) { Engine.moveInQueue(cur, cur + 1); dragOffset -= h; cur++; haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                                while (cur > 0 && dragOffset < -h * 0.55f) { Engine.moveInQueue(cur, cur - 1); dragOffset += h; cur--; haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                            },
                        )
                    },
                )
            }
        }
        if (manual > 0) {
            item(key = "g1") { GroupLabel("En tu cola") }
            items(manual, key = { keys[it] }) { pos -> row(pos) }
            if (upNext.size > manual) item(key = "g2") { GroupLabel(st.source?.let { "Después, de: $it" } ?: "Después") }
        }
        items(upNext.size - manual, key = { keys[manual + it] }) { i -> row(manual + i) }
    }
}

@Composable
private fun GroupLabel(text: String) = Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 20.dp, top = 10.dp, bottom = 2.dp))

// ---------- Mini reproductor ----------

@Composable
fun MiniPlayer(st: PlayerState, vm: LocalVm, modifier: Modifier = Modifier, onExpand: () -> Unit = { vm.fullPlayerOpen = true }) {
    val t = st.current ?: return
    val cover = rememberCover(t)
    val accent = rememberCoverColor(cover, LocalApp.instance.settings.state.collectAsState().value.coverColors, MaterialTheme.colorScheme.primary)
    val pos by Engine.position.collectAsState()
    Box(
        modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp).clip(RoundedCornerShape(22.dp))
            .background(androidx.compose.ui.graphics.lerp(MaterialTheme.colorScheme.surfaceContainerHigh, accent, 0.22f))
            .clickable { onExpand() }
            .swipeHorizontal(onSwipeLeft = { Engine.next() }, onSwipeRight = { Engine.previous() }),
    ) {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Cover(t, Modifier.size(50.dp), RoundedCornerShape(14.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(t.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(t.artistLine, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = { Engine.togglePlay() }) { Icon(if (st.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, "Reproducir/Pausa", Modifier.size(32.dp)) }
            IconButton(onClick = { Engine.next() }) { Icon(Icons.Default.SkipNext, "Siguiente") }
        }
        LinearProgressIndicator(
            progress = { if (st.durationSec > 0) (pos / st.durationSec).coerceIn(0f, 1f) else 0f },
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 22.dp).height(2.dp),
            color = accent, trackColor = Color.Transparent, drawStopIndicator = {},
        )
    }
}

// ---------- Reproductor grande ----------

@Composable
fun FullPlayer(st: PlayerState, vm: LocalVm) {
    val t = st.current ?: run { vm.fullPlayerOpen = false; return }
    val cover = rememberCover(t)
    val accent = rememberCoverColor(cover, LocalApp.instance.settings.state.collectAsState().value.coverColors, MaterialTheme.colorScheme.primary)
    var tab by rememberSaveable { mutableStateOf(PTab.NOW) }
    var columns by rememberSaveable { mutableStateOf(false) }
    val density = LocalDensity.current
    Box(Modifier.fillMaxSize().clickable(enabled = false) {}) {
        AnimatedCoverBackground(accent)
        BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            val wide = maxWidth >= 600.dp
            LaunchedEffect(wide) { if (wide && tab == PTab.NOW) tab = PTab.LYRICS }
            Column(Modifier.fillMaxSize()) {
                // arrastrar la barra de arriba hacia abajo cierra
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp).pointerInput(Unit) {
                        var dy = 0f
                        detectVerticalDragGestures(onDragStart = { dy = 0f }, onDragEnd = { if (dy > with(density) { 80.dp.toPx() }) vm.fullPlayerOpen = false }) { _, a -> dy += a }
                    },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { vm.fullPlayerOpen = false }) { Icon(Icons.Default.KeyboardArrowDown, "Cerrar", Modifier.size(32.dp)) }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("REPRODUCIENDO", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        (st.sleep ?: st.source)?.let { Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (st.sleep != null) accent else MaterialTheme.colorScheme.onSurface) }
                    }
                    if (wide) IconButton(onClick = { columns = !columns }) { Icon(if (columns) Icons.Default.VerticalSplit else Icons.Default.ViewColumn, if (columns) "Volver a la portada" else "Letra y cola en columnas") }
                    else Spacer(Modifier.width(48.dp))
                }
                if (wide) WidePlayer(t, st, vm, accent, tab, { tab = it }, columns, { columns = it })
                else CompactPlayer(t, st, vm, accent, tab) { tab = it }
            }
        }
    }
}

@Composable
private fun WidePlayer(t: LocalTrack, st: PlayerState, vm: LocalVm, accent: Color, tab: PTab, setTab: (PTab) -> Unit, columns: Boolean, setColumns: (Boolean) -> Unit) {
    val density = LocalDensity.current
    val swipe = Modifier.pointerInput(columns) {
        var dx = 0f
        val limit = with(density) { 72.dp.toPx() }
        detectHorizontalDragGestures(onDragStart = { dx = 0f }, onDragEnd = { if (dx < -limit && !columns) setColumns(true) else if (dx > limit && columns) setColumns(false) }) { _, a -> dx += a }
    }
    val panel = Modifier.clip(RoundedCornerShape(28.dp)).background(Color.Black.copy(alpha = 0.25f))
    AnimatedContent(
        columns,
        transitionSpec = {
            if (targetState) (slideInHorizontally { it / 3 } + fadeIn()) togetherWith (slideOutHorizontally { -it / 3 } + fadeOut())
            else (slideInHorizontally { -it / 3 } + fadeIn()) togetherWith (slideOutHorizontally { it / 3 } + fadeOut())
        },
        label = "columnas",
    ) { cols ->
        if (cols) Column(Modifier.fillMaxSize().padding(16.dp)) {
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(Modifier.weight(1f).fillMaxHeight().then(panel).then(swipe)) {
                    Text("Letra", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 24.dp, top = 18.dp, bottom = 4.dp))
                    LyricsView(t, st, accent)
                }
                Column(Modifier.weight(1f).fillMaxHeight().then(panel)) { QueueView(st, vm) }
            }
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Cover(t, Modifier.size(64.dp).clickable { setColumns(false) }, RoundedCornerShape(10.dp))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(t.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(t.artistLine, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    SeekBar(st, accent)
                }
                Spacer(Modifier.width(14.dp))
                Box(Modifier.widthIn(max = 340.dp)) { Controls(st, accent, big = false) }
            }
        } else Row(Modifier.fillMaxSize().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
                GestureCover(Modifier.fillMaxWidth().widthIn(max = 520.dp).aspectRatio(1f).weight(1f, fill = false), onNext = { Engine.next() }, onPrevious = { Engine.previous() }, onLongPress = { vm.sheetPlaylist = null; vm.sheetTrack = t }, onDoubleTap = { vm.colls.like(t) }) {
                    BreathingCover(t, st.isPlaying, Modifier.fillMaxSize())
                }
                Spacer(Modifier.height(20.dp))
                TitleBlock(t, vm)
                Spacer(Modifier.height(6.dp))
                QualityLine(t)
                SeekBar(st, accent)
                Controls(st, accent)
            }
            Column(Modifier.weight(1f).fillMaxHeight().then(panel).then(swipe)) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(12.dp)) {
                    listOf(PTab.LYRICS, PTab.QUEUE, PTab.BOTH).forEachIndexed { i, pt ->
                        SegmentedButton(selected = (if (tab == PTab.NOW) PTab.LYRICS else tab) == pt, onClick = { setTab(pt) }, shape = SegmentedButtonDefaults.itemShape(i, 3)) { Text(pt.label) }
                    }
                }
                when (tab) {
                    PTab.QUEUE -> QueueView(st, vm)
                    PTab.BOTH -> Column(Modifier.fillMaxSize()) {
                        Box(Modifier.weight(0.56f).fillMaxWidth()) { LyricsView(t, st, accent) }
                        HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        Box(Modifier.weight(0.44f).fillMaxWidth()) { QueueView(st, vm) }
                    }
                    else -> LyricsView(t, st, accent)
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.CompactPlayer(t: LocalTrack, st: PlayerState, vm: LocalVm, accent: Color, tab: PTab, setTab: (PTab) -> Unit) {
    val cur = if (tab == PTab.BOTH) PTab.LYRICS else tab
    Box(Modifier.weight(1f).fillMaxWidth()) {
        AnimatedContent(cur, label = "tab") { c ->
            when (c) {
                PTab.NOW -> Box(Modifier.fillMaxSize().padding(horizontal = 24.dp), contentAlignment = Alignment.Center) {
                    GestureCover(Modifier.fillMaxWidth().aspectRatio(1f), onNext = { Engine.next() }, onPrevious = { Engine.previous() }, onLongPress = { vm.sheetPlaylist = null; vm.sheetTrack = t }, onDoubleTap = { vm.colls.like(t) }) {
                        BreathingCover(t, st.isPlaying, Modifier.fillMaxSize())
                    }
                }
                PTab.QUEUE -> QueueView(st, vm)
                else -> LyricsView(t, st, accent)
            }
        }
    }
    Column(Modifier.padding(horizontal = 24.dp)) {
        TitleBlock(t, vm)
        Spacer(Modifier.height(4.dp))
        QualityLine(t)
        SeekBar(st, accent)
        Controls(st, accent)
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            TabButton(Icons.Default.Lyrics, "Letra", cur == PTab.LYRICS, accent) { setTab(if (cur == PTab.LYRICS) PTab.NOW else PTab.LYRICS) }
            TabButton(Icons.Default.QueueMusic, "Cola", cur == PTab.QUEUE, accent) { setTab(if (cur == PTab.QUEUE) PTab.NOW else PTab.QUEUE) }
        }
    }
}

@Composable
private fun TabButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, selected: Boolean, accent: Color, onClick: () -> Unit) {
    TextButton(onClick = onClick, colors = ButtonDefaults.textButtonColors(contentColor = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant)) {
        Icon(icon, null); Spacer(Modifier.width(6.dp)); Text(label)
    }
}

// ---------- Menú de un tema (mantener apretado) ----------

@Composable
fun TrackSheet(t: LocalTrack, vm: LocalVm) {
    val st by Engine.state.collectAsState()
    ModalBottomSheet(onDismissRequest = { vm.sheetTrack = null }) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Cover(t, Modifier.size(56.dp), RoundedCornerShape(12.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(t.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(t.artistLine, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (st.current?.id == t.id) {
            Text("Temporizador", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 20.dp, top = 12.dp))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (st.sleep != null) AssistChip(onClick = { Engine.cancelSleep(); vm.sheetTrack = null }, label = { Text("Cancelar") }, leadingIcon = { Icon(Icons.Default.Close, null) })
                listOf(5, 15, 30, 45, 60, 90).forEach { m -> AssistChip(onClick = { Engine.sleepIn(m); vm.sheetTrack = null; vm.message = "Se apaga en $m min" }, label = { Text("$m min") }) }
                AssistChip(onClick = { Engine.sleepAtEndOfTrack(); vm.sheetTrack = null; vm.message = "Se apaga al terminar el tema" }, label = { Text("Al terminar el tema") })
            }
            st.sleep?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 20.dp, top = 4.dp)) }
        }
        @Composable
        fun item(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, action: () -> Unit) =
            ListItem(headlineContent = { Text(text) }, leadingContent = { Icon(icon, null) }, colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable { action(); vm.sheetTrack = null })
        val cs by vm.colls.state.collectAsState()
        val liked = t.key in cs.likedSet
        val ctx = androidx.compose.ui.platform.LocalContext.current
        item(if (liked) Icons.Default.Favorite else Icons.Default.FavoriteBorder, if (liked) "Quitar de Me gusta" else "Me gusta") { vm.toggleLike(t) }
        item(Icons.Default.LibraryAdd, "Agregar a una playlist") { vm.addTarget = listOf(t) }
        vm.sheetPlaylist?.let { pid ->
            if (pid == "liked") { if (liked) item(Icons.Default.RemoveCircleOutline, "Quitar de Me gusta") { vm.toggleLike(t) } }
            else item(Icons.Default.RemoveCircleOutline, "Quitar de esta playlist") { vm.colls.removeFrom(pid, t); vm.message = "Quitado de la playlist" }
        }
        if (st.current?.id != t.id) {
            item(Icons.Default.PlaylistPlay, "Reproducir a continuación") { Engine.playNext(t); vm.message = "Suena a continuación" }
            item(Icons.Default.AddToQueue, "Agregar a la cola") { Engine.addToQueue(t); vm.message = "Agregado a la cola" }
        }
        item(Icons.Default.Album, "Ir al álbum: ${t.album}") { vm.open(Screen.Album(t.albumId)) }
        t.artists.forEach { a -> item(Icons.Default.Person, "Ir a $a") { vm.open(Screen.Artist(a)) } }
        item(Icons.Default.Radio, "Radio de ${t.mainArtist}") { Engine.radio(t.mainArtist) }
        item(Icons.Default.Share, "Compartir") { vm.share(ctx, t) }
        Spacer(Modifier.height(24.dp))
    }
}

// ---------- Ajustes ----------

@Composable
fun SettingsSheet(vm: LocalVm) {
    val prefs = LocalApp.instance.prefs
    val store = LocalApp.instance.settings
    val set by store.state.collectAsState()
    var bitPerfect by remember { mutableStateOf(prefs.getBoolean("bitPerfect", true)) }
    val status by BitPerfect.status.collectAsState()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    ModalBottomSheet(onDismissRequest = { vm.settingsOpen = false }) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text("Ajustes", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            Text("Color", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 20.dp, top = 8.dp))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Accents.forEachIndexed { i, (name, c) ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { store.update { it.copy(accent = i) } }.padding(6.dp)) {
                        Box(Modifier.size(40.dp).clip(androidx.compose.foundation.shape.CircleShape).background(c), contentAlignment = Alignment.Center) {
                            if (set.accent == i) Icon(Icons.Default.Check, null, tint = Color.Black)
                        }
                        Text(name, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
            @Composable fun sw(title: String, sub: String?, v: Boolean, on: (Boolean) -> Unit) = ListItem(
                headlineContent = { Text(title) }, supportingContent = sub?.let { { Text(it) } },
                trailingContent = { Switch(v, on) }, colors = ListItemDefaults.colors(containerColor = Color.Transparent), modifier = Modifier.clickable { on(!v) },
            )
            sw("Negro puro", "Fondo totalmente negro (ahorra batería en la pantalla del Fold)", set.pureBlack) { v -> store.update { it.copy(pureBlack = v) } }
            sw("Colores de la tapa", "El reproductor toma el color de la portada", set.coverColors) { v -> store.update { it.copy(coverColors = v) } }
            sw("Seguir con temas parecidos", "Cuando se termina la cola, agrega temas de los mismos artistas, tus me gusta y la misma carpeta", set.autoSuggestions) { v -> store.update { it.copy(autoSuggestions = v) } }
            sw("Reproductor al costado (Fold abierto)", "Biblioteca a la izquierda y lo que suena a la derecha", set.sidePane) { v -> store.update { it.copy(sidePane = v) } }
            sw("Salida bit-perfect al DAC USB", "Android 14+: el DAC recibe el archivo sin mezclar ni cambiar la frecuencia. Mientras suena se silencian las notificaciones. Si ves cortes, apagalo.", bitPerfect) { v ->
                bitPerfect = v; prefs.edit().putBoolean("bitPerfect", v).apply(); vm.message = "Se aplica desde el próximo tema"
            }
            status?.let { Text("Ahora: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp)) }
            ListItem(
                headlineContent = { Text("Personalizar el widget") }, supportingContent = { Text("Vidrio, transparencia, colores y tamaño del texto") },
                leadingContent = { Icon(Icons.Default.Widgets, null) }, colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable { ctx.startActivity(android.content.Intent(ctx, uy.gero.marealocal.widget.WidgetConfigActivity::class.java)); vm.settingsOpen = false },
            )
            if (set.hiddenFolders.isNotEmpty()) {
                Text("Carpetas ocultas", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 20.dp, top = 8.dp))
                set.hiddenFolders.sorted().forEach { path ->
                    ListItem(
                        headlineContent = { Text(path.trimEnd('/').substringAfterLast('/')) }, supportingContent = { Text(path) },
                        trailingContent = { TextButton(onClick = { store.update { it.copy(hiddenFolders = it.hiddenFolders - path) }; vm.rescan() }) { Text("Mostrar") } },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    )
                }
            }
            ListItem(
                headlineContent = { Text("Temas repetidos") }, supportingContent = { Text("Ver cuáles están más de una vez y borrar las copias de menor calidad") },
                leadingContent = { Icon(Icons.Default.ContentCopy, null) }, colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable { vm.open(Screen.Duplicates); vm.settingsOpen = false },
            )
            ListItem(
                headlineContent = { Text("Revisar la calidad") }, supportingContent = { Text("Lista de los temas que no están sin pérdida (AAC, MP3, Dolby Atmos…), para volver a bajarlos") },
                leadingContent = { Icon(Icons.Default.GraphicEq, null) }, colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable { vm.open(Screen.Lossy); vm.settingsOpen = false },
            )
            ListItem(
                headlineContent = { Text("Volver a leer la música") }, supportingContent = { Text("Si agregaste o borraste archivos") },
                leadingContent = { Icon(Icons.Default.Refresh, null) }, colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable { vm.rescan(); vm.settingsOpen = false },
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}
