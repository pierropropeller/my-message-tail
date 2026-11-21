package app.xiaoweiba.collect

import android.Manifest
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.xiaoweiba.App
import app.xiaoweiba.R
import app.xiaoweiba.data.GlobalCfg
import app.xiaoweiba.data.NotifyCfg
import app.xiaoweiba.data.QuietMode

/** 天氣通知 (S2d): rain / ticked warnings → a notification, with 勿擾 handling. */
object WeatherNotify {
    const val RAIN = "RAIN"

    /** Keys already notified while still active ("只一次"). */
    private val notified = mutableSetOf<String>()
    /** Held back during 勿擾 with "之後補發". */
    private val pending = linkedSetOf<String>()

    data class Msg(val title: String, val body: String)

    fun inQuiet(n: NotifyCfg, minutes: Int = Format.nowMinutes()): Boolean {
        if (!n.quietOn || n.quietFrom == n.quietTo) return false
        return if (n.quietFrom < n.quietTo) minutes in n.quietFrom until n.quietTo
        else minutes >= n.quietFrom || minutes < n.quietTo
    }

    private fun fill(t: String, s: Snapshot, g: GlobalCfg, key: String): String {
        val rule = g.weather.rules().firstOrNull { it.code == key }
        val symbol = if (key == RAIN) g.weather.rainSymbol else rule?.symbol.orEmpty()
        val warning = if (key == RAIN) (Format.activeRules(s, g).joinToString(" ") { it.name }) else rule?.name ?: key
        val district = g.weather.district.ifBlank { DataHub.currentDistrict() ?: "" }
        val rain = s.weather?.rainMm?.let { "%.0f mm".format(it) } ?: ""
        return t.replace("%time", Format.clock()).replace("%symbol", symbol).replace("%warning", warning)
            .replace("%district", district).replace("%rainfall", rain)
    }

    fun message(key: String, s: Snapshot, g: GlobalCfg): Msg {
        val n = g.weather.notify
        return if (key == RAIN) Msg(fill(n.rainTitle, s, g, key), fill(n.rainBody, s, g, key))
        else Msg(fill(n.warnTitle, s, g, key), fill(n.warnBody, s, g, key))
    }

    private fun activeKeys(s: Snapshot, g: GlobalCfg): Set<String> {
        val n = g.weather.notify
        val out = mutableSetOf<String>()
        if (n.rainOn && g.weather.rainOn && (s.weather?.rainMm ?: 0.0) > 0.0) out += RAIN
        if (n.warnOn) out += Format.activeCodes(s, g).filter { it in n.codes }
        return out
    }

    /** Called after each weather refresh. [fresh] = new data was fetched this time. */
    @Synchronized
    fun check(ctx: Context, s: Snapshot, g: GlobalCfg, fresh: Boolean) {
        val n = g.weather.notify
        if (!n.enabled || !g.weather.enabled) { notified.clear(); pending.clear(); return }
        val active = activeKeys(s, g)
        notified.retainAll(active)
        pending.retainAll(active)
        val quiet = inQuiet(n)
        if (!quiet && pending.isNotEmpty()) {
            pending.toList().forEach { post(ctx, it, message(it, s, g), silent = false) }
            pending.clear()
        }
        for (key in active) {
            val due = if (n.once) key !in notified else fresh
            if (!due) continue
            notified += key
            if (quiet) when (n.quietMode) {
                QuietMode.SILENT -> post(ctx, key, message(key, s, g), silent = true)
                QuietMode.DROP -> {}
                QuietMode.LATER -> pending += key
            } else post(ctx, key, message(key, s, g), silent = false)
        }
    }

    fun post(ctx: Context, key: String, m: Msg, silent: Boolean) {
        if (!ctx.has(Manifest.permission.POST_NOTIFICATIONS)) return
        val b = NotificationCompat.Builder(ctx, if (silent) App.CH_WEATHER_QUIET else App.CH_WEATHER)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(m.title).setContentText(m.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(m.body))
            .setAutoCancel(true)
        if (silent) b.setSilent(true)
        runCatching { NotificationManagerCompat.from(ctx).notify(300 + (key.hashCode() and 0xFF), b.build()) }
    }

    /** "發一個測試通知". */
    fun test(ctx: Context, s: Snapshot, g: GlobalCfg) {
        val n = g.weather.notify
        if (n.rainOn) post(ctx, RAIN, message(RAIN, s, g), silent = false)
        if (n.warnOn) {
            val code = n.codes.firstOrNull { c -> g.weather.rules().any { it.code == c } } ?: "WRAINB"
            post(ctx, "TEST_$code", message(code, s, g), silent = false)
        }
    }
}
