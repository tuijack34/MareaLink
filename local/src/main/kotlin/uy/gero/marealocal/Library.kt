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
    )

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
        )
        val sel = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} >= 20000"
        ctx.contentResolver.query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, proj, sel, null, null)?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val artistRaw = c.getString(2).orEmpty().takeIf { it != "<unknown>" }.orEmpty()
                val artists = artistRaw.split(';', '/').map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { listOf("Desconocido") }
                val name = c.getString(7).orEmpty()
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
        // orden "natural" por nombre de archivo: así "01. …", "02. …" quedan en el orden de tu playlist
        val sorted = out.sortedWith(compareBy(NaturalOrder) { it.fileName })
        byId.clear(); sorted.forEach { byId[it.id] = it }
        byKey.clear(); sorted.forEach { byKey[it.key] = it }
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
        _state.value = Snapshot(sorted, albums, artists, folders, loaded = true)
    }

    // ---------- Info del archivo (calidad real, letra) y tapas ----------

    private val infoCache = ConcurrentHashMap<Long, FileInfo>()
    fun cachedInfo(t: LocalTrack) = infoCache[t.id]

    suspend fun info(t: LocalTrack): FileInfo? = infoCache[t.id] ?: withContext(Dispatchers.IO) {
        val r = if (t.isFlac) FlacReader.read(ctx, t.uri, wantPicture = false)?.info else null
        (r ?: FileInfo(0, 0, 0, null)).also { infoCache[t.id] = it }
    }

    private val coverDir by lazy { File(ctx.cacheDir, "tapas").apply { mkdirs() } }
    private val coverLock = Semaphore(3)
    fun coverFile(t: LocalTrack) = File(coverDir, "a${t.albumId}.jpg")
    private fun noneFile(t: LocalTrack) = File(coverDir, "a${t.albumId}.none")

    /** Devuelve la tapa (guardada como archivo para que la use Coil y la notificación) o null si el tema no trae. */
    suspend fun cover(t: LocalTrack): File? {
        val f = coverFile(t)
        if (f.exists()) return f
        if (noneFile(t).exists()) return null
        return coverLock.withPermit {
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
    }

    fun coverUri(t: LocalTrack): Uri? = coverFile(t).takeIf { it.exists() }?.let { Uri.fromFile(it) }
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
