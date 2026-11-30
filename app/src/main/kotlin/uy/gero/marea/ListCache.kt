package uy.gero.marea

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Guarda en el teléfono los temas de cada lista (tus me gusta, cada playlist) para mostrarlas
 * al instante la próxima vez, mientras se actualizan desde TIDAL en el fondo.
 */
object ListCache {
    private val dir by lazy { File(MareaApp.instance.filesDir, "listas").apply { mkdirs() } }
    private fun file(key: String) = File(dir, key.replace(Regex("[^A-Za-z0-9_-]"), "_") + ".json")

    suspend fun read(key: String): List<Track>? = withContext(Dispatchers.IO) {
        runCatching {
            val f = file(key)
            if (!f.exists()) return@runCatching null
            val arr = JSONArray(f.readText())
            (0 until arr.length()).map { fromJson(arr.getJSONObject(it)) }
        }.getOrNull()
    }

    suspend fun write(key: String, tracks: List<Track>) = withContext(Dispatchers.IO) {
        runCatching {
            val arr = JSONArray()
            tracks.forEach { arr.put(toJson(it)) }
            val tmp = File(dir, file(key).name + ".tmp")
            tmp.writeText(arr.toString())
            tmp.renameTo(file(key))
        }
    }

    private fun toJson(t: Track) = JSONObject().apply {
        put("id", t.id); put("title", t.title); putOpt("version", t.version); put("dur", t.durationSec)
        put("explicit", t.explicit); put("tags", JSONArray(t.tags))
        put("artists", JSONArray().apply { t.artists.forEach { put(JSONObject().put("id", it.id).put("name", it.name)) } })
        putOpt("albumId", t.albumId); putOpt("albumTitle", t.albumTitle); putOpt("cover", t.cover); putOpt("coverLarge", t.coverLarge)
        t.trackNumber?.let { put("n", it) }; putOpt("isrc", t.isrc)
    }

    private fun fromJson(o: JSONObject): Track {
        fun str(k: String) = if (o.isNull(k) || !o.has(k)) null else o.optString(k).takeIf { it.isNotEmpty() }
        val tags = o.optJSONArray("tags")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList()
        val artists = o.optJSONArray("artists")?.let { a -> (0 until a.length()).map { val x = a.getJSONObject(it); ArtistRef(x.getString("id"), x.getString("name")) } } ?: emptyList()
        return Track(
            id = o.getString("id"), title = o.getString("title"), version = str("version"), durationSec = o.optInt("dur"),
            explicit = o.optBoolean("explicit"), tags = tags, artists = artists, albumId = str("albumId"), albumTitle = str("albumTitle"),
            cover = str("cover"), coverLarge = str("coverLarge"), trackNumber = if (o.has("n")) o.getInt("n") else null, isrc = str("isrc"),
        )
    }
}
