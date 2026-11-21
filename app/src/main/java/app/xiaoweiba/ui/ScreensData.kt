package app.xiaoweiba.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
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
import app.xiaoweiba.collect.CalendarSource
import app.xiaoweiba.collect.DataHub
import app.xiaoweiba.collect.Format
import app.xiaoweiba.collect.Payload
import app.xiaoweiba.collect.Weather
import app.xiaoweiba.collect.appLabel
import app.xiaoweiba.data.AddressCfg
import app.xiaoweiba.data.AddressMode
import app.xiaoweiba.data.BatteryCfg
import app.xiaoweiba.data.Field
import app.xiaoweiba.data.GlobalCfg
import app.xiaoweiba.data.Store
import app.xiaoweiba.data.WeatherCfg
import kotlinx.coroutines.launch

@Composable
fun DataSourcesScreen() {
    val nav = LocalNav.current
    val g by Store.state.collectAsState()
    val cfg = g.global
    fun onOff(b: Boolean) = if (b) null else "關"
    Page("資料來源", onBack = { nav.pop() }) {
        Section(null) {
            NavRow("地址", onOff(cfg.address.enabled)) { nav.push(Screen.DsAddress) }; Div()
            NavRow("天氣", onOff(cfg.weather.enabled)) { nav.push(Screen.DsWeather) }; Div()
            NavRow("行事曆", onOff(cfg.calendar.enabled)) { nav.push(Screen.DsCalendar) }; Div()
            NavRow("音樂", onOff(cfg.music.enabled)) { nav.push(Screen.DsMusic) }; Div()
            NavRow("電量", onOff(cfg.battery.enabled)) { nav.push(Screen.DsBattery) }; Div()
            NavRow("最後使用 App", onOff(cfg.lastApp.enabled)) { nav.push(Screen.DsLastApp) }; Div()
            NavRow("發送文字模板") { nav.push(Screen.DsTemplate) }
        }
    }
}

/** "目前結果 / 立即取得" block shared by every data source page. */
@Composable
private fun NowResult(text: (GlobalCfg) -> String?) {
    val scope = rememberCoroutineScope()
    val state by Store.state.collectAsState()
    val snap by DataHub.snapshot.collectAsState()
    var loading by remember { mutableStateOf(false) }
    snap.hashCode()
    Section("目前結果") {
        Padded {
            SecondaryButton(if (loading) "取得中…" else "立即取得", Modifier.fillMaxWidth()) {
                if (!loading) { loading = true; scope.launch { runCatching { DataHub.refreshAll(forceNetwork = true) }; loading = false } }
            }
        }
        Div()
        ResultLine(text(state.global) ?: "—")
    }
}

/** Row asking for a runtime permission the source needs. */
@Composable
private fun NeedPermission(title: String, granted: Boolean, onGrant: () -> Unit) {
    if (granted) return
    Banner(title, "前往授權", C.accent, C.accentBg, onGrant)
}

// ---------------- S1 address ----------------
@Composable
fun DsAddressScreen() {
    val nav = LocalNav.current
    val ctx = LocalContext.current
    val tick by nav.resumeTick
    var r by remember { mutableStateOf(0) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r++ }
    val state by Store.state.collectAsState()
    val a = state.global.address
    fun set(f: (AddressCfg) -> AddressCfg) = Store.global { it.copy(address = f(it.address)) }
    var url by remember { mutableStateOf(a.url) }
    var sep by remember { mutableStateOf(a.separator) }
    var fb by remember { mutableStateOf(a.fallback) }
    Page("地址", onBack = { nav.pop() }) {
        NeedPermission("需要位置權限", remember(tick, r) { Perms.location(ctx) }) {
            launcher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
        Section(null) { ToggleRow("啟用", a.enabled) { v -> set { it.copy(enabled = v) } } }
        Section("來源") {
            InputRow("反查 API", url, { v -> url = v; set { it.copy(url = v) } }, reset = { url = AddressCfg.DEFAULT_NOMINATIM; set { it.copy(url = AddressCfg.DEFAULT_NOMINATIM) } })
            Div()
            LabeledRow("取前幾段") { Segmented(listOf(2 to "2", 3 to "3", 4 to "4"), a.segments) { v -> set { it.copy(segments = v) } } }
            Div()
            InputRow("分隔符", sep, { v -> sep = v; set { it.copy(separator = v) } })
        }
        Section("什麼時候用地址") {
            LabeledRow("網絡") { Segmented(listOf(AddressMode.ONLY_MOBILE to "只在流量", AddressMode.ALWAYS to "一直"), a.mode) { v -> set { it.copy(mode = v) } } }
            Div()
            InputRow("沒地址時顯示", fb, { v -> fb = v; set { it.copy(fallback = v) } })
        }
        NowResult { g -> DataHub.snapshot.value.address ?: Format.location(DataHub.snapshot.value, g) }
    }
}

// ---------------- S2 weather ----------------
@Composable
fun DsWeatherScreen() {
    val nav = LocalNav.current
    val state by Store.state.collectAsState()
    val w = state.global.weather
    fun set(f: (WeatherCfg) -> WeatherCfg) = Store.global { it.copy(weather = f(it.weather)) }
    var url by remember { mutableStateOf(w.url) }
    var menu by remember { mutableStateOf(false) }
    Page("天氣", onBack = { nav.pop() }) {
        Section(null) { ToggleRow("啟用", w.enabled) { v -> set { it.copy(enabled = v) } } }
        Section("溫度・日出日落") {
            InputRow("Open-Meteo", url, { v -> url = v; set { it.copy(url = v) } }, reset = { url = WeatherCfg.DEFAULT_OPEN_METEO; set { it.copy(url = WeatherCfg.DEFAULT_OPEN_METEO) } })
            Div()
            LabeledRow("單位") { Segmented(listOf(false to "°C", true to "°F"), w.fahrenheit) { v -> set { it.copy(fahrenheit = v) } } }
        }
        Section("天文台") {
            ToggleRow("降雨", w.rain) { v -> set { it.copy(rain = v) } }
            Div()
            Box {
                NavRow("雨量地區", value = w.district) { menu = true }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    Weather.DISTRICTS.forEach { d ->
                        DropdownMenuItem(text = { Text(d) }, onClick = { set { it.copy(district = d) }; menu = false })
                    }
                }
            }
            Div()
            ToggleRow("天氣警告", w.warnings) { v -> set { it.copy(warnings = v) } }
        }
        Section(null) {
            LabeledRow("更新") { Segmented(listOf(15 to "15 分", 30 to "30 分", 60 to "1 小時"), w.refreshMin) { v -> set { it.copy(refreshMin = v) } } }
        }
        NowResult { g ->
            val s = DataHub.snapshot.value
            listOfNotNull(
                listOfNotNull(Format.weatherGlyph(s), Format.temp(s)).joinToString(" ").ifBlank { null },
                Format.sun(s), Format.rain(s) ?: if (s.weather != null && g.weather.warnings) "無警告" else null,
            ).joinToString("・").ifBlank { null }
        }
    }
}

// ---------------- S3 calendar ----------------
@Composable
fun DsCalendarScreen() {
    val nav = LocalNav.current
    val ctx = LocalContext.current
    val tick by nav.resumeTick
    var r by remember { mutableStateOf(0) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { r++ }
    val state by Store.state.collectAsState()
    val c = state.global.calendar
    val granted = remember(tick, r) { Perms.calendar(ctx) }
    val cals = remember(tick, r) { CalendarSource.calendars(ctx) }
    Page("行事曆", onBack = { nav.pop() }) {
        NeedPermission("需要行事曆權限", granted) { launcher.launch(Manifest.permission.READ_CALENDAR) }
        Section(null) { ToggleRow("啟用", c.enabled) { v -> Store.global { it.copy(calendar = it.calendar.copy(enabled = v)) } } }
        cals.groupBy { it.account }.forEach { (account, list) ->
            Section(account.ifBlank { "本機" }) {
                list.forEachIndexed { i, cal ->
                    if (i > 0) Div()
                    ToggleRow(cal.name, cal.id !in c.excluded) { on ->
                        Store.global { g -> g.copy(calendar = g.calendar.copy(excluded = if (on) g.calendar.excluded - cal.id else g.calendar.excluded + cal.id)) }
                    }
                }
            }
        }
        Section(null) {
            LabeledRow("看多遠") { Segmented(listOf(6 to "6 小時", 12 to "12 小時", 24 to "24 小時"), c.lookaheadH) { v -> Store.global { it.copy(calendar = it.calendar.copy(lookaheadH = v)) } } }
            Div()
            ToggleRow("略過全天活動", c.skipAllDay) { v -> Store.global { it.copy(calendar = it.calendar.copy(skipAllDay = v)) } }
            Div()
            ToggleRow("重複活動只算一次", c.dedupe) { v -> Store.global { it.copy(calendar = it.calendar.copy(dedupe = v)) } }
        }
        NowResult { Format.event(DataHub.snapshot.value) }
    }
}

// ---------------- S4 music ----------------
@Composable
fun DsMusicScreen() {
    val nav = LocalNav.current
    val ctx = LocalContext.current
    val tick by nav.resumeTick
    val state by Store.state.collectAsState()
    val m = state.global.music
    Page("音樂", onBack = { nav.pop() }) {
        NeedPermission("需要通知存取權", remember(tick) { Perms.notificationAccess(ctx) }) { Perms.openNotificationAccess(ctx) }
        Section(null) { ToggleRow("啟用", m.enabled) { v -> Store.global { it.copy(music = it.music.copy(enabled = v)) } } }
        Section("有播放過的 App") {
            m.apps.entries.sortedBy { it.key }.forEachIndexed { i, (pkg, on) ->
                if (i > 0) Div()
                ToggleRow(ctx.appLabel(pkg), on) { v -> Store.global { g -> g.copy(music = g.music.copy(apps = g.music.apps + (pkg to v))) } }
            }
            if (m.apps.isNotEmpty()) Div()
            NavRow("＋ 手動加 App") { nav.push(Screen.PickApp(PickFor.MUSIC)) }
        }
        Section(null) {
            ToggleRow("暫停時也顯示", m.showPaused) { v -> Store.global { it.copy(music = it.music.copy(showPaused = v)) } }
            Div()
            LabeledRow("格式") { Segmented(listOf(false to "歌名 – 歌手", true to "只要歌名"), m.titleOnly) { v -> Store.global { it.copy(music = it.music.copy(titleOnly = v)) } } }
        }
        NowResult { g -> Format.music(DataHub.snapshot.value, g)?.let { "♪ $it" } }
    }
}

// ---------------- S5 battery ----------------
@Composable
fun DsBatteryScreen() {
    val nav = LocalNav.current
    val state by Store.state.collectAsState()
    val b = state.global.battery
    fun set(f: (BatteryCfg) -> BatteryCfg) { Store.global { it.copy(battery = f(it.battery)) }; DataHub.refreshBattery() }
    var mark by remember { mutableStateOf(b.chargingText) }
    Page("電量", onBack = { nav.pop() }) {
        Section(null) { ToggleRow("啟用", b.enabled) { v -> set { it.copy(enabled = v) } } }
        Section(null) {
            LabeledRow("格式") { Segmented(listOf(true to "82%", false to "82"), b.percentSign) { v -> set { it.copy(percentSign = v) } } }
            Div()
            ToggleRow("充電標記", b.chargingMark) { v -> set { it.copy(chargingMark = v) } }
            if (b.chargingMark) {
                Div()
                InputRow("充電標記文字（加在前面）", mark, { v -> mark = v; set { it.copy(chargingText = v) } },
                    reset = { mark = BatteryCfg.DEFAULT_CHARGING; set { it.copy(chargingText = BatteryCfg.DEFAULT_CHARGING) } })
            }
        }
        NowResult { g -> Format.battery(DataHub.snapshot.value, g) }
    }
}

// ---------------- S6 last used app ----------------
@Composable
fun DsLastAppScreen() {
    val nav = LocalNav.current
    val ctx = LocalContext.current
    val tick by nav.resumeTick
    val state by Store.state.collectAsState()
    val l = state.global.lastApp
    Page("最後使用 App", onBack = { nav.pop() }) {
        NeedPermission("需要使用情況存取權", remember(tick) { Perms.usage(ctx) }) { Perms.openUsage(ctx) }
        Section(null) { ToggleRow("啟用", l.enabled) { v -> Store.global { it.copy(lastApp = it.lastApp.copy(enabled = v)) } } }
        Section("不算這些 App") {
            l.excluded.forEachIndexed { i, token ->
                if (i > 0) Div()
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(lastAppExcludeLabel(ctx, token), fontSize = 15.sp, color = C.ink, modifier = Modifier.weight(1f))
                    IconButton(onClick = { Store.global { it.copy(lastApp = it.lastApp.copy(excluded = it.lastApp.excluded - token)) } }) {
                        Icon(painterResource(R.drawable.ic_close), "移除", tint = C.ink3, modifier = Modifier.size(18.dp))
                    }
                }
            }
            if (l.excluded.isNotEmpty()) Div()
            NavRow("＋ 新增") { nav.push(Screen.PickApp(PickFor.LAST_APP_EXCLUDE)) }
        }
        NowResult { DataHub.snapshot.value.lastApp }
    }
}

// ---------------- S7 template ----------------
@Composable
fun DsTemplateScreen() {
    val nav = LocalNav.current
    val state by Store.state.collectAsState()
    val snap by DataHub.snapshot.collectAsState()
    var text by remember { mutableStateOf(state.global.template) }
    val firstApp = state.apps.firstOrNull()
    Page("發送文字模板", onBack = { nav.pop() }) {
        Section("模板") {
            Padded {
                XTextField(text, { v -> text = v; Store.global { it.copy(template = v) } }, singleLine = false)
            }
            ChipFlow {
                Field.entries.forEach { f ->
                    Box(Modifier.clip(RoundedCornerShape(10.dp)).background(C.line).clickable {
                        text = if (text.endsWith("\n") || text.isEmpty()) text + f.variable else text + " " + f.variable
                        Store.global { it.copy(template = text) }
                    }.padding(horizontal = 10.dp, vertical = 6.dp)) { Text(f.variable, fontSize = 13.sp, color = C.ink2) }
                }
            }
        }
        Section("預覽（${firstApp?.label ?: "全部欄位"}）") {
            Padded {
                val preview = Payload.build(state.global.template, previewSnapshot(snap), state.global, firstApp?.sendFields ?: Field.entries.toSet())
                Text(preview, fontSize = 14.sp, color = C.ink, lineHeight = 21.sp)
            }
        }
        Text("↺ 重設為預設模板", color = C.accentInk, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.align(Alignment.CenterHorizontally).clickable {
                text = GlobalCfg.DEFAULT_TEMPLATE; Store.global { it.copy(template = GlobalCfg.DEFAULT_TEMPLATE) }
            }.padding(12.dp))
    }
}

