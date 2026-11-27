package app.xiaoweiba.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.xiaoweiba.R
import app.xiaoweiba.data.ClipCfg
import app.xiaoweiba.data.ClipTab
import app.xiaoweiba.data.Store

private val PLAIN_TILE = Color(0xFFE4DED2)

private fun saveClip(f: (ClipCfg) -> ClipCfg) = Store.global { it.copy(clip = f(it.clip)) }

private fun setColor(texts: Collection<String>, color: Int) = saveClip { c ->
    val m = c.colors.toMutableMap()
    texts.filter { it.isNotBlank() }.forEach { t -> if (color == ClipCfg.PALETTE.first()) m.remove(t) else m[t] = color }
    c.copy(colors = m)
}

@Composable
private fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onOk: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { XTextField(name, { name = it }, Modifier.fillMaxWidth()) },
        confirmButton = { TextButton(onClick = { if (name.isNotBlank()) onOk(name.trim()) }) { Text("好", color = C.accent) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消", color = C.ink2) } },
        containerColor = Color.White,
    )
}

// ---------------- 剪貼板 tab (N2) ----------------
@Composable
fun ClipHome() {
    val nav = LocalNav.current
    val state by Store.state.collectAsState()
    val clip = state.global.clip
    var adding by remember { mutableStateOf(false) }
    if (adding) NameDialog("新增分頁", "", { adding = false }) { n ->
        adding = false
        saveClip { it.copy(tabs = it.tabs + ClipTab(n)) }
        nav.push(Screen.ClipTab(clip.tabs.size))
    }
    Page("剪貼板", onBack = null) {
        Section("分頁") {
            clip.tabs.forEachIndexed { i, t ->
                if (i > 0) Div()
                NavRow(t.name, value = "${t.items.size}") { nav.push(Screen.ClipTab(i)) }
            }
            if (clip.tabs.isNotEmpty()) Div()
            Row(Modifier.fillMaxWidth().clickable { adding = true }.padding(16.dp)) {
                Text("＋ 新增分頁", fontSize = 15.sp, color = C.accentInk, fontWeight = FontWeight.SemiBold)
            }
        }
        Section("長按手勢") {
            Padded {
                Text("拉動距離", fontSize = 15.sp, color = C.ink)
                Segmented(listOf(0 to "短", 1 to "中", 2 to "長"), clip.distance, Modifier.fillMaxWidth(), equal = true) { d ->
                    saveClip { it.copy(distance = d) }
                }
            }
        }
    }
}

@Composable
private fun TabChips(tabs: List<ClipTab>, current: Int, onPick: (Int) -> Unit, onAdd: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEachIndexed { i, t ->
            val on = i == current
            Box(
                Modifier.height(32.dp).clip(RoundedCornerShape(16.dp)).background(if (on) C.ink else C.line)
                    .clickable { onPick(i) }.padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center,
            ) { Text(t.name, fontSize = 13.sp, color = if (on) Color.White else C.ink, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal) }
        }
        Box(Modifier.size(32.dp).clip(CircleShape).background(C.line).clickable(onClick = onAdd), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_plus), contentDescription = "新增分頁", tint = C.ink, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun Palette(onPick: (Int) -> Unit, selected: Int? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ClipCfg.PALETTE.chunked(10).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { c ->
                    val on = selected == c
                    Box(
                        Modifier.weight(1f).aspectRatio(1f).clip(CircleShape)
                            .then(if (on) Modifier.border(BorderStroke(2.dp, C.ink), CircleShape) else Modifier)
                            .padding(if (on) 3.dp else 0.dp).clip(CircleShape)
                            .background(Color(c)).clickable { onPick(c) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SheetCard(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)).background(Color.White)
            .navigationBarsPadding().padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(36.dp, 4.dp).clip(RoundedCornerShape(2.dp)).background(C.border).align(Alignment.CenterHorizontally))
        content()
    }
}

// ---------------- one tab: multi-select, colours (G6) ----------------
@Composable
fun ClipTabScreen(index: Int) {
    val nav = LocalNav.current
    val state by Store.state.collectAsState()
    val clip = state.global.clip
    val tab = clip.tabs.getOrNull(index)
    if (tab == null) { androidx.compose.runtime.LaunchedEffect(Unit) { nav.pop() }; return }
    val sel = remember(index) { mutableStateListOf<Int>() }
    var adding by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    BackHandler(enabled = sel.isNotEmpty()) { sel.clear() }
    if (adding) NameDialog("新增分頁", "", { adding = false }) { n ->
        adding = false
        saveClip { it.copy(tabs = it.tabs + ClipTab(n)) }
        nav.replaceTop(Screen.ClipTab(clip.tabs.size))
    }
    if (renaming) NameDialog("分頁名稱", tab.name, { renaming = false }) { n ->
        renaming = false
        saveClip { c -> c.copy(tabs = c.tabs.mapIndexed { i, t -> if (i == index) t.copy(name = n) else t }) }
    }
    if (deleting) AlertDialog(
        onDismissRequest = { deleting = false },
        title = { Text("刪除「${tab.name}」？") },
        text = { Text("裡面 ${tab.items.size} 個項目會一起刪除。") },
        confirmButton = {
            TextButton(onClick = {
                deleting = false
                nav.pop()
                saveClip { c -> c.copy(tabs = c.tabs.filterIndexed { i, _ -> i != index }, lastTab = 0) }
            }) { Text("刪除", color = C.red) }
        },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text("取消", color = C.ink2) } },
        containerColor = Color.White,
    )

    Column(Modifier.fillMaxSize().background(C.bg).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(start = 4.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (sel.isEmpty()) {
                IconButton(onClick = { nav.pop() }) { Icon(painterResource(R.drawable.ic_back), contentDescription = "返回", tint = C.ink) }
                Text(tab.name, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = C.ink,
                    modifier = Modifier.weight(1f).clickable { renaming = true })
                IconButton(onClick = { nav.push(Screen.ClipBulk(index)) }) { Icon(painterResource(R.drawable.ic_edit), contentDescription = "批量編輯", tint = C.ink) }
                IconButton(onClick = { deleting = true }) { Icon(painterResource(R.drawable.ic_trash), contentDescription = "刪除分頁", tint = C.ink) }
            } else {
                IconButton(onClick = { sel.clear() }) { Icon(painterResource(R.drawable.ic_close), contentDescription = "取消選擇", tint = C.ink) }
                Text("已選 ${sel.size} 個", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = C.ink, modifier = Modifier.weight(1f))
                IconButton(onClick = {
                    val drop = sel.toSet()
                    sel.clear()
                    saveClip { c -> c.copy(tabs = c.tabs.mapIndexed { i, t -> if (i == index) t.copy(items = t.items.filterIndexed { k, _ -> k !in drop }) else t }) }
                }) { Icon(painterResource(R.drawable.ic_trash), contentDescription = "刪除所選", tint = C.red) }
            }
        }
        TabChips(clip.tabs, index, onPick = { if (it != index) nav.replaceTop(Screen.ClipTab(it)) }, onAdd = { adding = true })
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (tab.items.isEmpty()) {
                Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    PrimaryButton("批量新增") { nav.push(Screen.ClipBulk(index)) }
                }
            } else LazyVerticalGrid(
                GridCells.Fixed(4),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                itemsIndexed(tab.items) { i, t ->
                    val color = clip.colorOf(t)
                    val on = i in sel
                    Box(
                        Modifier.height(48.dp).clip(RoundedCornerShape(8.dp))
                            .background(color?.let { Color(it) } ?: PLAIN_TILE)
                            .then(if (on) Modifier.border(BorderStroke(2.dp, C.accent), RoundedCornerShape(8.dp)) else Modifier)
                            .clickable { if (on) sel.remove(i) else sel.add(i) }
                            .padding(horizontal = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(t, fontSize = 13.sp, color = if (color != null) Color.White else C.ink, maxLines = 1,
                            overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                        Box(
                            Modifier.align(Alignment.TopEnd).padding(top = 4.dp).size(18.dp).clip(CircleShape)
                                .then(if (on) Modifier.background(C.accent)
                                else Modifier.border(BorderStroke(1.5.dp, if (color != null) Color.White.copy(alpha = 0.7f) else C.ink.copy(alpha = 0.4f)), CircleShape)),
                            contentAlignment = Alignment.Center,
                        ) { if (on) Icon(painterResource(R.drawable.ic_check), null, tint = Color.White, modifier = Modifier.size(12.dp)) }
                    }
                }
            }
        }
        if (sel.isNotEmpty()) SheetCard {
            Text("背景顏色", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = C.ink)
            val texts = sel.mapNotNull { tab.items.getOrNull(it) }
            val common = texts.map { clip.colorOf(it) ?: ClipCfg.PALETTE.first() }.distinct().singleOrNull()
            Palette(onPick = { setColor(texts, it) }, selected = common)
        }
    }
}

// ---------------- bulk edit / add (G7) ----------------
@Composable
fun ClipBulkScreen(index: Int) {
    val nav = LocalNav.current
    val state by Store.state.collectAsState()
    val clip = state.global.clip
    val tab = clip.tabs.getOrNull(index)
    if (tab == null) { androidx.compose.runtime.LaunchedEffect(Unit) { nav.pop() }; return }
    val original = remember(index) { tab.items.joinToString("\n") }
    var value by remember(index) { mutableStateOf(TextFieldValue(original, TextRange(original.length))) }
    var leaving by remember { mutableStateOf(false) }
    val changed = value.text != original
    fun save() {
        val items = value.text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        saveClip { c -> c.copy(tabs = c.tabs.mapIndexed { i, t -> if (i == index) t.copy(items = items) else t }) }
        nav.pop()
    }
    BackHandler(enabled = changed) { leaving = true }
    if (leaving) AlertDialog(
        onDismissRequest = { leaving = false },
        title = { Text("還沒儲存") },
        confirmButton = { TextButton(onClick = { leaving = false; save() }) { Text("儲存", color = C.accent) } },
        dismissButton = { TextButton(onClick = { leaving = false; nav.pop() }) { Text("不要了", color = C.red) } },
        containerColor = Color.White,
    )

    // Line under the cursor.
    val text = value.text
    val cur = value.selection.start.coerceIn(0, text.length)
    val lineNo = text.substring(0, cur).count { it == '\n' }
    val lineText = text.lines().getOrNull(lineNo)?.trim().orEmpty()

    val colors = clip.colors
    val transform = remember(colors) {
        VisualTransformation { src ->
            val out = buildAnnotatedString {
                append(src.text)
                var start = 0
                src.text.split('\n').forEach { line ->
                    val c = colors[line.trim()]
                    if (c != null && line.isNotEmpty()) addStyle(SpanStyle(background = Color(c), color = Color.White), start, start + line.length)
                    start += line.length + 1
                }
            }
            TransformedText(out, OffsetMapping.Identity)
        }
    }

    Column(Modifier.fillMaxSize().background(C.bg).statusBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().height(56.dp).background(Color.White).padding(start = 4.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { if (changed) leaving = true else nav.pop() }) { Icon(painterResource(R.drawable.ic_back), contentDescription = "返回", tint = C.ink) }
            Text("批量編輯・${tab.name}", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = C.ink, modifier = Modifier.weight(1f),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Box(Modifier.height(36.dp).clip(RoundedCornerShape(18.dp)).background(Color(0xFFE2703A)).clickable { save() }.padding(horizontal = 18.dp),
                contentAlignment = Alignment.Center) { Text("儲存", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(C.line))
        BasicTextField(
            value = value, onValueChange = { value = it },
            textStyle = TextStyle(fontSize = 16.sp, lineHeight = 30.sp, color = C.ink),
            cursorBrush = SolidColor(Color(0xFFE2703A)),
            visualTransformation = transform,
            modifier = Modifier.weight(1f).fillMaxWidth().padding(16.dp)
                .clip(RoundedCornerShape(16.dp)).background(Color.White)
                .border(BorderStroke(1.5.dp, Color(0xFFE2703A)), RoundedCornerShape(16.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp),
        )
        SheetCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("第 ${lineNo + 1} 行", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = C.ink)
                Spacer(Modifier.width(10.dp))
                Text(lineText, fontSize = 15.sp, color = C.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Palette(onPick = { if (lineText.isNotEmpty()) setColor(listOf(lineText), it) },
                selected = if (lineText.isEmpty()) null else colors[lineText] ?: ClipCfg.PALETTE.first())
        }
    }
}
