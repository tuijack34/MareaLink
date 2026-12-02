package uy.gero.marealocal

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class LocalPlaylist(val id: String, val name: String, val keys: List<String>, val pinned: Boolean = false, val updated: Long = System.currentTimeMillis())

data class CollectionsState(
    /** Me gusta, el más nuevo primero. */
    val liked: List<String> = emptyList(),
    val playlists: List<LocalPlaylist> = emptyList(),
    /** Lo último que escuchaste, el más reciente primero. */
    val recent: List<String> = emptyList(),
    /** Me gusta anclado arriba de todo (como cualquier playlist). */
    val likedPinned: Boolean = true,
) {
    val likedSet: Set<String> by lazy { liked.toSet() }
}

/** Tus me gusta, tus playlists y lo último que escuchaste. Se guarda en el teléfono (archivos identificados por carpeta + nombre). */
class Collections(ctx: Context) {
    private val file = File(ctx.filesDir, "colecciones.json")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(load())
    val state: StateFlow<CollectionsState> = _state

    fun isLiked(t: LocalTrack) = t.key in _state.value.likedSet

    fun toggleLike(t: LocalTrack): Boolean {
        val s = _state.value
        val now = t.key !in s.likedSet
        update(s.copy(liked = if (now) listOf(t.key) + s.liked else s.liked - t.key))
        return now
    }
    fun like(t: LocalTrack) { if (!isLiked(t)) toggleLike(t) }

    fun createPlaylist(name: String, first: List<LocalTrack> = emptyList()): LocalPlaylist {
        val p = LocalPlaylist(UUID.randomUUID().toString(), name.trim().ifBlank { "Playlist nueva" }, first.map { it.key })
        update(_state.value.let { it.copy(playlists = listOf(p) + it.playlists) })
        return p
    }

    /** Agrega sin repetir. Devuelve cuántos entraron. */
    fun addTo(id: String, tracks: List<LocalTrack>): Int {
        var added = 0
        edit(id) { p ->
            val have = p.keys.toHashSet()
            val fresh = tracks.map { it.key }.filter { have.add(it) }
            added = fresh.size
            p.copy(keys = p.keys + fresh, updated = System.currentTimeMillis())
        }
        return added
    }
    fun removeFrom(id: String, t: LocalTrack) = edit(id) { it.copy(keys = it.keys - t.key) }
    fun rename(id: String, name: String) = edit(id) { it.copy(name = name.trim().ifBlank { it.name }) }
    fun togglePin(id: String) = edit(id) { it.copy(pinned = !it.pinned) }
    fun toggleLikedPin() = update(_state.value.let { it.copy(likedPinned = !it.likedPinned) })
    fun delete(id: String) = update(_state.value.let { s -> s.copy(playlists = s.playlists.filterNot { it.id == id }) })

    /** Si se borra una copia, lo que tenías marcado con ella pasa a la que quedó. */
    fun replaceKeys(map: Map<String, String>) {
        if (map.isEmpty()) return
        val s = _state.value
        fun List<String>.mapped() = map { map[it] ?: it }.distinct()
        update(s.copy(liked = s.liked.mapped(), recent = s.recent.mapped(), playlists = s.playlists.map { it.copy(keys = it.keys.mapped()) }))
    }

    fun played(t: LocalTrack) {
        val s = _state.value
        if (s.recent.firstOrNull() == t.key) return
        update(s.copy(recent = (listOf(t.key) + (s.recent - t.key)).take(60)))
    }

    private fun edit(id: String, f: (LocalPlaylist) -> LocalPlaylist) =
        update(_state.value.let { s -> s.copy(playlists = s.playlists.map { if (it.id == id) f(it) else it }) })

    private fun update(s: CollectionsState) { _state.value = s; scope.launch { save(s) } }

    @Synchronized private fun save(s: CollectionsState) {
        val o = JSONObject()
            .put("liked", JSONArray(s.liked)).put("recent", JSONArray(s.recent)).put("likedPinned", s.likedPinned)
            .put("playlists", JSONArray().apply {
                s.playlists.forEach { p -> put(JSONObject().put("id", p.id).put("name", p.name).put("keys", JSONArray(p.keys)).put("pinned", p.pinned).put("updated", p.updated)) }
            })
        val tmp = File(file.path + ".tmp"); tmp.writeText(o.toString()); tmp.renameTo(file)
    }

    private fun load(): CollectionsState = runCatching {
        if (!file.exists()) return CollectionsState()
        val o = JSONObject(file.readText())
        fun JSONArray?.strings() = this?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList()
        val pls = o.optJSONArray("playlists")?.let { a ->
            (0 until a.length()).map { i -> a.getJSONObject(i).let { p -> LocalPlaylist(p.getString("id"), p.getString("name"), p.optJSONArray("keys").strings(), p.optBoolean("pinned"), p.optLong("updated")) } }
        } ?: emptyList()
        CollectionsState(o.optJSONArray("liked").strings(), pls, o.optJSONArray("recent").strings(), o.optBoolean("likedPinned", true))
    }.getOrDefault(CollectionsState())
}
