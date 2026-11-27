package app.xiaoweiba.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.zIndex
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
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
        containerColor = C.card,
    )
}

// ---------------- 剪貼板 tab (N2) ----------------
@Composable
fun ClipHome() {
    val nav = LocalNav.current
    val state by Store.state.collectAsState()
    val clip = state.global.clip
    var adding by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<Int?>(null) }
    if (adding) NameDialog("新增分頁", "", { adding = false }) { n ->
        adding = false
        saveClip { it.copy(tabs = it.tabs + ClipTab(n)) }
        nav.push(Screen.ClipTab(clip.tabs.size))
    }
    renaming?.let { r ->
        NameDialog("分頁名稱", clip.tabs.getOrNull(r)?.name.orEmpty(), { renaming = null }) { n ->
            renaming = null
            saveClip { c -> c.copy(tabs = c.tabs.mapIndexed { i, t -> if (i == r) t.copy(name = n) else t }) }
        }
    }
    Page("剪貼板", onBack = null) {
        Section("分頁") {
            ReorderColumn(
                clip.tabs.mapIndexed { i, t -> i to t }, keyOf = { it.first },
                onMove = { list -> saveClip { c -> c.copy(tabs = list.map { it.second }, lastTab = 0) } },
            ) { (i, t), handle ->
                Row(Modifier.fillMaxWidth().clickable { nav.push(Screen.ClipTab(i)) }.padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Grip(handle)
                    Spacer(Modifier.width(8.dp))
                    Text(t.name, fontSize = 15.sp, color = C.ink, modifier = Modifier.weight(1f))
                    Text("${t.items.size}", fontSize = 14.sp, color = C.ink2)
                    IconButton(onClick = { renaming = i }) { Icon(painterResource(R.drawable.ic_edit), contentDescription = "改名", tint = C.ink3, modifier = Modifier.size(20.dp)) }
                }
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
            ) { Text(t.name, fontSize = 13.sp, color = if (on) C.bg else C.ink, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal) }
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
        Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)).background(C.card)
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
    if (tab == null) { LaunchedEffect(Unit) { nav.pop() }; return }

    // Items with ids that stay put while dragging (the same text can appear twice).
    var nextId by remember(index) { mutableLongStateOf(0L) }
    fun withIds(list: List<String>) = list.map { (nextId++) to it }
    var local by remember(index) { mutableStateOf(withIds(tab.items)) }
    val sel = remember(index) { mutableStateListOf<Long>() }
    var dragId by remember { mutableStateOf<Long?>(null) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }
    // Outside change (bulk edit, delete): reload.
    if (dragId == null && local.map { it.second } != tab.items) { local = withIds(tab.items); sel.clear() }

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
        containerColor = C.card,
    )

    fun commit() = saveClip { c -> c.copy(tabs = c.tabs.mapIndexed { i, t -> if (i == index) t.copy(items = local.map { it.second }) else t }) }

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
                    local = local.filterNot { it.first in drop }
                    commit()
                }) { Icon(painterResource(R.drawable.ic_trash), contentDescription = "刪除所選", tint = C.red) }
            }
        }
        TabChips(clip.tabs, index, onPick = { if (it != index) nav.replaceTop(Screen.ClipTab(it)) }, onAdd = { adding = true })
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (local.isEmpty()) {
                Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    PrimaryButton("批量新增") { nav.push(Screen.ClipBulk(index)) }
                }
            } else {
                val grid = rememberLazyGridState()
                val scope = rememberCoroutineScope()
                val haptic = LocalHapticFeedback.current
                val edge = with(LocalDensity.current) { 64.dp.toPx() }
                var pointerY by remember { mutableStateOf(0f) }
                var autoJob by remember { mutableStateOf<Job?>(null) }

                fun swapIfOver() {
                    val id = dragId ?: return
                    val infos = grid.layoutInfo.visibleItemsInfo
                    val cur = infos.firstOrNull { it.key == id } ?: return
                    val c = Offset(cur.offset.x + cur.size.width / 2f + dragOffset.x, cur.offset.y + cur.size.height / 2f + dragOffset.y)
                    val target = infos.firstOrNull {
                        it.key != id && c.x >= it.offset.x && c.x <= it.offset.x + it.size.width &&
                            c.y >= it.offset.y && c.y <= it.offset.y + it.size.height
                    } ?: return
                    val from = local.indexOfFirst { it.first == id }
                    val to = local.indexOfFirst { it.first == target.key }
                    if (from < 0 || to < 0) return
                    local = local.toMutableList().apply { add(to, removeAt(from)) }
                    dragOffset += Offset((cur.offset.x - target.offset.x).toFloat(), (cur.offset.y - target.offset.y).toFloat())
                }

                LazyVerticalGrid(
                    GridCells.Fixed(4),
                    state = grid,
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxSize().pointerInput(index) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { p ->
                                val hit = grid.layoutInfo.visibleItemsInfo.firstOrNull {
                                    p.x >= it.offset.x && p.x <= it.offset.x + it.size.width && p.y >= it.offset.y && p.y <= it.offset.y + it.size.height
                                } ?: return@detectDragGesturesAfterLongPress
                                dragId = hit.key as? Long
                                dragOffset = Offset.Zero
                                pointerY = p.y
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                // Near the top / bottom edge: keep scrolling while held there.
                                autoJob = scope.launch {
                                    while (isActive) {
                                        val h = grid.layoutInfo.viewportSize.height
                                        val step = when {
                                            pointerY < edge -> -((edge - pointerY) / edge) * 24f
                                            pointerY > h - edge -> ((pointerY - (h - edge)) / edge) * 24f
                                            else -> 0f
                                        }
                                        if (step != 0f) {
                                            val used = grid.scrollBy(step)
                                            dragOffset += Offset(0f, used)
                                            swapIfOver()
                                        }
                                        delay(16)
                                    }
                                }
                            },
                            onDrag = { change, amount ->
                                if (dragId == null) return@detectDragGesturesAfterLongPress
                                change.consume()
                                dragOffset += amount
                                pointerY = change.position.y
                                swapIfOver()
                            },
                            onDragEnd = { autoJob?.cancel(); if (dragId != null) { dragId = null; dragOffset = Offset.Zero; commit() } },
                            onDragCancel = { autoJob?.cancel(); if (dragId != null) { dragId = null; dragOffset = Offset.Zero; commit() } },
                        )
                    },
                ) {
                    itemsIndexed(local, key = { _, it -> it.first }) { _, (id, t) ->
                        val color = clip.colorOf(t)
                        val on = id in sel
                        val dragging = id == dragId
                        Box(
                            (if (dragging) Modifier.zIndex(1f).graphicsLayer {
                                translationX = dragOffset.x; translationY = dragOffset.y
                                scaleX = 1.08f; scaleY = 1.08f; shadowElevation = 12f
                            } else Modifier.animateItem())
                                .height(48.dp).clip(RoundedCornerShape(8.dp))
                                .background(color?.let { Color(it) } ?: C.plainTile)
                                .then(if (on) Modifier.border(BorderStroke(2.dp, C.accent), RoundedCornerShape(8.dp)) else Modifier)
                                .clickable { if (on) sel.remove(id) else sel.add(id) }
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
        }
        if (sel.isNotEmpty()) SheetCard {
            Text("背景顏色", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = C.ink)
            val texts = local.filter { it.first in sel }.map { it.second }
            val common = texts.map { clip.colorOf(it) ?: ClipCfg.PALETTE.first() }.distinct().singleOrNull()
            Palette(onPick = { setColor(texts, it) }, selected = common)
        }
    }
}

// ---------------- bulk edit / add (G7) ----------------
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun ClipBulkScreen(index: Int) {
    val nav = LocalNav.current
    val state by Store.state.collectAsState()
    val clip = state.global.clip
    val tab = clip.tabs.getOrNull(index)
    if (tab == null) { LaunchedEffect(Unit) { nav.pop() }; return }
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
        containerColor = C.card,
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

    // The page scrolls as a whole; keep the cursor's line in view (above the keyboard).
    val scroll = rememberScrollState()
    val bring = remember { BringIntoViewRequester() }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val density = LocalDensity.current
    val imeOpen = WindowInsets.ime.getBottom(density) > 0
    val imeBottom = WindowInsets.ime.getBottom(density)
    LaunchedEffect(value.selection, value.text, imeBottom) {
        val l = layout ?: return@LaunchedEffect
        val r = l.getCursorRect(value.selection.end.coerceIn(0, value.text.length))
        val pad = with(density) { 40.dp.toPx() }
        bring.bringIntoView(Rect(r.left, r.top - pad, r.right, r.bottom + pad))
    }

    Column(Modifier.fillMaxSize().background(C.bg).statusBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().height(56.dp).background(C.card).padding(start = 4.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { if (changed) leaving = true else nav.pop() }) { Icon(painterResource(R.drawable.ic_back), contentDescription = "返回", tint = C.ink) }
            Text("批量編輯・${tab.name}", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = C.ink, modifier = Modifier.weight(1f),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Box(Modifier.height(36.dp).clip(RoundedCornerShape(18.dp)).background(Color(0xFFE2703A)).clickable { save() }.padding(horizontal = 18.dp),
                contentAlignment = Alignment.Center) { Text("儲存", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(C.line))
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(16.dp)) {
            Box(
                Modifier.fillMaxWidth().heightIn(min = 240.dp).clip(RoundedCornerShape(16.dp)).background(C.card)
                    .border(BorderStroke(1.5.dp, Color(0xFFE2703A)), RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                BasicTextField(
                    value = value, onValueChange = { value = it },
                    textStyle = TextStyle(fontSize = 16.sp, lineHeight = 30.sp, color = C.ink),
                    cursorBrush = SolidColor(Color(0xFFE2703A)),
                    visualTransformation = transform,
                    onTextLayout = { layout = it },
                    modifier = Modifier.fillMaxWidth().bringIntoViewRequester(bring),
                )
            }
        }
        SheetCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("第 ${lineNo + 1} 行", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = C.ink)
                Spacer(Modifier.width(10.dp))
                Text(lineText, fontSize = 15.sp, color = C.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val pick: (Int) -> Unit = { if (lineText.isNotEmpty()) setColor(listOf(lineText), it) }
            val selected = if (lineText.isEmpty()) null else colors[lineText] ?: ClipCfg.PALETTE.first()
            if (imeOpen) {
                // Keyboard up: one scrolling row so the text keeps its room.
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ClipCfg.PALETTE.forEach { c ->
                        Box(Modifier.size(32.dp).clip(CircleShape)
                            .then(if (selected == c) Modifier.border(BorderStroke(2.dp, C.ink), CircleShape).padding(3.dp).clip(CircleShape) else Modifier)
                            .background(Color(c)).clickable { pick(c) })
                    }
                }
            } else Palette(onPick = pick, selected = selected)
        }
    }
}
