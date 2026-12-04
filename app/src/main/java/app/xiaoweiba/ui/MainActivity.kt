package app.xiaoweiba.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import app.xiaoweiba.data.Store
import app.xiaoweiba.service.StatusService

val LocalNav = staticCompositionLocalOf<Nav> { error("no nav") }

class MainActivity : ComponentActivity() {
    private var nav: Nav? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val n = remember {
                Nav(if (Store.current.global.onboarded) Screen.Home else Screen.Onboarding(1)).also {
                    nav = it
                    it.homeTab.intValue = intent?.getIntExtra(EXTRA_TAB, 0) ?: 0
                    if (intent?.getBooleanExtra(EXTRA_PASTE_LOG, false) == true && Store.current.global.onboarded) {
                        it.homeTab.intValue = 2; it.push(Screen.PasteLog)
                    }
                }
            }
            XTheme {
                CompositionLocalProvider(LocalNav provides n) {
                    BackHandler(enabled = n.stack.size > 1) { n.pop() }
                    Router(n.top)
                }
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        val tab = intent.getIntExtra(EXTRA_TAB, -1)
        val n = nav ?: return
        if (tab >= 0 && Store.current.global.onboarded) { n.replaceAll(Screen.Home); n.homeTab.intValue = tab }
        if (intent.getBooleanExtra(EXTRA_PASTE_LOG, false) && Store.current.global.onboarded) {
            n.replaceAll(Screen.Home); n.homeTab.intValue = 2; n.push(Screen.PasteLog)
        }
    }

    companion object { const val EXTRA_TAB = "tab"; const val EXTRA_PASTE_LOG = "paste_log" }

    override fun onResume() {
        super.onResume()
        nav?.let { it.resumeTick.intValue++ }
        app.xiaoweiba.service.Wake.enter(this)
    }
}

@Composable
fun Router(s: Screen) {
    when (s) {
        is Screen.Onboarding -> OnboardingScreen(s.step)
        Screen.Home -> HomeScreen()
        is Screen.PickApp -> PickAppScreen(s.forWhat)
        is Screen.AppConfig -> AppConfigScreen(s.pkg)
        is Screen.HealthProxy -> HealthProxyScreen(s.pkg)
        is Screen.HealthClaude -> HealthClaudeScreen(s.pkg)
        is Screen.DisplayPage -> DisplayPageScreen(s.pkg)
        is Screen.BarCustom -> BarCustomScreen(s.pkg)
        is Screen.ButtonCustom -> ButtonCustomScreen(s.pkg)
        is Screen.Crop -> CropScreen(s.pkg, s.forWhat, s.uri)
        Screen.DataSources -> DataSourcesScreen()
        Screen.DsAddress -> DsAddressScreen()
        Screen.DsDaylight -> DsDaylightScreen()
        Screen.DsTemp -> DsTempScreen()
        Screen.DsWeather -> DsWeatherScreen()
        Screen.WifiMap -> WifiMapScreen()
        is Screen.WifiPick -> WifiPickScreen(s.group)
        is Screen.SymPick -> SymPickScreen(s.field)
        Screen.DsCalendar -> DsCalendarScreen()
        Screen.DsMusic -> DsMusicScreen()
        Screen.DsBattery -> DsBatteryScreen()
        Screen.DsLastApp -> DsLastAppScreen()
        Screen.Routine -> RoutineScreen()
        Screen.PasteLog -> PasteLogScreen()
        Screen.WeatherNotify -> WeatherNotifyScreen()
        is Screen.ProxyAuto -> ProxyAutoScreen(s.pkg)
        is Screen.Tts -> TtsScreen(s.pkg)
        is Screen.ClipTab -> ClipTabScreen(s.index)
        is Screen.ClipBulk -> ClipBulkScreen(s.index)
        Screen.Format -> FormatScreen()
        Screen.Permissions -> PermissionsScreen()
    }
}
