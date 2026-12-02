package uy.gero.marealocal.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import uy.gero.marealocal.Engine
import uy.gero.marealocal.LocalTrack
import uy.gero.marealocal.fmtTime
import uy.gero.marealocal.totalDuration

@Composable
fun TrackRow(t: LocalTrack, current: Boolean, onClick: () -> Unit, onMore: () -> Unit, showCover: Boolean = true, number: Int? = null) {
    Row(
        Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onMore).padding(start = 16.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (number != null) Text("$number", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(32.dp))
        else if (showCover) { Cover(t, Modifier.size(50.dp)); Spacer(Modifier.width(14.dp)) }
        Column(Modifier.weight(1f)) {
            Text(t.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            Text("${t.artistLine} · ${t.album}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(fmtTime(t.durationSec.toFloat()), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        IconButton(onClick = onMore) { Icon(Icons.Default.MoreVert, "Más", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
private fun PlayButtons(onPlay: () -> Unit, onShuffle: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(onClick = onPlay, modifier = Modifier.weight(1f).pressScale()) { Icon(Icons.Default.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text("Reproducir") }
        FilledTonalButton(onClick = onShuffle, modifier = Modifier.weight(1f).pressScale()) { Icon(Icons.Default.Shuffle, null); Spacer(Modifier.width(6.dp)); Text("Mezclar") }
    }
}

@Composable
fun LibraryRoot(vm: LocalVm, bottomPad: Dp) {
    val snap by vm.lib.state.collectAsState()
    val st by Engine.state.collectAsState()
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Mi música", style = MaterialTheme.typography.displaySmall)
                Text(
                    if (!snap.loaded) "Leyendo tu música…" else "${snap.tracks.size} temas · ${totalDuration(snap.tracks)}",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = { vm.settingsOpen = true }) { Icon(Icons.Default.Settings, "Ajustes") }
        }
        OutlinedTextField(
            value = vm.query, onValueChange = { vm.query = it },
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
            LibTab.TEMAS -> {
                val list = remember(snap.tracks, q, vm.sort) { vm.sorted(snap.tracks.filter { it.matches(q) }) }
                var sortMenu by remember { mutableStateOf(false) }
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPad)) {
                    item {
                        PlayButtons({ Engine.play(list, 0, false, "Mi música") }, { Engine.play(list, -1, true, "Mi música") })
                        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("${list.size} temas", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 12.dp).weight(1f))
                            Box {
                                TextButton(onClick = { sortMenu = true }) { Icon(Icons.Default.Sort, null); Spacer(Modifier.width(6.dp)); Text(vm.sort.label) }
                                DropdownMenu(sortMenu, { sortMenu = false }) {
                                    Sort.entries.forEach { s -> DropdownMenuItem(text = { Text(s.label) }, onClick = { vm.changeSort(s); sortMenu = false }) }
                                }
                            }
                        }
                    }
                    itemsIndexed(list, key = { _, t -> t.id }) { i, t ->
                        TrackRow(t, st.current?.id == t.id, onClick = { Engine.play(list, i, st.shuffle, if (q.isBlank()) "Mi música" else "Búsqueda: $q") }, onMore = { vm.sheetTrack = t })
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
                        }
                    }
                }
            }
        }
    }
}

/** Álbum, artista o carpeta: tapa grande, botones y la lista. */
@Composable
fun DetailScreen(vm: LocalVm, screen: Screen, bottomPad: Dp) {
    val snap by vm.lib.state.collectAsState()
    val st by Engine.state.collectAsState()
    val (title, subtitle, tracks, numbered) = remember(screen, snap) {
        when (screen) {
            is Screen.Album -> snap.albums.firstOrNull { it.id == screen.id }?.let { Quad(it.title, it.artist, it.tracks, true) }
            is Screen.Artist -> snap.artists.firstOrNull { it.name == screen.name }?.let { Quad(it.name, "Artista", it.tracks, false) }
            is Screen.Folder -> snap.folders.firstOrNull { it.path == screen.path }?.let { Quad(it.name, it.path, it.tracks, false) }
            Screen.Root -> null
        } ?: Quad("", "", emptyList(), false)
    }
    var filter by remember(screen) { mutableStateOf("") }
    val shown = remember(tracks, filter) { tracks.filter { it.matches(filter) } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPad)) {
        item {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp, start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { vm.back() }) { Icon(Icons.Default.ArrowBack, "Volver") }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Cover(tracks.firstOrNull(), Modifier.size(132.dp), if (screen is Screen.Artist) CircleShape else RoundedCornerShape(16.dp))
                Spacer(Modifier.width(18.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.headlineSmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        modifier = if (screen is Screen.Album) Modifier.clickable { vm.open(Screen.Artist(subtitle)) } else Modifier)
                    Text("${tracks.size} temas · ${totalDuration(tracks)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            PlayButtons({ Engine.play(tracks, 0, false, title) }, { Engine.play(tracks, -1, true, title) })
            if (tracks.size > 15) OutlinedTextField(
                value = filter, onValueChange = { filter = it }, placeholder = { Text("Buscar acá") }, singleLine = true,
                leadingIcon = { Icon(Icons.Default.Search, null) }, shape = RoundedCornerShape(28.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            )
        }
        if (screen is Screen.Artist) {
            val albums = snap.artists.firstOrNull { it.name == screen.name }?.albums.orEmpty().filter { it.tracks.size > 1 }
            if (albums.isNotEmpty() && filter.isBlank()) item {
                Text("Álbumes", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 20.dp, top = 8.dp, bottom = 6.dp))
                androidx.compose.foundation.lazy.LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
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
                onClick = { Engine.play(shown, i, st.shuffle, title) }, onMore = { vm.sheetTrack = t },
                showCover = !numbered, number = if (numbered) t.trackNo.takeIf { it > 0 } ?: (i + 1) else null,
            )
        }
    }
}

private data class Quad(val a: String, val b: String, val c: List<LocalTrack>, val d: Boolean)
