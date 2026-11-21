package app.xiaoweiba.collect

import android.service.notification.NotificationListenerService

/**
 * Notification access unlocks MediaSessionManager (music) and lets the mock-location check
 * see whether a fake GPS app has its notification up.
 */
class MediaListenerService : NotificationListenerService() {
    override fun onListenerConnected() {
        instance = this
        DataHub.musicChanged()
    }

    override fun onListenerDisconnected() {
        if (instance === this) instance = null
    }

    companion object {
        @Volatile private var instance: MediaListenerService? = null

        fun hasNotification(pkg: String): Boolean {
            if (pkg.isBlank()) return false
            val s = instance ?: return false
            return runCatching { s.activeNotifications.any { it.packageName == pkg } }.getOrDefault(false)
        }
    }
}
