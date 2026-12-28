package com.wolfplayz.obsremote

import android.app.Application
import com.wolfplayz.obsremote.data.ObsRepository
import com.wolfplayz.obsremote.data.prefs.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class ObsApp : Application() {

    lateinit var settings: SettingsStore
        private set
    lateinit var repository: ObsRepository
        private set

    /**
     * Application-wide scope for work that must survive leaving a screen
     * (persisting settings/profiles, saving screenshots). UI-scoped coroutines
     * are cancelled the moment a composable leaves composition — e.g. the
     * Connect screen disappears as soon as the connection is established.
     */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        instance = this
        settings = SettingsStore(this)
        repository = ObsRepository(this, settings)
    }

    companion object {
        lateinit var instance: ObsApp
            private set

        val repository: ObsRepository get() = instance.repository
        val settings: SettingsStore get() = instance.settings
    }
}
