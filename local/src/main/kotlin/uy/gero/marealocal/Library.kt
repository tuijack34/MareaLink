package uy.gero.marealocal

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import android.util.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** Tu música: lo que Android ya indexó (MediaStore), agrupado por artista, álbum y carpeta. */
class Library(private val ctx: Context) {
    data class Snapshot(
        val tracks: List<LocalTrack> = emptyList(),
        val albums: List<LocalAlbum> = emptyList(),
        val artists: List<LocalArtist> = emptyList(),
        val folders: List<LocalFolder> = emptyList(),
        val loaded: Boolean = false,
        /** Entradas de Android cuyo archivo ya no existe (borrado por cable o por otra app): no se muestran. */
        val ghosts: Int = 0,
        /** Mismo tema más de una vez: cuál conviene dejar (el de mejor calidad) y cuáles sobran. */
        val duplicates: List<DupGroup> = emptyList(),
    ) {
        val extraCopies: Int get() = duplicates.sumOf { it.extras.size }
    }

    data class DupGroup(val keep: LocalTrack, val extras: List<LocalTrack>)

    private val _state = MutableStateFlow(Snapshot())
    val state: StateFlow<Snapshot> = _state
    private val byId = ConcurrentHashMap<Long, LocalTrack>()
    private val byKey = ConcurrentHashMap<String, LocalTrack>()
    fun byKey(key: String) = byKey[key]
    fun track(id: Long) = byId[id]
    fun track(mediaId: String?) = mediaId?.toLongOrNull()?.let { byId[it] }

    suspend fun scan() = withContext(Dispatchers.IO) {
        val out = ArrayList<LocalTrack>()
        val proj = arrayOf(
            MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID, MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.TRACK, MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.RELATIVE_PATH, MediaStore.Audio.Media.DATE_ADDED, MediaStore.Audio.Media.MIME_TYPE, MediaStore.Audio.Media.SIZE,
            @Suppress("DEPRECATION") MediaStore.Audio.Media.DATA,
        )
        val ghosts = ArrayList<String>()
        val ghostTracks = HashSet<Long>()
        val sel = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} >= 20000" +
            if (android.os.Build.VERSION.SDK_INT >= 31) " AND ${MediaStore.Audio.Media.IS_RECORDING} = 0" else ""
        val hidden = LocalApp.instance.settings.value.hiddenFolders
        ctx.contentResolver.query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, proj, sel, null, null)?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                // Android a veces sigue listando archivos que ya se borraron: si no está en disco, no va
                val path = c.getString(12)
                if (path != null && !File(path).exists()) { ghosts += path; ghostTracks += id }
                val artistRaw = c.getString(2).orEmpty().takeIf { it != "<unknown>" }.orEmpty()
                val artists = artistRaw.split(';', '/').map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { listOf("Desconocido") }
                val name = c.getString(7).orEmpty()
                // audios de WhatsApp, Telegram, grabaciones, tonos… y las carpetas que ocultaste
                val rel = c.getString(8).orEmpty()
                if (isNotMusicFolder(rel) || hidden.any { rel.startsWith(it, ignoreCase = true) }) continue
                out += LocalTrack(
                    id = id,
                    uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id),
                    title = c.getString(1)?.takeIf { it.isNotBlank() } ?: name.substringBeforeLast('.'),
                    artists = artists,
                    album = c.getString(3).orEmpty().ifBlank { "Sin álbum" },
                    albumId = c.getLong(4),
                    durationMs = c.getLong(5),
                    trackNo = c.getInt(6) % 1000,
                    fileName = name,
                    folder = c.getString(8).orEmpty(),
                    dateAdded = c.getLong(9),
                    mime = c.getString(10).orEmpty(),
                    size = c.getLong(11),
                )
            }
        }
        // Si "faltan" más de la mitad, seguramente el teléfono no deja comprobar rutas: no filtramos nada
        if (ghostTracks.size > out.size / 2) { ghosts.clear(); ghostTracks.clear() }
        out.removeAll { it.id in ghostTracks }
        // y le pedimos a Android que se dé cuenta de que no están, así los saca de su lista
        if (ghosts.isNotEmpty()) runCatching { android.media.MediaScannerConnection.scanFile(ctx, ghosts.toTypedArray(), null, null) }
        // orden "natural" por nombre de archivo: así "01. …", "02. …" quedan en el orden de tu playlist
        val everything = out.sortedWith(compareBy(NaturalOrder) { it.fileName })
        byId.clear(); everything.forEach { byId[it.id] = it }
        // mismo tema más de una vez (mismo título, artista y duración): el de mejor calidad es el que conviene dejar
        val dups = everything.groupBy { "${it.title.lowercase().trim()}|${it.mainArtist.lowercase().trim()}|${(it.durationMs + 1500) / 3000}" }
            .values.filter { it.size > 1 }
            .map { g ->
                val best = g.maxWith(compareBy<LocalTrack>({ if (it.isFlac) 1 else 0 }, { kbps(it) }))
                DupGroup(best, g - best)
            }
        val sorted = everything
        byKey.clear(); everything.forEach { byKey[it.key] = it }
        val albums = sorted.groupBy { it.albumId }.map { (id, ts) ->
            val byNo = ts.sortedWith(compareBy<LocalTrack> { it.trackNo }.thenBy(NaturalOrder) { it.fileName })
            LocalAlbum(id, ts.first().album, ts.groupingBy { it.mainArtist }.eachCount().maxBy { it.value }.key, byNo)
        }.sortedBy { it.title.lowercase() }
        val artistMap = LinkedHashMap<String, MutableList<LocalTrack>>()
        sorted.forEach { t -> t.artists.forEach { a -> artistMap.getOrPut(a) { mutableListOf() } += t } }
        val artists = artistMap.map { (name, ts) ->
            val ids = ts.map { it.albumId }.toSet()
            LocalArtist(name, ts, albums.filter { it.id in ids && it.artist == name })
        }.sortedBy { it.name.lowercase() }
        val folders = sorted.groupBy { it.folder }.map { (p, ts) -> LocalFolder(p, ts) }.sortedBy { it.path.lowercase() }
        val snap = Snapshot(sorted, albums, artists, folders, loaded = true, ghosts = ghosts.size, duplicates = dups)
        _state.value = snap
        // con la lista ya completa: borrar las tapas de temas que ya no están
        if (sorted.isNotEmpty()) cleanCovers(snap)
    }

    // se compara carpeta por carpeta (no por pedazos de texto), para no ocultar algo como "Music/Ringtones Remix/"
    private val notMusic = setOf("whatsapp", "whatsapp audio", "whatsapp voice notes", "telegram", "telegram audio", "signal", "recordings", "voice recorder", "call", "call recordings", "callrecord", "notifications", "ringtones", "alarms")
    private fun isNotMusicFolder(rel: String): Boolean {
        val r = rel.lowercase()
        // Android/media/ es donde guardan WhatsApp, Telegram, etc. en los Android nuevos
        return r.startsWith("android/media/") || r.split('/').any { it.trim() in notMusic }
    }

    /** Calidad aproximada sin abrir el archivo: tamaño / duración. */
    fun kbps(t: LocalTrack): Long = if (t.durationMs > 0) t.size * 8 / t.durationMs else 0

    // ---------- Info del archivo (calidad real, letra) y tapas ----------

    private val infoCache = ConcurrentHashMap<Long, FileInfo>()
    fun cachedInfo(t: LocalTrack) = infoCache[t.id]

    suspend fun info(t: LocalTrack): FileInfo? = infoCache[t.id] ?: withContext(Dispatchers.IO) {
        val r = if (t.isFlac) FlacReader.read(ctx, t.uri, wantPicture = false)?.info else null
        (r ?: probe(t)).also { infoCache[t.id] = it }
    }

    /**
     * Para lo que no es FLAC (M4A, MP3…): le pregunta a Android qué códec tiene adentro.
     * Un .m4a puede ser AAC (con pérdida), ALAC (sin pérdida) o Dolby Atmos.
     */
    private fun probe(t: LocalTrack): FileInfo {
        val ex = android.media.MediaExtractor()
        return try {
            ex.setDataSource(ctx, t.uri, null)
            val f = (0 until ex.trackCount).map { ex.getTrackFormat(it) }.firstOrNull { it.getString(android.media.MediaFormat.KEY_MIME).orEmpty().startsWith("audio/") }
                ?: return FileInfo(0, 0, 0, null, codec = ext(t), lossless = null)
            val mime = f.getString(android.media.MediaFormat.KEY_MIME).orEmpty().lowercase()
            fun int(k: String) = if (f.containsKey(k)) runCatching { f.getInteger(k) }.getOrDefault(0) else 0
            val rate = int(android.media.MediaFormat.KEY_SAMPLE_RATE)
            val ch = int(android.media.MediaFormat.KEY_CHANNEL_COUNT)
            val kbps = (int(android.media.MediaFormat.KEY_BIT_RATE) / 1000).takeIf { it > 0 }
                ?: if (t.durationMs > 0) (t.size * 8 / t.durationMs).toInt() else 0
            val (codec, lossless) = when {
                mime.contains("alac") -> "ALAC" to true
                mime.contains("flac") -> "FLAC" to true
                mime.contains("raw") || mime.contains("wav") -> "WAV" to true
                mime.contains("eac3") || mime.contains("ac4") || mime.contains("ac3") -> "Dolby Atmos" to false
                mime.contains("mp4a") || mime.contains("aac") -> "AAC" to false
                mime.contains("mpeg") -> "MP3" to false
                mime.contains("opus") -> "Opus" to false
                mime.contains("vorbis") -> "Vorbis" to false
                else -> ext(t) to null
            }
            val bits = if (codec == "ALAC") alacBits(f) else if (lossless == true) 16 else 0
            FileInfo(rate, bits, ch, null, codec = codec, lossless = lossless, kbps = kbps)
        } catch (e: Exception) {
            FileInfo(0, 0, 0, null, codec = ext(t), lossless = null)
        } finally { ex.release() }
    }

    private fun ext(t: LocalTrack) = t.fileName.substringAfterLast('.', "").uppercase().ifBlank { "?" }

    /** Bits del ALAC: vienen en su configuración (la "cookie"), 5 bytes después del inicio. */
    private fun alacBits(f: android.media.MediaFormat): Int = runCatching {
        val b = f.getByteBuffer("csd-0") ?: return 16
        val a = ByteArray(b.remaining()); b.duplicate().get(a)
        // a veces viene con la cabecera del átomo ("....alac" + 4 bytes de versión) delante
        // la configuración son 24 bytes; delante puede venir versión/flags (4) o la cabecera entera del átomo (12)
        val off = when {
            a.size >= 36 && String(a, 4, 4, Charsets.US_ASCII) == "alac" -> 12
            a.size == 28 -> 4
            else -> 0
        }
        a[off + 5].toInt().takeIf { it in 8..32 } ?: 16
    }.getOrDefault(16)

    /** Temas que no están en calidad sin pérdida (para volver a bajarlos). */
    suspend fun lossy(onProgress: (Int, Int) -> Unit = { _, _ -> }): List<Pair<LocalTrack, FileInfo>> {
        val all = state.value.tracks.filter { !it.isFlac }
        return all.mapIndexedNotNull { i, t ->
            onProgress(i + 1, all.size)
            val inf = info(t) ?: return@mapIndexedNotNull null
            if (inf.lossless == true) null else t to inf
        }
    }

    private val coverDir by lazy { File(ctx.cacheDir, "tapas").apply { mkdirs() } }
    /** Tapas bajadas de internet: en la memoria de la app (no en caché), así no se vuelven a buscar. */
    private val onlineDir by lazy { File(ctx.filesDir, "tapas_internet").apply { mkdirs() } }
    private val coverLock = Semaphore(3)
    private val onlineLock = Semaphore(1)
    fun coverFile(t: LocalTrack) = File(coverDir, "a${t.albumId}.jpg")
    private fun noneFile(t: LocalTrack) = File(coverDir, "a${t.albumId}.none")

    /** Un archivo por disco (artista + álbum); si el tema no tiene álbum, por tema. */
    private fun onlineKey(t: LocalTrack): String {
        val base = if (t.album == "Sin álbum") "${t.mainArtist}|${t.title}" else "${t.mainArtist}|${t.album}"
        val md = java.security.MessageDigest.getInstance("SHA-1").digest(base.lowercase().toByteArray())
        return md.take(10).joinToString("") { "%02x".format(it) }
    }
    fun onlineFile(t: LocalTrack) = File(onlineDir, onlineKey(t) + ".jpg")
    private fun notFoundFile(t: LocalTrack) = File(onlineDir, onlineKey(t) + ".nf")
    private fun failedFile(t: LocalTrack) = File(onlineDir, onlineKey(t) + ".err")

    /** Devuelve la tapa (la del archivo, o la de internet si no trae) o null si no hay. */
    suspend fun cover(t: LocalTrack): File? {
        val f = coverFile(t)
        if (f.exists()) return f
        onlineFile(t).takeIf { it.exists() }?.let { return it }
        if (!noneFile(t).exists()) {
            val got = coverLock.withPermit {
                withContext(Dispatchers.IO) {
                    if (f.exists()) return@withContext f
                    val bytes: ByteArray? = (if (t.isFlac) FlacReader.read(ctx, t.uri, wantPicture = true)?.picture else null)
                        ?: runCatching { MediaMetadataRetriever().run { try { setDataSource(ctx, t.uri); embeddedPicture } finally { release() } } }.getOrNull()
                    val ok = when {
                        bytes != null -> runCatching { f.writeBytes(bytes) }.isSuccess
                        else -> runCatching {
                            val bmp = ctx.contentResolver.loadThumbnail(t.uri, Size(800, 800), null)
                            f.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                        }.isSuccess
                    }
                    if (ok) f else { f.delete(); noneFile(t).createNewFile(); null }
                }
            }
            if (got != null) return got
        }
        return online(t)
    }

    /** Busca la tapa en internet una sola vez por disco. Si no hay, no se vuelve a buscar; si falló la conexión, se reintenta en un día. */
    private suspend fun online(t: LocalTrack): File? {
        val out = onlineFile(t)
        if (notFoundFile(t).exists()) return null
        failedFile(t).takeIf { it.exists() && System.currentTimeMillis() - it.lastModified() < 24 * 3600_000L }?.let { return null }
        return onlineLock.withPermit {
            if (out.exists()) return@withPermit out
            if (notFoundFile(t).exists()) return@withPermit null
            when (val r = CoverSearch.find(t)) {
                is CoverSearch.Result.Found -> withContext(Dispatchers.IO) {
                    runCatching { val tmp = File(out.path + ".tmp"); tmp.writeBytes(r.bytes); tmp.renameTo(out) }
                    failedFile(t).delete()
                    out.takeIf { it.exists() }
                }
                CoverSearch.Result.NotFound -> { withContext(Dispatchers.IO) { notFoundFile(t).createNewFile(); failedFile(t).delete() }; null }
                CoverSearch.Result.Error -> { withContext(Dispatchers.IO) { failedFile(t).apply { delete(); createNewFile() } }; null }
            }.also { kotlinx.coroutines.delay(250) } // sin apurar a los servicios
        }
    }

    /** Si un tema ya no está, se borran sus tapas (la sacada del archivo y la de internet). */
    private fun cleanCovers(snap: Snapshot) {
        runCatching {
            val albumIds = snap.tracks.map { "a${it.albumId}" }.toHashSet()
            coverDir.listFiles()?.forEach { f -> if (f.nameWithoutExtension !in albumIds) f.delete() }
            val keys = snap.tracks.map { onlineKey(it) }.toHashSet()
            onlineDir.listFiles()?.forEach { f -> if (f.name.substringBefore('.') !in keys) f.delete() }
        }
    }

    fun coverUri(t: LocalTrack): Uri? = (coverFile(t).takeIf { it.exists() } ?: onlineFile(t).takeIf { it.exists() })?.let { Uri.fromFile(it) }
}

/** "2. tema" antes que "10. tema". */
object NaturalOrder : Comparator<String> {
    private val chunk = Regex("""\d+|\D+""")
    override fun compare(a: String, b: String): Int {
        val x = chunk.findAll(a.lowercase()).map { it.value }.toList()
        val y = chunk.findAll(b.lowercase()).map { it.value }.toList()
        for (i in 0 until minOf(x.size, y.size)) {
            val p = x[i]; val q = y[i]
            val c = if (p[0].isDigit() && q[0].isDigit()) (p.toBigInteger().compareTo(q.toBigInteger())).takeIf { it != 0 } ?: p.length.compareTo(q.length) else p.compareTo(q)
            if (c != 0) return c
        }
        return x.size.compareTo(y.size)
    }
}
