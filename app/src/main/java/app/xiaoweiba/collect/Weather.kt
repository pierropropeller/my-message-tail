package app.xiaoweiba.collect

import app.xiaoweiba.data.WeatherCfg
import org.json.JSONObject

/** Open-Meteo (temperature, sunrise/sunset) + HKO open data (rainfall, warnings). No API keys. */
object Weather {
    const val HKO = "https://data.weather.gov.hk/weatherAPI/opendata/weather.php"

    val DISTRICTS = listOf(
        "中西區", "東區", "南區", "灣仔", "九龍城", "觀塘", "深水埗", "黃大仙", "油尖旺",
        "離島區", "葵青", "北區", "西貢", "沙田", "大埔", "荃灣", "屯門", "元朗",
    )

    data class Meteo(val temp: Double?, val sunrise: Int?, val sunset: Int?)

    fun fetchMeteo(cfg: WeatherCfg, lat: Double, lon: Double): Meteo {
        val base = cfg.url.ifBlank { WeatherCfg.DEFAULT_OPEN_METEO }
        val sep = if (base.contains('?')) "&" else "?"
        val unit = if (cfg.fahrenheit) "&temperature_unit=fahrenheit" else ""
        val url = "$base${sep}latitude=$lat&longitude=$lon&current=temperature_2m&daily=sunrise,sunset&timezone=auto&forecast_days=1$unit"
        val j = JSONObject(Http.get(url))
        val temp = j.optJSONObject("current")?.optDouble("temperature_2m")?.takeIf { !it.isNaN() }
        val daily = j.optJSONObject("daily")
        fun minutes(key: String): Int? {
            val s = daily?.optJSONArray(key)?.optString(0) ?: return null
            // "2026-11-21T06:38"
            val t = s.substringAfter('T', "")
            val p = t.split(':')
            if (p.size < 2) return null
            return (p[0].toIntOrNull() ?: return null) * 60 + (p[1].toIntOrNull() ?: return null)
        }
        return Meteo(temp, minutes("sunrise"), minutes("sunset"))
    }

    /** Max rainfall (mm) in the past hour for the district. */
    fun fetchRain(district: String): Double? {
        val j = JSONObject(Http.get("$HKO?dataType=rhrread&lang=tc"))
        val data = j.optJSONObject("rainfall")?.optJSONArray("data") ?: return null
        val want = district.removeSuffix("區")
        for (i in 0 until data.length()) {
            val o = data.getJSONObject(i)
            if (o.optString("place").removeSuffix("區") == want) return o.optDouble("max", 0.0)
        }
        return null
    }

    fun fetchWarnings(): List<Warning> {
        val j = JSONObject(Http.get("$HKO?dataType=warnsum&lang=tc"))
        val out = mutableListOf<Warning>()
        val keys = j.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val o = j.optJSONObject(k) ?: continue
            if (o.optString("actionCode") == "CANCEL") continue
            val code = o.optString("code").ifBlank { k }
            out += Warning(code, shortName(k, code))
        }
        return out
    }

    private fun shortName(key: String, code: String): String = when {
        code == "WRAINB" -> "黑雨"
        code == "WRAINR" -> "紅雨"
        code == "WRAINA" -> "黃雨"
        key == "WTCSGNL" -> typhoonNumber(code) + "號風球"
        key == "WTS" -> "雷暴"
        key == "WHOT" -> "酷熱"
        key == "WCOLD" -> "寒冷"
        key == "WMSGNL" -> "強烈季候風"
        key == "WL" -> "山泥"
        key == "WFNTSA" -> "新界北水浸"
        key == "WFIRE" -> if (code == "WFIRER") "紅色火災" else "黃色火災"
        key == "WFROST" -> "霜凍"
        key == "WTMW" -> "海嘯"
        else -> key
    }

    fun typhoonNumber(code: String): String = when {
        code.startsWith("TC10") -> "10"
        code.startsWith("TC9") -> "9"
        code.startsWith("TC8") -> "8"
        code.startsWith("TC3") -> "3"
        code.startsWith("TC1") -> "1"
        else -> code.removePrefix("TC")
    }

    fun icon(w: WeatherNow?, nowMinutes: Int): WeatherIcon {
        val warns = w?.warnings.orEmpty()
        warns.firstOrNull { it.code == "WRAINB" }?.let { return WeatherIcon.BlackRain }
        warns.firstOrNull { it.code == "WRAINR" }?.let { return WeatherIcon.RedRain }
        warns.firstOrNull { it.code == "WRAINA" }?.let { return WeatherIcon.AmberRain }
        warns.firstOrNull { it.code.startsWith("TC") }?.let { return WeatherIcon.Typhoon(typhoonNumber(it.code)) }
        warns.firstOrNull { it.code == "WTS" }?.let { return WeatherIcon.Thunder }
        warns.firstOrNull()?.let { return WeatherIcon.OtherWarning(it.short) }
        if ((w?.rainMm ?: 0.0) > 0.0) return WeatherIcon.Rain
        val rise = w?.sunrise ?: (6 * 60 + 30)
        val set = w?.sunset ?: (18 * 60)
        return if (nowMinutes in rise until set) WeatherIcon.Sun else WeatherIcon.Moon
    }

    /** T8+ or black rain: show 停工 tag and add a line to the payload. */
    fun stopWork(w: WeatherNow?): String? {
        val warns = w?.warnings.orEmpty()
        val tc = warns.firstOrNull { it.code.startsWith("TC") }
        val n = tc?.let { typhoonNumber(it.code).toIntOrNull() } ?: 0
        if (n >= 8) return "${if (n == 8) "八" else n.toString()}號風球生效中"
        if (warns.any { it.code == "WRAINB" }) return "黑雨生效中"
        return null
    }

    /** Match a Nominatim display_name segment (e.g. "油尖旺區") to an HKO district. */
    fun districtFromDisplayName(displayName: String?): String? {
        if (displayName == null) return null
        val segs = displayName.split(',', '，').map { it.trim().removeSuffix("區") }
        return DISTRICTS.firstOrNull { d -> segs.any { it == d.removeSuffix("區") } }
    }
}
