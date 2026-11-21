package app.xiaoweiba.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.net.wifi.WifiManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.xiaoweiba.R
import app.xiaoweiba.collect.DataHub
import app.xiaoweiba.data.Store
import app.xiaoweiba.data.WifiGroup
import kotlinx.coroutines.delay

private fun setGroups(fn: (List<WifiGroup>) -> List<WifiGroup>) =
    Store.global { it.copy(address = it.address.copy(wifiGroups = fn(it.address.wifiGroups))) }

// ---------------- S1c Wi-Fi name mapping ----------------
@Composable
fun WifiMapScreen() {
    val nav = LocalNav.current
    val state by Store.state.collectAsState()
    val a = state.global.address
    var fixed by remember { mutableStateOf(a.wifiFallback) }
    Page("Wi-Fi 名稱對應", onBack = { nav.pop() }) {
        a.wifiGroups.forEachIndexed { gi, group ->
            key(gi, a.wifiGroups.size) {
                Section(null) {
                    var name by remember { mutableStateOf(group.name) }
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("顯示成", fontSize = 13.sp, color = C.ink2)
                        Spacer(Modifier.width(10.dp))
                        XTextField(name, { v -> name = v; setGroups { l -> l.mapIndexed { i, x -> if (i == gi) x.copy(name = v) else x } } }, Modifier.weight(1f))
                        IconButton(onClick = { setGroups { l -> l.filterIndexed { i, _ -> i != gi } } }) {
                            Icon(painterResource(R.drawable.ic_close), "刪除這組", tint = C.ink3, modifier = Modifier.size(18.dp))
                        }
                    }
                    group.ssids.forEach { ssid ->
                        Div()
                        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(ssid, fontSize = 15.sp, color = C.ink, modifier = Modifier.weight(1f))
                            IconButton(onClick = { setGroups { l -> l.mapIndexed { i, x -> if (i == gi) x.copy(ssids = x.ssids - ssid) else x } } }) {
                                Icon(painterResource(R.drawable.ic_close), "移除", tint = C.ink3, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                    Div()
                    Row(Modifier.fillMaxWidth().clickable { nav.push(Screen.WifiPick(gi)) }.padding(16.dp)) {
                        Text("＋ Wi-Fi", fontSize = 15.sp, color = C.accentInk)
                    }
                }
            }
        }
        Section(null) {
            Row(Modifier.fillMaxWidth().clickable { setGroups { it + WifiGroup("") } }.padding(16.dp)) {
                Text("＋ 新增一組", fontSize = 15.sp, color = C.accentInk)
            }
        }
        Section("沒對應到的 Wi-Fi") {
            LabeledRow("顯示") {
                Segmented(listOf(true to "Wi-Fi 名稱", false to "固定文字"), a.wifiShowSsid) { v -> Store.global { it.copy(address = it.address.copy(wifiShowSsid = v)) } }
            }
            if (!a.wifiShowSsid) {
                Div()
                InputRow("固定文字", fixed, { v -> fixed = v; Store.global { it.copy(address = it.address.copy(wifiFallback = v)) } })
            }
        }
    }
}

@SuppressLint("MissingPermission")
@Suppress("DEPRECATION")
private fun nearby(ctx: Context): List<String> {
    val wm = ctx.applicationContext.getSystemService(WifiManager::class.java) ?: return emptyList()
    return runCatching { wm.scanResults.mapNotNull { it.SSID?.takeIf { s -> s.isNotBlank() } }.distinct() }.getOrDefault(emptyList())
}

// ---------------- S1d add Wi-Fi ----------------
@Composable
fun WifiPickScreen(group: Int) {
    val nav = LocalNav.current
    val ctx = LocalContext.current
    val tick by nav.resumeTick
    var r by remember { mutableStateOf(0) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r++ }
    val state by Store.state.collectAsState()
    val snap by DataHub.snapshot.collectAsState()
    val g = state.global.address.wifiGroups.getOrNull(group) ?: return
    val others = state.global.address.wifiGroups.filterIndexed { i, _ -> i != group }
    val picked = remember { mutableStateListOf<String>().apply { addAll(g.ssids) } }
    var scan by remember { mutableStateOf(emptyList<String>()) }
    var manual by remember { mutableStateOf("") }
    LaunchedEffect(tick, r) {
        @Suppress("DEPRECATION")
        runCatching { ctx.applicationContext.getSystemService(WifiManager::class.java)?.startScan() }
        repeat(3) { scan = nearby(ctx); delay(2500) }
    }
    val current = snap.ssid
    Page("加 Wi-Fi 到 ${g.name.ifBlank { "這組" }}", onBack = { nav.pop() }) {
        NeedPermission("需要精確位置權限才看得到 Wi-Fi 名稱", remember(tick, r) { ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED }) {
            launcher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
        @Composable
        fun row(ssid: String) {
            val inOther = others.firstOrNull { ssid in it.ssids }
            val note = when {
                ssid in g.ssids -> "已在 ${g.name.ifBlank { "這組" }}"
                inOther != null -> "在 ${inOther.name}"
                else -> null
            }
            Row(Modifier.fillMaxWidth().clickable { if (ssid in picked) picked.remove(ssid) else picked.add(ssid) }.padding(start = 4.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(ssid in picked, { v -> if (v) picked.add(ssid) else picked.remove(ssid) }, colors = CheckboxDefaults.colors(checkedColor = C.accent))
                Text(ssid, fontSize = 15.sp, color = C.ink, modifier = Modifier.weight(1f))
                note?.let { Text(it, fontSize = 13.sp, color = C.ink3) }
            }
        }
        if (current != null) Section("目前連接") { row(current) }
        val near = (scan + picked).distinct().filter { it != current }
        Section("附近") {
            if (near.isEmpty()) ResultLine("掃描中…")
            near.forEachIndexed { i, s -> if (i > 0) Div(); row(s) }
        }
        Section("手動輸入") {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                XTextField(manual, { manual = it }, Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                SecondaryButton("加") { manual.trim().takeIf { it.isNotEmpty() }?.let { if (it !in picked) picked.add(it) }; manual = "" }
            }
        }
        PrimaryButton("加入") {
            setGroups { l -> l.mapIndexed { i, x -> if (i == group) x.copy(ssids = picked.toList()) else x.copy(ssids = x.ssids - picked.toSet()) } }
            nav.pop()
        }
    }
}
