package app.xiaoweiba.collect

enum class NetType { WIFI, MOBILE, NONE }

data class Warning(val code: String, val short: String)

/** Where the location slot's text came from. */
enum class LocKind { ADDRESS, WIFI, NEARBY, FALLBACK, MOCK, OFFLINE }
data class Loc(val text: String, val kind: LocKind)

data class WeatherNow(
    val temp: Double? = null,
    val fahrenheit: Boolean = false,
    /** minutes since midnight, local time */
    val sunrise: Int? = null,
    val sunset: Int? = null,
    val rainMm: Double? = null,
    val warnings: List<Warning> = emptyList(),
    /** When a typhoon signal was last cancelled (ms), for the 風球取消 symbol. */
    val cancelAt: Long? = null,
    val updated: Long = 0,
)

data class MusicNow(val title: String, val artist: String?, val pkg: String, val playing: Boolean)

data class EventNow(val title: String, val begin: Long, val end: Long)

data class BatteryNow(val level: Int, val charging: Boolean, val tempC: Double? = null)

data class Snapshot(
    val net: NetType = NetType.NONE,
    /** Raw Nominatim display_name; formatted with the current settings at read time. */
    val displayName: String? = null,
    val ssid: String? = null,
    /** SSIDs seen in a recent Wi-Fi scan (only filled when 附近 Wi-Fi is on). */
    val nearby: List<String> = emptyList(),
    /** Current position is a mock location (fake GPS). */
    val mock: Boolean = false,
    val addressStale: Boolean = false,
    val lat: Double? = null,
    val lon: Double? = null,
    val weather: WeatherNow? = null,
    val music: MusicNow? = null,
    val event: EventNow? = null,
    val battery: BatteryNow? = null,
    val lastApp: String? = null,
)

/** Overlay weather icon, in priority order: warning > rain > day/night (spec 4.5). */
sealed class WeatherIcon {
    data object BlackRain : WeatherIcon()
    data object RedRain : WeatherIcon()
    data object AmberRain : WeatherIcon()
    data class Typhoon(val signal: String) : WeatherIcon()
    data object Thunder : WeatherIcon()
    data class OtherWarning(val short: String) : WeatherIcon()
    data object Rain : WeatherIcon()
    data object Sun : WeatherIcon()
    data object Moon : WeatherIcon()
}
