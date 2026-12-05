package app.xiaoweiba.a11y

import android.content.Context
import android.provider.Settings
import android.text.TextUtils
import kotlinx.coroutines.flow.MutableStateFlow

/** What the accessibility service currently sees. Read by overlays and the settings UI. */
object A11yState {
    val connected = MutableStateFlow(false)
    /** Target app package currently in the foreground, or null. */
    val foreground = MutableStateFlow<String?>(null)
    /** Display-mode condition satisfied for [foreground] (e.g. conversation page detected). */
    val pageOk = MutableStateFlow(false)
    /** True when the conversation labels are on screen (independent of display mode). */
    val conversation = MutableStateFlow(false)
    val imeHeight = MutableStateFlow(0)
    /** Any app in the foreground (not only targets). */
    val anyForeground = MutableStateFlow<String?>(null)
    /** Package being set up with the detect-test flow (C1d), or null. */
    val detectPkg = MutableStateFlow<String?>(null)
    /** When set, the detect panel picks one label for this 自動連 VPN slot instead of the send key. */
    val detectSlot = MutableStateFlow<String?>(null)
    /** Bumped on every content change in a target app (自動朗讀 waits on it instead of blind polling). */
    val contentTick = MutableStateFlow(0L)

    @Volatile var service: AutoSendService? = null

    fun isEnabledInSettings(context: Context): Boolean {
        val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(enabled)
        val me = context.packageName + "/"
        for (s in splitter) if (s.startsWith(me)) return true
        return false
    }
}
