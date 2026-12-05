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
import app.xiaoweiba.data.RoutineCfg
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

    data class Inst(val title: String, val begin: Long, val end: Long, val allDay: Boolean, val calId: Long)

    private fun dayStart(offsetDays: Int = 0): Long = java.util.Calendar.getInstance().apply {
        add(java.util.Calendar.DAY_OF_YEAR, offsetDays)
        set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0)
        set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
    }.timeInMillis

    /** Every instance touching today, from all calendars (all-day ones included). */
    fun todayAll(context: Context): List<Inst> {
        if (!context.has(Manifest.permission.READ_CALENDAR)) return emptyList()
        val from = dayStart(0); val to = dayStart(1)
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon()
            .appendPath((from - 24 * 3600_000L).toString()).appendPath(to.toString()).build()
        val proj = arrayOf(
            CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.CALENDAR_ID,
        )
        val out = mutableListOf<Inst>()
        runCatching {
            context.contentResolver.query(uri, proj, null, null, CalendarContract.Instances.BEGIN + " ASC")?.use { c ->
                while (c.moveToNext()) {
                    val allDay = c.getInt(3) == 1
                    var b = c.getLong(1); var e = c.getLong(2)
                    if (allDay) {
                        // All-day instances are stored in UTC midnights.
                        val off = java.util.TimeZone.getDefault().getOffset(b)
                        b -= off; e -= off
                    }
                    if (e <= from || b >= to) continue
                    out += Inst(c.getString(0) ?: "", b, e, allDay, c.getLong(4))
                }
            }
        }
        return out
    }

    private fun isHolidayCal(name: String) = name.contains("假期") || name.contains("假日") || name.contains("holiday", ignoreCase = true)

    /** Why the 固定行程 is skipped today (keyword / warning name / 公眾假期), or null. */
    fun routineSkip(context: Context, cfg: CalendarCfg, activeCodes: Set<String>, ruleName: (String) -> String): String? {
        val r = cfg.routine
        val today = todayAll(context)
        val (am, pm) = halfWords(today.map { it.title }, r)
        if (am != null && pm != null) return "$am／$pm"
        // Like the old Tasker flow: AM / PM words first; only without them do the full-day words count.
        if (am == null && pm == null) {
            val kw = r.keywords.filter { it.isNotBlank() }
            today.forEach { i -> kw.firstOrNull { i.title.contains(it, ignoreCase = true) }?.let { return it } }
        }
        r.warnCodes.firstOrNull { it in activeCodes }?.let { return ruleName(it) }
        if (r.holiday) {
            val hol = calendars(context).filter { isHolidayCal(it.name) }.map { it.id }.toSet()
            if (today.any { it.calId in hol }) return "公眾假期"
        }
        return null
    }

    private fun halfWords(titles: List<String>, r: RoutineCfg): Pair<String?, String?> {
        fun hit(words: List<String>) = titles.firstNotNullOfOrNull { t -> words.firstOrNull { it.isNotBlank() && t.contains(it, ignoreCase = true) } }
        return hit(r.amKeywords) to hit(r.pmKeywords)
    }

    /** Half-day leave today: (AM or PM, the matching word). Null when none or both (both = whole day, see [routineSkip]). */
    fun routineHalf(context: Context, cfg: CalendarCfg): Pair<Half, String>? {
        val r = cfg.routine
        if (!r.enabled) return null
        val (am, pm) = halfWords(todayAll(context).map { it.title }, r)
        return when {
            am != null && pm == null -> Half.AM to am
            pm != null && am == null -> Half.PM to pm
            else -> null
        }
    }

    enum class Half { AM, PM }

    fun weekday(): Int = java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_WEEK).let { (it + 5) % 7 + 1 }

    private fun parseHm(s: String): Int? {
        val p = s.trim().split(':', '：')
        if (p.size != 2) return null
        val h = p[0].toIntOrNull() ?: return null; val m = p[1].toIntOrNull() ?: return null
        if (h !in 0..23 || m !in 0..59) return null
        return h * 60 + m
    }

    /** Today's 固定行程 as events (empty when off, not a chosen weekday, or skipped). */
    fun routineToday(cfg: CalendarCfg, skip: String?, half: Half? = null): List<EventNow> {
        val r = cfg.routine
        if (!r.enabled || weekday() !in r.days || skip != null) return emptyList()
        val start = dayStart(0)
        val cut = parseHm(r.noon) ?: (13 * 60)
        return r.items
            .mapNotNull { it -> parseHm(it.time)?.let { m -> m to it } }
            .filter { (m, _) -> when (half) { Half.AM -> m >= cut; Half.PM -> m < cut; null -> true } }
            .map { (m, it) -> EventNow(it.name, start + m * 60_000L, start + m * 60_000L + 60_000L) }
            .sortedBy { it.begin }
    }

    data class Row(val begin: Long, val title: String, val routine: Boolean)

    /** "今天" list on the 固定行程 page: routine + today's calendar events, by time. */
    fun todayRows(context: Context, cfg: CalendarCfg, skip: String?, half: Half? = null): List<Row> {
        val cal = todayAll(context).filter { !it.allDay && it.calId !in cfg.excluded }.map { Row(it.begin, it.title, false) }
        val rt = routineToday(cfg, skip, half).map { Row(it.begin, it.title, true) }
        return (cal + rt).distinctBy { it.title to it.begin }.sortedBy { it.begin }
    }

    fun next(context: Context, cfg: CalendarCfg, routine: List<EventNow> = emptyList()): EventNow? {
        val now = System.currentTimeMillis()
        val fromRoutine = routine.filter { it.end > now }
        if (!context.has(Manifest.permission.READ_CALENDAR)) return fromRoutine.firstOrNull()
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
        val merged = (events + fromRoutine).sortedBy { it.begin }
        val deduped = if (cfg.dedupe) merged.distinctBy { it.title to it.begin } else merged
        val tomorrow = dayStart(1)
        val list = if (cfg.todayOnly) deduped.filter { it.begin < tomorrow } else deduped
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
        // The app in front right now never counts as "last", even if we missed that it is a target.
        var front: String? = null
        val seen = ArrayList<String>()
        val e = UsageEvents.Event()
        val own = setOf(context.packageName, context.packageName.removeSuffix(".debug"), LastAppCfg.SYSTEM_UI)
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            if (e.eventType != UsageEvents.Event.ACTIVITY_RESUMED) continue
            if (e.packageName !in own) front = e.packageName
            if (e.packageName in excluded) continue
            if (cfg.skipSystem && !userFacing(e.packageName)) continue
            if (seen.lastOrNull() != e.packageName) seen += e.packageName
        }
        return seen.lastOrNull { it != front }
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
