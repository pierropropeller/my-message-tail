package app.xiaoweiba.data

import kotlinx.serialization.Serializable

/** Every piece of status that can be sent / shown. Order = order in chip lists. */
@Serializable
enum class Field(val label: String) {
    TIME("時間"),
    LOCATION("位置"),
    TEMP("溫度"),
    WARNING("天氣警告"),
    SKY("天空"),
    MUSIC("音樂"),
    CALENDAR("行程"),
    BATTERY("電量"),
    LAST_APP("最後使用 App"),
}

/** What goes in front of a field when sending. */
@Serializable enum class SymKind(val label: String) { SKY("天空"), DAYLIGHT("日照"), TEMP("氣溫"), WEATHER("天氣"), TEXT("固定文字"), NONE("不加") }

/** Parts of the 天空 composite symbol, tried in order. */
@Serializable enum class SkyPart(val label: String) { WARNING("天氣警告"), RAIN("下雨"), DAYLIGHT("日照") }

@Serializable
data class Prefix(val kind: SymKind = SymKind.TEXT, val text: String = "", val wifiText: String = "ᯤ")

/** Send text format (spec R-06): lead + items joined by one separator. "BR" = line break. */
@Serializable
data class FormatCfg(
    val lead: String = "\n\n— ",
    val sep: String = " | ",
    val items: List<String> = DEFAULT_ITEMS,
    val sky: List<SkyPart> = listOf(SkyPart.WARNING, SkyPart.RAIN, SkyPart.DAYLIGHT),
    val prefixes: Map<Field, Prefix> = emptyMap(),
) {
    fun prefix(f: Field): Prefix = prefixes[f] ?: DEFAULT_PREFIXES.getValue(f)

    companion object {
        const val BR = "BR"
        val DEFAULT_ITEMS = listOf("TIME", "TEMP", "LOCATION", "BATTERY", "CALENDAR", "MUSIC", "LAST_APP", BR, "WARNING")
        val DEFAULT_PREFIXES = mapOf(
            Field.TIME to Prefix(SymKind.SKY, ".✦˙."),
            Field.LOCATION to Prefix(SymKind.TEXT, "⚲", "ᯤ"),
            Field.TEMP to Prefix(SymKind.TEMP, "☁"),
            Field.WARNING to Prefix(SymKind.NONE, "⚠"),
            Field.SKY to Prefix(SymKind.NONE, ""),
            Field.MUSIC to Prefix(SymKind.TEXT, "♬"),
            Field.CALENDAR to Prefix(SymKind.TEXT, "⏱"),
            Field.BATTERY to Prefix(SymKind.TEXT, "⌁"),
            Field.LAST_APP to Prefix(SymKind.TEXT, "last app: "),
        )
    }
}

@Serializable enum class DisplayMode { ALWAYS, CONVERSATION, CONTENT }
@Serializable enum class BarTheme { SYSTEM, LIGHT, DARK }
@Serializable enum class LightBg { WHITE, BEIGE }
@Serializable enum class BarOutline { SHADOW, TRANSPARENT }
@Serializable enum class ButtonBg { SOLID, IMAGE }
@Serializable enum class ButtonIcon { PLANE_OUTLINE, PLANE_FILLED, ARROW_UP, ARROW_RIGHT, HEART, CUSTOM }
@Serializable enum class CheckTiming { WITH_APP, ALWAYS }
@Serializable enum class AddressMode { ONLY_MOBILE, ALWAYS }
@Serializable enum class MockMethod { SYSTEM, APP_NOTIFICATION }

@Serializable
data class MockCfg(
    val enabled: Boolean = true,
    val method: MockMethod = MockMethod.SYSTEM,
    val appPkg: String = "",
    val text: String = "??? (using fake GPS)",
    val useLastReal: Boolean = true,
)

@Serializable
/** [near]: text shown when one of [ssids] is nearby but not connected (blank = off). */
data class WifiGroup(val name: String, val ssids: List<String> = emptyList(), val near: String = "")

/** Position stored as fraction of screen width / height so rotation never pushes it off screen. */
@Serializable
data class Pos(val x: Float, val y: Float)

@Serializable
data class BarStyle(
    val theme: BarTheme = BarTheme.SYSTEM,
    val lightBg: LightBg = LightBg.BEIGE,
    /** Legacy (before shadow controls). Kept so old saves decode; migrated to [shadow]. */
    val outline: BarOutline = BarOutline.SHADOW,
    val bgAlpha: Float = 0.85f,
    val shadow: Boolean = true,
    val shadowBlurDp: Int = 18,
    val shadowDyDp: Int = 6,
    val shadowColor: Int = 0xFF000000.toInt(),
    val shadowAlpha: Float = 0.28f,
    val textSp: Float = 13f,
    /** 0 = narrowest (each icon + 2 chars), 1 = screen width. */
    val width: Float = 1f,
    val fields: Set<Field> = setOf(
        Field.LOCATION, Field.TEMP, Field.SKY, Field.WARNING, Field.MUSIC, Field.CALENDAR, Field.LAST_APP,
    ),
)

@Serializable
data class ButtonStyle(
    val bg: ButtonBg = ButtonBg.SOLID,
    /** ARGB. Alpha channel = button opacity. */
    val color: Int = 0xD9E2703A.toInt(),
    val imagePath: String? = null,
    val imageAlpha: Float = 1f,
    /** 0 = square, 1 = circle. */
    val radius: Float = 1f,
    val sizeDp: Int = 56,
    val icon: ButtonIcon = ButtonIcon.PLANE_OUTLINE,
    val customIconPath: String? = null,
    /** null = automatic (white on dark, black on light). */
    val iconColor: Int? = null,
    val iconSizeDp: Int = 24,
    val shadow: Boolean = true,
    val shadowBlurDp: Int = 18,
    val shadowDyDp: Int = 6,
    val shadowColor: Int = 0xFF000000.toInt(),
    val shadowAlpha: Float = 0.28f,
    val snapEdge: Boolean = true,
    val edgeDp: Int = 8,
    /** Gap kept above the keyboard / below the top of the screen when dragging. */
    val imeGapDp: Int = 0,
    val topGapDp: Int = 0,
)

@Serializable
data class TargetApp(
    val pkg: String,
    val label: String,
    val barOn: Boolean = false,
    val buttonOn: Boolean = false,
    val sendFields: Set<Field> = Field.entries.toSet(),
    val sendKeyLabels: List<String> = emptyList(),
    val autoSend: Boolean = true,
    val displayMode: DisplayMode = DisplayMode.CONVERSATION,
    val convLabels: List<String> = emptyList(),
    val bar: BarStyle = BarStyle(),
    val button: ButtonStyle = ButtonStyle(),
    val buttonPos: Pos? = null,
    /** Proxy health check for this app. null = not set yet (follows the old shared switch). */
    val proxyOn: Boolean? = null,
    /** 只發有變的: skip fields whose value was already sent today (resets at 00:00). */
    val onlyChanged: Boolean = false,
    val sentDay: String = "",
    /** Field name → value last sent on [sentDay]. */
    val sentValues: Map<String, String> = emptyMap(),
    /** Lock per app. null = not set yet (follows the old shared lock). */
    val barLocked: Boolean? = null,
    val buttonLocked: Boolean? = null,
    /** 自動朗讀: after sending, wait for the stop key to go away, then press the bottom-most read-aloud key. */
    val tts: TtsCfg = TtsCfg(),
) {
    fun proxyCheck(g: GlobalCfg): Boolean = proxyOn ?: g.proxy.enabled
    fun barLock(g: GlobalCfg): Boolean = barLocked ?: g.barLocked
    fun buttonLock(g: GlobalCfg): Boolean = buttonLocked ?: g.buttonLocked
    val active: Boolean get() = barOn || buttonOn
    val needsSetup: Boolean get() = sendKeyLabels.isEmpty() || convLabels.isEmpty()
}

@Serializable
data class TtsCfg(
    val enabled: Boolean = false,
    /** Labels, comma separated (any one matches). */
    val stopLabel: String = "Stop, Stop response, Stop generating, 停止, 停止生成, 停止回應",
    val readLabel: String = "Read aloud, Narrate, Speak, Listen, 朗讀, 大聲朗讀",
    /** Skip when media volume is 0. */
    val skipMuted: Boolean = true,
    /** Give up after this many minutes. */
    val maxMin: Int = 3,
    /** Scroll the conversation to the end first, so the newest reply's key is the lowest one. */
    val scrollBottom: Boolean = true,
    /** A "jump to latest" button, pressed first when there is one. */
    val jumpLabel: String = "Scroll to bottom, Jump to bottom, Scroll to latest, 捲到底部, 跳到最新, 回到底部",
) {
    fun jumps() = split(jumpLabel)
    fun stops() = split(stopLabel)
    fun reads() = split(readLabel)
    private fun split(s: String) = s.split(',', '，').map { it.trim() }.filter { it.isNotEmpty() }
}

@Serializable
data class AddressCfg(
    val enabled: Boolean = true,
    val url: String = DEFAULT_NOMINATIM,
    val segments: Int = 3,
    val separator: String = " - ",
    val mode: AddressMode = AddressMode.ONLY_MOBILE,
    val fallback: String = "Outdoor",
    val refreshMin: Int = 5,
    val mock: MockCfg = MockCfg(),
    val wifiGroups: List<WifiGroup> = emptyList(),
    /** Wi-Fi not in any group: show the SSID (true) or [wifiFallback]. */
    val wifiShowSsid: Boolean = true,
    val wifiFallback: String = "Wi-Fi",
    /** Show a group's [WifiGroup.near] text when its Wi-Fi is nearby but not connected. Group order = priority. */
    val nearbyOn: Boolean = false,
) {
    companion object {
        const val DEFAULT_NOMINATIM = "https://nominatim.openstreetmap.org/reverse?format=json&lat=%lat&lon=%lon"
    }
}

@Serializable
data class WarnRule(val code: String, val symbol: String, val name: String, val on: Boolean)

/** 天氣: HKO warnings + district rainfall. */
@Serializable
data class WeatherCfg(
    val enabled: Boolean = true,
    val warnings: List<WarnRule> = DEFAULT_WARNINGS,
    val rainOn: Boolean = true,
    val rainSymbol: String = "☂",
    /** "" = follow current location. */
    val district: String = "",
    /** How long the 風球取消 symbol stays. 0 = rest of the day. */
    val cancelHours: Int = 3,
    val refreshMin: Int = 30,
    val notify: NotifyCfg = NotifyCfg(),
) {
    /** Saved rules plus any default code added in a later version. */
    fun rules(): List<WarnRule> = warnings + DEFAULT_WARNINGS.filter { d -> warnings.none { it.code == d.code } }

    companion object {
        val DEFAULT_WARNINGS = listOf(
            WarnRule("WRAINA", "⛈🟡", "黃色暴雨警告", true),
            WarnRule("WRAINR", "⛈🔴", "紅色暴雨警告", true),
            WarnRule("WRAINB", "⛈⚫", "黑色暴雨警告", true),
            WarnRule("TC1", "꩜➊", "一號戒備信號", true),
            WarnRule("TC3", "꩜➌", "三號強風信號", true),
            WarnRule("TC8", "꩜❽", "八號烈風或暴風信號", true),
            WarnRule("TC9", "꩜➒", "九號烈風或暴風增強信號", true),
            WarnRule("TC10", "꩜➓", "十號颶風信號", true),
            WarnRule("CANCEL", "🌈", "風球取消", true),
            WarnRule("WFIRER", "🔥", "紅色火災危險警告", false),
            WarnRule("WFIREY", "🔥", "黃色火災危險警告", false),
            WarnRule("WHOT", "🥵", "酷熱天氣警告", false),
            WarnRule("WCOLD", "🥶", "寒冷天氣警告", false),
            WarnRule("WTS", "⚡", "雷暴警告", false),
            WarnRule("WMSGNL", "🌬", "強烈季候風信號", false),
            WarnRule("WL", "⛰", "山泥傾瀉警告", false),
            WarnRule("WFNTSA", "🌊", "新界北部水浸特別報告", false),
            WarnRule("WFROST", "❄", "霜凍警告", false),
            WarnRule("WTMW", "🌊", "海嘯警告", false),
        )
    }
}

@Serializable enum class QuietMode { SILENT, DROP, LATER }

/** 天氣通知 (S2d). */
@Serializable
data class NotifyCfg(
    val enabled: Boolean = false,
    val rainOn: Boolean = true,
    val rainTitle: String = "BRING UMBRELLA",
    val rainBody: String = "☔ Rainfall detected by %time",
    val warnOn: Boolean = true,
    val warnTitle: String = "惡劣天氣警告",
    val warnBody: String = "⚠ %warning detected by %time",
    val codes: Set<String> = setOf("WRAINA", "WRAINR", "WRAINB", "TC3", "TC8", "TC9", "TC10", "CANCEL"),
    /** true = once per rain / warning; false = every refresh. */
    val once: Boolean = true,
    val quietOn: Boolean = true,
    /** minutes since midnight */
    val quietFrom: Int = 0,
    val quietTo: Int = 7 * 60,
    val quietMode: QuietMode = QuietMode.SILENT,
)

@Serializable
data class TempBand(val symbol: String, val name: String, /** null = "以下" (lowest band) */ val from: Double?)

/** 氣溫: Open-Meteo current temperature. */
@Serializable
data class TempCfg(
    val enabled: Boolean = true,
    val url: String = DEFAULT_OPEN_METEO,
    val fahrenheit: Boolean = false,
    val bands: List<TempBand> = DEFAULT_BANDS,
    /** true = current location, false = fixed Hong Kong. */
    val useLocation: Boolean = true,
    val refreshMin: Int = 30,
) {
    companion object {
        const val DEFAULT_OPEN_METEO = "https://api.open-meteo.com/v1/forecast"
        val DEFAULT_BANDS = listOf(
            TempBand("☃", "嚴寒", null),
            TempBand("❆", "涼", 0.0),
            TempBand("☁", "舒適", 15.0),
            TempBand("♨", "溫暖", 24.0),
            TempBand("☠", "酷熱", 32.0),
        )
    }
}

/** 日照: Open-Meteo daily sunrise / sunset split into 5 periods. */
@Serializable
data class DaylightCfg(
    val enabled: Boolean = true,
    val url: String = TempCfg.DEFAULT_OPEN_METEO,
    /** 天亮前, 清晨, 白天, 黃昏, 夜晚 */
    val symbols: List<String> = DEFAULT_SYMBOLS,
    val morningH: Int = 2,
    val eveningH: Int = 2,
) {
    companion object {
        val DEFAULT_SYMBOLS = listOf("₊⁺⋆.˚", "☼", "☀", ".𖥔 ݁ ˖", "☾")
        val NAMES = listOf("天亮前", "清晨", "白天", "黃昏", "夜晚")
    }
}

@Serializable
data class CalendarCfg(
    val enabled: Boolean = true,
    val excluded: Set<Long> = emptySet(),
    val lookaheadH: Int = 12,
    val skipAllDay: Boolean = true,
    val dedupe: Boolean = true,
    /** Next event is tomorrow: show nothing today. */
    val todayOnly: Boolean = true,
    /** When sending, from this many hours away drop the minutes ("2 小時後"); 0 = never. */
    val hoursOnlyFrom: Int = 2,
    val routine: RoutineCfg = RoutineCfg(),
)

@Serializable
data class RoutineItem(val time: String, val name: String)

/** 固定行程 (S3a): fixed times on chosen weekdays, merged with calendar events. */
@Serializable
data class RoutineCfg(
    val enabled: Boolean = false,
    val items: List<RoutineItem> = listOf(
        RoutineItem("09:00", "start"), RoutineItem("12:30", "lunch break"),
        RoutineItem("14:15", "afternoon"), RoutineItem("18:00", "off"),
    ),
    /** 1 = Monday … 7 = Sunday */
    val days: Set<Int> = setOf(1, 2, 3, 4, 5),
    val keywords: List<String> = listOf("A.L", "M.C"),
    /** Half-day leave: checked first; a match skips only that half (both = whole day). */
    val amKeywords: List<String> = listOf("AM AL", "AM A.L"),
    val pmKeywords: List<String> = listOf("PM AL", "PM A.L"),
    /** Items before this time are 上午, from it on 下午. */
    val noon: String = "13:00",
    val warnCodes: Set<String> = setOf("TC8", "TC9", "TC10", "WRAINB"),
    val holiday: Boolean = true,
)

@Serializable
data class MusicCfg(
    val enabled: Boolean = true,
    /** package -> allowed. Apps appear here automatically once they publish a media session. */
    val apps: Map<String, Boolean> = emptyMap(),
    val showPaused: Boolean = false,
    val titleOnly: Boolean = false,
)

@Serializable
data class BatteryCfg(
    val enabled: Boolean = true,
    val percentSign: Boolean = true,
    val chargingMark: Boolean = true,
    val chargingText: String = DEFAULT_CHARGING,
    val showTemp: Boolean = true,
    val tempJoin: String = " - ",
) {
    companion object { const val DEFAULT_CHARGING = "charging at " }
}

@Serializable
data class LastAppCfg(
    val enabled: Boolean = true,
    val excluded: List<String> = listOf(LAUNCHER, SYSTEM_UI, "com.google.android.inputmethod.latin"),
    /** Skip system apps (anything without a home-screen icon: photo picker, package installer…). */
    val skipSystem: Boolean = true,
    /** Send each last app only once: hidden after it went out, back when it changes. */
    val once: Boolean = true,
    /** The last app label that was already sent. */
    val sent: String? = null,
) {
    companion object {
        const val LAUNCHER = "@launcher"
        const val SYSTEM_UI = "com.android.systemui"
    }
}

@Serializable
data class ProxyCfg(
    val enabled: Boolean = false,
    val testUrl: String = DEFAULT_TEST_URL,
    val timing: CheckTiming = CheckTiming.WITH_APP,
    val intervalMin: Int = 5,
    val auto: VpnAutoCfg = VpnAutoCfg(),
) {
    companion object { const val DEFAULT_TEST_URL = "https://ipv4.icanhazip.com" }
}

/** 沒連 VPN 時自動處理 (C1e). */
@Serializable
data class VpnAutoCfg(
    val enabled: Boolean = false,
    /** ISO country codes where it is skipped. */
    val skipRegions: List<String> = emptyList(),
    val openApp: Boolean = true,
    val appPkg: String? = null,
    val clickConnect: Boolean = true,
    val connectLabel: String = "Connect",
    val waitVpn: Boolean = true,
    val waitSec: Int = 10,
    val forceStop: Boolean = true,
    val stopLabel: String = "強制停止",
    val confirmLabel: String = "確定",
    val reopen: Boolean = true,
)

@Serializable
data class ClaudeCfg(
    val enabled: Boolean = false,
    val url: String = DEFAULT_STATUS_URL,
    val timing: CheckTiming = CheckTiming.WITH_APP,
    val intervalMin: Int = 5,
    /** Statuspage indicators that count as 異常 (none is always fine; unknown values always alert). */
    val alertLevels: Set<String> = setOf("minor", "major", "critical"),
    /** After 仍送出, don't ask again for the rest of the day. */
    val oncePerDay: Boolean = true,
    /** yyyy-MM-dd of the last 仍送出. */
    val skipDay: String = "",
) {
    companion object {
        const val DEFAULT_STATUS_URL = "https://status.claude.com/api/v2/status.json"
        val LEVELS = listOf("minor" to "Minor（輕微）", "major" to "Major（嚴重）", "critical" to "Critical（重大）")
    }
}

@Serializable
data class ClipTab(val name: String, val items: List<String> = emptyList())

/** 剪貼板: tabs of snippets, opened by long-press + pull down on the button. */
@Serializable
data class ClipCfg(
    val tabs: List<ClipTab> = listOf(ClipTab("顏文字", DEFAULT_KAOMOJI)),
    /** Tile colour by text (no ids: the same text always has the same colour). */
    val colors: Map<String, Int> = emptyMap(),
    /** 拉動距離: 0 短 / 1 中 / 2 長. */
    val distance: Int = 1,
    val lastTab: Int = 0,
) {
    fun distanceDp(): Int = DISTANCES.getOrElse(distance) { 80 }
    fun colorOf(text: String): Int? = colors[text]

    companion object {
        val DISTANCES = listOf(50, 80, 120)
        /** First one is the plain tile colour: picking it clears the colour. */
        val PALETTE: List<Int> = listOf(
            0xFF3C4043, 0xFF5C2B29, 0xFF8E2B2B, 0xFFA13D72, 0xFF5B2245, 0xFF42275E, 0xFF6A3FA0, 0xFF1E3A5F, 0xFF2F6EA3, 0xFF2D555E,
            0xFF16504B, 0xFF1F7A72, 0xFF345920, 0xFF3F7D3A, 0xFF635D19, 0xFF9C8A1F, 0xFF614A19, 0xFFA35A12, 0xFF442F19, 0xFF5F5A54,
        ).map { it.toInt() }
        val DEFAULT_KAOMOJI = listOf(
            "(⁎>ᆺ<)っ", "(≖ლ≖๑ )っ", "( ̄ω ̄;)", "(☉౪ ⊙)", "(´• ω •`)", "ヽ(°〇°)ﾉ",
            "(╥⩊╥ )", "(￣▽￣;)", "୧(๑•̀ヮ•́)૭", "(◍•ᴗ•◍)", "(๑•̀ㅂ•́)و✧", "(；´д｀)",
        )
    }
}

@Serializable
data class GlobalCfg(
    val onboarded: Boolean = false,
    val lockGesture: Boolean = true,
    val barLocked: Boolean = false,
    val buttonLocked: Boolean = false,
    val vibrate: Boolean = true,
    /** Vibration strength, 1–100 (%). */
    val vibeStrength: Int = 50,
    val barPos: Pos? = null,
    val address: AddressCfg = AddressCfg(),
    val daylight: DaylightCfg = DaylightCfg(),
    val temp: TempCfg = TempCfg(),
    val weather: WeatherCfg = WeatherCfg(),
    val calendar: CalendarCfg = CalendarCfg(),
    val music: MusicCfg = MusicCfg(),
    val battery: BatteryCfg = BatteryCfg(),
    val lastApp: LastAppCfg = LastAppCfg(),
    val format: FormatCfg = FormatCfg(),
    val proxy: ProxyCfg = ProxyCfg(),
    val claude: ClaudeCfg = ClaudeCfg(),
    val clip: ClipCfg = ClipCfg(),
    /** App screens: follow the system, or force light / dark. */
    val appTheme: BarTheme = BarTheme.SYSTEM,
    /** 只在用指定 App 時運作 instead of 常駐. */
    val onDemand: Boolean = false,
) {
    /** Which fields have a configured data source. Unconfigured ones are greyed out everywhere. */
    fun available(f: Field): Boolean = when (f) {
        Field.TIME -> true
        Field.LOCATION -> address.enabled
        Field.TEMP -> temp.enabled
        Field.WARNING -> weather.enabled
        Field.SKY -> weather.enabled || daylight.enabled
        Field.MUSIC -> music.enabled
        Field.CALENDAR -> calendar.enabled
        Field.BATTERY -> battery.enabled
        Field.LAST_APP -> lastApp.enabled
    }
}

@Serializable
data class AppState(
    val version: Int = 3,
    val global: GlobalCfg = GlobalCfg(),
    val apps: List<TargetApp> = emptyList(),
) {
    fun app(pkg: String?): TargetApp? = apps.firstOrNull { it.pkg == pkg }
}

const val CLAUDE_PKG = "com.anthropic.claude"

/** Defaults for a newly added app. Claude's labels are known; others are filled by detection. */
fun newTargetApp(pkg: String, label: String): TargetApp =
    if (pkg == CLAUDE_PKG) {
        TargetApp(
            pkg = pkg, label = label, barOn = true, buttonOn = true,
            sendKeyLabels = listOf("Send"),
            convLabels = listOf("Send", "Start speech input", "Voice Mode"),
        )
    } else {
        TargetApp(pkg = pkg, label = label)
    }
