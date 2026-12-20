package com.chery.eq7.launcher.media

import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService

/**
 * Required on Android 9 so MediaSessionManager.getActiveSessions() can read
 * real track metadata, playback state, and album art from active music apps.
 */
class MediaNotificationListener : NotificationListenerService() {
    companion object {
        fun componentName(context: Context): ComponentName =
            ComponentName(context, MediaNotificationListener::class.java)

        fun isEnabled(context: Context): Boolean {
            return runCatching {
                val flat = Settings.Secure.getString(
                    context.contentResolver,
                    "enabled_notification_listeners"
                ) ?: return false
                val target = componentName(context).flattenToString()
                flat.split(":").any { it.equals(target, ignoreCase = true) }
            }.getOrDefault(false)
        }
    }
}
