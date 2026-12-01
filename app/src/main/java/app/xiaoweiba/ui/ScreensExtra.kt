package app.xiaoweiba.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.xiaoweiba.R
import app.xiaoweiba.a11y.A11yState
import app.xiaoweiba.collect.CalendarSource
import app.xiaoweiba.collect.DataHub
import app.xiaoweiba.collect.Format
import app.xiaoweiba.collect.WeatherNotify
import app.xiaoweiba.collect.appLabel
import app.xiaoweiba.collect.has
import app.xiaoweiba.data.Field
import app.xiaoweiba.data.NotifyCfg
import app.xiaoweiba.data.QuietMode
import app.xiaoweiba.data.RoutineCfg
import app.xiaoweiba.data.RoutineItem
import app.xiaoweiba.data.Store
import app.xiaoweiba.data.VpnAutoCfg
import app.xiaoweiba.health.VpnAuto
import app.xiaoweiba.overlay.SLOT_CONFIRM
import app.xiaoweiba.overlay.SLOT_CONNECT
import app.xiaoweiba.overlay.SLOT_STOP
import app.xiaoweiba.overlay.SLOT_TTS_READ
import app.xiaoweiba.overlay.SLOT_TTS_STOP
import app.xiaoweiba.data.TtsCfg
import kotlinx.coroutines.launch

private val Mono = FontFamily.Monospace

private fun hm(m: Int) = "%02d:%02d".format(m / 60, m % 60)
private fun parseHm(s: String): Int? {
    val p = s.trim().split(':', '：')
    if (p.size != 2) return null
    val h = p[0].toIntOrNull() ?: return null; val m = p[1].toIntOrNull() ?: return null
    return if (h in 0..23 && m in 0..59) h * 60 + m else null
}

@Composable
private fun Tag(text: String, bg: Color, fg: Color) {
    Box(Modifier.clip(RoundedCornerShape(8.dp)).background(bg).padding(horizontal = 8.dp, vertical = 3.dp)) {
        Text(text, fontSize = 12.sp, color = fg)
    }
}

/** Chip with a ✕ to remove it. */
@Composable
private fun RemovableChip(label: String, onRemove: () -> Unit) {
    Row(Modifier.height(34.dp).clip(RoundedCornerShape(17.dp)).background(C.accentBg).border(1.5.dp, C.accent, RoundedCornerShape(17.dp))
        .clickable(onClick = onRemove).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = C.accentInk)
        Spacer(Modifier.width(6.dp))
        Text("✕", fontSize = 12.sp, color = C.ink3)
    }
}

/** "＋" chip that turns into a small input. */
@Composable
private fun AddChip(onAdd: (String) -> Unit) {
    var editing by remember { mutableStateOf(false) }
    var t by remember { mutableStateOf("") }
    if (!editing) {
        Box(Modifier.height(34.dp).clip(RoundedCornerShape(17.dp)).background(C.card).border(1.dp, C.border, RoundedCornerShape(17.dp))
            .clickable { editing = true }.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) { Text("＋", fontSize = 13.sp, color = C.ink2) }
    } else {
        Row(verticalAlignment = Alignment.CenterVertically) {
            XTextField(t, { t = it }, Modifier.width(110.dp), onFocusLost = {
                t.trim().takeIf { it.isNotEmpty() }?.let(onAdd); t = ""; editing = false
            })
            Spacer(Modifier.width(6.dp))
            SecondaryButton("加") { t.trim().takeIf { it.isNotEmpty() }?.let(onAdd); t = ""; editing = false }
        }
    }
}

// ---------------- S3a 固定行程 ----------------
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RoutineScreen() {
    val nav = LocalNav.current
    val ctx = LocalContext.current
    val state by Store.state.collectAsState()
    val snap by DataHub.snapshot.collectAsState()
    val r = state.global.calendar.routine
    fun set(f: (RoutineCfg) -> RoutineCfg) = Store.global { it.copy(calendar = it.calendar.copy(routine = f(it.calendar.routine))) }
    val skip = remember(state, snap.weather) { DataHub.routineSkip() }
    val half = remember(state, snap.weather) { DataHub.routineHalf() }
    val rows = remember(state, skip, half) { CalendarSource.todayRows(ctx, state.global.calendar, skip, half?.first) }
    var ver by remember { mutableStateOf(0) }
    Page("固定行程", onBack = { nav.pop() }) {
        Section(null) { ToggleRow("啟用", r.enabled) { v -> set { it.copy(enabled = v) } } }
        Section("行程") {
            r.items.forEachIndexed { i, item ->
                key(i, r.items.size, ver) {
                    var time by remember { mutableStateOf(item.time) }
                    var name by remember { mutableStateOf(item.name) }
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        XTextField(time, { v -> time = v; set { c -> c.copy(items = c.items.mapIndexed { j, x -> if (j == i) x.copy(time = v) else x }) } },
                            Modifier.width(76.dp), keyboard = androidx.compose.ui.text.input.KeyboardType.Text,
                            onFocusLost = {
                                // Keep the list in time order once a time is done.
                                val cur = Store.current.global.calendar.routine.items
                                val sorted = cur.sortedBy { parseHm(it.time) ?: Int.MAX_VALUE }
                                if (sorted != cur) { set { c -> c.copy(items = sorted) }; ver++ }
                            })
                        Spacer(Modifier.width(10.dp))
                        XTextField(name, { v -> name = v; set { c -> c.copy(items = c.items.mapIndexed { j, x -> if (j == i) x.copy(name = v) else x }) } }, Modifier.weight(1f))
                        IconButton(onClick = { set { c -> c.copy(items = c.items.filterIndexed { j, _ -> j != i }) } }) {
                            Icon(painterResource(R.drawable.ic_close), "刪除", tint = C.ink3, modifier = Modifier.size(16.dp))
                        }
                    }
                    Div()
                }
            }
            Row(Modifier.fillMaxWidth().clickable { set { it.copy(items = it.items + RoutineItem("", "")) } }.padding(16.dp)) {
                Text("＋ 加一項", fontSize = 15.sp, color = C.accentInk)
            }
        }
        Section("哪幾天") {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                listOf("一", "二", "三", "四", "五", "六", "日").forEachIndexed { i, d ->
                    val day = i + 1
                    val on = day in r.days
                    Box(Modifier.size(40.dp).clip(CircleShape).background(if (on) C.accentBg else C.card)
                        .border(if (on) 1.5.dp else 1.dp, if (on) C.accent else C.border, CircleShape)
                        .clickable { set { it.copy(days = if (on) it.days - day else it.days + day) } }, contentAlignment = Alignment.Center) {
                        Text(d, fontSize = 14.sp, color = if (on) C.accentInk else C.ink2, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
                    }
                }
            }
        }
        Section("這些情況今天跳過") {
            @Composable
            fun Words(title: String, words: List<String>, put: (RoutineCfg, List<String>) -> RoutineCfg) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(title, fontSize = 15.sp, color = C.ink)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        words.forEach { k -> RemovableChip(k) { set { put(it, words - k) } } }
                        AddChip { v -> set { put(it, (words + v).distinct()) } }
                    }
                }
                Div()
            }
            // Same order as the check: 上午 / 下午 first, 全日 only when neither half matched.
            Words("行事曆有這些字：上午跳過", r.amKeywords) { c, l -> c.copy(amKeywords = l) }
            Words("行事曆有這些字：下午跳過", r.pmKeywords) { c, l -> c.copy(pmKeywords = l) }
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("上午／下午分界", fontSize = 15.sp, color = C.ink, modifier = Modifier.weight(1f))
                var noon by remember { mutableStateOf(r.noon) }
                XTextField(noon, { v -> noon = v; if (parseHm(v) != null) set { it.copy(noon = v) } }, Modifier.width(76.dp),
                    keyboard = androidx.compose.ui.text.input.KeyboardType.Text)
            }
            Div()
            Words("行事曆有這些字：全日跳過", r.keywords) { c, l -> c.copy(keywords = l) }
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("天氣警告生效中", fontSize = 15.sp, color = C.ink)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ROUTINE_WARNINGS.forEach { (code, label) ->
                        XChip(label, code in r.warnCodes) { set { it.copy(warnCodes = if (code in it.warnCodes) it.warnCodes - code else it.warnCodes + code) } }
                    }
                }
            }
            Div()
            ToggleRow("公眾假期", r.holiday) { v -> set { it.copy(holiday = v) } }
        }
        Section("今天") {
            if (skip != null) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("固定行程跳過", fontSize = 15.sp, color = C.ink, modifier = Modifier.weight(1f))
                    Tag(skip, Color(0xFFE6EEF8), Color(0xFF2D5B8A))
                }
                if (rows.isNotEmpty()) Div()
            } else if (half != null) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (half.first == CalendarSource.Half.AM) "上午固定行程跳過" else "下午固定行程跳過", fontSize = 15.sp, color = C.ink, modifier = Modifier.weight(1f))
                    Tag(half.second, Color(0xFFE6EEF8), Color(0xFF2D5B8A))
                }
                if (rows.isNotEmpty()) Div()
            }
            val now = System.currentTimeMillis()
            val nextAt = rows.firstOrNull { it.begin + 60_000L > now }?.begin
            if (rows.isEmpty() && skip == null) ResultLine("今天沒有行程")
            rows.forEachIndexed { i, row ->
                if (i > 0) Div()
                val past = row.begin + 60_000L <= now
                val next = row.begin == nextAt
                Row(Modifier.fillMaxWidth().background(if (next) C.accentBg else Color.Transparent).padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    val cal = java.util.Calendar.getInstance().apply { timeInMillis = row.begin }
                    val color = if (past) C.ink3 else C.ink
                    Text(hm(cal.get(java.util.Calendar.HOUR_OF_DAY) * 60 + cal.get(java.util.Calendar.MINUTE)), fontSize = 14.sp, fontFamily = Mono, color = color, modifier = Modifier.width(56.dp))
                    Text(row.title, fontSize = 15.sp, color = color, fontWeight = if (next) FontWeight.SemiBold else FontWeight.Normal, modifier = Modifier.weight(1f))
                    if (row.routine) Tag("固定", C.line, C.ink2) else Tag("行事曆", Color(0xFFE6EEF8), Color(0xFF2D5B8A))
                }
            }
        }
        NowResult { g, s -> Format.sent(Field.CALENDAR, s, g) }
    }
}

private val ROUTINE_WARNINGS = listOf(
    "TC8" to "8號風球", "TC9" to "9號風球", "TC10" to "10號風球", "WRAINB" to "黑色暴雨", "WRAINR" to "紅色暴雨",
)

// ---------------- S2d 天氣通知 ----------------
private val NOTIFY_CODES = listOf(
    "WRAINA" to "黃雨", "WRAINR" to "紅雨", "WRAINB" to "黑雨", "TC1" to "1號風球", "TC3" to "3號風球",
    "TC8" to "8號風球", "TC9" to "9號風球", "TC10" to "10號風球", "CANCEL" to "風球取消",
    "WTS" to "雷暴", "WHOT" to "酷熱", "WCOLD" to "寒冷", "WFIRER" to "紅色火災", "WL" to "山泥",
)
private val VARS = listOf("%time", "%symbol", "%warning", "%district", "%rainfall")

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TitleBody(title: String, body: String, onTitle: (String) -> Unit, onBody: (String) -> Unit) {
    var t by remember { mutableStateOf(title) }
    var b by remember { mutableStateOf(body) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("標題", fontSize = 13.sp, color = C.ink2)
            XTextField(t, { t = it; onTitle(it) })
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("內容", fontSize = 13.sp, color = C.ink2)
            XTextField(b, { b = it; onBody(it) })
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            VARS.forEach { v ->
                Box(Modifier.height(30.dp).clip(RoundedCornerShape(15.dp)).background(C.bg).border(1.dp, C.border, RoundedCornerShape(15.dp))
                    .clickable { b = if (b.isEmpty() || b.endsWith(" ")) b + v else "$b $v"; onBody(b) }.padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center) { Text(v, fontSize = 12.sp, fontFamily = Mono, color = C.ink2) }
            }
        }
    }
}

@Composable
private fun NotifyCard(title: String, body: String) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(C.card).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(16.dp).clip(CircleShape).background(C.accent))
            Spacer(Modifier.width(6.dp))
            Text("Autosign · ${Format.clock()}", fontSize = 12.sp, color = C.ink2)
        }
        Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = C.ink)
        Text(body, fontSize = 14.sp, color = C.ink)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WeatherNotifyScreen() {
    val nav = LocalNav.current
    val ctx = LocalContext.current
    val tick by nav.resumeTick
    var r by remember { mutableStateOf(0) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { r++ }
    val state by Store.state.collectAsState()
    val snap by DataHub.snapshot.collectAsState()
    val g = state.global
    val n = g.weather.notify
    fun set(f: (NotifyCfg) -> NotifyCfg) = Store.global { it.copy(weather = it.weather.copy(notify = f(it.weather.notify))) }
    val granted = remember(tick, r) { Build.VERSION.SDK_INT < 33 || ctx.has(Manifest.permission.POST_NOTIFICATIONS) }
    Page("天氣通知", onBack = { nav.pop() }) {
        NeedPermission("需要通知權限", granted) { if (Build.VERSION.SDK_INT >= 33) launcher.launch(Manifest.permission.POST_NOTIFICATIONS) }
        Section(null) { ToggleRow("啟用", n.enabled) { v -> set { it.copy(enabled = v) } } }
        Section(null) {
            ToggleRow("下雨", n.rainOn) { v -> set { it.copy(rainOn = v) } }
            if (n.rainOn) {
                Div()
                TitleBody(n.rainTitle, n.rainBody, { v -> set { it.copy(rainTitle = v) } }, { v -> set { it.copy(rainBody = v) } })
            }
        }
        Section(null) {
            ToggleRow("天氣警告", n.warnOn) { v -> set { it.copy(warnOn = v) } }
            if (n.warnOn) {
                Div()
                TitleBody(n.warnTitle, n.warnBody, { v -> set { it.copy(warnTitle = v) } }, { v -> set { it.copy(warnBody = v) } })
                Div()
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("通知哪些", fontSize = 15.sp, color = C.ink)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        NOTIFY_CODES.forEach { (code, label) ->
                            XChip(label, code in n.codes) { set { it.copy(codes = if (code in it.codes) it.codes - code else it.codes + code) } }
                        }
                    }
                }
            }
        }
        Section(null) {
            LabeledRow("重複通知") { Segmented(listOf(true to "只一次", false to "每次更新"), n.once) { v -> set { it.copy(once = v) } } }
        }
        Section("勿擾") {
            ToggleRow("啟用", n.quietOn) { v -> set { it.copy(quietOn = v) } }
            if (n.quietOn) {
                Div()
                var from by remember { mutableStateOf(hm(n.quietFrom)) }
                var to by remember { mutableStateOf(hm(n.quietTo)) }
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("時段", fontSize = 15.sp, color = C.ink, modifier = Modifier.weight(1f))
                    XTextField(from, { v -> from = v; parseHm(v)?.let { m -> set { it.copy(quietFrom = m) } } }, Modifier.width(76.dp))
                    Text("  –  ", color = C.ink3)
                    XTextField(to, { v -> to = v; parseHm(v)?.let { m -> set { it.copy(quietTo = m) } } }, Modifier.width(76.dp))
                }
                Div()
                LabeledRow("勿擾時") {
                    Segmented(listOf(QuietMode.SILENT to "靜音", QuietMode.DROP to "不通知", QuietMode.LATER to "之後補發"), n.quietMode) { v -> set { it.copy(quietMode = v) } }
                }
            }
        }
        Section("預覽") {
            Column(Modifier.fillMaxWidth().background(C.bg).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (n.rainOn) WeatherNotify.message(WeatherNotify.RAIN, snap, g).let { NotifyCard(it.title, it.body) }
                if (n.warnOn) {
                    val code = NOTIFY_CODES.map { it.first }.firstOrNull { it in n.codes } ?: "WRAINB"
                    WeatherNotify.message(code, snap, g).let { NotifyCard(it.title, it.body) }
                }
            }
            Div()
            Padded {
                SecondaryButton("發一個測試通知", Modifier.fillMaxWidth()) {
                    if (!granted && Build.VERSION.SDK_INT >= 33) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    else WeatherNotify.test(ctx, snap, g)
                }
            }
        }
    }
}

// ---------------- C1e 自動連 VPN ----------------
private fun settingsPkg(ctx: android.content.Context, pkg: String): String =
    ctx.packageManager.resolveActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")), 0)
        ?.activityInfo?.packageName ?: "com.android.settings"

@Composable
private fun StepHead(n: Int, title: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!on) }.padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(24.dp).clip(CircleShape).background(C.accentBg), contentAlignment = Alignment.Center) {
            Text("$n", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = C.accentInk)
        }
        Spacer(Modifier.width(12.dp))
        Text(title, fontSize = 15.sp, color = C.ink, modifier = Modifier.weight(1f))
        Checkbox(on, onChange, colors = CheckboxDefaults.colors(checkedColor = C.accent))
    }
}

@Composable
private fun LabelDetect(value: String, onChange: (String) -> Unit, indent: androidx.compose.ui.unit.Dp = 52.dp, onDetect: () -> Unit) {
    var t by remember(value) { mutableStateOf(value) }
    Row(Modifier.fillMaxWidth().padding(start = indent, end = 16.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        XTextField(t, { t = it; onChange(it) }, Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        SecondaryButton("偵測", onClick = onDetect)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ProxyAutoScreen(pkg: String) {
    val nav = LocalNav.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by Store.state.collectAsState()
    val a = state.global.proxy.auto
    val running by VpnAuto.running.collectAsState()
    val result by VpnAuto.result.collectAsState()
    val tick by nav.resumeTick
    fun set(f: (VpnAutoCfg) -> VpnAutoCfg) = Store.global { it.copy(proxy = it.proxy.copy(auto = f(it.proxy.auto))) }
    val here = remember(tick) { VpnAuto.country(ctx) }
    val vpn = remember(tick, running) { VpnAuto.vpnUp(ctx) }
    var sheet by remember { mutableStateOf(false) }
    fun detect(slot: String, inPkg: String) {
        A11yState.detectSlot.value = slot
        A11yState.detectPkg.value = inPkg
        val i = if (slot == SLOT_CONNECT) ctx.packageManager.getLaunchIntentForPackage(inPkg)
        else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))
        i?.let { ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
    val appName = state.app(pkg)?.label ?: "App"
    Page("自動連 VPN", onBack = { nav.pop() }) {
        Section(null) { ToggleRow("啟用", a.enabled) { v -> set { it.copy(enabled = v) } } }
        Section("在這些地方不用") {
            FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                a.skipRegions.forEach { c -> RemovableChip(VpnAuto.regionName(c)) { set { it.copy(skipRegions = it.skipRegions - c) } } }
                Box(Modifier.height(34.dp).clip(RoundedCornerShape(17.dp)).background(C.card).border(1.dp, C.border, RoundedCornerShape(17.dp))
                    .clickable { sheet = true }.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) { Text("＋", fontSize = 13.sp, color = C.ink2) }
            }
            Div()
            LabeledRow("現在") {
                val skipped = here != null && here in a.skipRegions
                Text((here?.let { VpnAuto.regionName(it) } ?: "不明") + "・" + if (skipped) "不用" else "已啟用", fontSize = 14.sp, color = C.ink2)
            }
        }
        Section("開 $appName 時沒連 VPN") {
            StepHead(1, "打開 Proxy App", a.openApp) { v -> set { it.copy(openApp = v) } }
            if (a.openApp) {
                Row(Modifier.fillMaxWidth().padding(start = 52.dp, end = 16.dp, bottom = 10.dp).clip(RoundedCornerShape(10.dp)).border(1.dp, C.border, RoundedCornerShape(10.dp))
                    .clickable { nav.push(Screen.PickApp(PickFor.PROXY_APP)) }.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (a.appPkg != null) { AppIcon(a.appPkg, 28); Spacer(Modifier.width(10.dp)) }
                    Text(a.appPkg?.let { ctx.appLabel(it) } ?: "選 App", fontSize = 14.sp, color = if (a.appPkg != null) C.ink else C.accentInk, modifier = Modifier.weight(1f))
                    Icon(painterResource(R.drawable.ic_chevron), null, tint = C.ink3, modifier = Modifier.size(18.dp))
                }
            }
            Div()
            StepHead(2, "按連接鍵", a.clickConnect) { v -> set { it.copy(clickConnect = v) } }
            if (a.clickConnect) LabelDetect(a.connectLabel, { v -> set { it.copy(connectLabel = v) } }) { a.appPkg?.let { detect(SLOT_CONNECT, it) } }
            Div()
            StepHead(3, "等 VPN 連上", a.waitVpn) { v -> set { it.copy(waitVpn = v) } }
            if (a.waitVpn) {
                Row(Modifier.fillMaxWidth().padding(start = 52.dp, end = 16.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("最多等", fontSize = 14.sp, color = C.ink2, modifier = Modifier.weight(1f))
                    Segmented(listOf(5 to "5 秒", 10 to "10 秒", 20 to "20 秒"), a.waitSec) { v -> set { it.copy(waitSec = v) } }
                }
            }
            Div()
            StepHead(4, "強制停止 $appName", a.forceStop) { v -> set { it.copy(forceStop = v) } }
            if (a.forceStop) {
                LabelDetect(a.stopLabel, { v -> set { it.copy(stopLabel = v) } }) { detect(SLOT_STOP, settingsPkg(ctx, pkg)) }
                LabelDetect(a.confirmLabel, { v -> set { it.copy(confirmLabel = v) } }) { detect(SLOT_CONFIRM, settingsPkg(ctx, pkg)) }
            }
            Div()
            StepHead(5, "重新打開 $appName", a.reopen) { v -> set { it.copy(reopen = v) } }
        }
        Section(null) {
            NavRow("系統「永久連線 VPN」", value = "打開設定") {
                runCatching { ctx.startActivity(Intent(Settings.ACTION_VPN_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
        }
        Section("目前結果") {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.height(40.dp).clip(RoundedCornerShape(12.dp)).background(C.accent)
                    .clickable(enabled = !running) { scope.launch { VpnAuto.run(ctx, pkg) } }.padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                    Text(if (running) "進行中…" else "跑一次", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                }
                Spacer(Modifier.width(12.dp))
                val res = result
                val ok = res?.ok ?: vpn
                val text = res?.text ?: if (vpn) "VPN 已連上" else "VPN 未連"
                Box(Modifier.size(10.dp).clip(CircleShape).background(if (ok) C.green else C.red))
                Spacer(Modifier.width(8.dp))
                Text(text, fontSize = 14.sp, color = if (ok) C.greenInk else C.red)
            }
        }
    }
    if (sheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        var q by remember { mutableStateOf("") }
        ModalBottomSheet(onDismissRequest = { sheet = false }, sheetState = sheetState, containerColor = C.bg) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).navigationBarsPadding().padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("加地方", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = C.ink)
                XTextField(q, { q = it })
                here?.let { c ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(14.dp)).background(C.card).border(1.dp, C.border, RoundedCornerShape(14.dp))
                        .clickable { set { it.copy(skipRegions = (it.skipRegions + c).distinct()) }; sheet = false }.padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("⌖", fontSize = 18.sp, color = C.accent)
                        Spacer(Modifier.width(10.dp))
                        Text("目前所在", fontSize = 15.sp, color = C.ink, modifier = Modifier.weight(1f))
                        Text(VpnAuto.regionName(c), fontSize = 13.sp, color = C.ink2)
                    }
                }
                val list = VpnAuto.REGIONS.filter { q.isBlank() || it.second.contains(q.trim()) || it.first.contains(q.trim(), true) }
                listOf("常用" to list.take(6), "全部" to list.drop(6)).filter { it.second.isNotEmpty() }.forEach { (title, items) ->
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = C.ink2)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), maxItemsInEachRow = 3) {
                            items.forEach { (code, name) ->
                                val on = code in a.skipRegions
                                Box(Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(12.dp)).background(if (on) C.accentBg else C.card)
                                    .border(if (on) 1.5.dp else 1.dp, if (on) C.accent else C.border, RoundedCornerShape(12.dp))
                                    .clickable { set { it.copy(skipRegions = if (on) it.skipRegions - code else it.skipRegions + code) } },
                                    contentAlignment = Alignment.Center) {
                                    Text(if (on) "✓ $name" else name, fontSize = 14.sp, color = if (on) C.accentInk else C.ink,
                                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
                                }
                            }
                            // Fill the last row so cells keep the same width.
                            repeat((3 - items.size % 3) % 3) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
}

// ---------------- 自動朗讀 ----------------
@Composable
fun TtsScreen(pkg: String) {
    val nav = LocalNav.current
    val ctx = LocalContext.current
    val state by Store.state.collectAsState()
    val app = state.app(pkg) ?: return
    val t = app.tts
    fun set(f: (TtsCfg) -> TtsCfg) = Store.app(pkg) { it.copy(tts = f(it.tts)) }
    fun detect(slot: String) {
        A11yState.detectSlot.value = slot
        A11yState.detectPkg.value = pkg
        ctx.packageManager.getLaunchIntentForPackage(pkg)?.let { ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
    Page("自動朗讀", onBack = { nav.pop() }) {
        Section(null) { ToggleRow("回覆完成後自動朗讀", t.enabled) { v -> set { it.copy(enabled = v) } } }
        Section("停止生成鍵") {
            Spacer(Modifier.height(10.dp))
            LabelDetect(t.stopLabel, { v -> set { it.copy(stopLabel = v) } }, indent = 16.dp) { detect(SLOT_TTS_STOP) }
        }
        Section("朗讀鍵（點最底那個）") {
            Spacer(Modifier.height(10.dp))
            LabelDetect(t.readLabel, { v -> set { it.copy(readLabel = v) } }, indent = 16.dp) { detect(SLOT_TTS_READ) }
        }
        Section(null) {
            ToggleRow("媒體音量 0 時不朗讀", t.skipMuted) { v -> set { it.copy(skipMuted = v) } }
            Div()
            ToggleRow("朗讀前先捲到最底", t.scrollBottom) { v -> set { it.copy(scrollBottom = v) } }
            Div()
            LabeledRow("最多等") {
                Segmented(listOf(1 to "1 分", 3 to "3 分", 5 to "5 分"), t.maxMin) { v -> set { it.copy(maxMin = v) } }
            }
        }
    }
}
