package uy.gero.marealocal

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay
import uy.gero.marealocal.ui.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val set by LocalApp.instance.settings.state.collectAsState()
            MareaTheme(accentIndex = set.accent, pureBlack = set.pureBlack) {
                // fija el color de texto e íconos para todo (también el reproductor grande, que va por encima):
                // sin esto lo que no tiene color propio salía negro sobre fondo oscuro
                Surface(color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) { Root() }
            }
        }
    }

    override fun onStop() { super.onStop(); Engine.saveState() }
}

private fun hasAudioPermission(ctx: android.content.Context): Boolean {
    val p = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    return ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED
}

@Composable
private fun Root() {
    val vm: LocalVm = viewModel()
    val ctx = LocalContext.current
    var granted by remember { mutableStateOf(hasAudioPermission(ctx)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r -> granted = hasAudioPermission(ctx) }
    LaunchedEffect(granted) { if (granted && !vm.lib.state.value.loaded) vm.rescan() }
    LaunchedEffect(Unit) {
        if (!granted) ask.launch(if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.POST_NOTIFICATIONS) else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE))
    }
    if (!granted) {
        Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Marea Local", style = MaterialTheme.typography.displaySmall)
            Spacer(Modifier.height(12.dp))
            Text("Para reproducir tus archivos necesito permiso para leer la música del teléfono.", textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(16.dp))
            Button(onClick = { ask.launch(if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.READ_MEDIA_AUDIO) else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)) }) { Text("Dar permiso") }
        }
        return
    }

    val st by Engine.state.collectAsState()
    BackHandler(enabled = vm.fullPlayerOpen || vm.stack.size > 1 || vm.sheetTrack != null || vm.addTarget != null) { vm.back() }
    val set by LocalApp.instance.settings.state.collectAsState()
    val posture = rememberFoldPosture()
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(vm.message) { vm.message?.let { snack.showSnackbar(it); delay(100); vm.message = null } }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snack) },
        contentWindowInsets = WindowInsets.safeDrawing,
    ) { pad ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(top = pad.calculateTopPadding())) {
            // Fold abierto: biblioteca a la izquierda y lo que suena al costado
            val canPane = maxWidth >= 600.dp && set.sidePane
            val wide = canPane && st.current != null && !vm.paneMinimized
            val paneW = if (posture.book) (maxWidth - posture.hingeEnd - 12.dp) else (maxWidth * 0.42f).coerceIn(330.dp, 480.dp)
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    val bottom = pad.calculateBottomPadding() + if (st.current != null && !wide) 90.dp else 16.dp
                    AnimatedContent(vm.stack.last(), transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "nav") { s ->
                        when (s) {
                            is Screen.Root -> LibraryRoot(vm, bottom)
                            is Screen.Lossy -> LossyScreen(vm, bottom)
                            is Screen.Duplicates -> DuplicatesScreen(vm, bottom)
                            else -> DetailScreen(vm, s, bottom)
                        }
                    }
                    if (!wide) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = pad.calculateBottomPadding())) {
                        MiniPlayer(st, vm, onExpand = { if (canPane) vm.paneMinimized = false else vm.fullPlayerOpen = true })
                    }
                }
                if (wide) NowPlayingPane(st, vm, Modifier.width(paneW).fillMaxHeight().padding(start = 4.dp, end = 12.dp, bottom = pad.calculateBottomPadding() + 12.dp))
            }
        }
    }
    AnimatedVisibility(posture.tabletop && st.current != null, enter = fadeIn(), exit = fadeOut()) { TabletopPlayer(st, vm, posture) }
    AnimatedVisibility(vm.fullPlayerOpen && st.current != null && !posture.tabletop, enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
        FullPlayer(st, vm)
    }
    vm.sheetTrack?.let { TrackSheet(it, vm) }
    vm.addTarget?.let { AddToPlaylistSheet(vm, it) }
    vm.newPlaylistFor?.let { NewPlaylistDialog(vm, it) }
    vm.playlistMenu?.let { PlaylistMenu(vm, it) }
    if (vm.settingsOpen) SettingsSheet(vm)
}
