package uy.gero.marealocal.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import uy.gero.marealocal.Engine
import uy.gero.marealocal.LocalApp
import uy.gero.marealocal.LocalPlaylist
import uy.gero.marealocal.LocalTrack
import uy.gero.marealocal.fmtTime
import uy.gero.marealocal.totalDuration

/** Fila de tema. Deslizar: derecha = a continuación, izquierda = a la cola. Mantener = menú. */
@Composable
fun TrackRow(t: LocalTrack, current: Boolean, onClick: () -> Unit, onMore: () -> Unit, vm: LocalVm? = null, showCover: Boolean = true, number: Int? = null) {
    val row = @Composable {
        Row(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).combinedClickable(onClick = onClick, onLongClick = onMore).padding(start = 16.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (number != null) Text("$number", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(32.dp))
            else if (showCover) { Cover(t, Modifier.size(50.dp)); Spacer(Modifier.width(14.dp)) }
            Column(Modifier.weight(1f)) {
                Text(t.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                Text("${t.artistLine} · ${t.album}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (vm != null && t.key in vm.colls.state.collectAsState().value.likedSet) Icon(Icons.Default.Favorite, "Me gusta", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(end = 6.dp).size(16.dp))
            Text(fmtTime(t.durationSec.toFloat()), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            IconButton(onClick = onMore) { Icon(Icons.Default.MoreVert, "Más", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
    if (vm == null) { row(); return }
    SwipeableTrack(
        onPlayNext = { Engine.playNext(t); vm.message = "Suena a continuación" },
        onAddToQueue = { Engine.addToQueue(t); vm.message = "Agregado a la cola" },
    ) { row() }
}

@Composable
fun SwipeableTrack(onPlayNext: () -> Unit, onAddToQueue: () -> Unit, content: @Composable () -> Unit) {
    Box {
        Row(
            Modifier.matchParentSize().background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)).padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Filled.QueueMusic, null, tint = MaterialTheme.colorScheme.primary)
                Text("  A continuación", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("A la cola  ", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                Icon(Icons.AutoMirrored.Filled.PlaylistAdd, null, tint = MaterialTheme.colorScheme.primary)
            }
        }
        Box(Modifier.swipeHorizontal(onSwipeLeft = onAddToQueue, onSwipeRight = onPlayNext)) { content() }
    }
}

@Composable
private fun PlayButtons(onPlay: () -> Unit, onShuffle: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(onClick = onPlay, modifier = Modifier.weight(1f).pressScale()) { Icon(Icons.Default.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text("Reproducir") }
        FilledTonalButton(onClick = onShuffle, modifier = Modifier.weight(1f).pressScale()) { Icon(Icons.Default.Shuffle, null); Spacer(Modifier.width(6.dp)); Text("Mezclar") }
    }
}

/** Tapa de "Me gusta": degradé con un corazón. */
@Composable
fun LikedArt(modifier: Modifier, shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(12.dp)) {
    val a = MaterialTheme.colorScheme.primary
    Box(modifier.clip(shape).background(Brush.linearGradient(listOf(a.darken(0.45f), a))), contentAlignment = Alignment.Center) {
        Icon(Icons.Default.Favorite, null, tint = Color.White, modifier = Modifier.fillMaxSize(0.42f))
    }
}

/** Tapa de una playlist: la del primer tema, o un ícono si está vacía. */
@Composable
fun PlaylistArt(p: LocalPlaylist, modifier: Modifier, shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(12.dp)) {
    val first = p.keys.firstNotNullOfOrNull { LocalApp.instance.library.byKey(it) }
    if (first != null) Cover(first, modifier, shape)
    else Box(modifier.clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
        Icon(Icons.AutoMirrored.Filled.QueueMusic, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Card(title: String, subtitle: String?, onClick: () -> Unit, onLongClick: (() -> Unit)? = null, pinned: Boolean = false, art: @Composable (Modifier) -> Unit) {
    Column(Modifier.width(140.dp).clip(RoundedCornerShape(12.dp)).combinedClickable(onClick = onClick, onLongClick = onLongClick).padding(4.dp)) {
        Box { art(Modifier.size(132.dp)); if (pinned) Icon(Icons.Default.PushPin, "Anclada", tint = Color.White, modifier = Modifier.padding(6.dp).size(16.dp)) }
        Text(title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
        subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

@Composable
private fun Section(title: String, action: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 18.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        action?.invoke()
    }
}

@Composable
fun LibraryRoot(vm: LocalVm, bottomPad: Dp) {
    val snap by vm.lib.state.collectAsState()
    val st by Engine.state.collectAsState()
    val cs by vm.colls.state.collectAsState()
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Mi música", style = MaterialTheme.typography.displaySmall)
                Text(
                    if (!snap.loaded) "Leyendo tu música…" else "${snap.tracks.size} temas · ${totalDuration(snap.tracks)}",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (snap.ghosts > 0) Text("Ignoré ${snap.ghosts} archivos borrados que Android seguía listando", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f))
            }
            IconButton(onClick = { vm.settingsOpen = true }) { Icon(Icons.Default.Settings, "Ajustes") }
        }
        OutlinedTextField(
            value = vm.query, onValueChange = { vm.query = it; if (it.isNotBlank() && (vm.tab == LibTab.INICIO || vm.tab == LibTab.PLAYLISTS)) vm.tab = LibTab.TEMAS },
            placeholder = { Text("Buscar tema, artista o álbum") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            trailingIcon = { if (vm.query.isNotEmpty()) IconButton(onClick = { vm.query = "" }) { Icon(Icons.Default.Close, "Borrar") } },
            singleLine = true, shape = RoundedCornerShape(28.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        )
        SecondaryScrollableTabRow(selectedTabIndex = vm.tab.ordinal, edgePadding = 12.dp, containerColor = Color.Transparent) {
            LibTab.entries.forEach { t -> Tab(selected = vm.tab == t, onClick = { vm.tab = t }, text = { Text(t.label) }) }
        }
        if (!snap.loaded) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }; return@Column }
        if (snap.tracks.isEmpty()) {
            Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Text("No encontré música en el teléfono", style = MaterialTheme.typography.titleMedium)
                Text("Copiá tus FLAC a la carpeta Música (o cualquier carpeta del celu) y tocá Actualizar.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { vm.rescan() }) { Text("Actualizar") }
            }
            return@Column
        }
        val q = vm.query
        when (vm.tab) {
            LibTab.INICIO -> HomeTab(vm, bottomPad)
            LibTab.PLAYLISTS -> PlaylistsTab(vm, bottomPad)
            LibTab.TEMAS -> {
                val list = remember(snap.tracks, q, vm.sort) { vm.sorted(snap.tracks.filter { it.matches(q) }) }
                var sortMenu by remember { mutableStateOf(false) }
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPad)) {
                    item {
                        PlayButtons({ Engine.play(list, 0, false, "Mi música") }, { Engine.play(list, -1, true, "Mi música") })
                        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("${list.size} temas", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 12.dp).weight(1f))
                            Box {
                                TextButton(onClick = { sortMenu = true }) { Icon(Icons.AutoMirrored.Filled.Sort, null); Spacer(Modifier.width(6.dp)); Text(vm.sort.label) }
                                DropdownMenu(sortMenu, { sortMenu = false }) {
                                    Sort.entries.forEach { s -> DropdownMenuItem(text = { Text(s.label) }, onClick = { vm.changeSort(s); sortMenu = false }) }
                                }
                            }
                        }
                    }
                    itemsIndexed(list, key = { _, t -> t.id }) { i, t ->
                        TrackRow(t, st.current?.id == t.id, onClick = { Engine.play(list, i, st.shuffle, if (q.isBlank()) "Mi música" else "Búsqueda: $q") }, onMore = { vm.sheetPlaylist = null; vm.sheetTrack = t }, vm = vm)
                    }
                }
            }
            LibTab.ARTISTAS -> {
                val list = remember(snap.artists, q) { snap.artists.filter { q.isBlank() || norm(it.name).contains(norm(q)) } }
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPad)) {
                    items(list, key = { it.name }) { a ->
                        Row(Modifier.fillMaxWidth().clickable { vm.open(Screen.Artist(a.name)) }.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Cover(a.tracks.first(), Modifier.size(54.dp), CircleShape)
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(a.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${a.tracks.size} temas", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            LibTab.ALBUMES -> {
                val list = remember(snap.albums, q) { snap.albums.filter { q.isBlank() || norm(it.title + " " + it.artist).contains(norm(q)) } }
                LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = bottomPad), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(list, key = { it.id }) { a ->
                        Column(Modifier.clip(RoundedCornerShape(12.dp)).clickable { vm.open(Screen.Album(a.id)) }.padding(4.dp)) {
                            Cover(a.tracks.first(), Modifier.fillMaxWidth().aspectRatio(1f), RoundedCornerShape(12.dp))
                            Text(a.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                            Text(a.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            LibTab.CARPETAS -> {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPad)) {
                    items(snap.folders, key = { it.path }) { f ->
                        Row(Modifier.fillMaxWidth().clickable { vm.open(Screen.Folder(f.path)) }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(50.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) { Icon(Icons.Default.Folder, null, tint = MaterialTheme.colorScheme.primary) }
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(f.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${f.tracks.size} temas · ${f.path}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            IconButton(onClick = {
                                LocalApp.instance.settings.update { it.copy(hiddenFolders = it.hiddenFolders + f.path) }
                                vm.message = "\"${f.name}\" oculta. La podés volver a mostrar en Ajustes."
                                vm.rescan()
                            }) { Icon(Icons.Default.VisibilityOff, "Ocultar esta carpeta", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeTab(vm: LocalVm, bottomPad: Dp) {
    val snap by vm.lib.state.collectAsState()
    val cs by vm.colls.state.collectAsState()
    val recent = remember(cs.recent, snap) { cs.recent.mapNotNull { vm.lib.byKey(it) }.take(15) }
    val pinned = remember(cs) { cs.playlists.filter { it.pinned } }
    val rediscover = remember(snap) { snap.albums.filter { it.tracks.size > 2 }.shuffled().take(12) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPad)) {
        item { PlayButtons({ Engine.play(snap.tracks, 0, false, "Mi música") }, { Engine.play(snap.tracks, -1, true, "Mi música") }) }
        if (snap.extraCopies > 0) item {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)).clickable { vm.open(Screen.Duplicates) }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.ContentCopy, null, tint = MaterialTheme.colorScheme.error)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("${snap.duplicates.size} temas repetidos", style = MaterialTheme.typography.titleSmall)
                    Text("Tocá para ver cuál se queda y borrar las ${snap.extraCopies} copias de menor calidad", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(Icons.Default.ChevronRight, null)
            }
        }
        if (cs.likedPinned || pinned.isNotEmpty()) item {
            Section("Ancladas")
            LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (cs.likedPinned) item { Card("Me gusta", "${cs.liked.size} temas", { vm.open(Screen.Liked) }, { vm.colls.toggleLikedPin() }, pinned = true) { LikedArt(it) } }
                items(pinned, key = { it.id }) { p -> Card(p.name, "${p.keys.size} temas", { vm.open(Screen.Playlist(p.id)) }, { vm.playlistMenu = p.id }, pinned = true) { PlaylistArt(p, it) } }
            }
        }
        if (recent.isNotEmpty()) item {
            Section("Escuchado hace poco")
            LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(recent, key = { it.id }) { t -> Card(t.title, t.artistLine, { Engine.play(recent, recent.indexOf(t), false, "Escuchado hace poco") }, { vm.sheetPlaylist = null; vm.sheetTrack = t }) { Cover(t, it, RoundedCornerShape(12.dp)) } }
            }
        }
        if (rediscover.isNotEmpty()) item {
            Section("Para volver a escuchar")
            LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(rediscover, key = { it.id }) { a -> Card(a.title, a.artist, { vm.open(Screen.Album(a.id)) }) { Cover(a.tracks.first(), it, RoundedCornerShape(12.dp)) } }
            }
        }
        if (snap.artists.isNotEmpty()) item {
            val top = remember(snap) { snap.artists.sortedByDescending { it.tracks.size }.take(12) }
            Section("Tus artistas")
            LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(top, key = { it.name }) { a -> Card(a.name, "${a.tracks.size} temas", { vm.open(Screen.Artist(a.name)) }) { Cover(a.tracks.first(), it, CircleShape) } }
            }
        }
    }
}

@Composable
private fun PlaylistsTab(vm: LocalVm, bottomPad: Dp) {
    val cs by vm.colls.state.collectAsState()
    val list = remember(cs) { cs.playlists.sortedWith(compareByDescending<LocalPlaylist> { it.pinned }.thenByDescending { it.updated }) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPad)) {
        item {
            ListItem(
                headlineContent = { Text("Nueva playlist") }, leadingContent = { Box(Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) { Icon(Icons.Default.Add, null) } },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent), modifier = Modifier.clickable { vm.newPlaylistFor = emptyList() },
            )
            ListItem(
                headlineContent = { Text("Me gusta") }, supportingContent = { Text("${cs.liked.size} temas") },
                leadingContent = { LikedArt(Modifier.size(56.dp)) },
                trailingContent = { IconButton(onClick = { vm.colls.toggleLikedPin() }) { Icon(if (cs.likedPinned) Icons.Default.PushPin else Icons.Outlined.PushPin, if (cs.likedPinned) "Desanclar" else "Anclar", tint = if (cs.likedPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) } },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent), modifier = Modifier.clickable { vm.open(Screen.Liked) },
            )
        }
        items(list, key = { it.id }) { p ->
            ListItem(
                headlineContent = { Text(p.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }, supportingContent = { Text("${p.keys.size} temas") },
                leadingContent = { PlaylistArt(p, Modifier.size(56.dp)) },
                trailingContent = {
                    Row {
                        IconButton(onClick = { vm.colls.togglePin(p.id) }) { Icon(if (p.pinned) Icons.Default.PushPin else Icons.Outlined.PushPin, if (p.pinned) "Desanclar" else "Anclar", tint = if (p.pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) }
                        IconButton(onClick = { vm.playlistMenu = p.id }) { Icon(Icons.Default.MoreVert, "Opciones") }
                    }
                },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.combinedClickable(onClick = { vm.open(Screen.Playlist(p.id)) }, onLongClick = { vm.playlistMenu = p.id }),
            )
        }
        if (list.isEmpty()) item { Text("Creá una playlist acá, o desde el menú de cualquier tema (mantenelo apretado → Agregar a una playlist).", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(20.dp)) }
    }
}

/** Álbum, artista, carpeta, playlist o Me gusta: tapa grande, botones, buscador y la lista. */
@Composable
fun DetailScreen(vm: LocalVm, screen: Screen, bottomPad: Dp) {
    val snap by vm.lib.state.collectAsState()
    val st by Engine.state.collectAsState()
    val cs by vm.colls.state.collectAsState()
    val d = remember(screen, snap, cs) {
        when (screen) {
            is Screen.Album -> snap.albums.firstOrNull { it.id == screen.id }?.let { Detail(it.title, it.artist, it.tracks, numbered = true) }
            is Screen.Artist -> snap.artists.firstOrNull { it.name == screen.name }?.let { Detail(it.name, "Artista", it.tracks) }
            is Screen.Folder -> snap.folders.firstOrNull { it.path == screen.path }?.let { Detail(it.name, it.path, it.tracks) }
            is Screen.Playlist -> cs.playlists.firstOrNull { it.id == screen.id }?.let { p -> Detail(p.name, "Playlist", p.keys.mapNotNull { vm.lib.byKey(it) }, playlist = p) }
            Screen.Lossy, Screen.Duplicates -> null
            Screen.Liked -> Detail("Me gusta", "Playlist", cs.liked.mapNotNull { vm.lib.byKey(it) }, liked = true)
            Screen.Root -> null
        } ?: Detail("", "", emptyList())
    }
    var filter by remember(screen) { mutableStateOf("") }
    val shown = remember(d.tracks, filter) { d.tracks.filter { it.matches(filter) } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPad)) {
        item {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp, start = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { vm.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") }
                Spacer(Modifier.weight(1f))
                d.playlist?.let { p ->
                    IconButton(onClick = { vm.colls.togglePin(p.id) }) { Icon(if (p.pinned) Icons.Default.PushPin else Icons.Outlined.PushPin, if (p.pinned) "Desanclar" else "Anclar", tint = if (p.pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface) }
                    IconButton(onClick = { vm.playlistMenu = p.id }) { Icon(Icons.Default.MoreVert, "Opciones") }
                }
                if (d.liked) IconButton(onClick = { vm.colls.toggleLikedPin() }) { Icon(if (cs.likedPinned) Icons.Default.PushPin else Icons.Outlined.PushPin, "Anclar", tint = if (cs.likedPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface) }
                if (screen is Screen.Artist) TextButton(onClick = { Engine.radio(screen.name) }) { Icon(Icons.Default.Radio, null); Spacer(Modifier.width(6.dp)); Text("Radio") }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                val art = Modifier.size(132.dp)
                when {
                    d.liked -> LikedArt(art, RoundedCornerShape(16.dp))
                    d.playlist != null -> PlaylistArt(d.playlist, art, RoundedCornerShape(16.dp))
                    else -> Cover(d.tracks.firstOrNull(), art, if (screen is Screen.Artist) CircleShape else RoundedCornerShape(16.dp))
                }
                Spacer(Modifier.width(18.dp))
                Column(Modifier.weight(1f)) {
                    Text(d.title, style = MaterialTheme.typography.headlineSmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Text(d.subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        modifier = if (screen is Screen.Album) Modifier.clickable { vm.open(Screen.Artist(d.subtitle)) } else Modifier)
                    Text("${d.tracks.size} temas · ${totalDuration(d.tracks)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            PlayButtons({ Engine.play(d.tracks, 0, false, d.title) }, { Engine.play(d.tracks, -1, true, d.title) })
            if (d.tracks.size > 15) OutlinedTextField(
                value = filter, onValueChange = { filter = it }, placeholder = { Text("Buscar en ${d.title}") }, singleLine = true,
                leadingIcon = { Icon(Icons.Default.Search, null) }, shape = RoundedCornerShape(28.dp),
                trailingIcon = { if (filter.isNotEmpty()) IconButton(onClick = { filter = "" }) { Icon(Icons.Default.Close, "Borrar") } },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            )
            if (d.tracks.isEmpty() && (d.playlist != null || d.liked)) Text(
                if (d.liked) "Todavía no marcaste temas con Me gusta. Tocá el corazón en el reproductor o hacé doble toque en la tapa." else "Playlist vacía. Agregá temas desde el menú de cualquier tema.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(20.dp),
            )
        }
        if (screen is Screen.Artist && filter.isBlank()) {
            val albums = snap.artists.firstOrNull { it.name == screen.name }?.albums.orEmpty().filter { it.tracks.size > 1 }
            if (albums.isNotEmpty()) item {
                Text("Álbumes", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 20.dp, top = 8.dp, bottom = 6.dp))
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(albums, key = { it.id }) { a ->
                        Column(Modifier.width(130.dp).clip(RoundedCornerShape(12.dp)).clickable { vm.open(Screen.Album(a.id)) }) {
                            Cover(a.tracks.first(), Modifier.size(130.dp), RoundedCornerShape(12.dp))
                            Text(a.title, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }
                Text("Temas", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 20.dp, top = 14.dp, bottom = 4.dp))
            }
        }
        itemsIndexed(shown, key = { _, t -> t.id }) { i, t ->
            TrackRow(
                t, st.current?.id == t.id,
                onClick = { Engine.play(shown, i, st.shuffle, d.title) },
                onMore = { vm.sheetPlaylist = d.playlist?.id ?: if (d.liked) "liked" else null; vm.sheetTrack = t },
                vm = vm, showCover = !d.numbered, number = if (d.numbered) t.trackNo.takeIf { it > 0 } ?: (i + 1) else null,
            )
        }
    }
}

private data class Detail(val title: String, val subtitle: String, val tracks: List<LocalTrack>, val numbered: Boolean = false, val playlist: LocalPlaylist? = null, val liked: Boolean = false)

// ---------- Hojas de playlists ----------

/** Elegir a qué playlist agregar: primero las ancladas y las que usaste hace poco. */
@Composable
fun AddToPlaylistSheet(vm: LocalVm, tracks: List<LocalTrack>) {
    val cs by vm.colls.state.collectAsState()
    val list = remember(cs) { cs.playlists.sortedWith(compareByDescending<LocalPlaylist> { it.pinned }.thenByDescending { it.updated }) }
    ModalBottomSheet(onDismissRequest = { vm.addTarget = null }) {
        Text(if (tracks.size == 1) "Agregar \"${tracks[0].title}\" a…" else "Agregar ${tracks.size} temas a…", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp), maxLines = 2, overflow = TextOverflow.Ellipsis)
        LazyColumn(Modifier.heightIn(max = 520.dp)) {
            item {
                ListItem(headlineContent = { Text("Nueva playlist") }, leadingContent = { Icon(Icons.Default.Add, null) }, colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable { vm.addTarget = null; vm.newPlaylistFor = tracks })
            }
            items(list, key = { it.id }) { p ->
                ListItem(
                    headlineContent = { Text(p.name) }, supportingContent = { Text("${p.keys.size} temas") },
                    leadingContent = { PlaylistArt(p, Modifier.size(48.dp), RoundedCornerShape(10.dp)) },
                    trailingContent = { if (p.pinned) Icon(Icons.Default.PushPin, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp)) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable { vm.addToPlaylist(p.id, tracks); vm.addTarget = null },
                )
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
fun NewPlaylistDialog(vm: LocalVm, tracks: List<LocalTrack>) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { vm.newPlaylistFor = null },
        title = { Text("Nueva playlist") },
        text = { OutlinedTextField(name, { name = it }, singleLine = true, placeholder = { Text("Nombre") }) },
        confirmButton = {
            TextButton(onClick = {
                val p = vm.colls.createPlaylist(name, tracks)
                vm.message = if (tracks.isEmpty()) "Playlist \"${p.name}\" creada" else "Agregado a ${p.name}"
                vm.newPlaylistFor = null
            }) { Text("Crear") }
        },
        dismissButton = { TextButton(onClick = { vm.newPlaylistFor = null }) { Text("Cancelar") } },
    )
}

@Composable
fun PlaylistMenu(vm: LocalVm, id: String) {
    val cs by vm.colls.state.collectAsState()
    val p = cs.playlists.firstOrNull { it.id == id } ?: run { vm.playlistMenu = null; return }
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf(p.name) }
    when {
        renaming -> AlertDialog(
            onDismissRequest = { vm.playlistMenu = null }, title = { Text("Renombrar") },
            text = { OutlinedTextField(name, { name = it }, singleLine = true) },
            confirmButton = { TextButton(onClick = { vm.colls.rename(id, name); vm.playlistMenu = null }) { Text("Guardar") } },
            dismissButton = { TextButton(onClick = { vm.playlistMenu = null }) { Text("Cancelar") } },
        )
        deleting -> AlertDialog(
            onDismissRequest = { vm.playlistMenu = null }, title = { Text("¿Borrar \"${p.name}\"?") },
            text = { Text("Se borra la playlist, no los archivos.") },
            confirmButton = { TextButton(onClick = { vm.colls.delete(id); vm.playlistMenu = null; if (vm.stack.lastOrNull() == Screen.Playlist(id)) vm.back() }) { Text("Borrar") } },
            dismissButton = { TextButton(onClick = { vm.playlistMenu = null }) { Text("Cancelar") } },
        )
        else -> ModalBottomSheet(onDismissRequest = { vm.playlistMenu = null }) {
            Text(p.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            @Composable fun opt(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, f: () -> Unit) =
                ListItem(headlineContent = { Text(text) }, leadingContent = { Icon(icon, null) }, colors = ListItemDefaults.colors(containerColor = Color.Transparent), modifier = Modifier.clickable(onClick = f))
            val tracks = p.keys.mapNotNull { vm.lib.byKey(it) }
            opt(Icons.Default.PushPin, if (p.pinned) "Desanclar" else "Anclar arriba de todo") { vm.colls.togglePin(id); vm.playlistMenu = null }
            opt(Icons.AutoMirrored.Filled.QueueMusic, "Reproducir a continuación") { Engine.playNext(tracks); vm.message = "Suena a continuación"; vm.playlistMenu = null }
            opt(Icons.AutoMirrored.Filled.PlaylistAdd, "Agregar a la cola") { Engine.addToQueue(tracks); vm.message = "Agregado a la cola"; vm.playlistMenu = null }
            opt(Icons.Default.Edit, "Renombrar") { renaming = true }
            opt(Icons.Default.Delete, "Borrar playlist") { deleting = true }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** Temas que no están sin pérdida: AAC, MP3, Dolby Atmos… con su calidad, para saber cuáles volver a bajar. */
@Composable
fun LossyScreen(vm: LocalVm, bottomPad: Dp) {
    val st by Engine.state.collectAsState()
    var progress by remember { mutableStateOf(0 to 0) }
    var result by remember { mutableStateOf<List<Pair<LocalTrack, uy.gero.marealocal.FileInfo>>?>(null) }
    LaunchedEffect(Unit) { result = vm.lib.lossy { i, n -> progress = i to n } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPad)) {
        item {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp, start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { vm.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") }
            }
            Text("Calidad", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(horizontal = 20.dp))
            val r = result
            Text(
                when {
                    r == null -> "Revisando ${progress.first} de ${progress.second} archivos que no son FLAC…"
                    r.isEmpty() -> "Todo tu música está sin pérdida (FLAC o ALAC)."
                    else -> "${r.size} temas con pérdida. El resto está en FLAC o ALAC."
                },
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
            )
            if (r == null) LinearProgressIndicator(progress = { if (progress.second > 0) progress.first / progress.second.toFloat() else 0f }, modifier = Modifier.fillMaxWidth().padding(20.dp))
            if (!r.isNullOrEmpty()) {
                val counts = r.groupingBy { it.second.codec }.eachCount().entries.sortedByDescending { it.value }.joinToString(" · ") { "${it.key}: ${it.value}" }
                Text(counts, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 20.dp))
                PlayButtons({ Engine.play(r.map { it.first }, 0, false, "Temas con pérdida") }, { Engine.play(r.map { it.first }, -1, true, "Temas con pérdida") })
            }
        }
        result?.let { r ->
            itemsIndexed(r, key = { _, p -> p.first.id }) { i, (t, inf) ->
                Row(
                    Modifier.fillMaxWidth().combinedClickable(onClick = { Engine.play(r.map { it.first }, i, false, "Temas con pérdida") }, onLongClick = { vm.sheetPlaylist = null; vm.sheetTrack = t })
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Cover(t, Modifier.size(50.dp)); Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(t.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (st.current?.id == t.id) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                        Text("${t.artistLine} · ${t.fileName}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        QualityBadge(inf.codec, warn = inf.lossless == false)
                        if (inf.quality.isNotBlank()) Text(inf.quality, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

/** Temas repetidos: cuál se queda (el de mejor calidad) y cuáles se borran, con un botón para borrarlas todas. */
@Composable
fun DuplicatesScreen(vm: LocalVm, bottomPad: Dp) {
    val snap by vm.lib.state.collectAsState()
    val groups = snap.duplicates
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var pending by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    val launcher = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult()) { r ->
        if (r.resultCode == android.app.Activity.RESULT_OK) {
            vm.colls.replaceKeys(pending)
            vm.message = "Listo: borré las copias de menor calidad"
            vm.rescan()
        } else vm.message = "No se borró nada"
        pending = emptyMap()
    }
    fun deleteAll() {
        val extras = groups.flatMap { g -> g.extras.map { it to g.keep } }
        if (extras.isEmpty()) return
        if (android.os.Build.VERSION.SDK_INT < 30) { vm.message = "Tu Android no deja borrar desde la app: borralos con Mis archivos"; return }
        pending = extras.associate { (e, k) -> e.key to k.key }
        val req = android.provider.MediaStore.createDeleteRequest(ctx.contentResolver, extras.map { it.first.uri })
        launcher.launch(androidx.activity.result.IntentSenderRequest.Builder(req.intentSender).build())
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPad)) {
        item {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp, start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { vm.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") }
            }
            Text("Repetidos", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(horizontal = 20.dp))
            if (groups.isEmpty()) Text("No tenés temas repetidos.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(20.dp))
            else {
                val mb = groups.sumOf { g -> g.extras.sumOf { it.size } } / (1024 * 1024)
                Text(
                    "${groups.size} temas están más de una vez. Se queda el de mejor calidad (el FLAC, o el de más kbps) y se borran las otras ${snap.extraCopies} copias ($mb MB). Lo que tenías en Me gusta o en playlists pasa a la copia que queda. Android te va a pedir confirmar.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
                Button(onClick = { deleteAll() }, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Icon(Icons.Default.Delete, null); Spacer(Modifier.width(8.dp)); Text("Borrar las ${snap.extraCopies} copias de menor calidad")
                }
            }
        }
        items(groups, key = { it.keep.id }) { g ->
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Cover(g.keep, Modifier.size(44.dp)); Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(g.keep.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(g.keep.artistLine, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                CopyLine(vm, g.keep, keep = true)
                g.extras.forEach { CopyLine(vm, it, keep = false) }
            }
        }
    }
}

@Composable
private fun CopyLine(vm: LocalVm, t: LocalTrack, keep: Boolean) {
    val ext = t.fileName.substringAfterLast('.', "").uppercase()
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        QualityBadge(if (keep) "SE QUEDA" else "SE BORRA", highlight = keep, warn = !keep)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text("$ext · ${vm.lib.kbps(t)} kbps · ${t.size / (1024 * 1024)} MB", style = MaterialTheme.typography.labelMedium)
            Text(t.folder + t.fileName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
