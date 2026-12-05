package app.xiaoweiba.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** One paste attempt: where, how it ended, and each step tried (to see why 貼不上). */
@Serializable
data class PasteEntry(val at: Long, val pkg: String, val from: String, val ok: Boolean, val steps: List<String>)

/** Last [MAX] paste attempts, kept on the phone only. */
object PasteLog {
    private const val MAX = 40
    private lateinit var prefs: SharedPreferences
    private val json = Json { ignoreUnknownKeys = true }
    private val _entries = MutableStateFlow<List<PasteEntry>>(emptyList())
    val entries: StateFlow<List<PasteEntry>> = _entries.asStateFlow()

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.getSharedPreferences("paste_log", Context.MODE_PRIVATE)
        prefs.getString("e", null)?.let { raw ->
            runCatching { _entries.value = json.decodeFromString(ListSerializer(PasteEntry.serializer()), raw) }
        }
    }

    @Synchronized
    fun add(e: PasteEntry) {
        val next = (listOf(e) + _entries.value).take(MAX)
        _entries.value = next
        if (::prefs.isInitialized) prefs.edit().putString("e", json.encodeToString(ListSerializer(PasteEntry.serializer()), next)).apply()
    }

    @Synchronized
    fun clear() {
        _entries.value = emptyList()
        if (::prefs.isInitialized) prefs.edit().remove("e").apply()
    }

    /** Step recorder used while pasting. */
    class Trace(private val pkg: String, private val from: String) {
        val steps = mutableListOf<String>()
        operator fun plusAssign(s: String) { steps += s }
        fun done(ok: Boolean): Boolean { add(PasteEntry(System.currentTimeMillis(), pkg, from, ok, steps.toList())); return ok }
    }
}
