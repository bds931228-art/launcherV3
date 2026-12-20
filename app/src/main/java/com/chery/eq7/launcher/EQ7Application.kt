package com.chery.eq7.launcher

import android.app.Application
import com.chery.eq7.launcher.util.CrashLogger

class EQ7Application : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashLogger.install(this)
    }
}
