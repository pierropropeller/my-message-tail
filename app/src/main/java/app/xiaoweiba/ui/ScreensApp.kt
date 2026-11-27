package app.xiaoweiba.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.xiaoweiba.R
import app.xiaoweiba.a11y.A11yState
import app.xiaoweiba.collect.appLabel
import app.xiaoweiba.data.CLAUDE_PKG
import app.xiaoweiba.data.CheckTiming
import app.xiaoweiba.data.ClaudeCfg
import app.xiaoweiba.data.DisplayMode
import app.xiaoweiba.data.Field
import app.xiaoweiba.data.ProxyCfg
import app.xiaoweiba.data.SecureStore
import app.xiaoweiba.data.Store
import app.xiaoweiba.health.Health
import app.xiaoweiba.health.Level
import app.xiaoweiba.service.StatusService
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

fun displayModeLabel(m: DisplayMode) = when (m) {
    DisplayMode.ALWAYS -> "一直顯示"
    DisplayMode.CONVERSATION -> "只在對話頁"
    DisplayMode.CONTENT -> "只在有內容可發時"
}

/** Start the detect-test flow (C1d): mark the app and open it. */
fun startDetect(ctx: android.content.Context, pkg: String) {
    A11yState.detectPkg.value = pkg
    ctx.packageManager.getLaunchIntentForPackage(pkg)?.let { ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

@Composable
fun SendKeyHelpDialog(pkg: String, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("發送鍵標籤", fontWeight = FontWeight.Bold) },
        text = {
            Text("Autosign 貼好文字之後，會在畫面上找叫這個名字的按鈕，然後幫你按下去。\n\n這個名字是系統讀到的按鈕名稱，不一定是畫面上看到的字。不知道填什麼，按「去偵測」掃一次就知道。", lineHeight = 21.sp)
        },
        confirmButton = { TextButton(onClick = { onDismiss(); startDetect(ctx, pkg) }) { Text("去偵測", color = C.accent) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("知道了", color = C.ink2) } },
        containerColor = Color.White,
    )
}

@Composable
private fun HealthIcon(proxy: Boolean) {
    Box(Modifier.size(22.dp).clip(CircleShape).background(if (proxy) C.red else C.orange), contentAlignment = Alignment.Center) {
        if (proxy) Icon(painterResource(R.drawable.ic_link_off), null, tint = Color.White, modifier = Modifier.size(13.dp))
        else Text("!", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    }
}

// ---------------- App first layer (C1 / A2) ----------------
@Composable
fun AppConfigScreen(pkg: String) {
    val nav = LocalNav.current
    val ctx = LocalContext.current
    val state by Store.state.collectAsState()
    val app = state.app(pkg) ?: return
    val g = state.global
    val proxy by Health.proxy.collectAsState()
    val claude by Health.claude.collectAsState()
    var help by remember { mutableStateOf(false) }
    var sendKey by remember(pkg) { mutableStateOf(app.sendKeyLabels.joinToString(", ")) }
    // Detection (or anything else) changed the labels: show them right away.
    val storedKeys = app.sendKeyLabels.joinToString(", ")
    androidx.compose.runtime.LaunchedEffect(storedKeys) {
        val typed = sendKey.split(',', '，').map { it.trim() }.filter { it.isNotEmpty() }
        if (typed != app.sendKeyLabels) sendKey = storedKeys
    }
    var confirmRemove by remember { mutableStateOf(false) }

    Page(app.label, onBack = { nav.pop() }, leading = { AppIcon(pkg, 32) }) {
        if (app.needsSetup) {
            val what = when {
                app.sendKeyLabels.isEmpty() && app.convLabels.isEmpty() -> "還沒設定發送鍵和對話頁辨識"
                app.sendKeyLabels.isEmpty() -> "還沒設定發送鍵"
                else -> "還沒設定對話頁辨識"
            }
            Banner(what, "去偵測", C.accent, C.accentBg) { startDetect(ctx, pkg) }
        }
        Section("懸浮元素") {
            ToggleRow("狀態列", app.barOn) { v -> Store.app(pkg) { it.copy(barOn = v) }; StatusService.start(ctx) }
            Div()
            ToggleRow("按鈕", app.buttonOn) { v -> Store.app(pkg) { it.copy(buttonOn = v) }; StatusService.start(ctx) }
        }
        Section("客製化") {
            NavRow("狀態列", enabled = app.barOn) { nav.push(Screen.BarCustom(pkg)) }
            Div()
            NavRow("按鈕", enabled = app.buttonOn) { nav.push(Screen.ButtonCustom(pkg)) }
        }
        Section("Health check") {
            NavRow("Proxy", leading = { HealthIcon(true) },
                value = when { !app.proxyCheck(g) -> "關"; proxy.level == Level.OK -> "正常"; proxy.level == Level.FAIL -> "異常"; else -> "未檢查" },
                valueColor = when { !app.proxyCheck(g) -> C.ink3; proxy.level == Level.OK -> C.greenInk; proxy.level == Level.FAIL -> C.red; else -> C.ink3 },
            ) { nav.push(Screen.HealthProxy(pkg)) }
            if (pkg == CLAUDE_PKG) {
                Div()
                NavRow("Claude 官網狀態", leading = { HealthIcon(false) },
                    value = when { !g.claude.enabled -> "關"; claude.level == Level.OK -> "正常"; claude.level == Level.FAIL -> "異常"; else -> "未檢查" },
                    valueColor = when { !g.claude.enabled -> C.ink3; claude.level == Level.OK -> C.greenInk; claude.level == Level.FAIL -> C.red; else -> C.ink3 },
                ) { nav.push(Screen.HealthClaude(pkg)) }
            }
        }
        Section("發送內容") {
            ChipFlow {
                Field.entries.forEach { f ->
                    XChip(f.label, f in app.sendFields, g.available(f)) {
                        Store.app(pkg) { it.copy(sendFields = if (f in it.sendFields) it.sendFields - f else it.sendFields + f) }
                    }
                }
            }
        }
        Section("發送與顯示") {
            InputRow("發送鍵標籤", sendKey, onChange = { v ->
                sendKey = v
                Store.app(pkg) { it.copy(sendKeyLabels = v.split(',', '，').map { s -> s.trim() }.filter { s -> s.isNotEmpty() }) }
            }, titleExtra = {
                Box(Modifier.size(20.dp).clip(CircleShape).border(1.5.dp, C.ink3, CircleShape).clickable { help = true }, contentAlignment = Alignment.Center) {
                    Text("?", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = C.ink2)
                }
            })
            Div()
            ToggleRow("自動按發送", app.autoSend) { v -> Store.app(pkg) { it.copy(autoSend = v) } }
            Div()
            ToggleRow("只發有變的", app.onlyChanged) { v -> Store.app(pkg) { it.copy(onlyChanged = v, sentDay = "", sentValues = emptyMap()) } }
            Div()
            NavRow("顯示頁面", value = displayModeLabel(app.displayMode)) { nav.push(Screen.DisplayPage(pkg)) }
            Div()
            NavRow("回覆完成後自動朗讀", value = if (app.tts.enabled) "開" else "關") { nav.push(Screen.Tts(pkg)) }
            Div()
            ToggleRow("發送時振動", g.vibrate) { v -> Store.global { it.copy(vibrate = v) } }
            if (g.vibrate) {
                Div()
                SliderRow("振動強度", "${g.vibeStrength}%", g.vibeStrength.toFloat(), 10f..100f, steps = 8) { v ->
                    Store.global { it.copy(vibeStrength = v.roundToInt()) }
                }
            }
        }
        Section("鎖定位置") {
            ToggleRow("鎖定狀態列", app.barLock(g), enabled = app.barOn) { v -> Store.app(pkg) { it.copy(barLocked = v) } }
            Div()
            ToggleRow("鎖定按鈕", app.buttonLock(g), enabled = app.buttonOn) { v -> Store.app(pkg) { it.copy(buttonLocked = v) } }
            Div()
            ToggleRow("長按切換鎖定", g.lockGesture) { v -> Store.global { it.copy(lockGesture = v) } }
        }
        Text("移除這個 App", color = C.red, fontSize = 15.sp, modifier = Modifier.align(Alignment.CenterHorizontally).clickable { confirmRemove = true }.padding(12.dp))
    }
    if (help) SendKeyHelpDialog(pkg) { help = false }
    if (confirmRemove) AlertDialog(
        onDismissRequest = { confirmRemove = false },
        title = { Text("移除 ${app.label}？") },
        text = { Text("這個 App 的狀態列、按鈕樣式和位置都會刪掉。") },
        confirmButton = { TextButton(onClick = { confirmRemove = false; nav.pop(); Store.removeApp(pkg) }) { Text("移除", color = C.red) } },
        dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("取消", color = C.ink2) } },
        containerColor = Color.White,
    )
}

@Composable
private fun TimingSection(timing: CheckTiming, interval: Int, appName: String, onInterval: (Int) -> Unit, onChange: (CheckTiming) -> Unit) {
    var text by remember { mutableStateOf(interval.toString()) }
    Section("什麼時候檢查") {
        Padded {
            Segmented(listOf(CheckTiming.WITH_APP to "開 $appName 時", CheckTiming.ALWAYS to "全天候"), timing, Modifier.fillMaxWidth(), equal = true, onSelect = onChange)
        }
        Div()
        LabeledRow("每隔幾分鐘") {
            XTextField(text, { v ->
                text = v.filter { it.isDigit() }.take(3)
                text.toIntOrNull()?.takeIf { it >= 1 }?.let(onInterval)
            }, Modifier.width(64.dp), keyboard = androidx.compose.ui.text.input.KeyboardType.Number)
            Spacer(Modifier.width(8.dp))
            Text("分鐘", fontSize = 14.sp, color = C.ink2)
        }
    }
}

// ---------------- Health: Proxy (C1a) ----------------
@Composable
fun HealthProxyScreen(pkg: String) {
    val nav = LocalNav.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by Store.state.collectAsState()
    val cfg = state.global.proxy
    val result by Health.proxy.collectAsState()
    var saved by remember { mutableStateOf(SecureStore.loadProxy(ctx)) }
    var editing by remember { mutableStateOf(saved.isNullOrBlank()) }
    var draft by remember { mutableStateOf("") }
    var testUrl by remember { mutableStateOf(cfg.testUrl) }
    var running by remember { mutableStateOf(false) }

    fun commit() {
        if (draft.isNotBlank()) { SecureStore.saveProxy(ctx, draft); saved = draft.trim(); draft = ""; editing = false }
    }

    Page("Proxy", onBack = { commit(); nav.pop() }) {
        Section(null) {
            val app = state.app(pkg)
            ToggleRow("啟用", app?.proxyCheck(state.global) == true) { v ->
                // Freeze the other apps on what they had, so switching this one doesn't move them.
                Store.update { st ->
                    st.copy(apps = st.apps.map { a ->
                        if (a.pkg == pkg) a.copy(proxyOn = v) else a.copy(proxyOn = a.proxyCheck(st.global))
                    })
                }
                StatusService.start(ctx)
            }
            Div()
            if (editing) {
                InputRow("Proxy", draft, onChange = { draft = it }, onFocusLost = { commit() })
            } else {
                Column(Modifier.fillMaxWidth().clickable { editing = true; draft = "" }.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Proxy", fontSize = 13.sp, color = C.ink2)
                    Box(Modifier.fillMaxWidth().border(1.dp, C.border, RoundedCornerShape(10.dp)).padding(10.dp)) {
                        Text(SecureStore.masked(saved), fontSize = 14.sp, color = C.ink)
                    }
                }
            }
            Div()
            InputRow("測試網址", testUrl, onChange = { v -> testUrl = v; Store.global { it.copy(proxy = it.proxy.copy(testUrl = v)) } },
                reset = { testUrl = ProxyCfg.DEFAULT_TEST_URL; Store.global { it.copy(proxy = it.proxy.copy(testUrl = ProxyCfg.DEFAULT_TEST_URL)) } })
        }
        Section(null) {
            Padded {
                SecondaryButton(if (running) "檢查中…" else "立即檢查", Modifier.fillMaxWidth()) {
                    commit()
                    if (!running) { running = true; scope.launch { Health.checkProxy(manual = true); running = false } }
                }
            }
            if (result.at > 0) { Div(); ResultLine(result.detail, if (result.level == Level.UNKNOWN) null else result.level == Level.OK) }
            Div()
            NavRow("沒連 VPN 時自動處理", value = if (cfg.auto.enabled) cfg.auto.appPkg?.let { ctx.appLabel(it) } ?: "開" else "關") { nav.push(Screen.ProxyAuto(pkg)) }
        }
        TimingSection(cfg.timing, cfg.intervalMin, state.app(pkg)?.label ?: "App",
            onInterval = { n -> Store.global { it.copy(proxy = it.proxy.copy(intervalMin = n)) } },
        ) { t -> Store.global { it.copy(proxy = it.proxy.copy(timing = t)) } }
    }
}

// ---------------- Health: Claude status (C1b) ----------------
@Composable
fun HealthClaudeScreen(pkg: String) {
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    val state by Store.state.collectAsState()
    val cfg = state.global.claude
    val result by Health.claude.collectAsState()
    var url by remember { mutableStateOf(cfg.url) }
    var running by remember { mutableStateOf(false) }
    Page("Claude 官網狀態", onBack = { nav.pop() }) {
        Section(null) {
            ToggleRow("啟用", cfg.enabled) { v -> Store.global { it.copy(claude = it.claude.copy(enabled = v)) } }
            Div()
            InputRow("狀態 API", url, onChange = { v -> url = v; Store.global { it.copy(claude = it.claude.copy(url = v)) } },
                reset = { url = ClaudeCfg.DEFAULT_STATUS_URL; Store.global { it.copy(claude = it.claude.copy(url = ClaudeCfg.DEFAULT_STATUS_URL)) } })
        }
        Section("要提醒的等級") {
            ClaudeCfg.LEVELS.forEachIndexed { i, (key, name) ->
                if (i > 0) Div()
                ToggleRow(name, key in cfg.alertLevels) { v ->
                    Store.global { it.copy(claude = it.claude.copy(alertLevels = if (v) it.claude.alertLevels + key else it.claude.alertLevels - key)) }
                    if (cfg.enabled) scope.launch { Health.checkClaude() }
                }
            }
            Div()
            ToggleRow("按過「仍送出」當天不再問", cfg.oncePerDay) { v -> Store.global { it.copy(claude = it.claude.copy(oncePerDay = v)) } }
        }
        Section(null) {
            Padded {
                SecondaryButton(if (running) "檢查中…" else "立即檢查", Modifier.fillMaxWidth()) {
                    if (!running) { running = true; scope.launch { Health.checkClaude(); running = false } }
                }
            }
            if (result.at > 0 || result.detail.isNotEmpty()) { Div(); ResultLine(result.detail, if (result.level == Level.UNKNOWN) null else result.level == Level.OK) }
        }
        TimingSection(cfg.timing, cfg.intervalMin, "Claude",
            onInterval = { n -> Store.global { it.copy(claude = it.claude.copy(intervalMin = n)) } },
        ) { t -> Store.global { it.copy(claude = it.claude.copy(timing = t)) } }
    }
}

// ---------------- Display page (C1c) ----------------
@Composable
fun DisplayPageScreen(pkg: String) {
    val nav = LocalNav.current
    val ctx = LocalContext.current
    val state by Store.state.collectAsState()
    val app = state.app(pkg) ?: return
    var adding by remember { mutableStateOf(false) }
    var newLabel by remember { mutableStateOf("") }
    Page("顯示頁面", onBack = { nav.pop() }) {
        Section("什麼時候顯示") {
            listOf(DisplayMode.ALWAYS to "打開 ${app.label} 就顯示", DisplayMode.CONVERSATION to "只在對話頁", DisplayMode.CONTENT to "只在有內容可發時")
                .forEachIndexed { i, (m, label) ->
                    if (i > 0) Div()
                    Row(Modifier.fillMaxWidth().clickable { Store.app(pkg) { it.copy(displayMode = m) } }.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = app.displayMode == m, onClick = { Store.app(pkg) { it.copy(displayMode = m) } }, colors = RadioButtonDefaults.colors(selectedColor = C.accent))
                        Text(label, fontSize = 15.sp, color = C.ink)
                    }
                }
        }
        Section("對話頁辨識（看到任一個就算）") {
            app.convLabels.forEachIndexed { i, l ->
                if (i > 0) Div()
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(l, fontSize = 15.sp, color = C.ink, modifier = Modifier.weight(1f))
                    IconButton(onClick = { Store.app(pkg) { it.copy(convLabels = it.convLabels - l) } }) {
                        Icon(painterResource(R.drawable.ic_close), "移除 $l", tint = C.ink3, modifier = Modifier.size(18.dp))
                    }
                }
            }
            if (app.convLabels.isNotEmpty()) Div()
            Row(Modifier.fillMaxWidth().clickable { adding = true }.padding(16.dp)) {
                Text("＋ 新增按鈕名稱", fontSize = 15.sp, color = C.accentInk, fontWeight = FontWeight.SemiBold)
            }
        }
        SecondaryButton("偵測測試：列出畫面上的按鈕", Modifier.fillMaxWidth()) { startDetect(ctx, pkg) }
    }
    if (adding) AlertDialog(
        onDismissRequest = { adding = false },
        title = { Text("新增按鈕名稱") },
        text = { XTextField(newLabel, { newLabel = it }) },
        confirmButton = {
            TextButton(onClick = {
                val l = newLabel.trim()
                if (l.isNotEmpty()) Store.app(pkg) { it.copy(convLabels = (it.convLabels + l).distinct()) }
                newLabel = ""; adding = false
            }) { Text("加入", color = C.accent) }
        },
        dismissButton = { TextButton(onClick = { adding = false }) { Text("取消", color = C.ink2) } },
        containerColor = Color.White,
    )
}

