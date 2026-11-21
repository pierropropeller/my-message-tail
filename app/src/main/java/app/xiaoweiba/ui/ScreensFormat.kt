package app.xiaoweiba.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.xiaoweiba.R
import app.xiaoweiba.collect.DataHub
import app.xiaoweiba.collect.Format
import app.xiaoweiba.collect.Payload
import app.xiaoweiba.data.Field
import app.xiaoweiba.data.FormatCfg
import app.xiaoweiba.data.SkyPart
import app.xiaoweiba.data.Store
import app.xiaoweiba.data.SymKind

private const val NL = "↵"

/** Stored text uses "\n"; the input shows it as ↵ so line breaks are visible. */
private fun showNl(s: String) = s.replace("\n", NL)
private fun readNl(s: String) = s.replace(NL, "\n")

@Composable
private fun SymChip(kind: SymKind, text: String, sample: String?) {
    val dynamic = kind != SymKind.TEXT && kind != SymKind.NONE
    val label = when {
        dynamic -> "◐ ${kind.label}"
        kind == SymKind.NONE -> "不加"
        else -> text.trim().ifEmpty { "空白" }
    }
    Box(
        Modifier.heightIn(min = 30.dp).widthIn(min = 36.dp).clip(RoundedCornerShape(8.dp))
            .background(if (dynamic) C.accentBg else C.line)
            .then(if (dynamic) Modifier.border(1.dp, Color(0xFFE8C2AC), RoundedCornerShape(8.dp)) else Modifier)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontSize = if (dynamic) 12.sp else 13.sp, fontWeight = if (dynamic) FontWeight.SemiBold else FontWeight.Normal,
            color = if (dynamic) C.accentInk else if (kind == SymKind.NONE) C.ink3 else C.ink)
    }
    sample.hashCode()
}

private data class Row0(val id: String, val item: String)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FormatScreen() {
    val nav = LocalNav.current
    val state by Store.state.collectAsState()
    val snap by DataHub.snapshot.collectAsState()
    val g = state.global
    val f = g.format
    fun set(fn: (FormatCfg) -> FormatCfg) = Store.global { it.copy(format = fn(it.format)) }
    var lead by remember { mutableStateOf(showNl(f.lead)) }
    var sep by remember { mutableStateOf(f.sep) }
    val preview = previewSnapshot(snap)
    val firstApp = state.apps.firstOrNull()
    Page("發送文字格式", onBack = { nav.pop() }) {
        Section("格式") {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("開頭", fontSize = 13.sp, color = C.ink2)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    XTextField(lead, { v -> lead = v; set { it.copy(lead = readNl(v)) } }, Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.height(40.dp).clip(RoundedCornerShape(10.dp)).border(1.dp, C.border, RoundedCornerShape(10.dp)).background(Color.White)
                        .clickable { lead += NL; set { it.copy(lead = readNl(lead)) } }.padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
                        Text("＋$NL", fontSize = 13.sp, color = C.ink2)
                    }
                }
            }
            Div()
            InputRow("分隔符", sep, { v -> sep = v; set { it.copy(sep = v) } })
        }

        Section("天空 = 依序取第一個有的") {
            ReorderColumn(f.sky, keyOf = { it }, onMove = { list -> set { it.copy(sky = list) } }) { part, handle ->
                val idx = f.sky.indexOf(part) + 1
                Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Grip(handle)
                    Spacer(Modifier.width(6.dp))
                    Box(Modifier.size(22.dp).clip(CircleShape).background(C.line), contentAlignment = Alignment.Center) {
                        Text("$idx", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = C.ink2)
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(part.label, fontSize = 15.sp, color = C.ink, modifier = Modifier.weight(1f))
                    Text(skySample(part, g), fontSize = 14.sp, color = C.ink2, fontFamily = FontFamily.Monospace)
                }
            }
        }

        Section("順序") {
            val rows = run {
                val seen = mutableMapOf<String, Int>()
                f.items.map { item -> val n = (seen[item] ?: 0) + 1; seen[item] = n; Row0("$item#$n", item) }
            }
            ReorderColumn(rows, keyOf = { it.id }, onMove = { list -> set { it.copy(items = list.map { r -> r.item }) } }) { r, handle ->
                val field = Field.entries.firstOrNull { it.name == r.item }
                Row(
                    Modifier.fillMaxWidth().background(if (field == null) Color(0xFFF7F5F0) else Color.Transparent)
                        .padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Grip(handle)
                    Spacer(Modifier.width(6.dp))
                    if (field == null) {
                        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                            Dashed(Modifier.weight(1f)); Text("  換行  ", fontSize = 13.sp, color = C.ink3); Dashed(Modifier.weight(1f))
                        }
                    } else {
                        Row(Modifier.weight(1f).clickable(enabled = field != Field.SKY) { nav.push(Screen.SymPick(field)) }.padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            if (field != Field.SKY) {
                                val p = f.prefix(field)
                                SymChip(p.kind, if (field == Field.LOCATION && p.kind == SymKind.TEXT) "${p.text} ${p.wifiText}" else p.text, null)
                                Spacer(Modifier.width(12.dp))
                            }
                            Text(if (field == Field.SKY) "天空（單獨）" else field.label, fontSize = 15.sp, color = if (g.available(field)) C.ink else C.chipOff)
                        }
                    }
                    IconButton(onClick = {
                        set { c -> c.copy(items = c.items.toMutableList().apply { removeAt(rows.indexOf(r)) }) }
                    }) { Icon(painterResource(R.drawable.ic_close), "移除", tint = C.ink3, modifier = Modifier.size(16.dp)) }
                }
            }
            Div()
            Row(Modifier.fillMaxWidth().clickable { set { it.copy(items = it.items + FormatCfg.BR) } }.padding(horizontal = 16.dp, vertical = 14.dp)) {
                Text("＋ 插入換行", fontSize = 15.sp, color = C.accentInk)
            }
            val missing = Field.entries.filter { it.name !in f.items }
            if (missing.isNotEmpty()) {
                Div()
                FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("加回", fontSize = 13.sp, color = C.ink2, modifier = Modifier.align(Alignment.CenterVertically))
                    missing.forEach { m ->
                        Box(Modifier.height(34.dp).clip(RoundedCornerShape(17.dp)).drawBehind {
                            drawRoundRect(Color(0xFFB9B5AC), cornerRadius = CornerRadius(17.dp.toPx()),
                                style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))))
                        }.clickable { set { it.copy(items = it.items + m.name) } }.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                            Text("＋ " + if (m == Field.SKY) "天空（單獨）" else m.label, fontSize = 14.sp, color = C.accentInk)
                        }
                    }
                }
            }
        }

        Section("預覽（${firstApp?.label ?: "全部欄位"}）") {
            val text = Payload.build(preview, g, firstApp?.sendFields ?: Field.entries.toSet())
            val leadBreaks = text.takeWhile { it == '\n' }.length
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
                repeat(leadBreaks) { Text(NL, fontSize = 12.sp, color = C.ink3) }
                Text(text.drop(leadBreaks).ifEmpty { "—" }, fontSize = 14.sp, color = C.ink, lineHeight = 22.sp)
            }
        }
        Box(Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(16.dp)).border(BorderStroke(1.dp, C.border), RoundedCornerShape(16.dp))
            .clickable {
                val d = FormatCfg()
                lead = showNl(d.lead); sep = d.sep
                set { d }
            }, contentAlignment = Alignment.Center) {
            Text("↺ 重設為預設", fontSize = 15.sp, color = C.accentInk)
        }
    }
}

@Composable
private fun Dashed(modifier: Modifier) {
    Box(modifier.height(2.dp).drawBehind {
        drawLine(Color(0xFFC9C5BC), Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 1.5.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)))
    })
}

/** Symbol each sky part would give (live if active, else its configured symbol). */
private fun skySample(part: SkyPart, g: app.xiaoweiba.data.GlobalCfg): String = when (part) {
    SkyPart.WARNING -> g.weather.rules().firstOrNull { it.on }?.symbol.orEmpty()
    SkyPart.RAIN -> g.weather.rainSymbol
    SkyPart.DAYLIGHT -> g.daylight.symbols.getOrElse(2) { "" }
}

// ---------------- Y4 symbol picker ----------------
@Composable
fun SymPickScreen(field: Field) {
    val nav = LocalNav.current
    val state by Store.state.collectAsState()
    val snap by DataHub.snapshot.collectAsState()
    val g = state.global
    val p = g.format.prefix(field)
    val s = previewSnapshot(snap)
    Page("${field.label}前面加", onBack = { nav.pop() }) {
        Section(null) {
            listOf(SymKind.SKY, SymKind.DAYLIGHT, SymKind.TEMP, SymKind.WEATHER).forEachIndexed { i, k ->
                if (i > 0) Div()
                val sample = Format.symbol(k, "", s, g) ?: when (k) {
                    SymKind.SKY, SymKind.WEATHER -> skySample(SkyPart.WARNING, g)
                    SymKind.DAYLIGHT -> skySample(SkyPart.DAYLIGHT, g)
                    else -> g.temp.bands.getOrNull(2)?.symbol.orEmpty()
                }
                Choice(k.label, sample, p.kind == k) { setPrefix(field) { it.copy(kind = k) } }
            }
            Div()
            Choice("固定文字", null, p.kind == SymKind.TEXT) { setPrefix(field) { it.copy(kind = SymKind.TEXT) } }
            if (p.kind == SymKind.TEXT) {
                if (field == Field.LOCATION) {
                    PrefixInput(field, "地址"); PrefixInput(field, "Wi-Fi", wifi = true)
                } else PrefixInput(field, "文字")
            }
            Div()
            Choice("不加", null, p.kind == SymKind.NONE) { setPrefix(field) { it.copy(kind = SymKind.NONE) } }
        }
    }
}

@Composable
private fun Choice(title: String, sample: String?, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(onClick = onClick).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(20.dp).clip(CircleShape).border(2.dp, if (selected) C.accent else C.border, CircleShape), contentAlignment = Alignment.Center) {
            if (selected) Box(Modifier.size(10.dp).clip(CircleShape).background(C.accent))
        }
        Spacer(Modifier.width(12.dp))
        Text(title, fontSize = 15.sp, color = C.ink, modifier = Modifier.weight(1f))
        sample?.let { Text(it, fontSize = 15.sp, color = C.ink2) }
    }
}
