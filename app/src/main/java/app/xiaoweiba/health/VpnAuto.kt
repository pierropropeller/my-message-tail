package app.xiaoweiba.health

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.provider.Settings
import android.telephony.TelephonyManager
import app.xiaoweiba.a11y.A11yState
import app.xiaoweiba.data.Store
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 沒連 VPN 時自動處理 (C1e): when a proxy-checked app opens without a VPN, open the proxy app,
 * press its connect key, wait for the VPN, force-stop the app and open it again.
 */
object VpnAuto {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    data class Result(val ok: Boolean, val text: String)

    private val _result = MutableStateFlow<Result?>(null)
    val result: StateFlow<Result?> = _result.asStateFlow()
    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()
    private var lastAuto = 0L

    /** Common places to pick from (ISO code → name). */
    val REGIONS = listOf(
        "TW" to "台灣", "JP" to "日本", "KR" to "韓國", "SG" to "新加坡", "MO" to "澳門", "TH" to "泰國",
        "US" to "美國", "GB" to "英國", "AU" to "澳洲", "CA" to "加拿大", "MY" to "馬來西亞", "VN" to "越南",
        "HK" to "香港", "CN" to "中國內地", "PH" to "菲律賓", "ID" to "印尼", "FR" to "法國", "DE" to "德國",
        "IT" to "意大利", "ES" to "西班牙", "NZ" to "新西蘭", "IN" to "印度", "AE" to "阿聯酋", "CH" to "瑞士",
    )
    fun regionName(code: String) = REGIONS.firstOrNull { it.first == code }?.second ?: code

    fun vpnUp(ctx: Context): Boolean {
        val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return false
        @Suppress("DEPRECATION")
        return runCatching { cm.allNetworks.any { cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true } }
            .getOrDefault(false)
    }

    /** Country of the mobile network (or SIM), as an ISO code. No permission needed. */
    fun country(ctx: Context): String? {
        val tm = ctx.getSystemService(TelephonyManager::class.java) ?: return null
        return (tm.networkCountryIso?.takeIf { it.isNotBlank() } ?: tm.simCountryIso?.takeIf { it.isNotBlank() })?.uppercase()
    }

    /** Called by the accessibility service when [pkg] comes to the front. */
    fun onEnter(ctx: Context, pkg: String) {
        val g = Store.current.global
        val cfg = g.proxy.auto
        val app = Store.current.app(pkg) ?: return
        if (!cfg.enabled || !app.proxyCheck(g) || _running.value) return
        val now = System.currentTimeMillis()
        if (now - lastAuto < 2 * 60_000L) return
        if (vpnUp(ctx)) return
        country(ctx)?.let { if (it in cfg.skipRegions) return }
        lastAuto = now
        scope.launch { run(ctx, pkg) }
    }

    private fun launch(ctx: Context, intent: Intent?) {
        intent ?: return
        ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Wait until [label] can be clicked (up to [ms]). */
    private suspend fun clickWhenThere(label: String, pkg: String?, ms: Long): Boolean {
        val svc = A11yState.service ?: return false
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) {
            if (withContext(Dispatchers.Main) { svc.clickLabel(label, pkg) }) return true
            delay(300)
        }
        return false
    }

    suspend fun run(ctx: Context, pkg: String): Result {
        if (_running.value) return _result.value ?: Result(false, "進行中")
        _running.value = true
        val res = try { steps(ctx.applicationContext, pkg) } catch (e: Exception) { Result(false, "出錯了（${e.javaClass.simpleName}）") }
        _result.value = res
        _running.value = false
        return res
    }

    private suspend fun steps(ctx: Context, pkg: String): Result {
        val cfg = Store.current.global.proxy.auto
        val start = System.currentTimeMillis()
        val pm = ctx.packageManager
        if (!vpnUp(ctx)) {
            if (cfg.openApp) {
                val proxyPkg = cfg.appPkg ?: return Result(false, "還沒選 Proxy App")
                launch(ctx, pm.getLaunchIntentForPackage(proxyPkg) ?: return Result(false, "打不開 Proxy App"))
                delay(1200)
                if (cfg.clickConnect && !vpnUp(ctx)) {
                    if (!clickWhenThere(cfg.connectLabel, proxyPkg, 5000)) return Result(false, "找不到「${cfg.connectLabel}」")
                }
            }
            if (cfg.waitVpn) {
                val end = System.currentTimeMillis() + cfg.waitSec * 1000L
                while (!vpnUp(ctx) && System.currentTimeMillis() < end) delay(300)
                if (!vpnUp(ctx)) return Result(false, "${cfg.waitSec} 秒內 VPN 沒連上")
            }
        }
        if (cfg.forceStop) {
            launch(ctx, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")))
            delay(800)
            if (clickWhenThere(cfg.stopLabel, null, 4000)) {
                delay(400)
                clickWhenThere(cfg.confirmLabel, null, 3000)
                delay(500)
            }
        }
        if (cfg.reopen) {
            delay(300)
            launch(ctx, pm.getLaunchIntentForPackage(pkg))
        }
        val secs = (System.currentTimeMillis() - start) / 100 / 10.0
        return if (vpnUp(ctx)) Result(true, "VPN 已連上・$secs 秒") else Result(false, "VPN 沒連上")
    }
}
