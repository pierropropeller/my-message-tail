package app.xiaoweiba.collect

import app.xiaoweiba.data.AddressCfg
import app.xiaoweiba.data.AddressMode
import app.xiaoweiba.data.Field
import app.xiaoweiba.data.FormatCfg
import app.xiaoweiba.data.GlobalCfg
import app.xiaoweiba.data.SkyPart
import app.xiaoweiba.data.SymKind
import app.xiaoweiba.data.WarnRule
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/** Turns a [Snapshot] into display / payload strings, one per [Field]. */
object Format {
    fun nowMinutes(): Int = Calendar.getInstance().let { it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE) }

    fun clock(): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())

    fun hm(m: Int): String = "%02d:%02d".format(m / 60, m % 60)

    // ---------- location ----------
    fun address(displayName: String, cfg: AddressCfg): String =
        displayName.split(',').map { it.trim() }.filter { it.isNotEmpty() }
            .take(cfg.segments.coerceIn(1, 6)).joinToString(cfg.separator)

    /** Wi-Fi name after the 名稱對應 groups. */
    fun wifiName(ssid: String?, cfg: AddressCfg): String {
        if (ssid == null) return "Wi-Fi"
        cfg.wifiGroups.firstOrNull { g -> g.ssids.any { it == ssid } }?.let { return it.name }
        return if (cfg.wifiShowSsid) ssid else cfg.wifiFallback.ifBlank { "Wi-Fi" }
    }

    /** Address shown when the address slot is used (handles mock location and no address). */
    fun addressSlot(s: Snapshot, a: AddressCfg): Loc = when {
        s.mock && a.mock.enabled -> Loc(a.mock.text, LocKind.MOCK)
        s.displayName != null -> Loc(address(s.displayName, a), LocKind.ADDRESS)
        else -> Loc(a.fallback.ifBlank { "Outdoor" }, LocKind.FALLBACK)
    }

    /** 附近 Wi-Fi: first group (in list order) with a near text whose Wi-Fi is in the last scan. */
    fun nearbyName(s: Snapshot, a: AddressCfg): String? {
        if (!a.nearbyOn || s.nearby.isEmpty()) return null
        return a.wifiGroups.firstOrNull { gr -> gr.near.isNotBlank() && gr.ssids.any { it in s.nearby } }?.near
    }

    fun loc(s: Snapshot, g: GlobalCfg): Loc {
        val a = g.address
        // Connected Wi-Fi always wins; otherwise a nearby known Wi-Fi beats the address.
        if (s.net != NetType.WIFI) nearbyName(s, a)?.let { return Loc(it, LocKind.NEARBY) }
        val wantAddress = a.enabled && (a.mode == AddressMode.ALWAYS || s.net == NetType.MOBILE)
        if (wantAddress) return addressSlot(s, a)
        if (s.net == NetType.WIFI) return Loc(wifiName(s.ssid, a), LocKind.WIFI)
        if (s.net == NetType.NONE) return Loc("離線", LocKind.OFFLINE)
        return Loc(a.fallback.ifBlank { "Outdoor" }, LocKind.FALLBACK)
    }

    fun location(s: Snapshot, g: GlobalCfg): String = loc(s, g).text

    // ---------- temperature ----------
    fun temp(s: Snapshot, g: GlobalCfg): String? {
        if (!g.temp.enabled) return null
        return s.weather?.temp?.let { "${it.roundToInt()}°" }
    }

    fun tempBand(s: Snapshot, g: GlobalCfg): Int? {
        if (!g.temp.enabled) return null
        val w = s.weather ?: return null
        val t = w.temp ?: return null
        val c = if (w.fahrenheit) (t - 32) * 5 / 9 else t
        val bands = g.temp.bands
        if (bands.isEmpty()) return null
        var idx = 0
        bands.forEachIndexed { i, b -> if (b.from != null && c >= b.from) idx = i }
        return idx
    }

    // ---------- daylight ----------
    fun daylightIndex(s: Snapshot, g: GlobalCfg, now: Int = nowMinutes()): Int? {
        if (!g.daylight.enabled) return null
        val w = s.weather ?: return null
        val rise = w.sunrise ?: return null
        val set = w.sunset ?: return null
        val morningEnd = rise + g.daylight.morningH * 60
        val eveningEnd = set + g.daylight.eveningH * 60
        return when {
            now < rise -> 0
            now < morningEnd -> 1
            now < set -> 2
            now < eveningEnd -> 3
            else -> 4
        }
    }

    fun daylightSymbol(s: Snapshot, g: GlobalCfg): String? =
        daylightIndex(s, g)?.let { g.daylight.symbols.getOrNull(it) }?.takeIf { it.isNotBlank() }

    // ---------- warnings / rain ----------
    /** Ticked rules that are active now, in list order (top = highest priority). */
    fun activeRules(s: Snapshot, g: GlobalCfg): List<WarnRule> {
        val codes = activeCodes(s, g)
        return g.weather.rules().filter { it.on && it.code in codes }
    }

    /** Rule codes in force now (ticked or not), including CANCEL while the 風球取消 window lasts. */
    fun activeCodes(s: Snapshot, g: GlobalCfg): Set<String> {
        if (!g.weather.enabled) return emptySet()
        val w = s.weather ?: return emptySet()
        val codes = w.warnings.map { Weather.ruleCode(it.code) }.toMutableSet()
        val cancel = w.cancelAt
        if (cancel != null && codes.none { it.startsWith("TC") }) {
            val now = System.currentTimeMillis()
            val until = if (g.weather.cancelHours <= 0) endOfDay(cancel) else cancel + g.weather.cancelHours * 3600_000L
            if (now in cancel until until) codes += "CANCEL"
        }
        return codes
    }

    private fun endOfDay(t: Long): Long = Calendar.getInstance().apply {
        timeInMillis = t; set(Calendar.HOUR_OF_DAY, 23); set(Calendar.MINUTE, 59); set(Calendar.SECOND, 59)
    }.timeInMillis

    /** Weather with only the ticked warnings left (unticked ones are ignored everywhere). */
    fun shownWeather(s: Snapshot, g: GlobalCfg): WeatherNow? {
        val w = s.weather ?: return null
        val on = g.weather.rules().filter { it.on }.map { it.code }.toSet()
        return w.copy(warnings = w.warnings.filter { Weather.ruleCode(it.code) in on })
    }

    fun raining(s: Snapshot, g: GlobalCfg): Boolean =
        g.weather.enabled && g.weather.rainOn && (s.weather?.rainMm ?: 0.0) > 0.0

    fun warningText(s: Snapshot, g: GlobalCfg): String? =
        activeRules(s, g).joinToString(" ") { "(${it.name})" }.ifBlank { null }

    // ---------- symbols ----------
    private fun part(p: SkyPart, s: Snapshot, g: GlobalCfg): String? = when (p) {
        SkyPart.WARNING -> activeRules(s, g).firstOrNull()?.symbol?.takeIf { it.isNotBlank() }
        SkyPart.RAIN -> if (raining(s, g)) g.weather.rainSymbol.takeIf { it.isNotBlank() } else null
        SkyPart.DAYLIGHT -> daylightSymbol(s, g)
    }

    fun skySymbol(s: Snapshot, g: GlobalCfg): String? =
        g.format.sky.firstNotNullOfOrNull { part(it, s, g) }

    fun symbol(kind: SymKind, text: String, s: Snapshot, g: GlobalCfg): String? = when (kind) {
        SymKind.SKY -> skySymbol(s, g)
        SymKind.DAYLIGHT -> daylightSymbol(s, g)
        SymKind.TEMP -> tempBand(s, g)?.let { g.temp.bands.getOrNull(it)?.symbol }
        SymKind.WEATHER -> g.format.sky.filter { it != SkyPart.DAYLIGHT }.firstNotNullOfOrNull { part(it, s, g) }
        SymKind.TEXT -> text
        SymKind.NONE -> null
    }?.takeIf { it.isNotEmpty() }

    /** Prefix for a field; location uses its Wi-Fi text when showing a Wi-Fi name. */
    fun prefix(f: Field, s: Snapshot, g: GlobalCfg): String? {
        val p = g.format.prefix(f)
        val text = if (f == Field.LOCATION && loc(s, g).kind.let { it == LocKind.WIFI || it == LocKind.NEARBY }) p.wifiText else p.text
        return symbol(p.kind, text, s, g)
    }

    fun withPrefix(pre: String?, v: String): String = when {
        pre.isNullOrEmpty() -> v
        pre.endsWith(" ") -> pre + v
        else -> "$pre $v"
    }

    // ---------- the rest ----------
    fun music(s: Snapshot, g: GlobalCfg): String? {
        val m = s.music ?: return null
        return if (g.music.titleOnly || m.artist == null) m.title else "${m.title} – ${m.artist}"
    }

    /** [hoursOnlyFrom] > 0: from that many hours away the minutes are dropped (2 小時 1 分 → 2 小時). */
    fun event(s: Snapshot, hoursOnlyFrom: Int = 0): String? {
        val e = s.event ?: return null
        val now = System.currentTimeMillis()
        if (e.begin <= now) return "進行中 ${e.title}"
        val mins = ((e.begin - now) / 60_000L).toInt().coerceAtLeast(1)
        val rel = if (mins < 60) "$mins 分後" else {
            val h = mins / 60; val m = mins % 60
            if (m == 0 || (hoursOnlyFrom > 0 && h >= hoursOnlyFrom)) "$h 小時後" else "$h 小時 $m 分後"
        }
        return "$rel ${e.title}"
    }

    fun battery(s: Snapshot, g: GlobalCfg): String? {
        val b = s.battery ?: return null
        val num = if (g.battery.percentSign) "${b.level}%" else "${b.level}"
        var out = if (b.charging && g.battery.chargingMark) g.battery.chargingText + num else num
        if (g.battery.showTemp && b.tempC != null) out += g.battery.tempJoin + "%.1f°C".format(b.tempC)
        return out
    }

    /** Field text without its prefix. */
    fun value(f: Field, s: Snapshot, g: GlobalCfg): String? = when (f) {
        Field.TIME -> clock()
        Field.LOCATION -> location(s, g)
        Field.TEMP -> temp(s, g)
        Field.WARNING -> warningText(s, g)
        Field.SKY -> skySymbol(s, g)
        Field.MUSIC -> music(s, g)
        Field.CALENDAR -> event(s, g.calendar.hoursOnlyFrom)
        Field.BATTERY -> battery(s, g)
        Field.LAST_APP -> s.lastApp
    }?.takeIf { it.isNotBlank() }

    /** Field text as it is sent: prefix + value. */
    fun sent(f: Field, s: Snapshot, g: GlobalCfg): String? {
        val v = value(f, s, g) ?: return null
        return if (f == Field.SKY) v else withPrefix(prefix(f, s, g), v)
    }
}

/** Builds the text that gets pasted (spec R-06). */
object Payload {
    /**
     * lead + items joined by the separator. An empty field is skipped together with its
     * separator; no separator next to a line break; empty lines are dropped.
     */
    fun build(s: Snapshot, g: GlobalCfg, fields: Set<Field>): String {
        val lines = mutableListOf<MutableList<String>>(mutableListOf())
        for (item in g.format.items) {
            if (item == FormatCfg.BR) { lines += mutableListOf<String>(); continue }
            val f = Field.entries.firstOrNull { it.name == item } ?: continue
            if (f !in fields || !g.available(f)) continue
            Format.sent(f, s, g)?.let { lines.last() += it }
        }
        val body = lines.filter { it.isNotEmpty() }.joinToString("\n") { it.joinToString(g.format.sep) }
        if (body.isEmpty()) return ""
        return g.format.lead + body
    }
}
