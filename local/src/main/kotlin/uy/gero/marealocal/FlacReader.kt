package uy.gero.marealocal

import android.content.Context
import android.net.Uri
import java.io.DataInputStream
import java.io.InputStream

/**
 * Lee la cabecera de un FLAC sin cargar el audio: frecuencia y bits reales (STREAMINFO),
 * la letra si viene en las etiquetas (LYRICS / UNSYNCEDLYRICS) y la tapa embebida (PICTURE).
 */
object FlacReader {
    class Result(val info: FileInfo, val picture: ByteArray?)

    fun read(ctx: Context, uri: Uri, wantPicture: Boolean): Result? = runCatching {
        ctx.contentResolver.openInputStream(uri)?.use { raw -> parse(DataInputStream(raw.buffered(64 * 1024)), wantPicture) }
    }.getOrNull()

    internal fun parse(inp: DataInputStream, wantPicture: Boolean): Result? {
        val head = ByteArray(4); inp.readFully(head)
        if (head[0] == 'I'.code.toByte() && head[1] == 'D'.code.toByte() && head[2] == '3'.code.toByte()) {
            // etiqueta ID3 delante del FLAC (algunos programas la ponen): la salteamos
            val rest = ByteArray(6); inp.readFully(rest)
            val size = (rest[2].toInt() and 0x7f shl 21) or (rest[3].toInt() and 0x7f shl 14) or (rest[4].toInt() and 0x7f shl 7) or (rest[5].toInt() and 0x7f)
            skipFully(inp, size.toLong())
            inp.readFully(head)
        }
        if (String(head, Charsets.US_ASCII) != "fLaC") return null
        var rate = 0; var bits = 0; var ch = 0
        var lyrics: String? = null
        var picture: ByteArray? = null
        var pictureIsFront = false
        while (true) {
            val h = inp.readUnsignedByte()
            val last = h and 0x80 != 0
            val type = h and 0x7f
            val len = (inp.readUnsignedByte() shl 16) or (inp.readUnsignedByte() shl 8) or inp.readUnsignedByte()
            when (type) {
                0 -> {
                    val b = ByteArray(len); inp.readFully(b)
                    rate = ((b[10].toInt() and 0xff) shl 12) or ((b[11].toInt() and 0xff) shl 4) or ((b[12].toInt() and 0xff) shr 4)
                    ch = ((b[12].toInt() shr 1) and 7) + 1
                    bits = (((b[12].toInt() and 1) shl 4) or ((b[13].toInt() and 0xff) shr 4)) + 1
                }
                4 -> {
                    val b = ByteArray(len); inp.readFully(b)
                    lyrics = vorbisLyrics(b)
                }
                6 -> if (wantPicture && (picture == null || !pictureIsFront) && len < 30_000_000) {
                    val b = ByteArray(len); inp.readFully(b)
                    pictureBytes(b)?.let { (kind, data) -> if (picture == null || kind == 3) { picture = data; pictureIsFront = kind == 3 } }
                } else skipFully(inp, len.toLong())
                else -> skipFully(inp, len.toLong())
            }
            if (last) break
        }
        return Result(FileInfo(rate, bits, ch, lyrics, codec = "FLAC", lossless = true), picture)
    }

    private fun le32(b: ByteArray, o: Int) = (b[o].toInt() and 0xff) or ((b[o + 1].toInt() and 0xff) shl 8) or ((b[o + 2].toInt() and 0xff) shl 16) or ((b[o + 3].toInt() and 0xff) shl 24)
    private fun be32(b: ByteArray, o: Int) = ((b[o].toInt() and 0xff) shl 24) or ((b[o + 1].toInt() and 0xff) shl 16) or ((b[o + 2].toInt() and 0xff) shl 8) or (b[o + 3].toInt() and 0xff)

    private fun vorbisLyrics(b: ByteArray): String? {
        var o = 0
        val vendor = le32(b, o); o += 4 + vendor
        val n = le32(b, o); o += 4
        var synced: String? = null; var plain: String? = null
        repeat(n) {
            if (o + 4 > b.size) return@repeat
            val l = le32(b, o); o += 4
            if (l < 0 || o + l > b.size) return@repeat
            val s = String(b, o, l, Charsets.UTF_8); o += l
            val eq = s.indexOf('=')
            if (eq > 0) {
                val key = s.substring(0, eq).uppercase()
                val v = s.substring(eq + 1)
                if (v.isNotBlank()) when (key) {
                    "SYNCEDLYRICS" -> synced = v
                    "LYRICS", "UNSYNCEDLYRICS" -> if (plain == null || Regex("""\[\d+:\d+""").containsMatchIn(v)) plain = v
                }
            }
        }
        return synced ?: plain
    }

    private fun pictureBytes(b: ByteArray): Pair<Int, ByteArray>? {
        var o = 0
        val kind = be32(b, o); o += 4
        val mimeLen = be32(b, o); o += 4 + mimeLen
        val descLen = be32(b, o); o += 4 + descLen
        o += 16
        val len = be32(b, o); o += 4
        if (len <= 0 || o + len > b.size) return null
        return kind to b.copyOfRange(o, o + len)
    }

    private fun skipFully(inp: InputStream, n: Long) {
        var left = n
        while (left > 0) {
            val s = inp.skip(left)
            if (s <= 0) { if (inp.read() < 0) return; left-- } else left -= s
        }
    }
}
