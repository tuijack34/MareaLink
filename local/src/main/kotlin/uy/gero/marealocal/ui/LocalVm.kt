package uy.gero.marealocal.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import uy.gero.marealocal.Engine
import uy.gero.marealocal.LocalApp
import uy.gero.marealocal.LocalTrack

sealed interface Screen {
    data object Root : Screen
    data class Album(val id: Long) : Screen
    data class Artist(val name: String) : Screen
    data class Folder(val path: String) : Screen
    data class Playlist(val id: String) : Screen
    data object Liked : Screen
    data object Lossy : Screen
    data object Duplicates : Screen
}

enum class LibTab(val label: String) { INICIO("Inicio"), PLAYLISTS("Playlists"), TEMAS("Temas"), ARTISTAS("Artistas"), ALBUMES("Álbumes"), CARPETAS("Carpetas") }

enum class Sort(val label: String) { ARCHIVO("Orden del archivo"), AZ("Título A-Z"), ARTISTA("Artista"), RECIENTES("Agregados hace poco") }

class LocalVm : ViewModel() {
    val lib = LocalApp.instance.library
    val stack = mutableStateListOf<Screen>(Screen.Root)
    var tab by mutableStateOf(LibTab.INICIO)
    val colls = LocalApp.instance.collections
    /** Temas para "Agregar a una playlist" (abre la hoja de elegir playlist). */
    var addTarget by mutableStateOf<List<LocalTrack>?>(null)
    /** Si el menú del tema se abrió dentro de una playlist: para ofrecer "Quitar de esta playlist". */
    var sheetPlaylist by mutableStateOf<String?>(null)
    var playlistMenu by mutableStateOf<String?>(null)
    var paneMinimized by mutableStateOf(false)
    var newPlaylistFor by mutableStateOf<List<LocalTrack>?>(null)
    var query by mutableStateOf("")
    var sort by mutableStateOf(Sort.entries.getOrElse(LocalApp.instance.prefs.getInt("sort", 0)) { Sort.ARCHIVO })
        private set
    var fullPlayerOpen by mutableStateOf(false)
    var sheetTrack by mutableStateOf<LocalTrack?>(null)
    var settingsOpen by mutableStateOf(false)
    var message by mutableStateOf<String?>(null)
    var scanning by mutableStateOf(false); private set
    private var covers = false

    fun changeSort(s: Sort) { sort = s; LocalApp.instance.prefs.edit().putInt("sort", s.ordinal).apply() }

    fun rescan() {
        if (scanning) return
        scanning = true
        viewModelScope.launch {
            runCatching { lib.scan() }.onFailure { message = "No pude leer tu música: ${it.message}" }
            scanning = false
            Engine.connect()
            Engine.refresh()
            if (!covers) {
                covers = true
                // saca las tapas de los archivos de a poco, así las listas aparecen con imagen
                launch { lib.state.value.albums.forEach { a -> a.tracks.firstOrNull()?.let { lib.cover(it) } } }
            }
        }
    }

    fun open(s: Screen) { stack.add(s); fullPlayerOpen = false }
    fun back(): Boolean {
        if (sheetTrack != null) { sheetTrack = null; return true }
        if (addTarget != null) { addTarget = null; return true }
        if (fullPlayerOpen) { fullPlayerOpen = false; return true }
        if (stack.size > 1) { stack.removeAt(stack.lastIndex); return true }
        return false
    }

    fun toggleLike(t: LocalTrack) { message = if (colls.toggleLike(t)) "Agregado a Me gusta" else "Quitado de Me gusta" }

    fun addToPlaylist(id: String, tracks: List<LocalTrack>) {
        val name = colls.state.value.playlists.firstOrNull { it.id == id }?.name ?: "la playlist"
        val n = colls.addTo(id, tracks)
        message = when {
            n == 0 -> "Ya estaba en $name"
            n == 1 -> "Agregado a $name"
            else -> "$n temas agregados a $name"
        }
    }

    fun share(ctx: android.content.Context, t: LocalTrack) {
        val i = android.content.Intent(android.content.Intent.ACTION_SEND)
            .setType(t.mime.ifBlank { "audio/*" })
            .putExtra(android.content.Intent.EXTRA_STREAM, t.uri)
            .putExtra(android.content.Intent.EXTRA_TEXT, "${t.title} — ${t.artistLine}")
            .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(android.content.Intent.createChooser(i, "Compartir \"${t.title}\"").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun sorted(list: List<LocalTrack>): List<LocalTrack> = when (sort) {
        Sort.ARCHIVO -> list
        Sort.AZ -> list.sortedBy { it.title.lowercase() }
        Sort.ARTISTA -> list.sortedWith(compareBy<LocalTrack> { it.mainArtist.lowercase() }.thenBy { it.album.lowercase() }.thenBy { it.trackNo })
        Sort.RECIENTES -> list.sortedByDescending { it.dateAdded }
    }
}

fun norm(s: String): String =
    java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")

fun LocalTrack.matches(q: String): Boolean {
    if (q.isBlank()) return true
    val words = norm(q).split(' ').filter { it.isNotBlank() }
    val hay = norm("$title $artistLine $album")
    return words.all { hay.contains(it) }
}
