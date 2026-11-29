package com.litephone.launcher

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter

class LiteApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Theme.app = this
        Ui.ACCENT = Look.accent(this)
        // Texted unlock codes were removed; clear anything an earlier version saved.
        Prefs.get(this).edit()
            .remove("unlock_codes").remove("unlock_codes_salt").remove("unlock_code_minutes")
            .remove("holder_name").remove("holder_phone")
            .apply()
        // Background checks are nice-to-have: never let them stop the app starting.
        try { Watchdog.schedule(this) } catch (e: Exception) { }
        try { Updater.scheduleDaily(this) } catch (e: Exception) { }
        // Forget cached app names/icons when apps are installed, updated or removed.
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                Policy.onPackagesChanged()
                packagesVersion++
            }
        }
        try {
            if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            else registerReceiver(receiver, filter)
        } catch (e: Exception) { }
    }

    companion object {
        /** Bumped whenever apps change, so screens know to rebuild their lists. */
        @Volatile var packagesVersion = 0
    }
}
