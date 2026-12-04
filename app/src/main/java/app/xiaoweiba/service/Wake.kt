package app.xiaoweiba.service

import android.content.Context
import android.os.Handler
import android.os.Looper
import app.xiaoweiba.collect.DataHub
import app.xiaoweiba.data.Store
import app.xiaoweiba.health.Health

/**
 * Whether Autosign's background work (data collection, health checks, the ongoing notification)
 * is running. 常駐: always. 只在用指定 App 時: wakes when a chosen app (or Autosign itself) comes
 * to the front, goes back to sleep [GRACE_MS] after leaving them.
 */
object Wake {
    private const val GRACE_MS = 2 * 60_000L
    @Volatile var awake = false
        private set
    private val handler = Handler(Looper.getMainLooper())
    private var appCtx: Context? = null
    private val sleep = Runnable { goSleep() }

    private fun onDemand() = Store.current.global.onDemand

    /** A chosen app / Autosign is in front (or 常駐 mode): make sure everything runs. */
    fun enter(context: Context) {
        appCtx = context.applicationContext
        handler.removeCallbacks(sleep)
        if (!awake) {
            awake = true
            DataHub.start()
            Health.start()
        }
        StatusService.start(context)
    }

    /** Some other app is in front: in 只在用指定 App 時 mode, sleep after a short grace period. */
    fun leave(context: Context) {
        appCtx = context.applicationContext
        if (!onDemand() || !awake) return
        handler.removeCallbacks(sleep)
        handler.postDelayed(sleep, GRACE_MS)
    }

    /** Mode switched in 設定. */
    fun modeChanged(context: Context) {
        if (!onDemand()) enter(context)
    }

    private fun goSleep() {
        if (!onDemand() || !awake) return
        awake = false
        DataHub.stop()
        Health.stop()
        appCtx?.let { StatusService.stop(it) }
    }
}
