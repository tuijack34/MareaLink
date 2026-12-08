package uy.gero.marea.ui

import android.net.Uri
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tidal.sdk.auth.model.CredentialsUpdatedMessage
import com.tidal.sdk.auth.model.LoginConfig
import com.tidal.sdk.auth.model.QueryParameter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import uy.gero.marea.Album
import uy.gero.marea.Artist
import uy.gero.marea.BuildConfig
import uy.gero.marea.MareaApp
import uy.gero.marea.Page
import uy.gero.marea.Playlist
import uy.gero.marea.Track

enum class Tab(val label: String) { HOME("Para vos"), LIBRARY("Biblioteca"), SEARCH("Buscar"), SETTINGS("Ajustes") }
enum class LibrarySection(val label: String) { PLAYLISTS("Playlists"), ALBUMS("Álbumes"), ARTISTS("Artistas"), TRACKS("Canciones") }

sealed interface Screen {
    data object Root : Screen
    data class AlbumS(val id: String, val seed: Album? = null) : Screen
    data class PlaylistS(val id: String, val seed: Playlist? = null) : Screen
    data class ArtistS(val id: String, val seed: Artist? = null) : Screen
    data object LikedS : Screen
}

/** Lista que se carga completa en segundo plano (rápido, en paralelo). */
class LoadedList(private val noRepeats: Boolean = false) {
    val tracks = mutableStateListOf<Track>()
    var loading by mutableStateOf(true)
    /** Se muestra lo guardado en el teléfono y mientras tanto se trae lo nuevo de TIDAL. */
    var refreshing by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    /** Temas que TIDAL tiene en la lista pero ya no ofrece (no disponibles en tu país o retirados). */
    var unavailable by mutableStateOf(0)
    /** Temas que no se pudieron traer (TIDAL limitó los pedidos): se puede reintentar. */
    var failed by mutableStateOf(0)
    /** Mismo tema repetido que no se muestra (solo en Me gusta). */
    var hiddenRepeats by mutableStateOf(0)
    var retry: (() -> Unit)? = null
    private val seen = HashSet<String>()

    private fun accept(t: Track): Boolean {
        if (!noRepeats) return true
        val keys = t.sameSongKeys
        if (keys.any { it in seen }) return false
        seen += keys
        return true
    }

    /** Agrega sin repetir (en "me gusta" tampoco entra el mismo tema con otro id). */
    fun addUnique(list: List<Track>, atStart: Boolean = false) {
        val fresh = list.filter { accept(it) }
        hiddenRepeats += list.size - fresh.size
        if (fresh.isEmpty()) return
        if (atStart) tracks.addAll(0, fresh) else tracks.addAll(fresh)
    }

    fun replaceAll(list: List<Track>) {
        seen.clear()
        val fresh = list.filter { accept(it) }
        hiddenRepeats = list.size - fresh.size
        if (fresh.map { it.id } == tracks.map { it.id }) { tracks.indices.forEach { if (tracks[it] != fresh[it]) tracks[it] = fresh[it] }; return }
        tracks.clear(); tracks.addAll(fresh)
    }

    fun remove(id: String) {
        tracks.removeAll { it.id == id }
        if (noRepeats) { seen.clear(); tracks.forEach { seen += it.sameSongKeys } }
    }
}

/** Lista paginada simple, en estado de Compose. */
class Paged<T>(
    private val scope: CoroutineScope, private val name: String = "lista",
    /** Si se pasa, no entra nada que comparta alguna clave con lo que ya está (evita repetidos). */
    private val keys: ((T) -> List<String>)? = null,
    private val loader: suspend (String?) -> Page<T>,
) {
    val items = mutableStateListOf<T>()
    private val seen = HashSet<String>()
    private var generation = 0

    private fun addUnique(list: List<T>, atStart: Boolean = false) {
        val k = keys
        val fresh = if (k == null) list else list.filter { t -> val ks = k(t); if (ks.any { it in seen }) false else { seen += ks; true } }
        if (atStart) items.addAll(0, fresh) else items.addAll(fresh)
    }

    fun addFirst(t: T) = addUnique(listOf(t), atStart = true)
    fun removeWhere(pred: (T) -> Boolean) {
        items.removeAll(pred)
        keys?.let { k -> seen.clear(); items.forEach { seen += k(it) } }
    }
    var loading by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    var done by mutableStateOf(false); private set
    var started = false; private set
    private var next: String? = null

    fun ensureStarted() { if (!started) refresh() }

    fun refresh() {
        started = true
        generation++
        items.clear(); seen.clear(); next = null; done = false; error = null
        loading = false
        loadMore()
    }

    fun loadMore() {
        if (loading || done) return
        loading = true
        val gen = generation
        scope.launch {
            runCatching { loader(next) }
                .onSuccess { p ->
                    // una carga vieja (de antes de refrescar) no se suma: eso duplicaba páginas
                    if (gen != generation) return@launch
                    addUnique(p.items)
                    uy.gero.marea.DiagLog.add("Lista", "$name: +${p.items.size} (hay más: ${p.next != null})")
                    next = p.next
                    done = p.next == null
                    error = null
                }
                .onFailure { if (gen != generation) return@launch; error = it.message ?: "Error"; Log.w("Paged", "falló", it); uy.gero.marea.DiagLog.add("Lista", "$name: ${it::class.simpleName}: ${it.message}") }
            if (gen == generation) loading = false
        }
    }

    /** Carga todo (hasta un tope) — útil para "Reproducir todo". */
    suspend fun loadAll(maxPages: Int = 50): List<T> {
        var pages = 0
        while (loading) kotlinx.coroutines.delay(100) // no pedir la misma página dos veces a la vez
        while (!done && pages++ < maxPages) {
            loading = true
            val p = runCatching { loader(next) }.getOrElse { loading = false; break }
            addUnique(p.items); next = p.next; done = p.next == null
            loading = false
        }
        return items.toList()
    }
}

class MainViewModel : ViewModel() {
    private val app = MareaApp.instance
    val api = app.api
    val player get() = app.player
    private val auth = app.tidalAuth

    var loggedIn by mutableStateOf(auth.credentialsProvider.isUserLoggedIn()); private set
    var loginError by mutableStateOf<String?>(null)
    var loggingIn by mutableStateOf(false); private set

    var tab by mutableStateOf(Tab.HOME)
    var librarySection by mutableStateOf(LibrarySection.PLAYLISTS)
    private val stacks = mutableStateMapOf<Tab, List<Screen>>().apply { Tab.entries.forEach { put(it, listOf(Screen.Root)) } }
    val currentScreen: Screen get() = stacks[tab]?.lastOrNull() ?: Screen.Root
    val canGoBack: Boolean get() = (stacks[tab]?.size ?: 1) > 1

    var fullPlayerOpen by mutableStateOf(false)
    /** true = los controles manejan el TIDAL de la PC (Marea PC) en vez del teléfono */
    var onPc by mutableStateOf(false)
    /** Panel derecho del reproductor grande (Letra / Cola / Las dos): se recuerda al volver a abrirlo. */
    var wideTab by mutableStateOf(PlayerTab.LYRICS)
    /** Fold abierto: portada corrida y letra | cola en dos columnas. */
    var wideColumns by mutableStateOf(false)

    init {
        // el temporizador para dormir pausa lo que estés controlando (teléfono o PC)
        uy.gero.marea.SleepTimer.pauser = { if (onPc) uy.gero.marea.PcLink.send("pause") else player.pause() }
        uy.gero.marea.SleepTimer.onPc = { onPc }
    }
    var diagnosticsOpen by mutableStateOf(false)
    var labOpen by mutableStateOf(false)
    /** Reproductor lateral minimizado (Fold abierto). */
    var paneMinimized by mutableStateOf(false)
    var message by mutableStateOf<String?>(null)

    val favoriteTrackIds = mutableStateMapOf<String, Boolean>().apply {
        // los me gusta de la última vez, para que el corazón aparezca al instante
        app.getSharedPreferences("marea", android.content.Context.MODE_PRIVATE).getString("likedIds", null)
            ?.split(',')?.filter { it.isNotBlank() }?.forEach { put(it, true) }
    }
    private var favSyncRunning = false
    private var favSyncedOnce = false

    /**
     * Trae TODOS tus me gusta (solo los IDs, es rápido) para marcar el corazón en cualquier lado.
     * Antes solo se marcaban los que ya habías visto en la lista, así que el resto aparecía sin corazón.
     */
    fun syncFavoriteIds() {
        if (favSyncRunning || !loggedIn) return
        favSyncRunning = true
        viewModelScope.launch {
            val all = mutableSetOf<String>()
            uy.gero.marea.DiagLog.add("Me gusta", "Trayendo todos tus me gusta…")
            var pages = 0
            runCatching {
                api.collectionIds("userCollectionTracks/me/relationships/items") { ids ->
                    all += ids; ids.forEach { favoriteTrackIds[it] = true }
                    if (++pages % 10 == 0) uy.gero.marea.DiagLog.add("Me gusta", "${all.size} hasta ahora…")
                }
            }
                .onSuccess {
                    // los que ya no están en TIDAL (los sacaste desde otra app) pierden el corazón
                    favoriteTrackIds.keys.toList().forEach { if (it !in all && favoriteTrackIds[it] == true) favoriteTrackIds.remove(it) }
                    app.getSharedPreferences("marea", android.content.Context.MODE_PRIVATE).edit().putString("likedIds", all.joinToString(",")).apply()
                    uy.gero.marea.DiagLog.add("Me gusta", "${all.size} temas marcados")
                }
                .onFailure { uy.gero.marea.DiagLog.add("Me gusta", "No pude traer la lista: ${it.message}") }
            favSyncRunning = false
        }
    }
    val favoriteAlbumIds = mutableStateMapOf<String, Boolean>()

    val playlists = Paged(viewModelScope, "Playlists") { api.myPlaylists(it) }
    val albums = Paged(viewModelScope, "Álbumes") { n -> api.favoriteAlbums(n).also { p -> p.items.forEach { favoriteAlbumIds[it.id] = true } } }
    val artists = Paged(viewModelScope, "Artistas") { api.favoriteArtists(it) }
    val tracks = Paged(viewModelScope, "Canciones", keys = { t: Track -> t.sameSongKeys }) { n -> api.favoriteTracks(n).also { p -> p.items.forEach { favoriteTrackIds[it.id] = true } } }

    private val loadedLists = HashMap<String, LoadedList>()
    private var prefetched = false

    private fun loadList(key: String, path: String, params: List<Pair<String, String>>): LoadedList =
        loadedLists.getOrPut(key) {
            LoadedList(noRepeats = key == "liked").also { l ->
                l.retry = {
                    // reintento: lo que se ve queda, y al terminar se reemplaza por la lista completa
                    l.error = null; l.refreshing = true
                    viewModelScope.launch { fill(l, key, path, params, l.tracks.toList()) }
                }
                viewModelScope.launch {
                    // 1) lo que quedó guardado de la última vez aparece al toque
                    val cached = uy.gero.marea.ListCache.read(key)
                    if (cached != null && l.tracks.isEmpty()) {
                        l.addUnique(cached); l.loading = false; l.refreshing = true
                        if (key == "liked") cached.forEach { favoriteTrackIds[it.id] = true }
                    }
                    // 2) y en el fondo se trae la versión actual de TIDAL
                    fill(l, key, path, params, cached)
                }
            }
        }

    private suspend fun fill(l: LoadedList, key: String, path: String, params: List<Pair<String, String>>, cached: List<Track>?) {
        val fresh = mutableListOf<Track>()
        runCatching {
            api.loadAllTracksFast(path, params) { chunk ->
                fresh += chunk
                if (cached == null) l.addUnique(chunk)
                if (key == "liked") chunk.forEach { favoriteTrackIds[it.id] = true }
            }
        }.onSuccess { r ->
            l.unavailable = r.unavailable
            l.failed = r.failed
            if (r.failed == 0) {
                if (cached != null) l.replaceAll(fresh)
                uy.gero.marea.ListCache.write(key, fresh)
            } else {
                // incompleta: no se guarda (sería guardar el error); si lo guardado tenía más, queda eso
                if (cached != null && fresh.size > cached.size) l.replaceAll(fresh)
                l.error = "No pude traer ${r.failed} temas: TIDAL limitó los pedidos."
            }
        }.onFailure { if (cached == null) l.error = it.message else l.error = "No pude actualizar la lista: ${it.message}" }
        l.loading = false; l.refreshing = false
        uy.gero.marea.DiagLog.add("Lista", "$key: ${l.tracks.size} temas, ${l.unavailable} no disponibles, ${l.failed} sin traer, ${l.hiddenRepeats} repetidos ocultos" + if (cached != null) " (había ${cached.size} guardados)" else "")
    }

    /**
     * Reproduce una lista que puede estar todavía cargando: arranca con lo que hay y va sumando
     * a la cola (mezclado si es aleatorio) todo lo que siga llegando, hasta el último tema.
     */
    fun playLoaded(l: LoadedList, shuffle: Boolean, source: String, startIndex: Int = 0) {
        val snapshot = l.tracks.toList()
        var consumed = snapshot.size
        val pages: (suspend () -> List<Track>?)? = if (!l.loading) null else suspend {
            while (l.loading && l.tracks.size <= consumed) kotlinx.coroutines.delay(300)
            if (l.tracks.size > consumed) {
                val more = l.tracks.subList(consumed, l.tracks.size).toList()
                consumed = l.tracks.size
                more
            } else null
        }
        val start = if (shuffle) -1 else startIndex
        if (start >= 0) player.playProgressive(snapshot, false, source, startIndex = start, pages = pages)
        else player.playProgressive(snapshot, true, source, pages = pages)
        if (pages != null) message = "Cargando el resto de la lista (${snapshot.size} de ${l.tracks.size}+)…"
    }

    /** Tocar un tema dentro de una lista: suena ese y sigue con el resto (incluido lo que falta cargar). */
    fun playLoadedFrom(l: LoadedList, index: Int, source: String) {
        val st = player.state.value
        if (st.shuffle) {
            // con aleatorio activo: arranca por ese tema y el resto de TODA la lista mezclado
            val snapshot = l.tracks.toList()
            val first = snapshot.getOrNull(index) ?: return
            val rest = snapshot.filterIndexed { i, _ -> i != index }
            var consumed = snapshot.size
            val pages: (suspend () -> List<Track>?)? = if (!l.loading) null else suspend {
                while (l.loading && l.tracks.size <= consumed) kotlinx.coroutines.delay(300)
                if (l.tracks.size > consumed) { val m = l.tracks.subList(consumed, l.tracks.size).toList(); consumed = l.tracks.size; m } else null
            }
            player.playProgressive(listOf(first) + rest.shuffled(), false, source, startIndex = 0, pages = pages, alreadyShuffled = true)
        } else playLoaded(l, false, source, index)
    }

    fun playlistTracks(id: String) = loadList("playlist:$id", "playlists/$id/relationships/items", listOf("countryCode" to api.country))
    fun likedTracks() = loadList("liked", "userCollectionTracks/me/relationships/items", listOf("sort" to "-addedAt"))
    fun refreshLiked() { loadedLists.remove("liked") }
    fun invalidatePlaylist(id: String) { loadedLists.remove("playlist:$id") }

    /** Mixes armados a partir de tus últimos me gusta (radio de cada tema). */
    data class Mix(val title: String, val seed: Track, val tracks: List<Track>)
    val mixes = mutableStateListOf<Mix>()
    var mixesLoading by mutableStateOf(false); private set
    private var mixesLoaded = false

    val recRows = mutableStateListOf<uy.gero.marea.RecRow>()
    var recLoading by mutableStateOf(false); private set

    fun loadHome(force: Boolean = false) {
        if (recRows.isEmpty() || force) viewModelScope.launch {
            recLoading = true
            runCatching { api.recommendations() }.onSuccess { recRows.clear(); recRows.addAll(it) }
            recLoading = false
        }
        playlists.ensureStarted(); albums.ensureStarted(); tracks.ensureStarted()
        if (force || !favSyncedOnce) { favSyncedOnce = true; syncFavoriteIds() }
        if (!prefetched) {
            // tus me gusta y las playlists ancladas se van cargando solas en el fondo, de a una,
            // así cuando las abrís ya están
            prefetched = true
            viewModelScope.launch {
                kotlinx.coroutines.delay(2500)
                likedTracks()
                pinnedPlaylists.toList().take(6).forEach { kotlinx.coroutines.delay(1500); playlistTracks(it.id) }
            }
        }
        if (mixesLoaded && !force) return
        mixesLoaded = true
        viewModelScope.launch {
            mixesLoading = true
            // Esperamos a tener algunos me gusta para sembrar los mixes
            var waited = 0
            while (tracks.items.isEmpty() && tracks.error == null && !tracks.done && waited++ < 40) kotlinx.coroutines.delay(250)
            val seeds = tracks.items.distinctBy { it.artists.firstOrNull()?.id ?: it.id }.take(6)
            mixes.clear()
            for (seed in seeds) {
                val list = runCatching { api.suggestions(seed.id) }.getOrDefault(emptyList())
                if (list.isNotEmpty()) mixes.add(Mix("Mix de ${seed.artists.firstOrNull()?.name ?: seed.title}", seed, listOf(seed) + list))
            }
            uy.gero.marea.DiagLog.add("Inicio", "Mixes generados: ${mixes.size} de ${seeds.size} semillas")
            mixesLoading = false
        }
    }

    fun runProbe() {
        viewModelScope.launch {
            val id = player.state.value.current?.id ?: tracks.items.firstOrNull()?.id ?: "251380837"
            uy.gero.marea.DiagLog.add("Prueba", "Consultando a TIDAL por el tema $id…")
            uy.gero.marea.DiagLog.add("Prueba", api.probeManifest(id))
        }
    }

    init {
        viewModelScope.launch {
            runCatching { auth.credentialsProvider.getCredentials().successData }.getOrNull()?.let { c ->
                uy.gero.marea.DiagLog.add("Sesión", "userId=${c.userId} scopes=${c.grantedScopes.sorted()}")
            }
        }
        viewModelScope.launch {
            auth.credentialsProvider.bus.collect {
                if (it is CredentialsUpdatedMessage) loggedIn = it.credentials?.userId != null
            }
        }
    }

    fun paged(section: LibrarySection): Paged<*> = when (section) {
        LibrarySection.PLAYLISTS -> playlists
        LibrarySection.ALBUMS -> albums
        LibrarySection.ARTISTS -> artists
        LibrarySection.TRACKS -> tracks
    }

    // ---------- Navegación ----------

    fun open(screen: Screen) {
        fullPlayerOpen = false
        if (tab == Tab.SETTINGS) tab = Tab.HOME
        stacks[tab] = (stacks[tab] ?: listOf(Screen.Root)) + screen
    }

    fun back(): Boolean {
        if (fullPlayerOpen) { fullPlayerOpen = false; return true }
        if (labOpen) { labOpen = false; return true }
        if (diagnosticsOpen) { diagnosticsOpen = false; return true }
        val s = stacks[tab] ?: return false
        if (s.size > 1) { stacks[tab] = s.dropLast(1); return true }
        if (tab != Tab.HOME) { tab = Tab.HOME; return true }
        return false
    }

    fun selectTab(t: Tab) {
        if (t == tab) stacks[t] = listOf(Screen.Root) else tab = t
    }

    fun openAlbum(id: String?) { id?.let { open(Screen.AlbumS(it, api.cachedAlbum(it))) } }
    fun openArtist(id: String?) { id?.let { open(Screen.ArtistS(it, api.cachedArtist(it))) } }

    // ---------- Login ----------

    fun loginUri(): Uri = auth.auth.initializeLogin(
        BuildConfig.TIDAL_REDIRECT_URI,
        LoginConfig(customParams = setOf(QueryParameter(key = "appMode", value = "android"))),
    )

    fun finishLogin(uri: Uri) {
        val query = uri.encodedQuery ?: run { loginError = "La respuesta del login vino vacía"; return }
        if (uri.getQueryParameter("error") != null) {
            loginError = "TIDAL rechazó el login: ${uri.getQueryParameter("error_description") ?: uri.getQueryParameter("error")}"
            return
        }
        loggingIn = true
        viewModelScope.launch {
            val r = runCatching { auth.auth.finalizeLogin(query) }
            loggingIn = false
            r.onSuccess { res ->
                uy.gero.marea.DiagLog.add("Login", "Resultado: $res")
                if (res.isSuccess) { loggedIn = true; loginError = null }
                else loginError = "No se pudo completar el login (${res})"
            }.onFailure { loginError = "No se pudo completar el login: ${it.message}" }
        }
    }

    fun logout() {
        viewModelScope.launch {
            player.release()
            runCatching { auth.auth.logout() }
            loggedIn = false
            listOf(playlists, albums, artists, tracks).forEach { it.items.clear() }
        }
    }

    // ---------- Favoritos ----------

    fun isFavorite(t: Track) = favoriteTrackIds[t.id] == true

    fun toggleFavorite(t: Track) {
        val now = !isFavorite(t)
        favoriteTrackIds[t.id] = now
        viewModelScope.launch {
            runCatching { api.setTrackFavorite(t.id, now) }
                .onSuccess {
                    message = if (now) "Agregado a tus canciones" else "Quitado de tus canciones"
                    if (now) tracks.addFirst(t) else tracks.removeWhere { it.id == t.id }
                    loadedLists["liked"]?.let { l -> if (now) l.addUnique(listOf(t), atStart = true) else l.remove(t.id) }
                }
                .onFailure { favoriteTrackIds[t.id] = !now; message = "No pude cambiar el favorito: ${it.message}" }
        }
    }

    // ---- Playlists ancladas (se guardan en el teléfono, con lo necesario para mostrarlas al instante) ----
    private val pinPrefs = app.getSharedPreferences("marea", android.content.Context.MODE_PRIVATE)
    val pinnedPlaylists = mutableStateListOf<Playlist>().apply { addAll(loadPinned()) }

    private fun loadPinned(): List<Playlist> = runCatching {
        val arr = org.json.JSONArray(pinPrefs.getString("pinnedPlaylists", "[]"))
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            fun str(k: String) = if (o.isNull(k)) null else o.optString(k).takeIf { it.isNotEmpty() }
            Playlist(o.getString("id"), o.getString("name"), null, if (o.has("n")) o.getInt("n") else null, str("cover"), str("coverLarge"), str("type"))
        }
    }.getOrDefault(emptyList())

    private fun savePinned() {
        val arr = org.json.JSONArray()
        pinnedPlaylists.forEach { p ->
            arr.put(org.json.JSONObject().apply {
                put("id", p.id); put("name", p.name)
                p.numberOfItems?.let { put("n", it) }
                put("cover", p.cover); put("coverLarge", p.coverLarge); put("type", p.type)
            })
        }
        pinPrefs.edit().putString("pinnedPlaylists", arr.toString()).apply()
    }

    fun isPinned(id: String) = pinnedPlaylists.any { it.id == id }

    fun togglePin(p: Playlist) {
        val i = pinnedPlaylists.indexOfFirst { it.id == p.id }
        if (i >= 0) { pinnedPlaylists.removeAt(i); message = "Desanclada: ${p.name}" }
        else { pinnedPlaylists.add(0, p); message = "Anclada: ${p.name}" }
        savePinned()
    }

    /** Ancladas primero (en el orden en que las anclaste), después el resto sin repetir. */
    fun withPinnedFirst(list: List<Playlist>): List<Playlist> {
        val byId = list.associateBy { it.id }
        val pins = pinnedPlaylists.map { byId[it.id] ?: it }
        val ids = pins.map { it.id }.toSet()
        return pins + list.filter { it.id !in ids }
    }

    var addToPlaylistFor by mutableStateOf<Track?>(null)
    /** Tema con el menú abierto (⋮ del reproductor o mantener apretada la tapa). */
    var sheetTrack by mutableStateOf<Track?>(null)

    val trackActions: TrackActions by lazy {
        TrackActions(
            onPlayNext = { player.playNext(it); message = "Suena a continuación" },
            onAddToQueue = { val pos = player.addToQueue(listOf(it)); message = if (pos == 1) "Suena a continuación" else "Agregado a tu cola (#$pos)" },
            onRadio = { player.startRadio(it) },
            onAlbum = { openAlbum(it.albumId) },
            onArtist = { openArtist(it.artists.firstOrNull()?.id) },
            onToggleFavorite = { toggleFavorite(it) },
            isFavorite = { isFavorite(it) },
            onAddToPlaylist = { openAddToPlaylist(it) },
        )
    }
    val ownedPlaylists = mutableStateListOf<Playlist>()
    var ownedLoading by mutableStateOf(false)

    fun openAddToPlaylist(t: Track) {
        addToPlaylistFor = t
        if (ownedPlaylists.isEmpty() && !ownedLoading) {
            ownedLoading = true
            viewModelScope.launch {
                runCatching { api.ownedPlaylists() }.onSuccess { ownedPlaylists.clear(); ownedPlaylists.addAll(it) }
                    .onFailure { message = "No pude traer tus playlists: ${it.message}" }
                ownedLoading = false
            }
        }
    }

    fun addTrackToPlaylist(t: Track, p: Playlist) {
        addToPlaylistFor = null
        viewModelScope.launch {
            runCatching { api.addToPlaylist(p.id, listOf(t.id)) }
                .onSuccess { message = "Agregado a ${p.name}"; invalidatePlaylist(p.id) }
                .onFailure { message = "No pude agregarlo: ${it.message}" }
        }
    }

    fun createPlaylistWith(t: Track, name: String) {
        addToPlaylistFor = null
        viewModelScope.launch {
            runCatching {
                val id = api.createPlaylist(name) ?: error("TIDAL no devolvió la playlist")
                api.addToPlaylist(id, listOf(t.id))
                id
            }.onSuccess { id ->
                message = "Creé \"$name\" con el tema"
                ownedPlaylists.clear(); playlists.refresh()
            }.onFailure { message = "No pude crear la playlist: ${it.message}" }
        }
    }

    fun isFavoriteAlbum(a: Album) = favoriteAlbumIds[a.id] == true

    fun toggleFavoriteAlbum(a: Album) {
        val now = !isFavoriteAlbum(a)
        favoriteAlbumIds[a.id] = now
        viewModelScope.launch {
            runCatching { api.setAlbumFavorite(a.id, now) }
                .onSuccess {
                    message = if (now) "Álbum guardado" else "Álbum quitado"
                    if (now) albums.items.add(0, a) else albums.items.removeAll { it.id == a.id }
                }
                .onFailure { favoriteAlbumIds[a.id] = !now; message = "No pude cambiarlo: ${it.message}" }
        }
    }

    fun playAllFavorites(shuffle: Boolean) {
        // Arranca con lo cargado y sigue trayendo el resto en segundo plano
        val loaded = tracks.items.toList()
        val pages: (suspend () -> List<Track>?)? = if (tracks.done) null else suspend {
            val before = tracks.items.size
            tracks.loadAll(maxPages = 1)
            if (tracks.items.size == before && tracks.done) null else tracks.items.drop(before)
        }
        player.playProgressive(loaded, shuffle, "Tus canciones", pages = pages)
    }

}
