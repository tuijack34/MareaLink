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
        if (options.isEmpty()) { clear(am); set("Este teléfono no ofrece bit-perfect para ${dev.productName}", false); return }
        if (rate <= 0) { clear(am); set("No pude leer la frecuencia del archivo: sale por el mezclador", false); return }
        // El reproductor manda el audio en coma flotante (PCM float). En bit-perfect Android NO convierte nada,
        // así que el DAC tiene que aceptar exactamente float a la frecuencia del tema. Si no, sale por el mezclador:
        // usar otro formato o dejar la frecuencia del tema anterior suena saturado y acelerado.
        val pick = options.firstOrNull { it.format.sampleRate == rate && it.format.encoding == AudioFormat.ENCODING_PCM_FLOAT }
        if (pick == null) {
            clear(am)
            val rates = options.filter { it.format.encoding == AudioFormat.ENCODING_PCM_FLOAT }.map { it.format.sampleRate }.distinct().sorted()
            set(
                if (rates.isEmpty()) "${dev.productName} no acepta audio en coma flotante en bit-perfect: sale por el mezclador"
                else "${dev.productName} no acepta ${khz(rate)} en bit-perfect (acepta ${rates.joinToString(", ") { khz(it) }}): sale por el mezclador",
                false,
            )
            return
        }
        val ok = runCatching { am.setPreferredMixerAttributes(media, dev, pick) }.getOrDefault(false)
        if (!ok) { clear(am); set("Android rechazó el modo bit-perfect para ${dev.productName}: sale por el mezclador", false); return }
        lastDevice = dev; activeRate = rate
        set("Bit-perfect · ${if (bits > 0) "$bits-bit / " else ""}${khz(rate)} → ${dev.productName}", true)
    }

    private var activeRate = 0

    /** Al arrancar: borra cualquier preferencia que haya quedado de antes (por ejemplo de la versión con el error). */
    fun reset(ctx: Context) {
        if (Build.VERSION.SDK_INT < 34) return
        val am = ctx.getSystemService(AudioManager::class.java)
        am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).filter { it.type == AudioDeviceInfo.TYPE_USB_HEADSET || it.type == AudioDeviceInfo.TYPE_USB_DEVICE }
            .forEach { d -> runCatching { am.clearPreferredMixerAttributes(media, d) } }
        lastDevice = null; activeRate = 0; _active.value = false
    }
    private fun khz(r: Int) = "%.1f".format(r / 1000f).removeSuffix(".0").removeSuffix(",0") + " kHz"

    /**
     * Control de seguridad: cuando el reproductor abre la salida de audio, si no coincide con lo que le pedimos
     * a Android (formato o frecuencia), sacamos el bit-perfect para que nunca suene mal.
     */
    fun verify(ctx: Context, encoding: Int, sampleRate: Int) {
        if (!_active.value) return
        if (encoding != AudioFormat.ENCODING_PCM_FLOAT || sampleRate != activeRate) {
            clear(ctx.getSystemService(AudioManager::class.java))
            set("La salida no coincidía (${khz(sampleRate)}): volví al mezclador para que no suene mal", false)
        }
    }

    private fun clear(am: AudioManager) {
        val d = lastDevice ?: return
        if (Build.VERSION.SDK_INT >= 34) runCatching { am.clearPreferredMixerAttributes(media, d) }
        lastDevice = null; activeRate = 0; _active.value = false
    }

    private fun set(s: String, ok: Boolean) { _status.value = s; _active.value = ok }
}
