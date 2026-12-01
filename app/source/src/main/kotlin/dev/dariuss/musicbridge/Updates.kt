package dev.dariuss.musicbridge

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build

/**
 * This app has no internet access, so the Music Controls plugin (inside Discord) looks up the newest
 * version and passes its number here. A newer one shows a notification once and a banner in the app.
 */
object Updates {
    const val APK_URL = "https://github.com/dariussbezy/Music-Controls/raw/main/app/MusicControls.apk"
    private const val CHANNEL = "updates"
    private const val NOTIFICATION_ID = 1

    private fun prefs(context: Context) = context.getSharedPreferences("updates", Context.MODE_PRIVATE)

    fun installed(context: Context): Long {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        @Suppress("DEPRECATION")
        return if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
    }

    fun available(context: Context) = prefs(context).getLong("latest", 0L) > installed(context)

    /** Remembers the newest version and, the first time each one is seen, shows a notification. */
    fun offer(context: Context, latest: Long) {
        val prefs = prefs(context)
        prefs.edit().putLong("latest", latest).apply()
        if (latest <= installed(context) || prefs.getLong("notified", 0L) >= latest) return
        prefs.edit().putLong("notified", latest).apply()
        notify(context)
    }

    fun download(context: Context) {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(APK_URL)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun notify(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, "App updates", NotificationManager.IMPORTANCE_LOW),
            )
        }
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(Intent.ACTION_VIEW, Uri.parse(APK_URL)),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(context, CHANNEL)
        else @Suppress("DEPRECATION") Notification.Builder(context)
        val notification = builder
            .setSmallIcon(R.drawable.ic_stat_note)
            .setContentTitle("Music Controls update available")
            .setContentText("Tap to download it, then open the file to install it over this version.")
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        // Without the notification permission (Android 13+) this does nothing; the banner in the app still shows.
        runCatching { manager.notify(NOTIFICATION_ID, notification) }
    }
}
