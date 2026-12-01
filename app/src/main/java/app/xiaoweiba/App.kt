package app.xiaoweiba

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import app.xiaoweiba.collect.DataHub
import app.xiaoweiba.data.Store
import app.xiaoweiba.health.Health

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        app.xiaoweiba.data.PasteLog.init(this)
        DataHub.init(this)
        Health.init(this)
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_SERVICE, "常駐通知", NotificationManager.IMPORTANCE_MIN))
        nm.createNotificationChannel(NotificationChannel(CH_HEALTH, "Health check", NotificationManager.IMPORTANCE_DEFAULT))
        nm.createNotificationChannel(NotificationChannel(CH_WEATHER, "天氣通知", NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(NotificationChannel(CH_WEATHER_QUIET, "天氣通知（勿擾時段）", NotificationManager.IMPORTANCE_LOW))
    }

    companion object {
        const val CH_SERVICE = "service"
        const val CH_HEALTH = "health"
        const val CH_WEATHER = "weather"
        const val CH_WEATHER_QUIET = "weather_quiet"
    }
}
