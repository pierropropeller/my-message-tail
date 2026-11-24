package app.xiaoweiba.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import kotlinx.serialization.json.Json
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 匯出全部 / 匯入全部: every setting in one JSON file (images inlined, proxy URL in plain text). */
object Backup {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun fileName(): String = "Autosign-" + SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) + ".json"

    fun export(ctx: Context, uri: Uri) {
        val state = Store.current
        val images = JSONObject()
        state.apps.forEach { a ->
            listOfNotNull(a.button.imagePath, a.button.customIconPath).forEach { p ->
                val f = File(p)
                if (f.isFile) images.put(f.name, Base64.encodeToString(f.readBytes(), Base64.NO_WRAP))
            }
        }
        val root = JSONObject()
            .put("app", "Autosign")
            .put("exportedAt", SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date()))
            .put("state", JSONObject(json.encodeToString(AppState.serializer(), state)))
            .put("proxy", SecureStore.loadProxy(ctx) ?: JSONObject.NULL)
            .put("images", images)
        ctx.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(root.toString(2).toByteArray()) }
    }

    class Picked(val uri: Uri, val name: String, val exportedAt: String?, val raw: JSONObject)

    /** Reads a backup file; null if it isn't one. */
    fun read(ctx: Context, uri: Uri): Picked? = runCatching {
        val text = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) }
        val root = JSONObject(text)
        if (!root.has("state")) return null
        val name = ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: uri.lastPathSegment ?: "備份檔"
        Picked(uri, name, root.optString("exportedAt").takeIf { it.isNotBlank() }, root)
    }.getOrNull()

    /** Overwrites everything with the backup. */
    fun import(ctx: Context, p: Picked): Boolean = runCatching {
        val dir = File(ctx.filesDir, "images").apply { mkdirs() }
        p.raw.optJSONObject("images")?.let { imgs ->
            imgs.keys().forEach { name ->
                File(dir, File(name).name).writeBytes(Base64.decode(imgs.getString(name), Base64.NO_WRAP))
            }
        }
        fun relocate(path: String?): String? = path?.let { File(dir, File(it).name).takeIf { f -> f.isFile }?.absolutePath }
        val parsed = json.decodeFromString(AppState.serializer(), Migrate.run(p.raw.getJSONObject("state").toString()))
        val fixed = parsed.copy(apps = parsed.apps.map { a ->
            a.copy(button = a.button.copy(imagePath = relocate(a.button.imagePath), customIconPath = relocate(a.button.customIconPath)))
        })
        Store.update { fixed }
        val proxy = p.raw.opt("proxy")
        SecureStore.saveProxy(ctx, if (proxy is String) proxy else null)
        true
    }.getOrDefault(false)
}
