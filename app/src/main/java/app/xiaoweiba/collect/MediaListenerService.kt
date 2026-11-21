package app.xiaoweiba.collect

import android.service.notification.NotificationListenerService

/** Exists only so the user can grant notification access, which unlocks MediaSessionManager. */
class MediaListenerService : NotificationListenerService() {
    override fun onListenerConnected() {
        DataHub.musicChanged()
    }
}
