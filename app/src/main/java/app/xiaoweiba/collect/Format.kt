package app.xiaoweiba.collect

import app.xiaoweiba.data.Field
import app.xiaoweiba.data.GlobalCfg
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/** Turns a [Snapshot] into display / payload strings, one per [Field]. */
object Format {
    fun nowMinutes(): Int = Calendar.getInstance().let { it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE) }

    fun clock(): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
    fun dateTime(): String = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())

    fun hm(m: Int): String = "%02d:%02d".format(m / 60, m % 60)

    /** What the status bar shows in the location slot. */
    fun location(s: Snapshot, g: GlobalCfg): String {
        val a = g.address
        val wantAddress = a.enabled && (a.mode == app.xiaoweiba.data.AddressMode.ALWAYS || s.net == NetType.MOBILE)
        if (wantAddress && s.address != null) return s.address
        if (s.net == NetType.WIFI) return "Wi-Fi"
        if (s.net == NetType.NONE) return "離線"
        return a.fallback.ifBlank { "Outdoor" }
    }

    fun temp(s: Snapshot): String? = s.weather?.temp?.let { "${it.roundToInt()}°" }

    fun weatherGlyph(s: Snapshot): String? {
        if (s.weather == null) return null
        return when (Weather.icon(s.weather, nowMinutes())) {
            WeatherIcon.BlackRain, WeatherIcon.RedRain, WeatherIcon.AmberRain, WeatherIcon.Rain -> "🌧"
            is WeatherIcon.Typhoon -> "🌀"
            WeatherIcon.Thunder -> "⛈"
            is WeatherIcon.OtherWarning -> "⚠"
            WeatherIcon.Sun -> "☀"
            WeatherIcon.Moon -> "🌙"
        }
    }

    /** Warnings (comma joined) or rainfall. */
    fun rain(s: Snapshot): String? {
        val w = s.weather ?: return null
        if (w.warnings.isNotEmpty()) return w.warnings.joinToString("、") { it.short }
        val mm = w.rainMm ?: return null
        return if (mm > 0) "雨量 ${mm.roundToInt()}mm" else null
    }

    fun sun(s: Snapshot): String? {
        val w = s.weather ?: return null
        val now = nowMinutes()
        val rise = w.sunrise; val set = w.sunset
        return when {
            set != null && rise != null && now in rise until set -> "日落 ${hm(set)}"
            rise != null -> "日出 ${hm(rise)}"
            else -> null
        }
    }

    fun music(s: Snapshot, g: GlobalCfg): String? {
        val m = s.music ?: return null
        return if (g.music.titleOnly || m.artist == null) m.title else "${m.title} – ${m.artist}"
    }

    fun event(s: Snapshot): String? {
        val e = s.event ?: return null
        val now = System.currentTimeMillis()
        if (e.begin <= now) return "進行中 ${e.title}"
        val mins = ((e.begin - now) / 60_000L).toInt().coerceAtLeast(1)
        val rel = if (mins < 60) "$mins 分後" else {
            val h = mins / 60; val m = mins % 60
            if (m == 0) "$h 小時後" else "$h 小時 $m 分後"
        }
        return "$rel ${e.title}"
    }

    fun battery(s: Snapshot, g: GlobalCfg): String? {
        val b = s.battery ?: return null
        val num = if (g.battery.percentSign) "${b.level}%" else "${b.level}"
        return if (b.charging && g.battery.chargingMark) g.battery.chargingText + num else num
    }

    fun value(f: Field, s: Snapshot, g: GlobalCfg, forPayload: Boolean): String? = when (f) {
        Field.TIME -> if (forPayload) dateTime() else clock()
        Field.LOCATION -> location(s, g)
        Field.TEMP -> temp(s)
        Field.WEATHER -> weatherGlyph(s)
        Field.RAIN -> rain(s)
        Field.SUN -> sun(s)
        Field.MUSIC -> music(s, g)
        Field.CALENDAR -> event(s)
        Field.BATTERY -> battery(s, g)
        Field.LAST_APP -> s.lastApp
    }
}

/** Builds the text that gets pasted (spec 7). */
object Payload {
    private val VAR = Regex("\\{(\\w+)\\}")

    /**
     * A line whose variables are all empty is dropped, unless it still has real text
     * (more than an icon prefix), e.g. "[小尾巴] {time}" stays as "[小尾巴]".
     */
    fun build(template: String, s: Snapshot, g: GlobalCfg, fields: Set<Field>): String {
        val byVar = Field.entries.associateBy { it.variable.trim('{', '}') }
        val lines = template.lines().mapNotNull { line ->
            val vars = VAR.findAll(line).map { it.groupValues[1] }.toList()
            if (vars.isEmpty()) return@mapNotNull line
            var anyValue = false
            val out = VAR.replace(line) { m ->
                val f = byVar[m.groupValues[1]] ?: return@replace m.value
                val v = if (f in fields && g.available(f)) Format.value(f, s, g, forPayload = true) else null
                if (!v.isNullOrBlank()) anyValue = true
                v.orEmpty()
            }.replace(Regex(" {2,}"), " ").trim()
            val literal = VAR.replace(line, "").trim()
            when {
                anyValue -> out
                literal.codePointCount(0, literal.length) > 2 -> out
                else -> null
            }
        }.toMutableList()
        if (Field.RAIN in fields && g.available(Field.RAIN)) {
            Weather.stopWork(s.weather)?.let { lines += "返工：$it" }
        }
        return lines.joinToString("\n").trim()
    }
}
