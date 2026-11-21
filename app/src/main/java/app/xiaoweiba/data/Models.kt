package app.xiaoweiba.data

import kotlinx.serialization.Serializable

/** Every piece of status the app can collect. Order = order in chip lists. */
@Serializable
enum class Field(val label: String, val variable: String) {
    TIME("時間", "{time}"),
    LOCATION("位置", "{location}"),
    TEMP("溫度", "{temp}"),
    WEATHER("天氣圖標", "{weather}"),
    RAIN("降雨／警告", "{rain}"),
    SUN("日出日落", "{sun}"),
    MUSIC("音樂", "{music}"),
    CALENDAR("下個行程", "{calendar}"),
    BATTERY("電量", "{battery}"),
    LAST_APP("最後使用 App", "{lastapp}"),
}

@Serializable enum class DisplayMode { ALWAYS, CONVERSATION, CONTENT }
@Serializable enum class BarTheme { SYSTEM, LIGHT, DARK }
@Serializable enum class LightBg { WHITE, BEIGE }
@Serializable enum class BarOutline { SHADOW, TRANSPARENT }
@Serializable enum class ButtonBg { SOLID, IMAGE }
@Serializable enum class ButtonIcon { PLANE_OUTLINE, PLANE_FILLED, ARROW_UP, ARROW_RIGHT, HEART, CUSTOM }
@Serializable enum class CheckTiming { WITH_APP, ALWAYS }
@Serializable enum class AddressMode { ONLY_MOBILE, ALWAYS }

/** Position stored as fraction of screen width / height so rotation never pushes it off screen. */
@Serializable
data class Pos(val x: Float, val y: Float)

@Serializable
data class BarStyle(
    val theme: BarTheme = BarTheme.SYSTEM,
    val lightBg: LightBg = LightBg.BEIGE,
    val outline: BarOutline = BarOutline.SHADOW,
    val bgAlpha: Float = 0.85f,
    val textSp: Float = 13f,
    /** 0 = narrowest (each icon + 2 chars), 1 = screen width. */
    val width: Float = 1f,
    val fields: Set<Field> = setOf(
        Field.LOCATION, Field.TEMP, Field.WEATHER, Field.RAIN, Field.MUSIC, Field.CALENDAR, Field.LAST_APP,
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
)

@Serializable
data class TargetApp(
    val pkg: String,
    val label: String,
    val barOn: Boolean = false,
    val buttonOn: Boolean = false,
    val sendFields: Set<Field> = Field.entries.toSet() - Field.TIME - Field.SUN,
    val sendKeyLabels: List<String> = emptyList(),
    val autoSend: Boolean = true,
    val displayMode: DisplayMode = DisplayMode.CONVERSATION,
    val convLabels: List<String> = emptyList(),
    val bar: BarStyle = BarStyle(),
    val button: ButtonStyle = ButtonStyle(),
    val buttonPos: Pos? = null,
) {
    val active: Boolean get() = barOn || buttonOn
    val needsSetup: Boolean get() = sendKeyLabels.isEmpty() || convLabels.isEmpty()
}

@Serializable
data class AddressCfg(
    val enabled: Boolean = true,
    val url: String = DEFAULT_NOMINATIM,
    val segments: Int = 3,
    val separator: String = " -",
    val mode: AddressMode = AddressMode.ONLY_MOBILE,
    val fallback: String = "Outdoor",
    val refreshMin: Int = 5,
) {
    companion object {
        const val DEFAULT_NOMINATIM = "https://nominatim.openstreetmap.org/reverse?format=json&lat=%lat&lon=%lon"
    }
}

@Serializable
data class WeatherCfg(
    val enabled: Boolean = true,
    val url: String = DEFAULT_OPEN_METEO,
    val fahrenheit: Boolean = false,
    val rain: Boolean = true,
    val district: String = "油尖旺",
    val warnings: Boolean = true,
    val refreshMin: Int = 30,
) {
    companion object {
        const val DEFAULT_OPEN_METEO = "https://api.open-meteo.com/v1/forecast"
    }
}

@Serializable
data class CalendarCfg(
    val enabled: Boolean = true,
    val excluded: Set<Long> = emptySet(),
    val lookaheadH: Int = 12,
    val skipAllDay: Boolean = true,
    val dedupe: Boolean = true,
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
) {
    companion object { const val DEFAULT_CHARGING = "charging at " }
}

@Serializable
data class LastAppCfg(
    val enabled: Boolean = true,
    val excluded: List<String> = listOf(LAUNCHER, SYSTEM_UI, "com.google.android.inputmethod.latin"),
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
) {
    companion object { const val DEFAULT_TEST_URL = "https://ipv4.icanhazip.com" }
}

@Serializable
data class ClaudeCfg(
    val enabled: Boolean = false,
    val url: String = DEFAULT_STATUS_URL,
    val timing: CheckTiming = CheckTiming.WITH_APP,
) {
    companion object { const val DEFAULT_STATUS_URL = "https://status.claude.com/api/v2/status.json" }
}

@Serializable
data class GlobalCfg(
    val onboarded: Boolean = false,
    val lockGesture: Boolean = true,
    val locked: Boolean = false,
    val barPos: Pos? = null,
    val address: AddressCfg = AddressCfg(),
    val weather: WeatherCfg = WeatherCfg(),
    val calendar: CalendarCfg = CalendarCfg(),
    val music: MusicCfg = MusicCfg(),
    val battery: BatteryCfg = BatteryCfg(),
    val lastApp: LastAppCfg = LastAppCfg(),
    val template: String = DEFAULT_TEMPLATE,
    val proxy: ProxyCfg = ProxyCfg(),
    val claude: ClaudeCfg = ClaudeCfg(),
) {
    companion object {
        const val DEFAULT_TEMPLATE = "[小尾巴] {time}\n📍 {location}\n{weather} {temp} {rain}\n♪ {music}\n📅 {calendar}\n🔋 {battery}\n↩ {lastapp}"
    }

    /** Which fields have a configured data source. Unconfigured ones are greyed out everywhere. */
    fun available(f: Field): Boolean = when (f) {
        Field.TIME -> true
        Field.LOCATION -> address.enabled
        Field.TEMP, Field.WEATHER, Field.SUN -> weather.enabled
        Field.RAIN -> weather.enabled && (weather.rain || weather.warnings)
        Field.MUSIC -> music.enabled
        Field.CALENDAR -> calendar.enabled
        Field.BATTERY -> battery.enabled
        Field.LAST_APP -> lastApp.enabled
    }
}

@Serializable
data class AppState(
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
            sendFields = Field.entries.toSet() - Field.TIME - Field.SUN,
            sendKeyLabels = listOf("Send"),
            convLabels = listOf("Send", "Start speech input", "Voice Mode"),
        )
    } else {
        TargetApp(pkg = pkg, label = label, sendFields = Field.entries.toSet() - Field.SUN)
    }
