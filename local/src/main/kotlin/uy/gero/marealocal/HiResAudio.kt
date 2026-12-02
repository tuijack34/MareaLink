package uy.gero.marealocal

import android.content.Context
import android.media.MediaFormat
import android.os.Handler
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.MediaCodecAudioRenderer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector

/**
 * Pide audio en coma flotante al decodificador SOLO para FLAC de más de 16 bits (para no recortarlos a 16).
 * A los de 16 bits (y a todo lo demás) se los deja como siempre: algunos decodificadores (el de Samsung)
 * ignoran el pedido en archivos de 16 bits y devuelven audio entero, que leído como float suena acelerado y saturado.
 */
class HiResRenderersFactory(context: Context) : DefaultRenderersFactory(context) {
    init { setEnableAudioFloatOutput(true) }

    override fun buildAudioRenderers(
        context: Context, extensionRendererMode: Int, mediaCodecSelector: MediaCodecSelector, enableDecoderFallback: Boolean,
        audioSink: AudioSink, eventHandler: Handler, eventListener: AudioRendererEventListener, out: ArrayList<Renderer>,
    ) {
        out.add(HiResAudioRenderer(context, mediaCodecSelector, enableDecoderFallback, eventHandler, eventListener, audioSink))
    }
}

class HiResAudioRenderer(
    context: Context, selector: MediaCodecSelector, fallback: Boolean, handler: Handler, listener: AudioRendererEventListener, sink: AudioSink,
) : MediaCodecAudioRenderer(context, selector, fallback, handler, listener, sink) {

    override fun getMediaFormat(format: Format, codecMimeType: String, codecMaxInputSize: Int, codecOperatingRate: Float): MediaFormat {
        val mf = super.getMediaFormat(format, codecMimeType, codecMaxInputSize, codecOperatingRate)
        if (!(format.sampleMimeType == MimeTypes.AUDIO_FLAC && flacBits(format) > 16)) mf.removeKey(MediaFormat.KEY_PCM_ENCODING)
        return mf
    }

    companion object {
        /** Bits por muestra de un FLAC, leídos de su STREAMINFO (viene en los datos de inicio del decodificador). */
        fun flacBits(format: Format): Int = runCatching {
            val b = format.initializationData.firstOrNull() ?: return 0
            val start = if (b.size >= 42 && String(b, 0, 4, Charsets.US_ASCII) == "fLaC") 8 else if (b.size >= 34) 0 else return 0
            (((b[start + 12].toInt() and 1) shl 4) or ((b[start + 13].toInt() and 0xff) shr 4)) + 1
        }.getOrDefault(0)
    }
}
