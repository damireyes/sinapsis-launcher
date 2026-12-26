package com.damianrdev.sinapsis

import android.app.Application
import com.damianrdev.sinapsis.data.AppRepository
import com.damianrdev.sinapsis.data.HomeStore
import com.damianrdev.sinapsis.data.Prefs

class LauncherApp : Application() {
    lateinit var apps: AppRepository; private set
    lateinit var home: HomeStore; private set

    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        apps = AppRepository(this)
        home = HomeStore(this, apps)
        apps.start()
    }
}
