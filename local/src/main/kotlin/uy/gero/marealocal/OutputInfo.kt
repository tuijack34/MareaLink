package uy.gero.marealocal

import android.Manifest
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Por dónde sale el sonido: DAC USB, auriculares Bluetooth (clásico o LE Audio), cable o parlante.
 * El códec Bluetooth lo intenta leer con una función interna de Android que las apps comunes
 * normalmente no pueden usar: si el teléfono lo bloquea, se muestra solo el dispositivo.
 */
object OutputInfo {
    data class Output(val kind: Kind, val name: String, val codec: String? = null, val codecBlocked: Boolean = false, val needsPermission: Boolean = false) {
        enum class Kind { USB, BT, LE_AUDIO, WIRED, SPEAKER }
        val label: String get() = when (kind) {
            Kind.USB -> "DAC USB · $name"
            Kind.LE_AUDIO -> "Bluetooth LE Audio · $name · códec LC3"
            Kind.BT -> "Bluetooth · $name" + when {
                codec != null -> " · códec $codec"
                needsPermission -> " · tocá para ver el códec"
                codecBlocked -> " · el teléfono no deja ver el códec"
                else -> ""
            }
            Kind.WIRED -> "Auriculares con cable"
            Kind.SPEAKER -> "Parlante del teléfono"
        }
    }

    private val _out = MutableStateFlow<Output?>(null)
    val output: StateFlow<Output?> = _out
    private lateinit var app: Context
    private var started = false

    fun start(ctx: Context) {
        if (started) return
        started = true
        app = ctx.applicationContext
        val am = app.getSystemService(AudioManager::class.java)
        am.registerAudioDeviceCallback(object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) = refresh()
            override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = refresh()
        }, Handler(Looper.getMainLooper()))
        refresh()
    }

    fun hasBtPermission() = Build.VERSION.SDK_INT < 31 || app.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    fun refresh() {
        if (!started) return
        val am = app.getSystemService(AudioManager::class.java)
        val outs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        fun find(vararg types: Int) = outs.firstOrNull { it.type in types }
        // el orden imita a Android: lo enchufado o conectado gana al parlante
        val usb = find(AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE)
        val le = if (Build.VERSION.SDK_INT >= 31) find(AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER) else null
        val a2dp = find(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)
        val wired = find(AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET)
        _out.value = when {
            usb != null -> Output(Output.Kind.USB, usb.productName.toString())
            le != null -> Output(Output.Kind.LE_AUDIO, le.productName.toString())
            a2dp != null -> Output(Output.Kind.BT, a2dp.productName.toString(), needsPermission = !hasBtPermission()).also { if (hasBtPermission()) readCodec(it) }
            wired != null -> Output(Output.Kind.WIRED, wired.productName.toString())
            else -> Output(Output.Kind.SPEAKER, "Parlante")
        }
    }

    /** Intenta leer el códec A2DP (SBC, AAC, aptX, LDAC, SSC de Samsung…) con la función interna de Android. */
    private fun readCodec(base: Output) {
        val adapter = app.getSystemService(BluetoothManager::class.java)?.adapter ?: return
        runCatching {
            adapter.getProfileProxy(app, object : BluetoothProfile.ServiceListener {
                override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                    val text = runCatching {
                        val dev: BluetoothDevice = proxy.connectedDevices.firstOrNull() ?: return@runCatching null
                        val status = proxy.javaClass.getMethod("getCodecStatus", BluetoothDevice::class.java).invoke(proxy, dev) ?: return@runCatching null
                        val cfg = status.javaClass.getMethod("getCodecConfig").invoke(status) ?: return@runCatching null
                        val type = cfg.javaClass.getMethod("getCodecType").invoke(cfg) as Int
                        val rate = runCatching { cfg.javaClass.getMethod("getSampleRate").invoke(cfg) as Int }.getOrDefault(0)
                        val bits = runCatching { cfg.javaClass.getMethod("getBitsPerSample").invoke(cfg) as Int }.getOrDefault(0)
                        listOfNotNull(codecName(type), bitsName(bits), rateName(rate)).joinToString(" ")
                    }.getOrNull()
                    _out.value = if (text != null) base.copy(codec = text) else base.copy(codecBlocked = true)
                    runCatching { adapter.closeProfileProxy(BluetoothProfile.A2DP, proxy) }
                }
                override fun onServiceDisconnected(profile: Int) {}
            }, BluetoothProfile.A2DP)
        }.onFailure { _out.value = base.copy(codecBlocked = true) }
    }

    // valores de BluetoothCodecConfig (los de Samsung son códecs propios del fabricante)
    private fun codecName(t: Int) = when (t) {
        0 -> "SBC"; 1 -> "AAC"; 2 -> "aptX"; 3 -> "aptX HD"; 4 -> "LDAC"; 5 -> "LC3"
        1000000 -> null
        // los números que no son estándar son códecs del fabricante (en Samsung, el SSC de los Buds)
        else -> "del fabricante (#$t)"
    }
    private fun bitsName(b: Int) = when (b) { 0x1 -> "16-bit"; 0x2 -> "24-bit"; 0x4 -> "32-bit"; else -> null }
    private fun rateName(r: Int) = when (r) { 0x1 -> "44.1 kHz"; 0x2 -> "48 kHz"; 0x4 -> "88.2 kHz"; 0x8 -> "96 kHz"; 0x10 -> "176.4 kHz"; 0x20 -> "192 kHz"; else -> null }
}
