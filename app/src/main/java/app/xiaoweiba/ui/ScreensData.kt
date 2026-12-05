package app.xiaoweiba.ui

import android.Manifest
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.xiaoweiba.R
import app.xiaoweiba.collect.CalendarSource
import app.xiaoweiba.collect.DataHub
import app.xiaoweiba.collect.Format
import app.xiaoweiba.collect.NetType
import app.xiaoweiba.collect.Snapshot
import app.xiaoweiba.collect.Weather
import app.xiaoweiba.collect.appLabel
import app.xiaoweiba.data.AddressCfg
import app.xiaoweiba.data.AddressMode
import app.xiaoweiba.data.BatteryCfg
import app.xiaoweiba.data.DaylightCfg
import app.xiaoweiba.data.Field
import app.xiaoweiba.data.GlobalCfg
import app.xiaoweiba.data.MockMethod
import app.xiaoweiba.data.Prefix
import app.xiaoweiba.data.Store
import app.xiaoweiba.data.SymKind
import app.xiaoweiba.data.TempCfg
import app.xiaoweiba.data.WeatherCfg
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun DataSourcesScreen() {
    val nav = LocalNav.current
    val g by Store.state.collectAsState()
    val cfg = g.global
    fun onOff(b: Boolean) = if (b) null else "關"
    Page("資料來源", onBack = { nav.pop() }) {
        Section(null) {
            NavRow("地址", onOff(cfg.address.enabled)) { nav.push(Screen.DsAddress) }; Div()
            NavRow("日照", onOff(cfg.daylight.enabled)) { nav.push(Screen.DsDaylight) }; Div()
            NavRow("氣溫", onOff(cfg.temp.enabled)) { nav.push(Screen.DsTemp) }; Div()
            NavRow("天氣", onOff(cfg.weather.enabled)) { nav.push(Screen.DsWeather) }; Div()
            NavRow("行事曆", onOff(cfg.calendar.enabled)) { nav.push(Screen.DsCalendar) }; Div()
            NavRow("音樂", onOff(cfg.music.enabled)) { nav.push(Screen.DsMusic) }; Div()
            NavRow("電量", onOff(cfg.battery.enabled)) { nav.push(Screen.DsBattery) }; Div()
            NavRow("最後使用 App", onOff(cfg.lastApp.enabled)) { nav.push(Screen.DsLastApp) }
        }
    }
}

fun setPrefix(f: Field, fn: (Prefix) -> Prefix) = Store.global { g ->
    g.copy(format = g.format.copy(prefixes = g.format.prefixes + (f to fn(g.format.prefix(f)))))
}

/** "發送時前面加" input. Typing here means fixed text. */
@Composable
fun PrefixInput(f: Field, title: String = f.label, wifi: Boolean = false) {
    val state by Store.state.collectAsState()
    val p = state.global.format.prefix(f)
    var text by remember { mutableStateOf(if (wifi) p.wifiText else p.text) }
    InputRow(title, text, { v ->
        text = v
        setPrefix(f) { if (wifi) it.copy(kind = SymKind.TEXT, wifiText = v) else it.copy(kind = SymKind.TEXT, text = v) }
    })
}

@Composable
private fun PrefixSection(f: Field) {
    Section("發送時前面加") { PrefixInput(f) }
}

/** "目前結果 / 立即取得" block shared by every data source page. */
@Composable
fun NowResult(text: (GlobalCfg, Snapshot) -> String?) {
    val scope = rememberCoroutineScope()
    val state by Store.state.collectAsState()
    val snap by DataHub.snapshot.collectAsState()
    var loading by remember { mutableStateOf(false) }
    Section("目前結果") {
        Padded {
            SecondaryButton(if (loading) "取得中…" else "立即取得", Modifier.fillMaxWidth()) {
                if (!loading) { loading = true; scope.launch { runCatching { DataHub.refreshAll(forceNetwork = true) }; loading = false } }
            }
        }
        Div()
        ResultLine(text(state.global, snap) ?: "—")
    }
}

/** Row asking for a runtime permission the source needs. */
@Composable
fun NeedPermission(title: String, granted: Boolean, onGrant: () -> Unit) {
    if (granted) return
    Banner(title, "前往授權", C.accent, C.accentBg, onGrant)
}

@Composable
fun SmallInput(value: String, width: Int, keyboard: KeyboardType = KeyboardType.Text, onChange: (String) -> Unit) {
    var t by remember { mutableStateOf(value) }
    XTextField(t, { v -> t = v; onChange(v) }, Modifier.width(width.dp), keyboard = keyboard)
}

// ---------------- S1 address ----------------
@Composable
fun DsAddressScreen() {
    val nav = LocalNav.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val tick by nav.resumeTick
    var r by remember { mutableStateOf(0) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r++ }
    val state by Store.state.collectAsState()
    val snap by DataHub.snapshot.collectAsState()
    val g = state.global
    val a = g.address
    fun set(f: (AddressCfg) -> AddressCfg) = Store.global { it.copy(address = f(it.address)) }
    var url by remember { mutableStateOf(a.url) }
    var sep by remember { mutableStateOf(a.separator) }
    var fb by remember { mutableStateOf(a.fallback) }
    var mockText by remember { mutableStateOf(a.mock.text) }
    var loading by remember { mutableStateOf(false) }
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
        Section("模擬定位") {
            ToggleRow("啟用", a.mock.enabled) { v -> set { it.copy(mock = it.mock.copy(enabled = v)) } }
            if (a.mock.enabled) {
                Div()
                LabeledRow("模擬定位偵測") {
                    Segmented(listOf(MockMethod.SYSTEM to "系統標記", MockMethod.APP_NOTIFICATION to "某 App 有通知"), a.mock.method) { v -> set { it.copy(mock = it.mock.copy(method = v)) } }
                }
                if (a.mock.method == MockMethod.APP_NOTIFICATION) {
                    Div()
                    NavRow("偵測 App", value = a.mock.appPkg.takeIf { it.isNotBlank() }?.let { ctx.appLabel(it) } ?: "未選") { nav.push(Screen.PickApp(PickFor.MOCK_APP)) }
                    if (!remember(tick) { Perms.notificationAccess(ctx) }) {
                        Div()
                        NavRow("需要通知存取權", value = "前往授權", valueColor = C.accent) { Perms.openNotificationAccess(ctx) }
                    }
                }
                Div()
                InputRow("改成顯示", mockText, { v -> mockText = v; set { it.copy(mock = it.mock.copy(text = v)) } })
                Div()
                ToggleRow("氣溫、日照改用最後真實位置", a.mock.useLastReal) { v -> set { it.copy(mock = it.mock.copy(useLastReal = v)) } }
            }
        }
        Section("Wi-Fi") {
            NavRow("Wi-Fi 名稱對應", value = if (a.wifiGroups.isEmpty()) "未設定" else "${a.wifiGroups.size} 組") { nav.push(Screen.WifiMap) }
        }
        Section("發送時前面加") {
            PrefixInput(Field.LOCATION, "地址")
            Div()
            PrefixInput(Field.LOCATION, "Wi-Fi", wifi = true)
        }
        // Live preview: re-formatted from the last lookup whenever a setting changes.
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("即時預覽", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = C.ink2, modifier = Modifier.weight(1f))
                Box(Modifier.height(32.dp).clip(RoundedCornerShape(10.dp)).border(1.dp, C.border, RoundedCornerShape(10.dp)).background(C.card)
                    .clickable(enabled = !loading) {
                        loading = true
                        scope.launch { runCatching { DataHub.refreshLocation(force = true) }; loading = false }
                    }.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                    Text(if (loading) "取得中…" else "↻ 重新取得", fontSize = 13.sp, color = C.accentInk)
                }
            }
            val dn = snap.displayName ?: SAMPLE_DISPLAY_NAME
            val base = snap.copy(displayName = dn, mock = false)
            val rows = buildList {
                add("流量" to base.copy(net = NetType.MOBILE))
                add("Wi-Fi" to base.copy(net = NetType.WIFI, ssid = snap.ssid))
                add("沒地址" to base.copy(net = NetType.MOBILE, displayName = null))
                if (a.mock.enabled) add("模擬定位" to base.copy(net = NetType.MOBILE, mock = true))
            }
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(C.card)) {
                rows.forEachIndexed { i, (label, s) ->
                    if (i > 0) Div()
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(label, fontSize = 13.sp, color = C.ink2, modifier = Modifier.width(64.dp))
                        Text(Format.sent(Field.LOCATION, s, g) ?: "—", fontSize = 14.sp, color = C.ink)
                    }
                }
            }
        }
    }
}

// ---------------- S2a daylight ----------------
@Composable
fun DsDaylightScreen() {
    val nav = LocalNav.current
    val state by Store.state.collectAsState()
    val d = state.global.daylight
    fun set(f: (DaylightCfg) -> DaylightCfg) = Store.global { it.copy(daylight = f(it.daylight)) }
    var url by remember { mutableStateOf(d.url) }
    Page("日照", onBack = { nav.pop() }) {
        Section(null) { ToggleRow("啟用", d.enabled) { v -> set { it.copy(enabled = v) } } }
        Section("來源") {
            InputRow("Open-Meteo", url, { v -> url = v; set { it.copy(url = v) } }, reset = { url = TempCfg.DEFAULT_OPEN_METEO; set { it.copy(url = TempCfg.DEFAULT_OPEN_METEO) } })
        }
        Section("時段") {
            val ranges = listOf(
                "00:00 – 日出", "日出 – 日出 +${d.morningH} 小時", "日出 +${d.morningH} 小時 – 日落",
                "日落 – 日落 +${d.eveningH} 小時", "日落 +${d.eveningH} 小時 – 23:59",
            )
            DaylightCfg.NAMES.forEachIndexed { i, name ->
                if (i > 0) Div()
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    SmallInput(d.symbols.getOrElse(i) { "" }, 76) { v ->
                        set { c -> c.copy(symbols = List(5) { j -> if (j == i) v else c.symbols.getOrElse(j) { DaylightCfg.DEFAULT_SYMBOLS[j] } }) }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(name, fontSize = 15.sp, color = C.ink)
                        Text(ranges[i], fontSize = 12.sp, color = C.ink3)
                    }
                }
            }
        }
        Section(null) {
            LabeledRow("清晨長度") {
                SmallInput(d.morningH.toString(), 56, KeyboardType.Number) { v -> v.toIntOrNull()?.let { n -> set { it.copy(morningH = n.coerceIn(0, 12)) } } }
                Spacer(Modifier.width(8.dp)); Text("小時", fontSize = 14.sp, color = C.ink2)
            }
            Div()
            LabeledRow("黃昏長度") {
                SmallInput(d.eveningH.toString(), 56, KeyboardType.Number) { v -> v.toIntOrNull()?.let { n -> set { it.copy(eveningH = n.coerceIn(0, 12)) } } }
                Spacer(Modifier.width(8.dp)); Text("小時", fontSize = 14.sp, color = C.ink2)
            }
        }
        NowResult { g, s ->
            val i = Format.daylightIndex(s, g) ?: return@NowResult null
            val w = s.weather!!
            "${g.daylight.symbols.getOrElse(i) { "" }} ${DaylightCfg.NAMES[i]}・日出 ${Format.hm(w.sunrise!!)}・日落 ${Format.hm(w.sunset!!)}"
        }
    }
}

// ---------------- S2c temperature ----------------
@Composable
fun DsTempScreen() {
    val nav = LocalNav.current
    val state by Store.state.collectAsState()
    val t = state.global.temp
    fun set(f: (TempCfg) -> TempCfg) = Store.global { it.copy(temp = f(it.temp)) }
    var url by remember { mutableStateOf(t.url) }
    Page("氣溫", onBack = { nav.pop() }) {
        Section(null) { ToggleRow("啟用", t.enabled) { v -> set { it.copy(enabled = v) } } }
        Section("來源") {
            InputRow("Open-Meteo", url, { v -> url = v; set { it.copy(url = v) } }, reset = { url = TempCfg.DEFAULT_OPEN_METEO; set { it.copy(url = TempCfg.DEFAULT_OPEN_METEO) } })
            Div()
            LabeledRow("單位") { Segmented(listOf(false to "°C", true to "°F"), t.fahrenheit) { v -> set { it.copy(fahrenheit = v) } } }
        }
        Section("分段（符號・名稱・從幾度起）") {
            t.bands.forEachIndexed { i, b ->
                if (i > 0) Div()
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    SmallInput(b.symbol, 56) { v -> set { c -> c.copy(bands = c.bands.mapIndexed { j, x -> if (j == i) x.copy(symbol = v) else x }) } }
                    Spacer(Modifier.width(8.dp))
                    SmallInput(b.name, 72) { v -> set { c -> c.copy(bands = c.bands.mapIndexed { j, x -> if (j == i) x.copy(name = v) else x }) } }
                    Spacer(Modifier.width(8.dp))
                    if (b.from == null) {
                        Text("以下", fontSize = 14.sp, color = C.ink2)
                    } else {
                        SmallInput(b.from.let { if (it % 1.0 == 0.0) it.toInt().toString() else it.toString() }, 56, KeyboardType.Number) { v ->
                            v.toDoubleOrNull()?.let { n -> set { c -> c.copy(bands = c.bands.mapIndexed { j, x -> if (j == i) x.copy(from = n) else x }) } }
                        }
                        Spacer(Modifier.width(6.dp))
                        Text("°C 起", fontSize = 14.sp, color = C.ink2)
                    }
                }
            }
        }
        Section(null) {
            LabeledRow("依據") { Segmented(listOf(true to "目前位置", false to "香港"), t.useLocation) { v -> set { it.copy(useLocation = v) } } }
            Div()
            LabeledRow("更新") { Segmented(listOf(15 to "15 分", 30 to "30 分", 60 to "1 小時"), t.refreshMin) { v -> set { it.copy(refreshMin = v) } } }
        }
        NowResult { g, s ->
            val temp = Format.temp(s, g) ?: return@NowResult null
            val b = Format.tempBand(s, g)?.let { g.temp.bands.getOrNull(it) }
            if (b != null) "${b.symbol} ${b.name}・$temp" else temp
        }
    }
}

// ---------------- S2 weather (HKO) ----------------
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DsWeatherScreen() {
    val nav = LocalNav.current
    val state by Store.state.collectAsState()
    val snap by DataHub.snapshot.collectAsState()
    val w = state.global.weather
    fun set(f: (WeatherCfg) -> WeatherCfg) = Store.global { it.copy(weather = f(it.weather)) }
    var sheet by remember { mutableStateOf(false) }
    val here = DataHub.currentDistrict()
    Page("天氣", onBack = { nav.pop() }) {
        Section(null) { ToggleRow("啟用", w.enabled) { v -> set { it.copy(enabled = v) } } }
        Section("警告（打勾的才算，越上面越優先）") {
            ReorderColumn(w.rules(), keyOf = { it.code }, onMove = { list -> set { it.copy(warnings = list) } }) { rule, handle ->
                Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 12.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Grip(handle)
                    Checkbox(rule.on, { v -> set { c -> c.copy(warnings = c.rules().map { if (it.code == rule.code) it.copy(on = v) else it }) } },
                        colors = CheckboxDefaults.colors(checkedColor = C.accent))
                    SmallInput(rule.symbol, 64) { v -> set { c -> c.copy(warnings = c.rules().map { if (it.code == rule.code) it.copy(symbol = v) else it }) } }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(rule.name, fontSize = 14.sp, color = C.ink)
                        Text(rule.code, fontSize = 11.sp, color = C.ink3)
                    }
                }
            }
        }
        Section("下雨") {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                SmallInput(w.rainSymbol, 56) { v -> set { it.copy(rainSymbol = v) } }
                Spacer(Modifier.width(12.dp))
                Text("過去一小時有雨量", fontSize = 15.sp, color = C.ink, modifier = Modifier.weight(1f))
                Checkbox(w.rainOn, { v -> set { it.copy(rainOn = v) } }, colors = CheckboxDefaults.colors(checkedColor = C.accent))
            }
            Div()
            NavRow("雨量地區", value = if (w.district.isBlank()) "跟著目前位置" + (here?.let { "（$it）" } ?: "") else w.district) { sheet = true }
        }
        Section(null) {
            LabeledRow("風球取消顯示多久") { Segmented(listOf(1 to "1 小時", 3 to "3 小時", 0 to "當天"), w.cancelHours) { v -> set { it.copy(cancelHours = v) } } }
            Div()
            LabeledRow("更新") { Segmented(listOf(15 to "15 分", 30 to "30 分", 60 to "1 小時"), w.refreshMin) { v -> set { it.copy(refreshMin = v) } } }
            Div()
            NavRow("推送通知", value = if (!w.notify.enabled) "關" else listOfNotNull("下雨".takeIf { w.notify.rainOn }, "天氣警告".takeIf { w.notify.warnOn }).joinToString("、").ifBlank { "開" }) {
                nav.push(Screen.WeatherNotify)
            }
        }
        NowResult { g, s ->
            if (s.weather == null) return@NowResult null
            val rules = Format.activeRules(s, g)
            when {
                rules.isNotEmpty() -> rules.joinToString("、") { "${it.symbol} ${it.name}" }
                Format.raining(s, g) -> "${g.weather.rainSymbol} 有雨（${"%.0f".format(s.weather.rainMm ?: 0.0)} mm）"
                else -> "無警告・沒有下雨"
            }
        }
    }
    snap.hashCode()
    if (sheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(onDismissRequest = { sheet = false }, sheetState = sheetState, containerColor = C.bg) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).navigationBarsPadding().padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("雨量地區", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = C.ink)
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (w.district.isBlank()) C.accentBg else C.card)
                    .border(if (w.district.isBlank()) 1.5.dp else 1.dp, if (w.district.isBlank()) C.accent else C.border, RoundedCornerShape(14.dp))
                    .clickable { set { it.copy(district = "") }; sheet = false }.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("⌖ 跟著目前位置", fontSize = 15.sp, color = C.ink, modifier = Modifier.weight(1f))
                    here?.let { Text(it, fontSize = 14.sp, color = C.ink2) }
                }
                Weather.REGIONS.forEach { (region, list) ->
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(region, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = C.ink2)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), maxItemsInEachRow = 3) {
                            list.forEach { d ->
                                val on = w.district == d
                                Box(Modifier.weight(1f).heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp))
                                    .background(if (on) C.accentBg else C.card)
                                    .border(if (on) 1.5.dp else 1.dp, if (on) C.accent else C.border, RoundedCornerShape(12.dp))
                                    .clickable { set { it.copy(district = d) }; sheet = false }, contentAlignment = Alignment.Center) {
                                    Text(d, fontSize = 14.sp, color = if (on) C.accentInk else C.ink, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
                                }
                            }
                        }
                    }
                }
            }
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
            Div()
            ToggleRow("下一個在明天就不顯示", c.todayOnly) { v -> Store.global { it.copy(calendar = it.calendar.copy(todayOnly = v)) } }
            Div()
            LabeledRow("幾小時以上只發小時") {
                Segmented(listOf(0 to "關", 1 to "1", 2 to "2", 3 to "3", 4 to "4"), c.hoursOnlyFrom) { v -> Store.global { it.copy(calendar = it.calendar.copy(hoursOnlyFrom = v)) } }
            }
            Div()
            val days = c.routine.days.sorted()
            val dayText = if (days == listOf(1, 2, 3, 4, 5)) "一至五" else days.joinToString("") { "一二三四五六日"[it - 1].toString() }
            NavRow("固定行程", value = if (c.routine.enabled) "$dayText・${c.routine.items.size} 項" else "關") { nav.push(Screen.Routine) }
        }
        PrefixSection(Field.CALENDAR)
        NowResult { g, s -> Format.sent(Field.CALENDAR, s, g) }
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
        PrefixSection(Field.MUSIC)
        NowResult { g, s -> Format.sent(Field.MUSIC, s, g) }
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
    var join by remember { mutableStateOf(b.tempJoin) }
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
        Section("電池溫度") {
            ToggleRow("顯示溫度", b.showTemp) { v -> set { it.copy(showTemp = v) } }
            if (b.showTemp) {
                Div()
                InputRow("溫度前面加", join, { v -> join = v; set { it.copy(tempJoin = v) } })
            }
        }
        PrefixSection(Field.BATTERY)
        NowResult { g, s -> Format.sent(Field.BATTERY, s, g) }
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
        Section(null) {
            ToggleRow("啟用", l.enabled) { v -> Store.global { it.copy(lastApp = it.lastApp.copy(enabled = v)) } }
            Div()
            ToggleRow("發送過就不再發送", l.once) { v -> Store.global { it.copy(lastApp = it.lastApp.copy(once = v, sent = null)) }; DataHub.refreshLastApp() }
        }
        Section("不算這些 App") {
            ToggleRow("所有系統 App", l.skipSystem) { v -> Store.global { it.copy(lastApp = it.lastApp.copy(skipSystem = v)) }; DataHub.refreshLastApp() }
            Div()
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
        PrefixSection(Field.LAST_APP)
        NowResult { g, s -> Format.sent(Field.LAST_APP, s, g) }
    }
}

@Suppress("unused")
private fun Double.r(): Int = roundToInt()
