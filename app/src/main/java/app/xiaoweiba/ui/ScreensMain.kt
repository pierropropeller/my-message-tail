package app.xiaoweiba.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import app.xiaoweiba.R
import app.xiaoweiba.a11y.A11yState
import app.xiaoweiba.collect.appLabel
import app.xiaoweiba.data.CLAUDE_PKG
import app.xiaoweiba.data.LastAppCfg
import app.xiaoweiba.data.Store
import app.xiaoweiba.data.newTargetApp
import app.xiaoweiba.service.StatusService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun appIcon(pkg: String, sizePx: Int = 96): ImageBitmap? {
    val ctx = LocalContext.current
    val v by produceState<ImageBitmap?>(null, pkg) {
        value = withContext(Dispatchers.IO) {
            runCatching { ctx.packageManager.getApplicationIcon(pkg).toBitmap(sizePx, sizePx).asImageBitmap() }.getOrNull()
        }
    }
    return v
}

@Composable
fun AppIcon(pkg: String, size: Int = 40) {
    // The system icon as-is (most launchers already give a round one), no frame behind it.
    val img = appIcon(pkg, sizePx = 144)
    Box(Modifier.size(size.dp), contentAlignment = Alignment.Center) {
        if (img != null) Image(img, null, Modifier.size(size.dp))
    }
}

// ---------------- Onboarding (O1–O4) ----------------
@Composable
fun OnboardingScreen(step: Int) {
    val nav = LocalNav.current
    val ctx = LocalContext.current
    val tick by nav.resumeTick
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    Column(Modifier.fillMaxSize().background(C.bg).statusBarsPadding().navigationBarsPadding().padding(24.dp)) {
        when (step) {
            1 -> {
                Spacer(Modifier.weight(1f))
                Box(Modifier.size(96.dp).clip(RoundedCornerShape(21.dp)).background(C.card), contentAlignment = Alignment.Center) {
                    Image(painterResource(R.drawable.ic_tail), null, Modifier.size(60.dp))
                }
                Spacer(Modifier.height(24.dp))
                Text("嗨，我是 Autosign", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = C.ink)
                Spacer(Modifier.height(12.dp))
                Text("在 Claude 對話頁旁邊放一個狀態列和一顆按鈕，點一下就把現在的地點、天氣、音樂、行程貼上並送出。", fontSize = 15.sp, color = C.ink2, lineHeight = 22.sp)
                Spacer(Modifier.weight(1f))
                PrimaryButton("開始設定") { nav.replaceTop(Screen.Onboarding(2)) }
            }
            2 -> {
                val on = remember(tick) { Perms.a11y(ctx) }
                Spacer(Modifier.height(24.dp))
                Steps(listOf("系統設定 → 應用程式 → Autosign", "右上角 ⋮ → 允許受限設定", "無障礙 → Autosign → 開啟"))
                Spacer(Modifier.height(24.dp))
                Text("開啟無障礙服務", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = C.ink)
                Spacer(Modifier.height(8.dp))
                Text("用來偵測對話頁、顯示懸浮元素、貼上文字和按發送。Android 13 以上要先解除「受限設定」。", fontSize = 15.sp, color = C.ink2, lineHeight = 22.sp)
                Spacer(Modifier.weight(1f))
                if (on) {
                    PrimaryButton("已開啟，下一步") { nav.replaceTop(Screen.Onboarding(3)) }
                } else {
                    if (Build.VERSION.SDK_INT >= 33) {
                        SecondaryButton("1. 允許受限設定", Modifier.fillMaxWidth()) { Perms.openAppDetails(ctx) }
                        Spacer(Modifier.height(8.dp))
                    }
                    PrimaryButton(if (Build.VERSION.SDK_INT >= 33) "2. 前往無障礙設定" else "前往設定") { Perms.openA11y(ctx) }
                    Spacer(Modifier.height(8.dp))
                    Text("稍後", color = C.ink2, fontSize = 15.sp, modifier = Modifier.align(Alignment.CenterHorizontally).clickable { nav.replaceTop(Screen.Onboarding(3)) }.padding(12.dp))
                }
            }
            else -> {
                LaunchedEffect(Unit) {
                    if (Build.VERSION.SDK_INT >= 33 && !Perms.postNotifications(ctx)) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                val claudeInstalled = remember { runCatching { ctx.packageManager.getPackageInfo(CLAUDE_PKG, 0); true }.getOrDefault(false) }
                Spacer(Modifier.height(24.dp))
                Text("好了，選第一個 App", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = C.ink)
                Spacer(Modifier.height(8.dp))
                Text("之後地點、行事曆等權限，等你開對應的資料來源時再問。", fontSize = 15.sp, color = C.ink2, lineHeight = 22.sp)
                Spacer(Modifier.height(24.dp))
                if (claudeInstalled) {
                    Section(null) {
                        NavRow("Claude", leading = { AppIcon(CLAUDE_PKG) }) {
                            Store.addApp(newTargetApp(CLAUDE_PKG, ctx.appLabel(CLAUDE_PKG)))
                            Store.global { it.copy(onboarded = true) }
                            StatusService.start(ctx)
                            nav.replaceAll(Screen.Home); nav.push(Screen.AppConfig(CLAUDE_PKG))
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                SecondaryButton("選其他 App", Modifier.fillMaxWidth()) {
                    Store.global { it.copy(onboarded = true) }
                    nav.replaceAll(Screen.Home); nav.push(Screen.PickApp(PickFor.TARGET))
                }
            }
        }
    }
}

@Composable
private fun Steps(lines: List<String>) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(C.card).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        lines.forEachIndexed { i, s ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(24.dp).clip(CircleShape).background(C.accent), contentAlignment = Alignment.Center) {
                    Text("${i + 1}", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(12.dp))
                Text(s, fontSize = 15.sp, color = C.ink)
            }
        }
    }
}

// ---------------- Home (C0) ----------------
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun HomeScreen() {
    val nav = LocalNav.current
    val ctx = LocalContext.current
    val state by Store.state.collectAsState()
    val tick by nav.resumeTick
    val a11yOn by A11yState.connected.collectAsState()
    val a11ySetting = remember(tick, a11yOn) { Perms.a11y(ctx) }
    val granted = remember(tick) { permCount(ctx) }
    var picked by remember { mutableStateOf<app.xiaoweiba.data.Backup.Picked?>(null) }
    fun toast(t: String) = android.widget.Toast.makeText(ctx, t, android.widget.Toast.LENGTH_SHORT).show()
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) toast(if (runCatching { app.xiaoweiba.data.Backup.export(ctx, uri) }.isSuccess) "已匯出" else "匯出失敗")
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) picked = app.xiaoweiba.data.Backup.read(ctx, uri) ?: run { toast("不是 Autosign 的備份檔"); null }
    }
    picked?.let { p ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { picked = null },
            title = { Text("匯入 ${p.name}？") },
            text = { Text((p.exportedAt?.let { "匯出時間：$it\n" } ?: "") + "目前的設定會全部被蓋掉。") },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    picked = null
                    if (app.xiaoweiba.data.Backup.import(ctx, p)) { toast("已匯入"); StatusService.start(ctx) } else toast("匯入失敗")
                }) { Text("匯入", color = C.red) }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { picked = null }) { Text("取消", color = C.ink2) } },
            containerColor = C.card,
        )
    }
    val tab by nav.homeTab
    Column(Modifier.fillMaxSize().background(C.bg)) {
        Box(Modifier.weight(1f).consumeWindowInsets(androidx.compose.foundation.layout.WindowInsets.navigationBars)) {
            when (tab) {
                0 -> Page("Autosign", onBack = null) {
                    if (!a11ySetting) {
                        Banner("無障礙服務被系統關掉了", "重新開啟", C.red, C.redBg) { nav.push(Screen.Onboarding(2)) }
                    }
                    AppGrid(state.apps)
                }
                1 -> ClipHome()
                else -> Page("設定", onBack = null) {
                    Section(null) {
                        NavRow("資料來源", value = "8 項") { nav.push(Screen.DataSources) }
                        Div()
                        NavRow("發送文字格式") { nav.push(Screen.Format) }
                        Div()
                        NavRow("權限狀態", value = "${granted.first} / ${granted.second}") { nav.push(Screen.Permissions) }
                    }
                    Section("外觀") {
                        Padded {
                            Segmented(
                                listOf(app.xiaoweiba.data.BarTheme.SYSTEM to "跟系統", app.xiaoweiba.data.BarTheme.LIGHT to "淺色", app.xiaoweiba.data.BarTheme.DARK to "深色"),
                                state.global.appTheme, Modifier.fillMaxWidth(), equal = true,
                            ) { t -> Store.global { it.copy(appTheme = t) } }
                        }
                    }
                    Section("運作方式") {
                        Padded {
                            Segmented(
                                listOf(false to "常駐", true to "只在用指定 App 時"),
                                state.global.onDemand, Modifier.fillMaxWidth(), equal = true,
                            ) { v -> Store.global { it.copy(onDemand = v) }; app.xiaoweiba.service.Wake.modeChanged(ctx) }
                        }
                        if (state.global.onDemand && state.global.weather.notify.enabled) {
                            Div(); ResultLine("天氣通知只會喺用指定 App 時檢查")
                        }
                    }
                    Section("排查") {
                        NavRow("貼上紀錄") { nav.push(Screen.PasteLog) }
                    }
                    Section("備份") {
                        NavRow("匯出全部") { exporter.launch(app.xiaoweiba.data.Backup.fileName()) }
                        Div()
                        NavRow("匯入全部") { importer.launch(arrayOf("application/json", "text/plain", "application/octet-stream", "*/*")) }
                    }
                    val ver = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "?" }
                    Text("Autosign $ver", fontSize = 13.sp, color = C.ink3, modifier = Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
        BottomBar(tab) { nav.homeTab.intValue = it }
    }
}

@Composable
private fun BottomBar(tab: Int, onSelect: (Int) -> Unit) {
    val items = listOf("App" to R.drawable.ic_grid, "剪貼板" to R.drawable.ic_clipboard, "設定" to R.drawable.ic_gear)
    Column(Modifier.fillMaxWidth().background(C.card)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(C.line))
        Row(Modifier.fillMaxWidth().navigationBarsPadding().height(68.dp), verticalAlignment = Alignment.CenterVertically) {
            items.forEachIndexed { i, (label, icon) ->
                val on = i == tab
                val color = if (on) C.accent else C.ink3
                Column(
                    Modifier.weight(1f).fillMaxHeight().clickable { onSelect(i) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(Modifier.size(64.dp, 32.dp).clip(RoundedCornerShape(16.dp)).background(if (on) C.accentBg else Color.Transparent), contentAlignment = Alignment.Center) {
                        androidx.compose.material3.Icon(painterResource(icon), contentDescription = null, tint = color, modifier = Modifier.size(22.dp))
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(label, fontSize = 12.sp, color = color, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
                }
            }
        }
    }
}

/** 目標 app as a 4-column grid, last cell adds one. */
@Composable
private fun AppGrid(apps: List<app.xiaoweiba.data.TargetApp>) {
    val nav = LocalNav.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("目標 app", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = C.ink2, modifier = Modifier.padding(horizontal = 4.dp))
        val cells: List<app.xiaoweiba.data.TargetApp?> = apps + listOf(null)
        cells.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { app ->
                    if (app != null) {
                        Column(
                            Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(16.dp)).background(C.card)
                                .clickable { nav.push(Screen.AppConfig(app.pkg)) }
                                .alpha(if (app.active) 1f else 0.45f)
                                .padding(start = 4.dp, end = 4.dp, top = 14.dp, bottom = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            AppIcon(app.pkg, 48)
                            Text(app.label, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = C.ink, maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        }
                    } else {
                        Box(
                            Modifier.weight(1f).fillMaxHeight().heightIn(min = 100.dp).clip(RoundedCornerShape(16.dp))
                                .drawBehind {
                                    drawRoundRect(Color(0xFFB9B5AC), cornerRadius = androidx.compose.ui.geometry.CornerRadius(16.dp.toPx()),
                                        style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx(),
                                            pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(10f, 8f))))
                                }
                                .clickable { nav.push(Screen.PickApp(PickFor.TARGET)) },
                            contentAlignment = Alignment.Center,
                        ) {
                            androidx.compose.material3.Icon(painterResource(R.drawable.ic_plus), contentDescription = "新增目標 app", tint = C.accentInk, modifier = Modifier.size(24.dp))
                        }
                    }
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

fun permCount(ctx: android.content.Context): Pair<Int, Int> {
    val list = listOf(Perms.a11y(ctx), Perms.location(ctx), Perms.calendar(ctx), Perms.notificationAccess(ctx), Perms.usage(ctx))
    return list.count { it } to list.size
}

// ---------------- App picker (A1) ----------------
private data class Installed(val pkg: String, val label: String)

@Composable
fun PickAppScreen(forWhat: PickFor) {
    val nav = LocalNav.current
    val ctx = LocalContext.current
    var query by remember { mutableStateOf("") }
    val apps by produceState(emptyList<Installed>()) {
        value = withContext(Dispatchers.IO) {
            val pm = ctx.packageManager
            val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            pm.queryIntentActivities(i, PackageManager.MATCH_ALL).map { it.activityInfo.packageName }.distinct()
                .filter { it != ctx.packageName }
                .map { Installed(it, ctx.appLabel(it)) }.sortedBy { it.label.lowercase() }
        }
    }
    val existing = Store.current.apps.map { it.pkg }.toSet()
    val title = when (forWhat) {
        PickFor.TARGET -> "新增目標 App"; PickFor.MUSIC -> "手動加音樂 App"
        PickFor.LAST_APP_EXCLUDE -> "不算這個 App"; PickFor.MOCK_APP -> "模擬定位 App"
        PickFor.PROXY_APP -> "Proxy App"
    }
    Page(title, onBack = { nav.pop() }) {
        XTextField(query, { query = it })
        val shown = apps.filter { query.isBlank() || it.label.contains(query, true) || it.pkg.contains(query, true) }
            .filter { forWhat != PickFor.TARGET || it.pkg !in existing }
        Section("已安裝") {
            shown.forEachIndexed { idx, a ->
                if (idx > 0) Div()
                Row(Modifier.fillMaxWidth().clickable {
                    when (forWhat) {
                        PickFor.TARGET -> {
                            Store.addApp(newTargetApp(a.pkg, a.label))
                            nav.pop(); nav.push(Screen.AppConfig(a.pkg))
                        }
                        PickFor.MUSIC -> { Store.global { g -> g.copy(music = g.music.copy(apps = g.music.apps + (a.pkg to true))) }; nav.pop() }
                        PickFor.LAST_APP_EXCLUDE -> { Store.global { g -> g.copy(lastApp = g.lastApp.copy(excluded = (g.lastApp.excluded + a.pkg).distinct())) }; nav.pop() }
                        PickFor.MOCK_APP -> { Store.global { g -> g.copy(address = g.address.copy(mock = g.address.mock.copy(appPkg = a.pkg))) }; nav.pop() }
                        PickFor.PROXY_APP -> { Store.global { g -> g.copy(proxy = g.proxy.copy(auto = g.proxy.auto.copy(appPkg = a.pkg))) }; nav.pop() }
                    }
                }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(a.pkg, 40)
                    Spacer(Modifier.width(12.dp))
                    Text(a.label, fontSize = 15.sp, color = C.ink)
                }
            }
        }
    }
}

// ---------------- Permissions (P) ----------------
@Composable
fun PermissionsScreen() {
    val nav = LocalNav.current
    val ctx = LocalContext.current
    val tick by nav.resumeTick
    var refresh by remember { mutableStateOf(0) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refresh++ }
    val k = tick + refresh
    @Composable
    fun row(title: String, ok: Boolean, onGo: () -> Unit) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, fontSize = 15.sp, color = C.ink, modifier = Modifier.weight(1f))
            if (ok) Text("已授權", fontSize = 13.sp, color = C.greenInk)
            else Box(Modifier.clip(RoundedCornerShape(10.dp)).background(C.accent).clickable(onClick = onGo).padding(horizontal = 12.dp, vertical = 8.dp)) {
                Text("前往授權", fontSize = 13.sp, color = Color.White, fontWeight = FontWeight.SemiBold)
            }
        }
    }
    Page("權限狀態", onBack = { nav.pop() }) {
        Section("必要") {
            row("無障礙服務", remember(k) { Perms.a11y(ctx) }) { nav.push(Screen.Onboarding(2)) }
        }
        Section("看你開了哪些資料來源") {
            row("位置（地址）", remember(k) { Perms.location(ctx) }) {
                launcher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            }
            Div()
            row("行事曆", remember(k) { Perms.calendar(ctx) }) { launcher.launch(arrayOf(Manifest.permission.READ_CALENDAR)) }
            Div()
            row("通知存取（音樂）", remember(k) { Perms.notificationAccess(ctx) }) { Perms.openNotificationAccess(ctx) }
            Div()
            row("使用情況存取（最後使用 App）", remember(k) { Perms.usage(ctx) }) { Perms.openUsage(ctx) }
        }
        Section("其他") {
            if (Build.VERSION.SDK_INT >= 33) {
                row("通知（Health check 提醒）", remember(k) { Perms.postNotifications(ctx) }) { launcher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS)) }
                Div()
            }
            row("不限制電池用量", remember(k) { Perms.batteryUnrestricted(ctx) }) { Perms.openBattery(ctx) }
        }
    }
}

fun lastAppExcludeLabel(ctx: android.content.Context, token: String): String = when (token) {
    LastAppCfg.LAUNCHER -> "桌面啟動器"
    LastAppCfg.SYSTEM_UI -> "系統 UI"
    else -> ctx.appLabel(token)
}
