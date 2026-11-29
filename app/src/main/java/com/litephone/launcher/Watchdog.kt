package com.litephone.launcher

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.service.notification.NotificationListenerService

/**
 * Keeps an eye on Lite Phone's own pieces. Android sometimes switches the app
 * blocker or notification access off (after an update, or to save battery);
 * when that happens a notification says so instead of it going unnoticed.
 */
object Watchdog {
    private const val CHANNEL = "watchdog"
    private const val ID_GUARD = 101
    private const val ID_NOTIF = 102
    private const val K_NOTIF_SEEN = "watch_notif_seen"
    private const val JOB_ID = 77

    fun ignoresBatteryLimits(ctx: Context): Boolean =
        ctx.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(ctx.packageName) == true

    @android.annotation.SuppressLint("BatteryLife")
    fun batteryIntent(ctx: Context): Intent =
        Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            android.net.Uri.parse("package:${ctx.packageName}"))

    fun canNotify(ctx: Context) = Build.VERSION.SDK_INT < 33 ||
        ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** Hourly background check (and the daily update check). */
    fun schedule(ctx: Context) {
        val js = ctx.getSystemService(JobScheduler::class.java) ?: return
        if (js.getPendingJob(JOB_ID) != null) return
        js.schedule(
            JobInfo.Builder(JOB_ID, ComponentName(ctx, WatchJob::class.java))
                .setPeriodic(60 * 60 * 1000L)
                .setPersisted(true)
                .build()
        )
    }

    /** Posts or clears the warnings. Cheap; safe to call often. */
    fun check(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        val armed = Prefs.isArmed(ctx)

        val guardOff = armed && !Policy.isGuardEnabled(ctx)
        if (guardOff) post(ctx, nm, ID_GUARD, "App blocker is off",
            "Android switched off Lite Phone's app blocker, so nothing is being blocked. Ask the passcode holder to turn it back on.")
        else nm.cancel(ID_GUARD)

        val sp = Prefs.get(ctx)
        val access = Policy.hasNotificationAccess(ctx)
        if (access) {
            if (!sp.getBoolean(K_NOTIF_SEEN, false)) sp.edit().putBoolean(K_NOTIF_SEEN, true).apply()
            // Access is on but Android stopped the listener: ask for it back.
            if (!BadgeService.connected) try {
                NotificationListenerService.requestRebind(ComponentName(ctx, BadgeService::class.java))
            } catch (e: Exception) { }
            nm.cancel(ID_NOTIF)
        } else if (armed && sp.getBoolean(K_NOTIF_SEEN, false)) {
            post(ctx, nm, ID_NOTIF, "Notification access is off",
                "Call and text counts are gone and blocked apps' notifications will show. Turn it back on from the protection checklist.")
        } else nm.cancel(ID_NOTIF)
    }

    private fun post(ctx: Context, nm: NotificationManager, id: Int, title: String, text: String) {
        if (!canNotify(ctx)) return
        ensureChannel(nm)
        val open = PendingIntent.getActivity(
            ctx, id, Intent(ctx, LauncherActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        nm.notify(id, Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setOnlyAlertOnce(true)
            .build())
    }

    fun ensureChannel(nm: NotificationManager) {
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Lite Phone alerts", NotificationManager.IMPORTANCE_DEFAULT))
        }
    }
}

class WatchJob : JobService() {
    override fun onStartJob(params: JobParameters?): Boolean {
        Watchdog.check(this)
        return false
    }

    override fun onStopJob(params: JobParameters?) = false
}
