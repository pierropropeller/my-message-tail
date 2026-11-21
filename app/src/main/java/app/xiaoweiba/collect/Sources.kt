package app.xiaoweiba.collect

import android.Manifest
import android.annotation.SuppressLint
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.BatteryManager
import android.os.CancellationSignal
import android.provider.CalendarContract
import android.view.inputmethod.InputMethodManager
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import app.xiaoweiba.data.AddressCfg
import app.xiaoweiba.data.CalendarCfg
import app.xiaoweiba.data.LastAppCfg
import app.xiaoweiba.data.MusicCfg
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.util.concurrent.Executors
import kotlin.coroutines.resume

fun Context.has(perm: String) = ContextCompat.checkSelfPermission(this, perm) == PackageManager.PERMISSION_GRANTED

object LocationSource {
    @SuppressLint("MissingPermission")
    suspend fun current(context: Context, maxAgeMs: Long): Location? {
        if (!context.has(Manifest.permission.ACCESS_FINE_LOCATION) && !context.has(Manifest.permission.ACCESS_COARSE_LOCATION)) return null
        val lm = context.getSystemService(LocationManager::class.java) ?: return null
        val providers = listOf(LocationManager.FUSED_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
            .filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
        val last = providers.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }
        if (last != null && System.currentTimeMillis() - last.time < maxAgeMs) return last
        val provider = providers.firstOrNull() ?: return last
        val fresh = withTimeoutOrNull(15_000) {
            suspendCancellableCoroutine<Location?> { cont ->
                val signal = CancellationSignal()
                cont.invokeOnCancellation { signal.cancel() }
                runCatching {
                    LocationManagerCompat.getCurrentLocation(lm, provider, signal, Executors.newSingleThreadExecutor()) { loc ->
                        if (cont.isActive) cont.resume(loc)
                    }
                }.onFailure { if (cont.isActive) cont.resume(null) }
            }
        }
        return fresh ?: last
    }
}

object Geocode {
    /** Nominatim reverse lookup → display_name. Caller enforces the 1 req/s + 200 m cache rule. */
    fun reverse(cfg: AddressCfg, lat: Double, lon: Double): String? {
        val base = cfg.url.ifBlank { AddressCfg.DEFAULT_NOMINATIM }
        val url = if (base.contains("%lat")) {
            base.replace("%lat", lat.toString()).replace("%lon", lon.toString())
        } else {
            base + (if (base.contains('?')) "&" else "?") + "lat=$lat&lon=$lon"
        }
        val j = JSONObject(Http.get(url))
        return j.optString("display_name").ifBlank { null }
    }
}

object CalendarSource {
    data class Cal(val id: Long, val name: String, val account: String)

    fun calendars(context: Context): List<Cal> {
        if (!context.has(Manifest.permission.READ_CALENDAR)) return emptyList()
        val out = mutableListOf<Cal>()
        val proj = arrayOf(CalendarContract.Calendars._ID, CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, CalendarContract.Calendars.ACCOUNT_NAME)
        runCatching {
            context.contentResolver.query(CalendarContract.Calendars.CONTENT_URI, proj, null, null, null)?.use { c ->
                while (c.moveToNext()) out += Cal(c.getLong(0), c.getString(1) ?: "", c.getString(2) ?: "")
            }
        }
        return out
    }

    fun next(context: Context, cfg: CalendarCfg): EventNow? {
        if (!context.has(Manifest.permission.READ_CALENDAR)) return null
        val now = System.currentTimeMillis()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon()
            .appendPath((now - 24 * 3600_000L).toString())
            .appendPath((now + cfg.lookaheadH * 3600_000L).toString()).build()
        val proj = arrayOf(
            CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.CALENDAR_ID,
        )
        val events = mutableListOf<EventNow>()
        runCatching {
            context.contentResolver.query(uri, proj, null, null, CalendarContract.Instances.BEGIN + " ASC")?.use { c ->
                while (c.moveToNext()) {
                    val allDay = c.getInt(3) == 1
                    if (allDay && cfg.skipAllDay) continue
                    if (c.getLong(4) in cfg.excluded) continue
                    val e = EventNow(c.getString(0) ?: "", c.getLong(1), c.getLong(2))
                    if (e.end <= now) continue
                    events += e
                }
            }
        }
        val list = if (cfg.dedupe) events.distinctBy { it.title to it.begin } else events
        return list.firstOrNull { it.begin <= now } ?: list.firstOrNull { it.begin > now }
    }
}

object MusicSource {
    fun controllers(context: Context): List<MediaController> {
        val msm = context.getSystemService(MediaSessionManager::class.java) ?: return emptyList()
        return runCatching {
            msm.getActiveSessions(ComponentName(context, MediaListenerService::class.java))
        }.getOrDefault(emptyList())
    }

    fun now(context: Context, cfg: MusicCfg, onSeen: (String) -> Unit): MusicNow? {
        val list = controllers(context)
        list.forEach { onSeen(it.packageName) }
        val allowed = list.filter { cfg.apps[it.packageName] != false }
        fun toMusic(c: MediaController, playing: Boolean): MusicNow? {
            val md = c.metadata ?: return null
            val title = md.getString(MediaMetadata.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() } ?: return null
            val artist = md.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: md.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            return MusicNow(title, artist?.takeIf { it.isNotBlank() }, c.packageName, playing)
        }
        allowed.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }?.let { c -> toMusic(c, true)?.let { return it } }
        if (cfg.showPaused) allowed.firstNotNullOfOrNull { toMusic(it, false) }?.let { return it }
        return null
    }
}

object BatterySource {
    fun now(context: Context): BatteryNow? {
        val i = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
        val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        if (level < 0 || scale <= 0) return null
        val status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val t = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
        return BatteryNow(level * 100 / scale, charging, if (t == Int.MIN_VALUE) null else t / 10.0)
    }
}

object LastAppSource {
    fun launchers(context: Context): Set<String> {
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return context.packageManager.queryIntentActivities(i, 0).map { it.activityInfo.packageName }.toSet()
    }

    fun imes(context: Context): Set<String> =
        context.getSystemService(InputMethodManager::class.java)?.inputMethodList?.map { it.packageName }?.toSet().orEmpty()

    fun hasAccess(context: Context): Boolean {
        val usm = context.getSystemService(UsageStatsManager::class.java) ?: return false
        val now = System.currentTimeMillis()
        return runCatching { usm.queryEvents(now - 60_000, now).hasNextEvent() || usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - 86_400_000, now).isNotEmpty() }
            .getOrDefault(false)
    }

    /** Last foreground app before [current] (the target app), skipping excluded ones. Returns package. */
    fun lastPackage(context: Context, cfg: LastAppCfg, current: String?): String? {
        val usm = context.getSystemService(UsageStatsManager::class.java) ?: return null
        val now = System.currentTimeMillis()
        val events = runCatching { usm.queryEvents(now - 6 * 3600_000L, now) }.getOrNull() ?: return null
        val excluded = buildSet {
            addAll(cfg.excluded.filterNot { it.startsWith("@") })
            if (LastAppCfg.LAUNCHER in cfg.excluded) addAll(launchers(context))
            add(context.packageName)
            add(context.packageName.removeSuffix(".debug"))
            add(LastAppCfg.SYSTEM_UI)
            current?.let { add(it) }
        }
        val launchable = mutableMapOf<String, Boolean>()
        fun userFacing(pkg: String): Boolean = launchable.getOrPut(pkg) {
            runCatching { context.packageManager.getLaunchIntentForPackage(pkg) != null }.getOrDefault(false)
        }
        var last: String? = null
        val e = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            if (e.eventType != UsageEvents.Event.ACTIVITY_RESUMED || e.packageName in excluded) continue
            if (cfg.skipSystem && !userFacing(e.packageName)) continue
            last = e.packageName
        }
        return last
    }

    /** Foreground app via UsageStats (fallback when accessibility is off). */
    fun foreground(context: Context): String? {
        val usm = context.getSystemService(UsageStatsManager::class.java) ?: return null
        val now = System.currentTimeMillis()
        val events = runCatching { usm.queryEvents(now - 60_000, now) }.getOrNull() ?: return null
        var fg: String? = null
        val e = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            if (e.eventType == UsageEvents.Event.ACTIVITY_RESUMED) fg = e.packageName
        }
        return fg
    }
}

fun Context.appLabel(pkg: String): String = runCatching {
    val pm = packageManager
    pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
}.getOrDefault(pkg)
