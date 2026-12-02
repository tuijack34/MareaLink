package uy.gero.marealocal

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Salida bit-perfect a un DAC USB (Android 14+): le pide a Android que no mezcle ni cambie la
 * frecuencia, así el DAC recibe el archivo tal cual (24-bit/96 kHz llega como 24-bit/96 kHz).
 * Depende del teléfono: si Samsung no lo ofrece para tu DAC, se ve en el estado.
 */
object BitPerfect {
    private val _status = MutableStateFlow<String?>(null)
    val status: StateFlow<String?> = _status
    private val _active = MutableStateFlow(false)
    val active: StateFlow<Boolean> = _active

    private val media = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
    private var lastDevice: AudioDeviceInfo? = null

    fun enabled(ctx: Context) = LocalApp.instance.prefs.getBoolean("bitPerfect", true)

    fun apply(ctx: Context, rate: Int, bits: Int) {
        if (Build.VERSION.SDK_INT < 34) { set("Android ${Build.VERSION.RELEASE}: sin modo bit-perfect (hace falta Android 14)", false); return }
        val am = ctx.getSystemService(AudioManager::class.java)
        val dev = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.type == AudioDeviceInfo.TYPE_USB_HEADSET || it.type == AudioDeviceInfo.TYPE_USB_DEVICE }
        if (!enabled(ctx)) { clear(am); set("Bit-perfect apagado: sale por el mezclador de Android", false); return }
        if (dev == null) { clear(am); set("Sin DAC USB: sale por el mezclador de Android", false); return }
        val options = runCatching { am.getSupportedMixerAttributes(dev) }.getOrDefault(emptyList())
            .filter { it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT }
        if (options.isEmpty()) { set("Este teléfono no ofrece bit-perfect para ${dev.productName}", false); return }
        if (rate <= 0) { set("No pude leer la frecuencia del archivo", false); return }
        fun rank(enc: Int) = when (enc) {
            AudioFormat.ENCODING_PCM_FLOAT -> 4
            AudioFormat.ENCODING_PCM_32BIT -> 3
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> 2
            AudioFormat.ENCODING_PCM_16BIT -> 1
            else -> 0
        }
        val pick = options.filter { it.format.sampleRate == rate }.maxByOrNull { rank(it.format.encoding) }
        if (pick == null) {
            val rates = options.map { it.format.sampleRate }.distinct().sorted().joinToString(", ") { "${it / 1000}" }
            set("${dev.productName} no acepta ${rate / 1000} kHz en bit-perfect (acepta: $rates kHz)", false); return
        }
        val ok = runCatching { am.setPreferredMixerAttributes(media, dev, pick) }.getOrDefault(false)
        lastDevice = dev
        set(if (ok) "Bit-perfect · ${if (bits > 0) "$bits-bit / " else ""}${"%.1f".format(rate / 1000f).removeSuffix(".0")} kHz → ${dev.productName}" else "Android rechazó el modo bit-perfect para ${dev.productName}", ok)
    }

    private fun clear(am: AudioManager) {
        val d = lastDevice ?: return
        if (Build.VERSION.SDK_INT >= 34) runCatching { am.clearPreferredMixerAttributes(media, d) }
        lastDevice = null
    }

    private fun set(s: String, ok: Boolean) { _status.value = s; _active.value = ok }
}
