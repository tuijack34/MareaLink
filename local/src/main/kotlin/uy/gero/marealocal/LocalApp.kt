package uy.gero.marealocal

import android.app.Application
import android.content.Context

class LocalApp : Application() {
    lateinit var library: Library; private set
    lateinit var collections: Collections; private set
    lateinit var settings: SettingsStore; private set
    val prefs by lazy { getSharedPreferences("local", Context.MODE_PRIVATE) }

    override fun onCreate() {
        super.onCreate()
        instance = this
        library = Library(this)
        collections = Collections(this)
        settings = SettingsStore(prefs)
        Engine.init(this)
        OutputInfo.start(this)
    }

    companion object { lateinit var instance: LocalApp; private set }
}
