package app.xiaoweiba.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.xiaoweiba.R
import app.xiaoweiba.data.Store
import androidx.compose.runtime.collectAsState

/** App theme: light (beige) or dark. Read through [C], so screens recolour when it flips. */
object ThemeState { val dark = androidx.compose.runtime.mutableStateOf(false) }

object C {
    private val d get() = ThemeState.dark.value
    val bg get() = if (d) Color(0xFF151514) else Color(0xFFF4F2EE)
    val card get() = if (d) Color(0xFF242422) else Color.White
    val line get() = if (d) Color(0xFF34332F) else Color(0xFFEEECE6)
    val border get() = if (d) Color(0xFF4A4843) else Color(0xFFD8D4CB)
    val ink get() = if (d) Color(0xFFEDEBE6) else Color(0xFF1B1B1A)
    val ink2 get() = if (d) Color(0xFFB4B0A8) else Color(0xFF5E5B55)
    val ink3 get() = if (d) Color(0xFF8C887F) else Color(0xFF8C887F)
    val accent get() = if (d) Color(0xFFE2703A) else Color(0xFFC65A26)
    val accentBg get() = if (d) Color(0xFF3D2618) else Color(0xFFFBEEE6)
    val accentInk get() = if (d) Color(0xFFF2A57A) else Color(0xFF8A3E15)
    val red get() = if (d) Color(0xFFE5574C) else Color(0xFFC8352B)
    val redBg get() = if (d) Color(0xFF3D1E1B) else Color(0xFFFDECEA)
    val green get() = if (d) Color(0xFF4CBB6A) else Color(0xFF2E9A4B)
    val greenInk get() = if (d) Color(0xFF7DD495) else Color(0xFF1E6B34)
    val orange = Color(0xFFE08A1E)
    val chipOff get() = if (d) Color(0xFF6B6862) else Color(0xFFA9A59C)
    /** Clipboard tile without a colour. */
    val plainTile get() = if (d) Color(0xFF3C4043) else Color(0xFFE4DED2)
}

@Composable
fun XTheme(content: @Composable () -> Unit) {
    val mode = Store.state.collectAsState().value.global.appTheme
    val dark = when (mode) {
        app.xiaoweiba.data.BarTheme.DARK -> true
        app.xiaoweiba.data.BarTheme.LIGHT -> false
        app.xiaoweiba.data.BarTheme.SYSTEM -> androidx.compose.foundation.isSystemInDarkTheme()
    }
    ThemeState.dark.value = dark
    val view = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.LaunchedEffect(dark) {
        val w = (view.context as? android.app.Activity)?.window ?: return@LaunchedEffect
        androidx.core.view.WindowCompat.getInsetsController(w, view).apply {
            isAppearanceLightStatusBars = !dark; isAppearanceLightNavigationBars = !dark
        }
    }
    MaterialTheme(
        colorScheme = if (dark) androidx.compose.material3.darkColorScheme(primary = C.accent, background = C.bg, surface = C.card, onSurface = C.ink)
        else lightColorScheme(primary = C.accent, background = C.bg, surface = C.card, onSurface = C.ink),
        content = content,
    )
}

/** Standard page: back + title row, optional fixed header (live preview), scrolling body. */
@Composable
fun Page(
    title: String,
    onBack: (() -> Unit)?,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    header: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize().background(C.bg).statusBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) {
                IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_back), contentDescription = "返回", tint = C.ink) }
            } else Spacer(Modifier.width(12.dp))
            leading?.let { it(); Spacer(Modifier.width(8.dp)) }
            Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = C.ink)
            subtitle?.let { Spacer(Modifier.width(8.dp)); Text(it, fontSize = 13.sp, color = C.ink2) }
        }
        header?.let { Box(Modifier.fillMaxWidth().background(C.bg).padding(horizontal = 16.dp)) { it() } }
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Spacer(Modifier.height(4.dp))
            content()
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
fun Section(title: String?, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        title?.let { Text(it, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = C.ink2, modifier = Modifier.padding(horizontal = 4.dp)) }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(C.card), content = content)
    }
}

@Composable
fun Div() = Box(Modifier.fillMaxWidth().height(1.dp).background(C.line))

@Composable
fun Padded(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)

@Composable
fun NavRow(
    title: String,
    value: String? = null,
    enabled: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
    valueColor: Color = C.ink2,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(enabled = enabled, onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading?.let { it(); Spacer(Modifier.width(12.dp)) }
        Text(title, fontSize = 15.sp, color = if (enabled) C.ink else C.chipOff, modifier = Modifier.weight(1f))
        value?.let { Text(it, fontSize = 14.sp, color = valueColor); Spacer(Modifier.width(8.dp)) }
        Icon(painterResource(R.drawable.ic_chevron), null, tint = if (enabled) C.ink3 else C.chipOff, modifier = Modifier.size(18.dp))
    }
}

@Composable
fun ToggleRow(title: String, checked: Boolean, enabled: Boolean = true, subtitle: String? = null, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(enabled = enabled) { onChange(!checked) }.padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, color = if (enabled) C.ink else C.chipOff)
            subtitle?.let { Text(it, fontSize = 12.sp, color = C.ink3) }
        }
        Checkbox(checked = checked, onCheckedChange = onChange, enabled = enabled, colors = CheckboxDefaults.colors(checkedColor = C.accent))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChipFlow(content: @Composable () -> Unit) {
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

/** Selectable chip. Unavailable = dashed grey, not tappable (data source not configured). */
@Composable
fun XChip(label: String, selected: Boolean, available: Boolean = true, onClick: () -> Unit) {
    val shape = RoundedCornerShape(17.dp)
    val mod = Modifier.height(34.dp).clip(shape)
    if (!available) {
        Box(mod.drawBehind {
            drawRoundRect(Color(0xFFC9C5BC), cornerRadius = CornerRadius(17.dp.toPx()),
                style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))))
        }.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) { Text(label, fontSize = 13.sp, color = C.chipOff) }
        return
    }
    Box(
        mod.background(if (selected) C.accentBg else C.card)
            .border(if (selected) BorderStroke(1.5.dp, C.accent) else BorderStroke(1.dp, C.border), shape)
            .clickable(onClick = onClick).padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(if (selected) "✓ $label" else label, fontSize = 13.sp, color = if (selected) C.accentInk else C.ink2,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
    }
}

@Composable
fun <T> Segmented(options: List<Pair<T, String>>, selected: T, modifier: Modifier = Modifier, equal: Boolean = false, onSelect: (T) -> Unit) {
    Row(modifier.clip(RoundedCornerShape(10.dp)).background(C.line).padding(3.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEach { (v, label) ->
            val on = v == selected
            Box(
                (if (equal) Modifier.weight(1f) else Modifier).height(34.dp).clip(RoundedCornerShape(8.dp)).background(if (on) C.card else Color.Transparent)
                    .clickable { onSelect(v) }.padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) { Text(label, fontSize = 13.sp, color = if (on) C.ink else C.ink2, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal) }
        }
    }
}

@Composable
fun LabeledRow(title: String, content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, fontSize = 15.sp, color = C.ink, modifier = Modifier.weight(1f))
        content()
    }
}

@Composable
fun SliderRow(title: String, valueText: String, value: Float, range: ClosedFloatingPointRange<Float>, steps: Int = 0, onChange: (Float) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Text(title, fontSize = 15.sp, color = C.ink, modifier = Modifier.weight(1f))
            Text(valueText, fontSize = 15.sp, color = C.ink2)
        }
        Slider(value = value, onValueChange = onChange, valueRange = range, steps = steps,
            colors = SliderDefaults.colors(thumbColor = C.accent, activeTrackColor = C.accent, inactiveTrackColor = C.line))
    }
}

/** Label above a long input box, optional ↺ reset. */
@Composable
fun InputRow(
    title: String,
    value: String,
    onChange: (String) -> Unit,
    reset: (() -> Unit)? = null,
    singleLine: Boolean = true,
    keyboard: KeyboardType = KeyboardType.Text,
    titleExtra: (@Composable () -> Unit)? = null,
    onFocusLost: (() -> Unit)? = null,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, fontSize = 13.sp, color = C.ink2)
            titleExtra?.let { Spacer(Modifier.width(6.dp)); it() }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            XTextField(value, onChange, Modifier.weight(1f), singleLine, keyboard, onFocusLost)
            reset?.let {
                Spacer(Modifier.width(8.dp))
                IconButton(onClick = it) { Icon(painterResource(R.drawable.ic_reset), "重設", tint = C.ink2, modifier = Modifier.size(20.dp)) }
            }
        }
    }
}

@Composable
fun XTextField(
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    keyboard: KeyboardType = KeyboardType.Text,
    onFocusLost: (() -> Unit)? = null,
) {
    val hadFocus = androidx.compose.runtime.remember { booleanArrayOf(false) }
    BasicTextField(
        value = value, onValueChange = onChange, singleLine = singleLine,
        textStyle = TextStyle(fontSize = 14.sp, color = C.ink),
        cursorBrush = SolidColor(C.accent),
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        modifier = modifier.onFocusChanged { f ->
            if (f.isFocused) hadFocus[0] = true
            else if (hadFocus[0]) { hadFocus[0] = false; onFocusLost?.invoke() }
        },
        decorationBox = { inner ->
            Box(
                Modifier.fillMaxWidth().heightIn(min = 40.dp).border(1.dp, C.border, RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 10.dp),
                contentAlignment = Alignment.CenterStart,
            ) { inner() }
        },
    )
}

@Composable
fun PrimaryButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(14.dp)).background(if (enabled) C.accent else C.border)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
}

@Composable
fun SecondaryButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.height(44.dp).clip(RoundedCornerShape(12.dp)).border(1.dp, C.border, RoundedCornerShape(12.dp)).background(C.card)
            .clickable(onClick = onClick).padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = C.ink, fontSize = 14.sp) }
}

/** Coloured banner row ("還沒設定…", "無障礙服務被系統關掉了"). */
@Composable
fun Banner(text: String, action: String, color: Color, bg: Color, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(bg).border(1.5.dp, color, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(28.dp).clip(CircleShape).background(color), contentAlignment = Alignment.Center) {
            Text("!", color = Color.White, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(12.dp))
        Text(text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = C.ink, modifier = Modifier.weight(1f))
        Text("$action ›", fontSize = 14.sp, color = color)
    }
}

/** Result line under "立即取得" / "立即檢查". */
@Composable
fun ResultLine(text: String, ok: Boolean? = null) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (ok != null) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(if (ok) C.green else C.red))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, fontSize = 14.sp, color = when (ok) { true -> C.greenInk; false -> C.red; null -> C.ink })
    }
}

@Composable
fun StatusDot(text: String, ok: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(if (ok) C.green else C.red))
        Spacer(Modifier.width(6.dp))
        Text(text, fontSize = 13.sp, color = if (ok) C.greenInk else C.red)
    }
}
