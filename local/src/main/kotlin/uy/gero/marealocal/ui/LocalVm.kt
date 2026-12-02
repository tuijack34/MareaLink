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
}

enum class LibTab(val label: String) { TEMAS("Temas"), ARTISTAS("Artistas"), ALBUMES("Álbumes"), CARPETAS("Carpetas") }

enum class Sort(val label: String) { ARCHIVO("Orden del archivo"), AZ("Título A-Z"), ARTISTA("Artista"), RECIENTES("Agregados hace poco") }

class LocalVm : ViewModel() {
    val lib = LocalApp.instance.library
    val stack = mutableStateListOf<Screen>(Screen.Root)
    var tab by mutableStateOf(LibTab.TEMAS)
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
        if (fullPlayerOpen) { fullPlayerOpen = false; return true }
        if (stack.size > 1) { stack.removeAt(stack.lastIndex); return true }
        return false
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
