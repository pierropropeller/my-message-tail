package app.xiaoweiba.collect

enum class NetType { WIFI, MOBILE, NONE }

data class Warning(val code: String, val short: String)

data class WeatherNow(
    val temp: Double? = null,
    val fahrenheit: Boolean = false,
    /** minutes since midnight, local time */
    val sunrise: Int? = null,
    val sunset: Int? = null,
    val rainMm: Double? = null,
    val warnings: List<Warning> = emptyList(),
    val updated: Long = 0,
)

data class MusicNow(val title: String, val artist: String?, val pkg: String, val playing: Boolean)

data class EventNow(val title: String, val begin: Long, val end: Long)

data class BatteryNow(val level: Int, val charging: Boolean)

data class Snapshot(
    val net: NetType = NetType.NONE,
    val address: String? = null,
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
