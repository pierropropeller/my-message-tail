package app.xiaoweiba.service

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.xiaoweiba.App
import app.xiaoweiba.R
import app.xiaoweiba.a11y.A11yState
import app.xiaoweiba.collect.DataHub
import app.xiaoweiba.collect.has
import app.xiaoweiba.data.Store
import app.xiaoweiba.health.Health
import app.xiaoweiba.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Foreground service: keeps data collection and health checks alive while the user is in other
 * apps (type location so the address keeps updating on mobile data). Overlays themselves live in
 * the accessibility service.
 */
class StatusService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        goForeground(A11yState.connected.value)
        DataHub.start()
        Health.start()
        scope.launch { A11yState.connected.collect { goForeground(it) } }
    }

    private fun goForeground(a11yOn: Boolean) {
        val type = if (has(Manifest.permission.ACCESS_FINE_LOCATION) || has(Manifest.permission.ACCESS_COARSE_LOCATION)) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        } else ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        runCatching { ServiceCompat.startForeground(this, 1, notification(a11yOn), type) }
            .onFailure { runCatching { ServiceCompat.startForeground(this, 1, notification(a11yOn), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) } }
    }

    private fun notification(a11yOn: Boolean): Notification {
        val intent = if (a11yOn) Intent(this, MainActivity::class.java)
        else Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        val pi = PendingIntent.getActivity(this, 0, intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, App.CH_SERVICE)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(if (a11yOn) "Autosign 運作中" else "無障礙服務關了，點這裡重新開")
            .setOngoing(true)
            .setContentIntent(pi)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        scope.cancel()
        DataHub.stop()
        super.onDestroy()
    }

    companion object {
        fun start(context: Context) {
            if (Store.current.apps.none { it.active }) return
            if (Store.current.global.onDemand && !Wake.awake) return
            runCatching { ContextCompat.startForegroundService(context, Intent(context, StatusService::class.java)) }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, StatusService::class.java)) }
        }
    }
}
