package app.xiaoweiba.collect

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.location.Location
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.media.MediaMetadata
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.content.ComponentName
import app.xiaoweiba.data.AddressMode
import app.xiaoweiba.data.Store
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Collects phone status into one [Snapshot]. Started by the accessibility service and the
 * foreground service (ref-counted). Pauses network work while the screen is off.
 */
@SuppressLint("StaticFieldLeak")
object DataHub {
    private lateinit var ctx: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _snap = MutableStateFlow(Snapshot())
    val snapshot: StateFlow<Snapshot> = _snap.asStateFlow()

    private var users = 0
    private val jobs = mutableListOf<Job>()
    private var netCallback: ConnectivityManager.NetworkCallback? = null
    private var receiver: BroadcastReceiver? = null
    private var sessionsListener: MediaSessionManager.OnActiveSessionsChangedListener? = null
    private val controllerCallbacks = mutableMapOf<MediaController, MediaController.Callback>()
    private val main = Handler(Looper.getMainLooper())

    @Volatile var currentTarget: String? = null
        set(value) { field = value; refreshLastApp() }

    // Nominatim cache: re-query only after moving 200 m, max 1 req/s.
    private var lastGeoLoc: Location? = null
    private var lastGeoAt = 0L
    private var lastDisplayName: String? = null
    private val geoMutex = Mutex()

    private var lastMeteoAt = 0L
    private var lastRainAt = 0L
    private var lastWarnAt = 0L

    fun init(context: Context) { ctx = context.applicationContext }

    private fun screenOn(): Boolean = ctx.getSystemService(PowerManager::class.java)?.isInteractive ?: true

    @Synchronized
    fun start() {
        users++
        if (users > 1) return
        registerNetwork()
        registerReceivers()
        registerMusic()
        jobs += scope.launch { loop(60_000) { refreshCalendar(); refreshBattery() } }
        jobs += scope.launch { loop(30_000) { refreshLastApp(); if (screenOn()) refreshNearby(scan = true) } }
        jobs += scope.launch {
            while (isActive) {
                if (screenOn()) runCatching { refreshLocation(force = false) }
                delay(Store.current.global.address.refreshMin.coerceAtLeast(1) * 60_000L)
            }
        }
        jobs += scope.launch { loop(60_000) { if (screenOn() || Store.current.global.weather.notify.enabled) refreshWeather(force = false) } }
    }

    @Synchronized
    fun stop() {
        users = (users - 1).coerceAtLeast(0)
        if (users > 0) return
        jobs.forEach { it.cancel() }; jobs.clear()
        netCallback?.let { runCatching { ctx.getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(it) } }
        netCallback = null
        receiver?.let { runCatching { ctx.unregisterReceiver(it) } }
        receiver = null
        unregisterMusic()
    }

    private suspend fun loop(periodMs: Long, block: suspend () -> Unit) {
        while (scope.isActive) {
            runCatching { block() }
            delay(periodMs)
        }
    }

    /** Fetch everything now (used by "立即取得" and before sending). */
    suspend fun refreshAll(forceNetwork: Boolean) {
        refreshNetworkNow()
        refreshBattery()
        refreshMusic()
        refreshCalendar()
        refreshLastApp()
        refreshNearby(scan = true)
        runCatching { refreshLocation(force = forceNetwork) }
        runCatching { refreshWeather(force = forceNetwork) }
    }

    // ---- network ----
    private fun registerNetwork() {
        val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) { setNet(typeOf(caps)) }
            override fun onLost(network: Network) { refreshNetworkNow() }
        }
        runCatching { cm.registerDefaultNetworkCallback(cb); netCallback = cb }
        refreshNetworkNow()
    }

    private fun typeOf(caps: NetworkCapabilities?): NetType = when {
        caps == null -> NetType.NONE
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetType.WIFI
        caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetType.MOBILE
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) -> NetType.MOBILE
        else -> NetType.NONE
    }

    private fun refreshNetworkNow() {
        val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return
        setNet(typeOf(cm.getNetworkCapabilities(cm.activeNetwork)))
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private fun readSsid(): String? {
        val wm = ctx.applicationContext.getSystemService(android.net.wifi.WifiManager::class.java) ?: return null
        val raw = runCatching { wm.connectionInfo?.ssid }.getOrNull() ?: return null
        val s = raw.removeSurrounding("\"")
        return s.takeIf { it.isNotBlank() && it != "<unknown ssid>" && it != "0x" }
    }

    private fun setNet(t: NetType) {
        val prev = _snap.value.net
        val ssid = if (t == NetType.WIFI) readSsid() else null
        _snap.update { it.copy(net = t, ssid = ssid) }
        if (prev == NetType.WIFI && t != NetType.WIFI) refreshNearby(scan = true)
        if (prev != NetType.MOBILE && t == NetType.MOBILE) scope.launch { runCatching { refreshLocation(force = false) } }
    }

    // ---- 附近 Wi-Fi ----
    private var lastScanAt = 0L

    /**
     * Read the last Wi-Fi scan (ours or the system's) and keep the SSIDs seen in the last 10 min.
     * Android throttles startScan, so a refused scan just leaves the cached results.
     */
    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    fun refreshNearby(scan: Boolean) {
        val a = Store.current.global.address
        if (!a.nearbyOn) {
            if (_snap.value.nearby.isNotEmpty()) _snap.update { it.copy(nearby = emptyList()) }
            return
        }
        val wm = ctx.applicationContext.getSystemService(android.net.wifi.WifiManager::class.java) ?: return
        val now = System.currentTimeMillis()
        if (scan && _snap.value.net != NetType.WIFI && now - lastScanAt > 30_000) {
            lastScanAt = now
            runCatching { wm.startScan() }
        }
        val cutoffUs = (android.os.SystemClock.elapsedRealtime() - 10 * 60_000L) * 1000
        val list = runCatching {
            wm.scanResults.filter { it.timestamp >= cutoffUs }.mapNotNull { it.SSID?.removeSurrounding("\"")?.takeIf { s -> s.isNotBlank() } }.distinct()
        }.getOrNull() ?: return
        if (list != _snap.value.nearby) _snap.update { it.copy(nearby = list) }
    }

    // ---- receivers (battery, screen) ----
    private fun registerReceivers() {
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                when (i.action) {
                    Intent.ACTION_BATTERY_CHANGED, Intent.ACTION_POWER_CONNECTED, Intent.ACTION_POWER_DISCONNECTED -> refreshBattery()
                    Intent.ACTION_SCREEN_ON -> scope.launch { refreshAll(forceNetwork = false) }
                    android.net.wifi.WifiManager.SCAN_RESULTS_AVAILABLE_ACTION -> refreshNearby(scan = false)
                }
            }
        }
        val f = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED); addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED); addAction(Intent.ACTION_SCREEN_ON)
            addAction(android.net.wifi.WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
        }
        androidx.core.content.ContextCompat.registerReceiver(ctx, r, f, androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
        receiver = r
        refreshBattery()
    }

    fun refreshBattery() {
        val b = BatterySource.now(ctx)
        _snap.update { it.copy(battery = if (Store.current.global.battery.enabled) b else null) }
    }

    // ---- location / address ----
    private fun isMock(loc: Location): Boolean {
        val m = Store.current.global.address.mock
        if (!m.enabled) return false
        return when (m.method) {
            app.xiaoweiba.data.MockMethod.SYSTEM ->
                if (android.os.Build.VERSION.SDK_INT >= 31) loc.isMock else @Suppress("DEPRECATION") loc.isFromMockProvider
            app.xiaoweiba.data.MockMethod.APP_NOTIFICATION -> MediaListenerService.hasNotification(m.appPkg)
        }
    }

    suspend fun refreshLocation(force: Boolean) {
        val g = Store.current.global
        val needAddress = g.address.enabled && (g.address.mode == AddressMode.ALWAYS || _snap.value.net == NetType.MOBILE)
        val needWeather = g.temp.enabled || g.daylight.enabled || g.weather.enabled
        // Wi-Fi: don't take a new position (treated as home/office); weather uses the last one.
        if (!needAddress && !force && _snap.value.lat != null) return
        if (!needAddress && !force && !needWeather) return
        val loc = LocationSource.current(ctx, maxAgeMs = 5 * 60_000L) ?: return
        val mock = isMock(loc)
        _snap.update {
            if (mock && g.address.mock.useLastReal && it.lat != null) it.copy(mock = true)
            else it.copy(lat = loc.latitude, lon = loc.longitude, mock = mock)
        }
        if (!needAddress || mock) return
        geoMutex.withLock {
            val prev = lastGeoLoc
            val moved = prev == null || prev.distanceTo(loc) > 200f
            if (!moved && !force && _snap.value.displayName != null) return
            val wait = 1100 - (System.currentTimeMillis() - lastGeoAt)
            if (wait > 0) delay(wait)
            lastGeoAt = System.currentTimeMillis()
            val dn = runCatching { Geocode.reverse(g.address, loc.latitude, loc.longitude) }.getOrNull()
            if (dn != null) {
                lastGeoLoc = loc
                lastDisplayName = dn
                _snap.update { it.copy(displayName = dn, addressStale = false) }
            } else {
                _snap.update { it.copy(addressStale = it.displayName != null) }
            }
        }
    }

    // ---- weather (氣溫, 日照, 天氣) ----
    private val HK = 22.3193 to 114.1694

    suspend fun refreshWeather(force: Boolean) {
        val g = Store.current.global
        if (!g.temp.enabled && !g.daylight.enabled && !g.weather.enabled) { _snap.update { it.copy(weather = null) }; return }
        val now = System.currentTimeMillis()
        var w = _snap.value.weather ?: WeatherNow()
        val here = (_snap.value.lat ?: HK.first) to (_snap.value.lon ?: HK.second)
        val meteoDue = force || now - lastMeteoAt > g.temp.refreshMin.coerceAtLeast(10) * 60_000L || w.fahrenheit != g.temp.fahrenheit
        if (meteoDue && (g.temp.enabled || g.daylight.enabled)) {
            var ok = false
            val tempAt = if (g.temp.useLocation) here else HK
            if (g.temp.enabled) runCatching { Weather.fetchMeteo(g.temp.url, tempAt.first, tempAt.second, g.temp.fahrenheit) }.onSuccess {
                w = w.copy(temp = it.temp, sunrise = it.sunrise, sunset = it.sunset, fahrenheit = g.temp.fahrenheit); ok = true
            }
            val sameCall = g.temp.enabled && g.temp.url == g.daylight.url && tempAt == here
            if (g.daylight.enabled && !sameCall) runCatching { Weather.fetchMeteo(g.daylight.url, here.first, here.second, false) }.onSuccess {
                w = w.copy(sunrise = it.sunrise, sunset = it.sunset); ok = true
            }
            if (ok) lastMeteoAt = now
        }
        if (!g.temp.enabled) w = w.copy(temp = null)
        val cfg = g.weather
        if (cfg.enabled && cfg.rainOn && (force || now - lastRainAt > 10 * 60_000L)) {
            val district = cfg.district.ifBlank { Weather.districtFromDisplayName(lastDisplayName) ?: "油尖旺" }
            runCatching { Weather.fetchRain(district) }.onSuccess { w = w.copy(rainMm = it); lastRainAt = now }
        } else if (!cfg.enabled || !cfg.rainOn) w = w.copy(rainMm = null)
        if (cfg.enabled && (force || now - lastWarnAt > cfg.refreshMin.coerceIn(5, 15) * 60_000L)) {
            runCatching { Weather.fetchWarnings() }.onSuccess { w = w.copy(warnings = it.active, cancelAt = it.cancelAt); lastWarnAt = now }
        } else if (!cfg.enabled) w = w.copy(warnings = emptyList(), cancelAt = null)
        val fresh = lastRainAt == now || lastWarnAt == now
        _snap.update { it.copy(weather = w.copy(updated = now)) }
        runCatching { WeatherNotify.check(ctx, _snap.value, g, fresh) }
    }

    /** District used for rainfall right now ("跟著目前位置" resolves via the last address). */
    fun currentDistrict(): String? = Weather.districtFromDisplayName(lastDisplayName ?: _snap.value.displayName)

    // ---- calendar ----
    fun refreshCalendar() {
        val cfg = Store.current.global.calendar
        val e = if (cfg.enabled) CalendarSource.next(ctx, cfg, CalendarSource.routineToday(cfg, routineSkip(), routineHalf()?.first)) else null
        _snap.update { it.copy(event = e) }
    }

    /** Half-day leave today (only that half of 固定行程 is skipped), or null. */
    fun routineHalf(): Pair<CalendarSource.Half, String>? = CalendarSource.routineHalf(ctx, Store.current.global.calendar)

    /** Why today's 固定行程 is skipped, or null. */
    fun routineSkip(): String? {
        val g = Store.current.global
        if (!g.calendar.routine.enabled) return null
        val codes = Format.activeCodes(_snap.value, g)
        return CalendarSource.routineSkip(ctx, g.calendar, codes) { c -> g.weather.rules().firstOrNull { it.code == c }?.name ?: c }
    }

    // ---- music ----
    private fun registerMusic() {
        val msm = ctx.getSystemService(MediaSessionManager::class.java) ?: return
        val l = MediaSessionManager.OnActiveSessionsChangedListener { musicChanged() }
        runCatching {
            msm.addOnActiveSessionsChangedListener(l, ComponentName(ctx, MediaListenerService::class.java), main)
            sessionsListener = l
        }
        musicChanged()
    }

    private fun unregisterMusic() {
        val msm = ctx.getSystemService(MediaSessionManager::class.java)
        sessionsListener?.let { runCatching { msm?.removeOnActiveSessionsChangedListener(it) } }
        sessionsListener = null
        controllerCallbacks.forEach { (c, cb) -> runCatching { c.unregisterCallback(cb) } }
        controllerCallbacks.clear()
    }

    fun musicChanged() {
        if (!::ctx.isInitialized) return
        main.post {
            if (sessionsListener == null && users > 0) {
                // Notification access may have just been granted.
                val msm = ctx.getSystemService(MediaSessionManager::class.java)
                val l = MediaSessionManager.OnActiveSessionsChangedListener { musicChanged() }
                runCatching {
                    msm?.addOnActiveSessionsChangedListener(l, ComponentName(ctx, MediaListenerService::class.java), main)
                    sessionsListener = l
                }
            }
            val list = MusicSource.controllers(ctx)
            controllerCallbacks.keys.filter { k -> list.none { it.sessionToken == k.sessionToken } }.forEach { k ->
                runCatching { k.unregisterCallback(controllerCallbacks.remove(k)!!) }
            }
            list.filter { c -> controllerCallbacks.keys.none { it.sessionToken == c.sessionToken } }.forEach { c ->
                val cb = object : MediaController.Callback() {
                    override fun onPlaybackStateChanged(state: PlaybackState?) { refreshMusic() }
                    override fun onMetadataChanged(metadata: MediaMetadata?) { refreshMusic() }
                }
                runCatching { c.registerCallback(cb, main); controllerCallbacks[c] = cb }
            }
            refreshMusic()
        }
    }

    fun refreshMusic() {
        val cfg = Store.current.global.music
        if (!cfg.enabled) { _snap.update { it.copy(music = null) }; return }
        val m = MusicSource.now(ctx, cfg) { pkg ->
            if (pkg !in Store.current.global.music.apps) {
                Store.global { g -> g.copy(music = g.music.copy(apps = g.music.apps + (pkg to true))) }
            }
        }
        _snap.update { it.copy(music = m) }
    }

    // ---- last used app ----
    fun refreshLastApp() {
        if (!::ctx.isInitialized) return
        val cfg = Store.current.global.lastApp
        val label = if (cfg.enabled) LastAppSource.lastPackage(ctx, cfg, currentTarget)
            ?.let { pkg -> ctx.appLabel(pkg).takeIf { it != pkg } } else null
        // A new last app replaces the one already sent.
        if (label != null && cfg.sent != null && label != cfg.sent) {
            Store.global { it.copy(lastApp = it.lastApp.copy(sent = null)) }
        }
        val shown = if (cfg.once && label != null && label == cfg.sent) null else label
        _snap.update { it.copy(lastApp = shown) }
    }

    /** Remember the last app that just went out so it is not sent again. */
    fun markLastAppSent(label: String) {
        if (!Store.current.global.lastApp.once) return
        Store.global { it.copy(lastApp = it.lastApp.copy(sent = label)) }
        _snap.update { it.copy(lastApp = null) }
    }
}
