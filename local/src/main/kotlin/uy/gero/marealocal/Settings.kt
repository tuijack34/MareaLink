package uy.gero.marealocal

import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class LocalSettings(
    val accent: Int = 1,
    val pureBlack: Boolean = false,
    val coverColors: Boolean = true,
    /** Cuando se termina la cola, seguir con temas parecidos (mismos artistas, misma carpeta). */
    val autoSuggestions: Boolean = true,
    /** Fold abierto: reproductor al costado de la biblioteca. */
    val sidePane: Boolean = true,
)

class SettingsStore(private val prefs: SharedPreferences) {
    private val _state = MutableStateFlow(
        LocalSettings(
            prefs.getInt("accent", 1), prefs.getBoolean("pureBlack", false), prefs.getBoolean("coverColors", true),
            prefs.getBoolean("autoSuggestions", true), prefs.getBoolean("sidePane", true),
        ),
    )
    val state: StateFlow<LocalSettings> = _state
    val value get() = _state.value

    fun update(f: (LocalSettings) -> LocalSettings) {
        val s = f(_state.value)
        _state.value = s
        prefs.edit().putInt("accent", s.accent).putBoolean("pureBlack", s.pureBlack).putBoolean("coverColors", s.coverColors)
            .putBoolean("autoSuggestions", s.autoSuggestions).putBoolean("sidePane", s.sidePane).apply()
    }
}
