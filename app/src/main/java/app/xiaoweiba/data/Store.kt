package app.xiaoweiba.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json

/** Single source of truth for all settings. Kept as one JSON blob in SharedPreferences. */
object Store {
    private lateinit var prefs: SharedPreferences
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val _state = MutableStateFlow(AppState())
    val state: StateFlow<AppState> = _state.asStateFlow()
    val current: AppState get() = _state.value

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.getSharedPreferences("state", Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY, null)
        if (raw != null) {
            runCatching { _state.value = json.decodeFromString(AppState.serializer(), Migrate.run(raw)) }
        }
    }

    @Synchronized
    fun update(f: (AppState) -> AppState) {
        val next = f(_state.value)
        if (next == _state.value) return
        _state.value = next
        prefs.edit().putString(KEY, json.encodeToString(AppState.serializer(), next)).apply()
    }

    fun global(f: (GlobalCfg) -> GlobalCfg) = update { it.copy(global = f(it.global)) }

    fun app(pkg: String, f: (TargetApp) -> TargetApp) = update { s ->
        s.copy(apps = s.apps.map { if (it.pkg == pkg) f(it) else it })
    }

    fun addApp(app: TargetApp) = update { s ->
        if (s.apps.any { it.pkg == app.pkg }) s else s.copy(apps = s.apps + app)
    }

    fun removeApp(pkg: String) = update { s -> s.copy(apps = s.apps.filterNot { it.pkg == pkg }) }

    private const val KEY = "json"
}

/** Upgrades settings saved by older versions (v1 = first release) to the current shape. */
object Migrate {
    private val FIELD_MAP = mapOf("WEATHER" to "SKY", "RAIN" to "WARNING", "SUN" to "SKY")

    fun run(raw: String): String {
        val root = runCatching { org.json.JSONObject(raw) }.getOrNull() ?: return raw
        val v = root.optInt("version", 1)
        if (v >= 3) return raw
        if (v < 2) v2(root)
        // v3: status bar 外框 → shadow controls (透明 = no background, no shadow)
        root.optJSONArray("apps")?.let { apps ->
            for (i in 0 until apps.length()) {
                val b = apps.optJSONObject(i)?.optJSONObject("bar") ?: continue
                if (b.optString("outline") == "TRANSPARENT") { b.put("shadow", false); b.put("bgAlpha", 0.0); b.put("outline", "SHADOW") }
            }
        }
        root.put("version", 3)
        return root.toString()
    }

    private fun v2(root: org.json.JSONObject) {
        val g = root.optJSONObject("global") ?: org.json.JSONObject().also { root.put("global", it) }
        // weather split into 氣溫 / 天氣
        g.optJSONObject("weather")?.let { w ->
            val temp = org.json.JSONObject()
            w.optString("url").takeIf { it.isNotBlank() }?.let { temp.put("url", it) }
            if (w.has("fahrenheit")) temp.put("fahrenheit", w.optBoolean("fahrenheit"))
            g.put("temp", temp)
            val nw = org.json.JSONObject()
            if (w.has("enabled")) nw.put("enabled", w.optBoolean("enabled"))
            w.optString("district").takeIf { it.isNotBlank() }?.let { nw.put("district", it) }
            g.put("weather", nw)
        }
        g.remove("template")
        if (g.has("locked")) { val l = g.optBoolean("locked"); g.put("barLocked", l); g.put("buttonLocked", l); g.remove("locked") }
        g.optJSONObject("address")?.let { a -> if (a.optString("separator") == " -") a.put("separator", " - ") }
        fun mapFields(arr: org.json.JSONArray?, addTime: Boolean): org.json.JSONArray? {
            arr ?: return null
            val out = linkedSetOf<String>()
            for (i in 0 until arr.length()) { val n = arr.optString(i); out += FIELD_MAP[n] ?: n }
            if (addTime) out += "TIME"
            return org.json.JSONArray(out.toList())
        }
        root.optJSONArray("apps")?.let { apps ->
            for (i in 0 until apps.length()) {
                val a = apps.optJSONObject(i) ?: continue
                mapFields(a.optJSONArray("sendFields"), true)?.let { a.put("sendFields", it) }
                a.optJSONObject("bar")?.let { b -> mapFields(b.optJSONArray("fields"), false)?.let { b.put("fields", it) } }
            }
        }
    }
}
