package uy.gero.marealocal.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import uy.gero.marealocal.LocalApp
import uy.gero.marealocal.LocalTrack

/** Ruta de la tapa del tema (se saca del archivo la primera vez). */
@Composable
fun rememberCover(t: LocalTrack?): String? {
    val lib = LocalApp.instance.library
    // como "file://…": así Coil (tapas y color de fondo) la abre sin vueltas
    val p by produceState<String?>(t?.let { lib.coverFile(it).takeIf { f -> f.exists() }?.let { f -> android.net.Uri.fromFile(f).toString() } }, t?.albumId) {
        value = t?.let { lib.cover(it)?.let { f -> android.net.Uri.fromFile(f).toString() } }
    }
    return p
}

@Composable
fun Cover(t: LocalTrack?, modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(8.dp)) {
    val path = rememberCover(t)
    val ctx = androidx.compose.ui.platform.LocalContext.current
    Box(modifier.clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
        if (path == null) Icon(Icons.Default.MusicNote, null, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f), modifier = Modifier.size(28.dp))
        else AsyncImage(
            model = remember(path) { ImageRequest.Builder(ctx).data(path).memoryCacheKey(path).crossfade(300).build() },
            contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
fun BreathingCover(t: LocalTrack, playing: Boolean, modifier: Modifier) {
    val scale by animateFloatAsState(if (playing) 1f else 0.86f, spring(dampingRatio = 0.6f, stiffness = 220f), label = "cover")
    Box(modifier.graphicsLayer { scaleX = scale; scaleY = scale; shadowElevation = if (playing) 40f else 8f; shape = RoundedCornerShape(28.dp); clip = true }) {
        Cover(t, Modifier.fillMaxSize(), RoundedCornerShape(28.dp))
    }
}

@Composable
fun AnimatedCoverBackground(color: Color, modifier: Modifier = Modifier, intensity: Float = 1f) {
    val t = rememberInfiniteTransition(label = "bg")
    val a by t.animateFloat(0f, 1f, infiniteRepeatable(tween(14000, easing = LinearEasing), RepeatMode.Reverse), label = "a")
    val b by t.animateFloat(0f, 1f, infiniteRepeatable(tween(19000, easing = LinearEasing), RepeatMode.Reverse), label = "b")
    val bg = MaterialTheme.colorScheme.background
    Canvas(modifier.fillMaxSize().clipToBounds()) {
        drawRect(bg)
        val r = size.maxDimension * 0.75f
        val c1 = Offset(size.width * (0.15f + 0.6f * a), size.height * (0.1f + 0.3f * b))
        drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.75f * intensity), Color.Transparent), center = c1, radius = r), radius = r, center = c1)
        val c2 = Offset(size.width * (0.9f - 0.5f * b), size.height * (0.55f + 0.3f * a))
        drawCircle(Brush.radialGradient(listOf(color.darken(0.35f).copy(alpha = 0.6f * intensity), Color.Transparent), center = c2, radius = r * 0.9f), radius = r * 0.9f, center = c2)
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, bg.copy(alpha = 0.55f), bg), startY = size.height * 0.45f))
    }
}

fun Modifier.swipeHorizontal(onSwipeLeft: (() -> Unit)?, onSwipeRight: (() -> Unit)?, thresholdDp: Int = 72): Modifier = composed {
    val limit = with(LocalDensity.current) { thresholdDp.dp.toPx() }
    val left by rememberUpdatedState(onSwipeLeft)
    val right by rememberUpdatedState(onSwipeRight)
    pointerInput(Unit) {
        var dx = 0f
        detectHorizontalDragGestures(
            onDragStart = { dx = 0f },
            onDragEnd = { if (dx < -limit) left?.invoke() else if (dx > limit) right?.invoke() },
        ) { change, amount -> dx += amount; change.consume() }
    }
}

/** Portada con gestos: deslizar = otro tema, doble toque = me gusta, mantener = menú. */
@Composable
fun GestureCover(modifier: Modifier, onNext: () -> Unit, onPrevious: () -> Unit, onLongPress: () -> Unit, onDoubleTap: () -> Unit = {}, content: @Composable () -> Unit) {
    val haptics = LocalHapticFeedback.current
    val long by rememberUpdatedState(onLongPress)
    val dbl by rememberUpdatedState(onDoubleTap)
    var hearts by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    Box(
        modifier.swipeHorizontal(onSwipeLeft = onNext, onSwipeRight = onPrevious, thresholdDp = 60)
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); dbl(); hearts++ },
                    onLongPress = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); long() },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        content()
        if (hearts > 0) HeartPop(hearts)
    }
}

@Composable
private fun HeartPop(key: Int) {
    val anim = remember(key) { androidx.compose.animation.core.Animatable(0f) }
    androidx.compose.runtime.LaunchedEffect(key) { anim.snapTo(0f); anim.animateTo(1f, tween(700)) }
    val v = anim.value
    val scale = if (v < 0.3f) v / 0.3f * 1.2f else 1.2f - (v - 0.3f) * 0.3f
    val alpha = if (v < 0.7f) 1f else 1f - (v - 0.7f) / 0.3f
    Icon(androidx.compose.material.icons.Icons.Default.Favorite, null, tint = Color.White, modifier = Modifier.size(96.dp).graphicsLayer { scaleX = scale; scaleY = scale; this.alpha = alpha })
}

fun Modifier.pressScale(): Modifier = composed {
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (pressed) 0.95f else 1f, spring(dampingRatio = 0.5f, stiffness = 500f), label = "press")
    this.pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            pressed = true
            waitForUpOrCancellation(pass = PointerEventPass.Initial)
            pressed = false
        }
    }.graphicsLayer { scaleX = scale; scaleY = scale }
}

private var screenOnRequests = 0

/** Mientras se ve la letra y suena, la pantalla no se apaga sola. */
@Composable
fun KeepScreenOnWhile(active: Boolean) {
    val view = LocalView.current
    DisposableEffect(active) {
        if (active) screenOnRequests++
        view.keepScreenOn = screenOnRequests > 0
        onDispose {
            if (active) screenOnRequests = (screenOnRequests - 1).coerceAtLeast(0)
            view.keepScreenOn = screenOnRequests > 0
        }
    }
}

@Composable
fun QualityBadge(text: String, highlight: Boolean = false, warn: Boolean = false) {
    val c = when { warn -> MaterialTheme.colorScheme.error; highlight -> MaterialTheme.colorScheme.primary; else -> MaterialTheme.colorScheme.onSurfaceVariant }
    Text(
        text, style = MaterialTheme.typography.labelSmall,
        color = c,
        modifier = Modifier.clip(RoundedCornerShape(6.dp))
            .background(if (warn || highlight) c.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 7.dp, vertical = 3.dp),
    )
}
