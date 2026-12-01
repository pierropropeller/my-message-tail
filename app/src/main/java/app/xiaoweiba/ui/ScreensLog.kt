package app.xiaoweiba.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.xiaoweiba.data.PasteEntry
import app.xiaoweiba.data.PasteLog
import app.xiaoweiba.data.Store
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun PasteEntry.asText(): String {
    val app = Store.current.app(pkg)?.label ?: pkg
    val time = SimpleDateFormat("MM-dd HH:mm:ss", Locale.US).format(Date(at))
    return "$time  $app  $from  ${if (ok) "✓ 成功" else "✗ 失敗"}\n" + steps.joinToString("\n") { "  · $it" }
}

// ---------------- 貼上紀錄 ----------------
@Composable
fun PasteLogScreen() {
    val nav = LocalNav.current
    val ctx = LocalContext.current
    val list by PasteLog.entries.collectAsState()
    Page("貼上紀錄", onBack = { nav.pop() }) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SecondaryButton("複製全部") {
                ctx.getSystemService(ClipboardManager::class.java)
                    ?.setPrimaryClip(ClipData.newPlainText("Autosign log", list.joinToString("\n\n") { it.asText() }))
                Toast.makeText(ctx, "已複製", Toast.LENGTH_SHORT).show()
            }
            SecondaryButton("清除") { PasteLog.clear() }
        }
        if (list.isEmpty()) Section(null) { ResultLine("還沒有紀錄") }
        list.forEach { e ->
            Section(null) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(SimpleDateFormat("MM-dd HH:mm:ss", Locale.US).format(Date(e.at)), fontSize = 13.sp, fontFamily = FontFamily.Monospace, color = C.ink2)
                        Text("  ${Store.current.app(e.pkg)?.label ?: e.pkg} · ${e.from}", fontSize = 14.sp, color = C.ink, modifier = Modifier.weight(1f))
                        Text(if (e.ok) "成功" else "失敗", fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                            color = if (e.ok) Color(0xFF2E9A4B) else Color(0xFFC8352B))
                    }
                    e.steps.forEach { s -> Text("· $s", fontSize = 13.sp, color = C.ink2, lineHeight = 18.sp) }
                }
            }
        }
    }
}
