package uy.gero.marealocal.ui

import android.app.Activity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import uy.gero.marealocal.Engine
import uy.gero.marealocal.LocalApp
import uy.gero.marealocal.PlayerState

// ---------- Panel al costado (Fold abierto) ----------

@Composable
fun NowPlayingPane(st: PlayerState, vm: LocalVm, modifier: Modifier = Modifier) {
    val t = st.current ?: return
    val cover = rememberCover(t)
    val accent = rememberCoverColor(cover, LocalApp.instance.settings.state.collectAsState().value.coverColors, MaterialTheme.colorScheme.primary)
    var tab by rememberSaveable { mutableStateOf(PTab.QUEUE) }
    Box(modifier.clip(RoundedCornerShape(28.dp))) {
        AnimatedCoverBackground(accent, intensity = 0.8f)
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val coverSize = minOf(maxWidth - 48.dp, maxHeight * 0.36f)
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { vm.paneMinimized = true }) { Icon(Icons.Default.KeyboardArrowDown, "Minimizar") }
                    Text(st.sleep ?: st.source ?: "Reproduciendo", style = MaterialTheme.typography.labelMedium, color = if (st.sleep != null) accent else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, modifier = Modifier.weight(1f))
                    IconButton(onClick = { vm.fullPlayerOpen = true }) { Icon(Icons.Default.OpenInFull, "Pantalla completa") }
                }
                Column(Modifier.padding(horizontal = 20.dp)) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        GestureCover(Modifier.size(coverSize), onNext = { Engine.next() }, onPrevious = { Engine.previous() }, onLongPress = { vm.sheetPlaylist = null; vm.sheetTrack = t }, onDoubleTap = { vm.colls.like(t) }) {
                            BreathingCover(t, st.isPlaying, Modifier.fillMaxSize())
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    TitleBlock(t, vm)
                    QualityLine(t)
                    SeekBar(st, accent)
                    Controls(st, accent, big = false)
                }
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                    listOf(PTab.QUEUE, PTab.LYRICS).forEachIndexed { i, pt ->
                        SegmentedButton(selected = tab == pt, onClick = { tab = pt }, shape = SegmentedButtonDefaults.itemShape(i, 2)) { Text(pt.label) }
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (tab == PTab.LYRICS) LyricsView(t, st, accent) else QueueView(st, vm)
                }
            }
        }
    }
}

// ---------- Fold doblado a 90° ----------

data class FoldPosture(val tabletop: Boolean = false, val book: Boolean = false, val hingeStart: Dp = 0.dp, val hingeEnd: Dp = 0.dp)

@Composable
fun rememberFoldPosture(): FoldPosture {
    val activity = LocalContext.current as? Activity ?: return FoldPosture()
    val tracker = remember(activity) { WindowInfoTracker.getOrCreate(activity).windowLayoutInfo(activity) }
    val info by tracker.collectAsState(initial = null)
    val density = LocalDensity.current
    val fold = info?.displayFeatures?.filterIsInstance<FoldingFeature>()?.firstOrNull() ?: return FoldPosture()
    if (fold.state != FoldingFeature.State.HALF_OPENED) return FoldPosture()
    val b = fold.bounds
    return with(density) {
        if (fold.orientation == FoldingFeature.Orientation.HORIZONTAL) FoldPosture(tabletop = true, hingeStart = b.top.toDp(), hingeEnd = b.bottom.toDp())
        else FoldPosture(book = true, hingeStart = b.left.toDp(), hingeEnd = b.right.toDp())
    }
}

/** Modo carpa (como una laptop): arriba la tapa, la letra o la cola; abajo los controles. */
@Composable
fun TabletopPlayer(st: PlayerState, vm: LocalVm, posture: FoldPosture) {
    val t = st.current ?: return
    val cover = rememberCover(t)
    val accent = rememberCoverColor(cover, LocalApp.instance.settings.state.collectAsState().value.coverColors, MaterialTheme.colorScheme.primary)
    var top by rememberSaveable { mutableStateOf(0) }
    val upper = remember { Animatable(0f) }
    val lower = remember { Animatable(0f) }
    val coverPop = remember { Animatable(0.82f) }
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(Unit) {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        launch { upper.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 180f)) }
        launch { delay(120); coverPop.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 260f)) }
        delay(90)
        lower.animateTo(1f, spring(dampingRatio = 0.75f, stiffness = 200f))
    }
    val density = LocalDensity.current
    Box(Modifier.fillMaxSize()) {
        AnimatedCoverBackground(accent)
        Box(
            Modifier.fillMaxWidth().height(posture.hingeEnd - posture.hingeStart + 40.dp)
                .graphicsLayer { translationY = with(density) { (posture.hingeStart - 20.dp).toPx() }; alpha = 0.55f * lower.value }
                .background(Brush.verticalGradient(listOf(Color.Transparent, accent.copy(alpha = 0.35f), Color.Transparent))),
        )
        Column(Modifier.fillMaxSize()) {
            Box(
                Modifier.fillMaxWidth().height(posture.hingeStart).windowInsetsPadding(WindowInsets.statusBars).padding(horizontal = 24.dp, vertical = 12.dp)
                    .graphicsLayer {
                        val p = upper.value
                        alpha = p.coerceIn(0f, 1f)
                        translationY = (1f - p) * with(density) { 60.dp.toPx() }
                        scaleX = 0.92f + 0.08f * p; scaleY = 0.92f + 0.08f * p
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)
                    },
            ) {
                AnimatedContent(
                    top,
                    transitionSpec = {
                        val dir = if (targetState > initialState) 1 else -1
                        (slideInHorizontally(tween(320)) { it / 4 * dir } + fadeIn(tween(260))) togetherWith (slideOutHorizontally(tween(260)) { -it / 4 * dir } + fadeOut(tween(180)))
                    },
                    label = "top",
                ) { mode ->
                    when (mode) {
                        1 -> LyricsView(t, st, accent)
                        2 -> QueueView(st, vm)
                        else -> Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                            GestureCover(
                                Modifier.fillMaxHeight().aspectRatio(1f).graphicsLayer { scaleX = coverPop.value; scaleY = coverPop.value },
                                onNext = { Engine.next() }, onPrevious = { Engine.previous() },
                                onLongPress = { vm.sheetPlaylist = null; vm.sheetTrack = t }, onDoubleTap = { vm.colls.like(t) },
                            ) { BreathingCover(t, st.isPlaying, Modifier.fillMaxSize()) }
                            Spacer(Modifier.width(28.dp))
                            Column(Modifier.weight(1f)) { TitleBlock(t, vm); Spacer(Modifier.height(8.dp)); QualityLine(t) }
                        }
                    }
                }
            }
            Spacer(Modifier.fillMaxWidth().height(posture.hingeEnd - posture.hingeStart))
            Column(
                Modifier.fillMaxWidth().weight(1f).padding(horizontal = 32.dp, vertical = 12.dp)
                    .graphicsLayer { val p = lower.value; alpha = p.coerceIn(0f, 1f); translationY = (1f - p) * with(density) { 80.dp.toPx() } },
                verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.widthIn(max = 720.dp)) {
                    Column {
                        if (top != 0) {
                            Text(t.title, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                            Text(t.artistLine, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                        SeekBar(st, accent)
                        Controls(st, accent)
                        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                            ModeBtn(Icons.Default.Album, "Portada", top == 0, accent) { top = 0 }
                            ModeBtn(Icons.Default.Lyrics, "Letra", top == 1, accent) { top = 1 }
                            ModeBtn(Icons.AutoMirrored.Filled.QueueMusic, "Cola", top == 2, accent) { top = 2 }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModeBtn(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, selected: Boolean, accent: Color, onClick: () -> Unit) {
    Row(Modifier.clip(RoundedCornerShape(50)).background(animateColorAsState(if (selected) accent.copy(alpha = 0.22f) else Color.Transparent, label = "mode").value), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onClick) { Icon(icon, label, tint = if (selected) accent else MaterialTheme.colorScheme.onSurface) }
        Text(label, color = if (selected) accent else MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(end = 16.dp))
    }
}
