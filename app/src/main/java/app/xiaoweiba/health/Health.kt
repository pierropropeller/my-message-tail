package app.xiaoweiba.health

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.xiaoweiba.App
import app.xiaoweiba.R
import app.xiaoweiba.collect.Http
import app.xiaoweiba.collect.has
import app.xiaoweiba.data.CLAUDE_PKG
import app.xiaoweiba.data.CheckTiming
import app.xiaoweiba.data.SecureStore
import app.xiaoweiba.data.Store
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.Authenticator
import java.net.InetSocketAddress
import java.net.PasswordAuthentication
import java.net.Proxy
import java.net.URI
import java.util.concurrent.TimeUnit

enum class Level { OK, FAIL, UNKNOWN }

data class CheckResult(val level: Level = Level.UNKNOWN, val detail: String = "", val at: Long = 0, val latencyMs: Long? = null)

enum class Marker { PROXY, CLAUDE }

/** Health checks (spec 4.6–4.8). Never part of the payload; only shown as one marker. */
@SuppressLint("StaticFieldLeak")
object Health {
    private lateinit var ctx: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _proxy = MutableStateFlow(CheckResult())
    private val _claude = MutableStateFlow(CheckResult())
    val proxy: StateFlow<CheckResult> = _proxy.asStateFlow()
    val claude: StateFlow<CheckResult> = _claude.asStateFlow()

    private var proxyFailStreak = 0
    private var job: Job? = null
    private var lastProxyRun = 0L
    private var lastClaudeRun = 0L

    /** Set by the accessibility service: package whose conversation page is on screen, or null. */
    @Volatile var conversationPkg: String? = null
        set(value) {
            val entered = value != null && value != field
            field = value
            if (entered) scope.launch { runDue(entering = true) }
        }

    fun init(context: Context) { ctx = context.applicationContext }

    fun stop() { job?.cancel(); job = null }

    fun start() {
        if (job?.isActive == true) return
        job = scope.launch {
            while (isActive) {
                runCatching { runDue(entering = false) }
                delay(30_000)
            }
        }
    }

    fun marker(pkg: String?): Marker? {
        val g = Store.current.global
        val app = Store.current.app(pkg)
        if (app != null && app.proxyCheck(g) && _proxy.value.level == Level.FAIL) return Marker.PROXY
        if (pkg == CLAUDE_PKG && g.claude.enabled && _claude.value.level == Level.FAIL) return Marker.CLAUDE
        return null
    }

    private suspend fun runDue(entering: Boolean) {
        val g = Store.current.global
        val now = System.currentTimeMillis()
        val proxyPeriod = g.proxy.intervalMin.coerceAtLeast(1) * 60_000L
        val claudePeriod = g.claude.intervalMin.coerceAtLeast(1) * 60_000L
        // Re-entering the conversation checks again only if the last check is over a minute old,
        // so switching apps back and forth doesn't hammer the APIs.
        val conv = conversationPkg
        val apps = Store.current.apps
        val anyProxy = apps.any { it.proxyCheck(g) }
        if (anyProxy) {
            val allowed = g.proxy.timing == CheckTiming.ALWAYS || (conv != null && Store.current.app(conv)?.proxyCheck(g) == true)
            if (allowed && (now - lastProxyRun >= proxyPeriod || (entering && now - lastProxyRun > 60_000))) {
                lastProxyRun = now; checkProxy(manual = false)
            }
        }
        if (g.claude.enabled) {
            val allowed = g.claude.timing == CheckTiming.ALWAYS || conv == CLAUDE_PKG
            if (allowed && (now - lastClaudeRun >= claudePeriod || (entering && now - lastClaudeRun > 60_000))) {
                lastClaudeRun = now; checkClaude()
            }
        }
    }

    private fun online(): Boolean {
        val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return true
        return cm.activeNetwork != null
    }

    suspend fun checkProxy(manual: Boolean): CheckResult = withContext(Dispatchers.IO) {
        val url = SecureStore.loadProxy(ctx)
        val testUrl = Store.current.global.proxy.testUrl.ifBlank { app.xiaoweiba.data.ProxyCfg.DEFAULT_TEST_URL }
        if (url.isNullOrBlank()) return@withContext CheckResult(Level.UNKNOWN, "還沒填 Proxy", System.currentTimeMillis()).also { _proxy.value = it }
        if (!online()) return@withContext CheckResult(Level.UNKNOWN, "手機沒有網絡", System.currentTimeMillis()).also { if (manual) _proxy.value = it }
        val start = System.currentTimeMillis()
        val raw = try {
            val u = URI(url.trim())
            val host = u.host ?: error("網址格式不對")
            val socks = (u.scheme ?: "http").startsWith("socks")
            val port = if (u.port > 0) u.port else if (socks) 1080 else 8080
            val info = u.rawUserInfo?.split(':', limit = 2)
            val user = info?.getOrNull(0)?.let { java.net.URLDecoder.decode(it, "UTF-8") }
            val pass = info?.getOrNull(1)?.let { java.net.URLDecoder.decode(it, "UTF-8") }
            val b = OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS).readTimeout(10, TimeUnit.SECONDS)
                .proxy(Proxy(if (socks) Proxy.Type.SOCKS else Proxy.Type.HTTP, InetSocketAddress.createUnresolved(host, port)))
            if (!socks && user != null) {
                b.proxyAuthenticator(object : okhttp3.Authenticator {
                    override fun authenticate(route: okhttp3.Route?, response: okhttp3.Response): Request? =
                        if (response.request.header("Proxy-Authorization") != null) null
                        else response.request.newBuilder().header("Proxy-Authorization", Credentials.basic(user, pass ?: "")).build()
                })
            }
            if (socks && user != null) {
                Authenticator.setDefault(object : Authenticator() {
                    override fun getPasswordAuthentication() = PasswordAuthentication(user, (pass ?: "").toCharArray())
                })
            }
            b.build().newCall(Request.Builder().url(testUrl).header("User-Agent", Http.USER_AGENT).build()).execute().use { r ->
                val body = r.body?.string()?.trim().orEmpty()
                val ms = System.currentTimeMillis() - start
                when {
                    r.code == 407 -> CheckResult(Level.FAIL, "密碼錯・HTTP 407", start, ms)
                    r.isSuccessful && body.matches(Regex("\\d{1,3}(\\.\\d{1,3}){3}")) -> CheckResult(Level.OK, "正常・HTTP ${r.code}・$ms ms", start, ms)
                    r.isSuccessful -> CheckResult(Level.OK, "正常・HTTP ${r.code}・$ms ms", start, ms)
                    else -> CheckResult(Level.FAIL, "異常・HTTP ${r.code}", start, ms)
                }
            }
        } catch (e: Exception) {
            // Only status + reason. Never print headers (Proxy-Authorization holds the password).
            val msg = e.message.orEmpty()
            val reason = when {
                msg.contains("authenticate", true) || msg.contains("407") -> "密碼錯・HTTP 407"
                e is java.net.SocketTimeoutException -> "逾時"
                e is java.net.UnknownHostException -> "找不到主機"
                e is java.net.ConnectException -> "連線被拒"
                else -> "連不上（${e.javaClass.simpleName}）"
            }
            CheckResult(Level.FAIL, reason, start)
        }
        val prev = _proxy.value.level
        val shown = if (raw.level == Level.FAIL && !manual) {
            proxyFailStreak++
            if (proxyFailStreak >= 2) raw else _proxy.value.copy(at = raw.at)
        } else {
            if (raw.level == Level.OK) proxyFailStreak = 0
            raw
        }
        _proxy.value = shown
        if (prev != Level.FAIL && shown.level == Level.FAIL) notify(1, "Proxy 異常", shown.detail)
        if (prev == Level.FAIL && shown.level == Level.OK) notify(1, "Proxy 恢復", shown.detail)
        shown
    }

    suspend fun checkClaude(): CheckResult = withContext(Dispatchers.IO) {
        val url = Store.current.global.claude.url.ifBlank { app.xiaoweiba.data.ClaudeCfg.DEFAULT_STATUS_URL }
        val start = System.currentTimeMillis()
        val res = runCatching {
            val ind = JSONObject(Http.get(url)).optJSONObject("status")?.optString("indicator") ?: error("no indicator")
            val cfg = Store.current.global.claude
            val known = app.xiaoweiba.data.ClaudeCfg.LEVELS.any { it.first == ind }
            when {
                ind == "none" -> CheckResult(Level.OK, "正常・indicator = none", start)
                known && ind !in cfg.alertLevels -> CheckResult(Level.OK, "$ind・設定為不提醒", start)
                else -> CheckResult(Level.FAIL, "有問題・indicator = $ind", start)
            }
        }.getOrElse {
            // Couldn't read the JSON: keep the previous result, don't blame Claude.
            _claude.value.copy(detail = if (_claude.value.level == Level.UNKNOWN) "讀不到狀態" else _claude.value.detail)
        }
        _claude.value = res
        res
    }

    private fun notify(id: Int, title: String, text: String) {
        if (!ctx.has(Manifest.permission.POST_NOTIFICATIONS)) return
        val n = NotificationCompat.Builder(ctx, App.CH_HEALTH)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title).setContentText(text)
            .setAutoCancel(true).build()
        runCatching { NotificationManagerCompat.from(ctx).notify(100 + id, n) }
    }
}
