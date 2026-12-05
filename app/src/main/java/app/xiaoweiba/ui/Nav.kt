package app.xiaoweiba.ui

import android.net.Uri
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableIntStateOf

enum class PickFor { TARGET, MUSIC, LAST_APP_EXCLUDE, MOCK_APP, PROXY_APP }
enum class CropFor { BUTTON_BG, BUTTON_ICON }

sealed class Screen {
    data class Onboarding(val step: Int) : Screen()
    data object Home : Screen()
    data class PickApp(val forWhat: PickFor) : Screen()
    data class AppConfig(val pkg: String) : Screen()
    data class HealthProxy(val pkg: String) : Screen()
    data class HealthClaude(val pkg: String) : Screen()
    data class DisplayPage(val pkg: String) : Screen()
    data class BarCustom(val pkg: String) : Screen()
    data class ButtonCustom(val pkg: String) : Screen()
    data class Crop(val pkg: String, val forWhat: CropFor, val uri: Uri) : Screen()
    data object DataSources : Screen()
    data object DsAddress : Screen()
    data object DsDaylight : Screen()
    data object DsTemp : Screen()
    data object DsWeather : Screen()
    data object WifiMap : Screen()
    data class WifiPick(val group: Int) : Screen()
    data class SymPick(val field: app.xiaoweiba.data.Field) : Screen()
    data object DsCalendar : Screen()
    data object DsMusic : Screen()
    data object DsBattery : Screen()
    data object DsLastApp : Screen()
    data object Format : Screen()
    data object Permissions : Screen()
    data object Routine : Screen()
    data object PasteLog : Screen()
    data object WeatherNotify : Screen()
    data class ProxyAuto(val pkg: String) : Screen()
    data class Tts(val pkg: String) : Screen()
    data class ClipTab(val index: Int) : Screen()
    data class ClipBulk(val index: Int) : Screen()
}

class Nav(start: Screen) {
    val stack = mutableStateListOf(start)
    /** Bumped on every Activity resume so permission states get re-read. */
    val resumeTick = mutableIntStateOf(0)
    /** Bottom navigation on the home screen: 0 App, 1 剪貼板, 2 設定. */
    val homeTab = mutableIntStateOf(0)
    val top: Screen get() = stack.last()
    fun push(s: Screen) { stack.add(s) }
    fun pop(): Boolean { if (stack.size <= 1) return false; stack.removeAt(stack.lastIndex); return true }
    fun replaceAll(s: Screen) { stack.clear(); stack.add(s) }
    fun replaceTop(s: Screen) { stack[stack.lastIndex] = s }
}
