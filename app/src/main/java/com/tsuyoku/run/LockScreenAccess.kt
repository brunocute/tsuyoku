package com.tsuyoku.run

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings

/**
 * Whether the big lock screen stats may open (Android's full-screen intent permission). It is
 * granted by default up to Android 13; from Android 14 Google Play revokes it for apps that
 * aren't calling or alarm apps, and anyone can turn it off in Settings > Apps > Special app
 * access > Full screen intents. Without it the lock screen shows the stats notification instead.
 */
object LockScreenAccess {
    fun canUseFullScreen(context: Context): Boolean =
        Build.VERSION.SDK_INT < 34 || context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()

    /** Opens the system page to allow it (Android 14+). */
    fun openSettings(context: Context) {
        val intent = if (Build.VERSION.SDK_INT >= 34) {
            Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.fromParts("package", context.packageName, null))
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
        }
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}
