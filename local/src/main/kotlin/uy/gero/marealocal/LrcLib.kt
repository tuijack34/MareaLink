package uy.gero.marealocal

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Letras: primero las que trae el archivo; si no, LRCLIB (base abierta de letras sincronizadas). */
object LyricsSource {
    private val http = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS).build()
    private val cache = HashMap<Long, Lyrics?>()

    suspend fun find(t: LocalTrack): Lyrics? {
        if (cache.containsKey(t.id)) return cache[t.id]
        val embedded = LocalApp.instance.library.info(t)?.lyrics?.let { raw ->
            val lines = parseLrc(raw)
            if (lines.isNotEmpty()) Lyrics(null, lines, "archivo") else Lyrics(raw, null, "archivo")
        }
        val result = embedded?.takeIf { it.synced != null } ?: runCatching { online(t) }.getOrNull() ?: embedded
        cache[t.id] = result
        return result
    }

    private suspend fun online(t: LocalTrack): Lyrics? {
        val title = t.title.replace(Regex("""\s*\((feat|with)\.?[^)]*\)""", RegexOption.IGNORE_CASE), "")
        val exact = "https://lrclib.net/api/get".toHttpUrl().newBuilder()
            .addQueryParameter("track_name", title).addQueryParameter("artist_name", t.mainArtist)
            .addQueryParameter("album_name", t.album).addQueryParameter("duration", t.durationSec.toString()).build().toString()
        fetch(exact)?.let { parse(JSONObject(it)) }?.let { return it }
        val search = "https://lrclib.net/api/search".toHttpUrl().newBuilder()
            .addQueryParameter("track_name", title).addQueryParameter("artist_name", t.mainArtist).build().toString()
        val arr = JSONArray(fetch(search) ?: return null)
        val items = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
        val best = items.sortedWith(compareBy<JSONObject>({ it.optString("syncedLyrics").isBlank() }, { kotlin.math.abs(it.optDouble("duration", 0.0) - t.durationSec) }))
            .firstOrNull { kotlin.math.abs(it.optDouble("duration", 0.0) - t.durationSec) < 8 } ?: return null
        return parse(best)
    }

    private fun parse(o: JSONObject): Lyrics? {
        if (o.optBoolean("instrumental")) return null
        val synced = o.optString("syncedLyrics").takeIf { it.isNotBlank() && it != "null" }
        val plain = o.optString("plainLyrics").takeIf { it.isNotBlank() && it != "null" }
        if (synced == null && plain == null) return null
        return Lyrics(plain, synced?.let { parseLrc(it) }?.takeIf { it.isNotEmpty() }, "LRCLIB")
    }

    private suspend fun fetch(url: String): String? = withContext(Dispatchers.IO) {
        http.newCall(Request.Builder().url(url).header("User-Agent", "MareaLocal/0.1 (reproductor personal)").build()).execute().use { r ->
            if (r.code == 404) null else if (!r.isSuccessful) throw IllegalStateException("LRCLIB ${r.code}") else r.body?.string()
        }
    }
}
