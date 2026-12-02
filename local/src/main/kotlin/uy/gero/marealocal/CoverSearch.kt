package uy.gero.marealocal

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Busca en internet la tapa de un tema que no trae una: primero Deezer, después iTunes.
 * Solo acepta resultados donde el artista coincide, para no poner una tapa equivocada.
 */
object CoverSearch {
    sealed interface Result {
        class Found(val bytes: ByteArray, val source: String) : Result
        /** Se buscó bien y no hay: no se vuelve a buscar. */
        data object NotFound : Result
        /** Sin internet o el servicio falló: se reintenta otro día. */
        data object Error : Result
    }

    private val http = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).build()

    private fun norm(s: String) = java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").replace(Regex("""\s*[(\[].*?[)\]]"""), "").replace(Regex("[^a-z0-9]+"), " ").trim()

    private fun sameArtist(a: String, b: String): Boolean {
        val x = norm(a); val y = norm(b)
        return x.isNotEmpty() && y.isNotEmpty() && (x == y || x.contains(y) || y.contains(x))
    }

    suspend fun find(t: LocalTrack): Result = find(t.mainArtist, t.title, t.album.takeIf { it != "Sin álbum" })

    suspend fun find(artist: String, rawTitle: String, album: String?): Result = withContext(Dispatchers.IO) {
        var anyError = false
        val title = rawTitle.replace(Regex("""\s*\((feat|with)\.?[^)]*\)""", RegexOption.IGNORE_CASE), "")
        val candidates = listOf(::deezer, ::itunes, ::deezerLoose)
        for (search in candidates) {
            val url = runCatching { search(artist, title, album) }.getOrElse { anyError = true; null } ?: continue
            val bytes = runCatching { get(url)?.bytes() }.getOrElse { anyError = true; null }
            if (bytes != null && bytes.size > 2000) return@withContext Result.Found(bytes, if (search == candidates[1]) "iTunes" else "Deezer")
        }
        if (anyError) Result.Error else Result.NotFound
    }

    private fun deezer(artist: String, title: String, album: String?): String? {
        val q = "artist:\"$artist\" track:\"$title\""
        val body = get("https://api.deezer.com/search".toHttpUrl().newBuilder().addQueryParameter("q", q).addQueryParameter("limit", "10").build().toString())?.string() ?: return null
        val data = JSONObject(body).optJSONArray("data") ?: return null
        val items = (0 until data.length()).mapNotNull { data.optJSONObject(it) }.filter { sameArtist(it.optJSONObject("artist")?.optString("name").orEmpty(), artist) }
        val best = items.firstOrNull { album != null && norm(it.optJSONObject("album")?.optString("title").orEmpty()) == norm(album) }
            ?: items.firstOrNull { norm(it.optString("title")) == norm(title) } ?: items.firstOrNull()
        return best?.optJSONObject("album")?.optString("cover_xl")?.takeIf { it.startsWith("http") }
    }

    /** Búsqueda libre ("artista tema"): encuentra cosas que la exacta no, pero igual exige que coincida el artista. */
    private fun deezerLoose(artist: String, title: String, album: String?): String? {
        val body = get("https://api.deezer.com/search".toHttpUrl().newBuilder().addQueryParameter("q", "$artist $title").addQueryParameter("limit", "15").build().toString())?.string() ?: return null
        val data = JSONObject(body).optJSONArray("data") ?: return null
        val items = (0 until data.length()).mapNotNull { data.optJSONObject(it) }.filter { o ->
            sameArtist(o.optJSONObject("artist")?.optString("name").orEmpty(), artist) || (o.optJSONArray("contributors")?.let { c -> (0 until c.length()).any { sameArtist(c.optJSONObject(it)?.optString("name").orEmpty(), artist) } } ?: false)
        }
        val best = items.firstOrNull { norm(it.optString("title")) == norm(title) } ?: items.firstOrNull { norm(it.optString("title")).contains(norm(title)) }
        return best?.optJSONObject("album")?.optString("cover_xl")?.takeIf { it.startsWith("http") }
    }

    private fun itunes(artist: String, title: String, album: String?): String? {
        val body = get("https://itunes.apple.com/search".toHttpUrl().newBuilder().addQueryParameter("term", "$artist $title").addQueryParameter("entity", "song").addQueryParameter("limit", "10").build().toString())?.string() ?: return null
        val res = JSONObject(body).optJSONArray("results") ?: return null
        val items = (0 until res.length()).mapNotNull { res.optJSONObject(it) }.filter { sameArtist(it.optString("artistName"), artist) }
        val best = items.firstOrNull { album != null && norm(it.optString("collectionName")) == norm(album) }
            ?: items.firstOrNull { norm(it.optString("trackName")) == norm(title) } ?: items.firstOrNull()
        return best?.optString("artworkUrl100")?.takeIf { it.startsWith("http") }?.replace("100x100bb", "1000x1000bb")
    }

    private fun get(url: String): okio.BufferedSource? {
        val r = http.newCall(Request.Builder().url(url).header("User-Agent", "MareaLocal/0.2 (reproductor personal)").build()).execute()
        if (r.code == 404) { r.close(); return null }
        if (!r.isSuccessful) { r.close(); throw IllegalStateException("HTTP ${r.code}") }
        val bytes = r.body?.bytes() ?: return null.also { r.close() }
        return okio.Buffer().write(bytes)
    }

    private fun okio.BufferedSource.string() = readUtf8()
    private fun okio.BufferedSource.bytes() = readByteArray()
}
