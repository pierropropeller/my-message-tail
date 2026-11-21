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
            runCatching { _state.value = json.decodeFromString(AppState.serializer(), raw) }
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
