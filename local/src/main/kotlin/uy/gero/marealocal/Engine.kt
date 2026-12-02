package uy.gero.marealocal

import android.content.ComponentName
import android.content.Context
import androidx.core.content.edit
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class Repeat { OFF, ALL, ONE }

data class PlayerState(
    val current: LocalTrack? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val durationSec: Float = 0f,
    val queue: List<LocalTrack> = emptyList(),
    val shuffle: Boolean = false,
    val repeat: Repeat = Repeat.OFF,
    val source: String? = null,
    val sleep: String? = null,
    /** Cuántos de los primeros de [queue] los agregaste vos ("En tu cola"); el resto es de la lista que suena. */
    val manualCount: Int = 0,
    val index: Int = 0,
)

/** El reproductor visto desde la app: maneja la cola, el aleatorio, el temporizador y guarda dónde quedaste. */
object Engine {
    private lateinit var app: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var controller: MediaController? = null
    private val pending = ArrayList<(MediaController) -> Unit>()

    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state
    private val _position = MutableStateFlow(0f)
    val position: StateFlow<Float> = _position

    private val lib get() = LocalApp.instance.library
    private val prefs get() = LocalApp.instance.prefs

    /** Orden "normal" de la lista que está sonando (para volver de aleatorio). */
    private var original: MutableList<Long> = mutableListOf()
    private var shuffle = false
    private var source: String? = null
    private var manual = 0
    private var lastIndex = -1
    private var lastMediaId: String? = null
    private var suggestedFor: String? = null
    private val colls get() = LocalApp.instance.collections

    fun init(ctx: Context) {
        app = ctx.applicationContext
        shuffle = prefs.getBoolean("shuffle", false)
        source = prefs.getString("source", null)
        original = prefs.getString("original", "")!!.split(',').mapNotNull { it.toLongOrNull() }.toMutableList()
        manual = prefs.getInt("manual", 0)
        scope.launch {
            while (isActive) {
                controller?.let { c -> if (c.isPlaying || _position.value == 0f) _position.value = c.currentPosition / 1000f }
                delay(250)
                tick++
                if (tick % 40 == 0) saveState()
            }
        }
    }
    private var tick = 0

    /** Se conecta al servicio. Se llama cuando la app abre y ya se puede leer la música. */
    fun connect() {
        if (controller != null || connecting) return
        connecting = true
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        val f = MediaController.Builder(app, token).buildAsync()
        f.addListener({
            val c = runCatching { f.get() }.getOrNull() ?: run { connecting = false; return@addListener }
            controller = c
            c.addListener(object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) = refresh()
            })
            if (c.mediaItemCount == 0) restore(c)
            pending.forEach { it(c) }; pending.clear()
            refresh()
        }, MoreExecutors.directExecutor())
    }
    private var connecting = false

    private fun withController(block: (MediaController) -> Unit) {
        val c = controller
        if (c != null) block(c) else { pending += block; connect() }
    }

    fun refresh() {
        val c = controller ?: return
        val idx = c.currentMediaItemIndex
        val mid = c.currentMediaItem?.mediaId
        if (mid != lastMediaId) {
            // avanzaste en la cola: lo tuyo ("En tu cola") se va consumiendo
            if (lastMediaId != null && idx > lastIndex && lastIndex >= 0) manual = (manual - (idx - lastIndex)).coerceAtLeast(0)
            lib.track(mid)?.let { colls.played(it) }
            uy.gero.marealocal.widget.LocalWidget.refresh(app)
        }
        val wasPlaying = _state.value.isPlaying
        lastMediaId = mid; lastIndex = idx
        manual = manual.coerceIn(0, (c.mediaItemCount - idx - 1).coerceAtLeast(0))
        val queue = if (c.mediaItemCount == 0) emptyList() else ((idx + 1) until c.mediaItemCount).mapNotNull { lib.track(c.getMediaItemAt(it).mediaId) }
        _state.value = _state.value.copy(
            current = lib.track(c.currentMediaItem?.mediaId),
            isPlaying = c.isPlaying,
            isBuffering = c.playbackState == Player.STATE_BUFFERING,
            durationSec = c.duration.takeIf { it > 0 }?.div(1000f) ?: (lib.track(c.currentMediaItem?.mediaId)?.durationSec?.toFloat() ?: 0f),
            queue = queue,
            shuffle = shuffle,
            repeat = when (c.repeatMode) { Player.REPEAT_MODE_ONE -> Repeat.ONE; Player.REPEAT_MODE_ALL -> Repeat.ALL; else -> Repeat.OFF },
            source = source,
            manualCount = manual,
            index = idx,
        )
        _position.value = c.currentPosition / 1000f
        if (wasPlaying != c.isPlaying) uy.gero.marealocal.widget.LocalWidget.refresh(app)
        // se termina la cola: seguimos con temas parecidos
        if (mid != null && idx == c.mediaItemCount - 1 && suggestedFor != mid && LocalApp.instance.settings.value.autoSuggestions && c.repeatMode == Player.REPEAT_MODE_OFF) {
            suggestedFor = mid
            suggest(15)
        }
    }

    private fun item(t: LocalTrack): MediaItem = MediaItem.Builder()
        .setMediaId(t.mediaId)
        .setUri(t.uri)
        .setMediaMetadata(
            MediaMetadata.Builder().setTitle(t.title).setArtist(t.artistLine).setAlbumTitle(t.album)
                .setArtworkUri(lib.coverUri(t)).setIsPlayable(true).setIsBrowsable(false).build(),
        ).build()

    // ---------- Reproducir ----------

    /** Reproduce [list] empezando por [start]. Con [shuffled], arranca en ese tema (o uno al azar) y mezcla el resto. */
    fun play(list: List<LocalTrack>, start: Int = 0, shuffled: Boolean = false, from: String? = null) {
        if (list.isEmpty()) return
        original = list.map { it.id }.toMutableList()
        source = from
        shuffle = shuffled
        manual = 0
        val order = if (shuffled) {
            val first = if (start in list.indices) list[start] else list.random()
            listOf(first) + (list - first).shuffled()
        } else list
        val startIdx = if (shuffled) 0 else start.coerceIn(0, list.size - 1)
        scope.launch { order.getOrNull(startIdx)?.let { lib.cover(it) } }
        withController { c ->
            c.setMediaItems(order.map { item(it) }, startIdx, 0)
            c.prepare(); c.play()
        }
        prefs.edit { putBoolean("shuffle", shuffle) }
        refresh()
    }

    fun togglePlay() = withController { c ->
        if (c.isPlaying) c.pause() else { if (c.playbackState == Player.STATE_IDLE) c.prepare(); if (c.playbackState == Player.STATE_ENDED) c.seekTo(0, 0); c.play() }
    }
    fun next() = withController { it.seekToNextMediaItem() }
    fun previous() = withController { c -> if (c.currentPosition > 3000 || !c.hasPreviousMediaItem()) c.seekTo(0) else c.seekToPreviousMediaItem() }
    fun seekTo(sec: Float) = withController { it.seekTo((sec * 1000).toLong()); _position.value = sec }

    fun cycleRepeat() = withController { c ->
        c.repeatMode = when (c.repeatMode) { Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL; Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE; else -> Player.REPEAT_MODE_OFF }
    }

    /** Aleatorio "de verdad": reordena lo que viene (así la cola muestra el orden real) y al apagarlo vuelve al orden original. */
    fun toggleShuffle() = withController { c ->
        if (c.mediaItemCount == 0) { shuffle = !shuffle; refresh(); return@withController }
        val idx = c.currentMediaItemIndex
        val cur = lib.track(c.currentMediaItem?.mediaId)
        if (idx > 0) c.removeMediaItems(0, idx)
        val n = c.mediaItemCount
        // lo que agregaste vos ("En tu cola") queda primero y en su orden
        val keep = 1 + manual.coerceAtMost(n - 1)
        if (!shuffle) {
            val rest = (keep until n).map { c.getMediaItemAt(it) }.shuffled()
            if (n > keep) c.replaceMediaItems(keep, n, rest)
            shuffle = true
        } else {
            val pos = cur?.let { original.indexOf(it.id) } ?: -1
            val mine = (1 until keep).map { c.getMediaItemAt(it).mediaId }.toSet()
            val after = (if (pos >= 0) original.drop(pos + 1) else original).filter { it.toString() !in mine }.mapNotNull { lib.track(it) }.map { item(it) }
            if (n > keep) c.replaceMediaItems(keep, n, after) else c.addMediaItems(after)
            shuffle = false
        }
        prefs.edit { putBoolean("shuffle", shuffle) }
        refresh()
    }

    /** Suena justo después del actual (arriba de "En tu cola"). */
    fun playNext(tracks: List<LocalTrack>) = withController { c ->
        if (tracks.isEmpty()) return@withController
        if (c.mediaItemCount == 0) { play(tracks); return@withController }
        c.addMediaItems(c.currentMediaItemIndex + 1, tracks.map { item(it) })
        manual += tracks.size; refresh()
    }
    fun playNext(t: LocalTrack) = playNext(listOf(t))
    /** Como en Spotify: va al final de "En tu cola", antes que el resto de la lista. */
    fun addToQueue(tracks: List<LocalTrack>) = withController { c ->
        if (tracks.isEmpty()) return@withController
        if (c.mediaItemCount == 0) { play(tracks); return@withController }
        val at = (c.currentMediaItemIndex + 1 + manual).coerceAtMost(c.mediaItemCount)
        c.addMediaItems(at, tracks.map { item(it) })
        manual += tracks.size; refresh()
    }
    fun addToQueue(t: LocalTrack) = addToQueue(listOf(t))
    /** [q] es la posición dentro de "lo que viene" (0 = el siguiente). */
    fun jumpTo(q: Int) = withController { c -> c.seekTo(c.currentMediaItemIndex + 1 + q, 0); c.play() }
    fun removeAt(q: Int) = withController { c ->
        if (q < manual) manual--
        c.removeMediaItem(c.currentMediaItemIndex + 1 + q)
    }
    fun moveInQueue(from: Int, to: Int) = withController { c ->
        val base = c.currentMediaItemIndex + 1
        if (from == to) return@withController
        if (from < manual && to >= manual) manual-- else if (from >= manual && to < manual) manual++
        c.moveMediaItem(base + from, base + to)
    }
    fun clearQueue() = withController { c ->
        val from = c.currentMediaItemIndex + 1
        if (from < c.mediaItemCount) c.removeMediaItems(from, c.mediaItemCount)
        manual = 0; suggestedFor = c.currentMediaItem?.mediaId; refresh()
    }

    /** Temas parecidos a lo que suena: mismos artistas, misma carpeta y tus me gusta, sin repetir lo reciente. */
    fun suggest(n: Int = 12) = withController { c ->
        val cur = lib.track(c.currentMediaItem?.mediaId) ?: return@withController
        val snap = lib.state.value
        val inQueue = (0 until c.mediaItemCount).map { c.getMediaItemAt(it).mediaId }.toHashSet()
        val recent = colls.state.value.recent.take(30).toHashSet()
        fun ok(t: LocalTrack) = t.mediaId !in inQueue && t.key !in recent
        val sameArtist = snap.tracks.filter { t -> t.artists.any { it in cur.artists } && ok(t) }.shuffled().take(n / 2)
        val liked = colls.state.value.liked.mapNotNull { lib.byKey(it) }.filter { ok(it) && it !in sameArtist }.shuffled().take(n / 4)
        val sameFolder = snap.tracks.filter { it.folder == cur.folder && ok(it) && it !in sameArtist && it !in liked }.shuffled()
        val picks = (sameArtist + liked + sameFolder).take(n).ifEmpty { snap.tracks.filter { ok(it) }.shuffled().take(n) }
        if (picks.isNotEmpty()) { c.addMediaItems(picks.map { item(it) }); picks.forEach { original.add(it.id) } }
    }

    /** Radio de un artista: sus temas mezclados, y después sigue con parecidos. */
    fun radio(artist: String) {
        val ts = lib.state.value.tracks.filter { artist in it.artists }
        play(ts, -1, true, "Radio de $artist")
    }
    fun moveToNext(q: Int) = moveInQueue(q, 0)

    // ---------- Temporizador ----------

    private var sleepJob: Job? = null
    private var sleepEndOfTrack = false

    fun sleepIn(minutes: Int) {
        cancelSleep()
        val end = System.currentTimeMillis() + minutes * 60_000L
        sleepJob = scope.launch {
            while (isActive) {
                val left = end - System.currentTimeMillis()
                if (left <= 0) break
                _state.value = _state.value.copy(sleep = "Se apaga en ${(left / 60_000) + 1} min")
                // últimos 30 s: baja el volumen de a poco
                if (left < 30_000) controller?.volume = (left / 30_000f).coerceIn(0f, 1f)
                delay(1000)
            }
            controller?.pause(); controller?.volume = 1f
            _state.value = _state.value.copy(sleep = null)
        }
    }
    fun sleepAtEndOfTrack() {
        cancelSleep()
        sleepEndOfTrack = true
        PlaybackService.player?.pauseAtEndOfMediaItems = true
        _state.value = _state.value.copy(sleep = "Se apaga al terminar el tema")
    }
    fun cancelSleep() {
        sleepJob?.cancel(); sleepJob = null
        if (sleepEndOfTrack) PlaybackService.player?.pauseAtEndOfMediaItems = false
        sleepEndOfTrack = false
        controller?.volume = 1f
        _state.value = _state.value.copy(sleep = null)
    }

    internal fun onTrackChanged(reason: Int) {
        if (sleepEndOfTrack && reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
            sleepEndOfTrack = false
            PlaybackService.player?.pauseAtEndOfMediaItems = false
            _state.value = _state.value.copy(sleep = null)
        }
        // la tapa del que viene, lista antes de que llegue
        val c = controller ?: return
        val next = c.currentMediaItemIndex + 1
        if (next < c.mediaItemCount) lib.track(c.getMediaItemAt(next).mediaId)?.let { scope.launch { lib.cover(it) } }
    }

    // ---------- Recordar dónde quedaste ----------

    fun saveState() {
        val c = controller ?: return
        if (c.mediaItemCount == 0) return
        val ids = (0 until c.mediaItemCount).joinToString(",") { c.getMediaItemAt(it).mediaId }
        prefs.edit {
            putString("queue", ids); putInt("index", c.currentMediaItemIndex); putLong("pos", c.currentPosition)
            putString("original", original.joinToString(",")); putString("source", source); putBoolean("shuffle", shuffle); putInt("manual", manual)
        }
    }

    private fun restore(c: MediaController) {
        val ids = prefs.getString("queue", null)?.split(',')?.mapNotNull { it.toLongOrNull() } ?: return
        val tracks = ids.mapNotNull { lib.track(it) }
        if (tracks.isEmpty()) return
        val idx = prefs.getInt("index", 0).coerceIn(0, tracks.size - 1)
        c.setMediaItems(tracks.map { item(it) }, idx, prefs.getLong("pos", 0))
        c.prepare()
    }
}
