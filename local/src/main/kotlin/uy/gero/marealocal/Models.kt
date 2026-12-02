package uy.gero.marealocal

import android.net.Uri

/** Un tema guardado en el teléfono (sale de la biblioteca de Android, MediaStore). */
data class LocalTrack(
    val id: Long,
    val uri: Uri,
    val title: String,
    val artists: List<String>,
    val album: String,
    val albumId: Long,
    val durationMs: Long,
    val trackNo: Int,
    val fileName: String,
    val folder: String,
    val dateAdded: Long,
    val mime: String,
    val size: Long,
) {
    val artistLine: String get() = artists.joinToString(", ")
    val mainArtist: String get() = artists.firstOrNull() ?: "Desconocido"
    val mediaId: String get() = id.toString()
    val durationSec: Int get() = (durationMs / 1000).toInt()
    val isFlac: Boolean get() = mime.contains("flac", true) || fileName.endsWith(".flac", true)
    /** Identifica el archivo aunque Android le cambie el id al volver a indexar (carpeta + nombre). */
    val key: String get() = folder + fileName
}

data class LocalAlbum(val id: Long, val title: String, val artist: String, val tracks: List<LocalTrack>, val year: Int? = null)
data class LocalArtist(val name: String, val tracks: List<LocalTrack>, val albums: List<LocalAlbum>)
data class LocalFolder(val path: String, val tracks: List<LocalTrack>) {
    val name: String get() = path.trimEnd('/').substringAfterLast('/').ifBlank { path }
}

data class LyricLine(val timeMs: Long, val text: String)
data class Lyrics(val plain: String?, val synced: List<LyricLine>?, val source: String)

/** Lo que sale de leer el archivo: formato real, calidad y lo que trae adentro (letra). */
data class FileInfo(
    val sampleRate: Int,
    val bits: Int,
    val channels: Int,
    val lyrics: String?,
    /** FLAC, ALAC, AAC, MP3, Dolby Atmos… */
    val codec: String = "FLAC",
    /** null = no se pudo saber */
    val lossless: Boolean? = true,
    val kbps: Int = 0,
) {
    private val khz: String get() = if (sampleRate % 1000 == 0) "${sampleRate / 1000} kHz" else "%.1f kHz".format(sampleRate / 1000f)
    val quality: String get() = listOfNotNull(
        bits.takeIf { it > 0 && lossless == true }?.let { "$it-bit" },
        kbps.takeIf { it > 0 && lossless != true }?.let { "$it kbps" },
        sampleRate.takeIf { it > 0 }?.let { khz },
    ).joinToString(" · ")
    val hiRes: Boolean get() = lossless == true && (bits > 16 || sampleRate > 48000)
}

fun parseLrc(lrc: String): List<LyricLine> {
    val re = Regex("""\[(\d+):(\d+)(?:[.:](\d+))?]""")
    return lrc.lineSequence().flatMap { line ->
        val stamps = re.findAll(line).toList()
        if (stamps.isEmpty()) return@flatMap emptySequence()
        val text = line.substring(stamps.last().range.last + 1).trim()
        stamps.asSequence().map { m ->
            val min = m.groupValues[1].toLong(); val sec = m.groupValues[2].toLong()
            val frac = m.groupValues[3]
            val ms = if (frac.isEmpty()) 0L else frac.padEnd(3, '0').take(3).toLong()
            LyricLine(min * 60_000 + sec * 1000 + ms, text)
        }
    }.sortedBy { it.timeMs }.toList()
}

fun fmtTime(sec: Float): String {
    val s = sec.toInt().coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}

fun totalDuration(tracks: List<LocalTrack>): String {
    val m = tracks.sumOf { it.durationMs } / 60000
    return if (m >= 60) "${m / 60} h ${m % 60} min" else "$m min"
}
