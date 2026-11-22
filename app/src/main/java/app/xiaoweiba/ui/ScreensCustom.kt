package app.xiaoweiba.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.xiaoweiba.R
import app.xiaoweiba.collect.BatteryNow
import app.xiaoweiba.collect.DataHub
import app.xiaoweiba.collect.EventNow
import app.xiaoweiba.collect.MusicNow
import app.xiaoweiba.collect.NetType
import app.xiaoweiba.collect.Snapshot
import app.xiaoweiba.collect.WeatherNow
import app.xiaoweiba.data.BarStyle
import app.xiaoweiba.data.BarTheme
import app.xiaoweiba.data.ButtonBg
import app.xiaoweiba.data.ButtonIcon
import app.xiaoweiba.data.ButtonStyle
import app.xiaoweiba.data.Field
import app.xiaoweiba.data.LightBg
import app.xiaoweiba.data.Store
import app.xiaoweiba.overlay.FloatButtonView
import app.xiaoweiba.overlay.StatusBarView
import app.xiaoweiba.overlay.autoIconColor
import app.xiaoweiba.overlay.iconRes
import java.io.File
import kotlin.math.roundToInt

const val SAMPLE_DISPLAY_NAME = "彌敦道, 旺角, 油尖旺區, 九龍, 香港"

/** Live data where we have it, sample values elsewhere, so the preview always shows every field. */
fun previewSnapshot(live: Snapshot): Snapshot {
    val now = System.currentTimeMillis()
    return Snapshot(
        net = if (live.displayName != null || live.net == NetType.WIFI) live.net else NetType.MOBILE,
        displayName = live.displayName ?: SAMPLE_DISPLAY_NAME,
        ssid = live.ssid, mock = live.mock,
        lat = live.lat, lon = live.lon,
        weather = live.weather ?: WeatherNow(temp = 24.0, sunrise = 6 * 60 + 30, sunset = 17 * 60 + 42, rainMm = 0.0),
        music = live.music ?: MusicNow("Lemon", "米津玄師", "", true),
        event = live.event ?: EventNow("牙醫覆診", now + 25 * 60_000L, now + 85 * 60_000L),
        battery = live.battery ?: BatteryNow(82, false, 33.8),
        lastApp = live.lastApp ?: "Chrome",
    )
}

@Composable
fun BarPreview(style: BarStyle) {
    val g by Store.state.collectAsState()
    val live by DataHub.snapshot.collectAsState()
    val snap = previewSnapshot(live)
    Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
        AndroidView(
            factory = { StatusBarView(it) },
            update = { v -> v.widthFraction = style.width; v.bind(snap, g.global, style, null); v.requestLayout() },
            modifier = Modifier.wrapContentWidth(Alignment.CenterHorizontally),
        )
    }
}

@Composable
fun ButtonPreview(style: ButtonStyle) {
    Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
        AndroidView(factory = { FloatButtonView(it) }, update = { it.bind(style, null, false) })
    }
}

// ---------------- Status bar customization (C) ----------------
@Composable
fun BarCustomScreen(pkg: String) {
    val nav = LocalNav.current
    val state by Store.state.collectAsState()
    val app = state.app(pkg) ?: return
    val s = app.bar
    fun set(f: (BarStyle) -> BarStyle) = Store.app(pkg) { it.copy(bar = f(it.bar)) }
    var shadowColorDialog by remember { mutableStateOf(false) }
    Page("狀態列", onBack = { nav.pop() }, subtitle = app.label, header = {
        Column { Text("即時預覽", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = C.ink2); BarPreview(s) }
    }) {
        Section("主題") {
            Padded {
                Segmented(listOf(BarTheme.SYSTEM to "跟隨系統", BarTheme.LIGHT to "淺色", BarTheme.DARK to "深色"), s.theme, Modifier.fillMaxWidth(), equal = true) { v -> set { it.copy(theme = v) } }
            }
            if (s.theme != BarTheme.DARK) {
                Div()
                LabeledRow("淺色底色") {
                    Segmented(listOf(LightBg.WHITE to "純白", LightBg.BEIGE to "米白"), s.lightBg) { v -> set { it.copy(lightBg = v) } }
                }
            }
        }
        Section("顯示欄位") {
            ChipFlow {
                Field.entries.forEach { f ->
                    XChip(f.label, f in s.fields, state.global.available(f)) {
                        set { it.copy(fields = if (f in it.fields) it.fields - f else it.fields + f) }
                    }
                }
            }
        }
        Section("外觀") {
            SliderRow("底色透明度", "${(s.bgAlpha * 100).roundToInt()}%", s.bgAlpha, 0f..1f) { v -> set { it.copy(bgAlpha = v) } }
            Div()
            SliderRow("文字大小", "${s.textSp.roundToInt()} sp", s.textSp, 10f..18f, steps = 7) { v -> set { it.copy(textSp = v.roundToInt().toFloat()) } }
            Div()
            SliderRow("寬度", if (s.width >= 0.99f) "屏寬" else if (s.width <= 0.01f) "最窄" else "${(s.width * 100).roundToInt()}%", s.width, 0f..1f) { v -> set { it.copy(width = v) } }
        }
        Section("陰影") {
            ToggleRow("顯示陰影", s.shadow) { v -> set { it.copy(shadow = v) } }
            if (s.shadow) {
                SliderRow("模糊半徑", "${s.shadowBlurDp} dp", s.shadowBlurDp.toFloat(), 0f..32f) { v -> set { it.copy(shadowBlurDp = v.roundToInt()) } }
                SliderRow("向下偏移", "${s.shadowDyDp} dp", s.shadowDyDp.toFloat(), 0f..16f) { v -> set { it.copy(shadowDyDp = v.roundToInt()) } }
                Row(Modifier.fillMaxWidth().clickable { shadowColorDialog = true }.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("陰影顏色", fontSize = 15.sp, color = C.ink, modifier = Modifier.weight(1f))
                    Box(Modifier.size(24.dp).clip(RoundedCornerShape(6.dp)).background(Color(s.shadowColor)).border(1.dp, C.border, RoundedCornerShape(6.dp)))
                    Spacer(Modifier.width(8.dp))
                    Text(hex(s.shadowColor), fontSize = 14.sp, color = C.ink2)
                }
                SliderRow("陰影透明度", "${(s.shadowAlpha * 100).roundToInt()}%", s.shadowAlpha, 0f..1f) { v -> set { it.copy(shadowAlpha = v) } }
            }
        }
    }
    if (shadowColorDialog) ColorDialog(s.shadowColor, withAlpha = false, onDismiss = { shadowColorDialog = false }) { c -> set { it.copy(shadowColor = c) } }
}

// ---------------- Button customization (C2 / C3) ----------------
private val PRESETS = listOf(0xFFE2703A, 0xFF1B1B1A, 0xFFFFFFFF, 0xFF4A90D9, 0xFF2E9A4B, 0xFFC8352B, 0xFF8E5BD8).map { it.toInt() }

fun hex(c: Int) = "#%06X".format(c and 0xFFFFFF)
fun parseHex(s: String): Int? = runCatching {
    val h = s.trim().removePrefix("#")
    if (h.length != 6) null else (0xFF000000.toInt() or h.toInt(16))
}.getOrNull()
fun withAlpha(c: Int, a: Float) = ((a.coerceIn(0f, 1f) * 255).roundToInt() shl 24) or (c and 0xFFFFFF)
fun alphaOf(c: Int) = ((c ushr 24) and 0xFF) / 255f

@Composable
fun ButtonCustomScreen(pkg: String) {
    val nav = LocalNav.current
    val state by Store.state.collectAsState()
    val app = state.app(pkg) ?: return
    val s = app.button
    fun set(f: (ButtonStyle) -> ButtonStyle) = Store.app(pkg) { it.copy(button = f(it.button)) }
    var hexText by remember(pkg) { mutableStateOf(hex(s.color)) }
    var iconColorDialog by remember { mutableStateOf(false) }
    var shadowColorDialog by remember { mutableStateOf(false) }
    val pickBg = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) nav.push(Screen.Crop(pkg, CropFor.BUTTON_BG, uri))
    }
    val pickIcon = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) nav.push(Screen.Crop(pkg, CropFor.BUTTON_ICON, uri))
    }
    val imageReq = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)

    Page("按鈕", onBack = { nav.pop() }, subtitle = app.label, header = {
        Column { Text("即時預覽", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = C.ink2); ButtonPreview(s) }
    }) {
        Section("外觀") {
            LabeledRow("按鈕底色") {
                Segmented(listOf(ButtonBg.SOLID to "純色", ButtonBg.IMAGE to "圖案"), s.bg) { v ->
                    if (v == ButtonBg.IMAGE && s.imagePath == null) pickBg.launch(imageReq)
                    set { it.copy(bg = v) }
                }
            }
            if (s.bg == ButtonBg.SOLID) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PRESETS.forEach { c ->
                        val on = (s.color and 0xFFFFFF) == (c and 0xFFFFFF)
                        Box(Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)).background(Color(c))
                            .border(if (on) 2.5.dp else 1.dp, if (on) C.accent else C.border, RoundedCornerShape(8.dp))
                            .clickable { hexText = hex(c); set { it.copy(color = withAlpha(c, alphaOf(it.color))) } })
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("HEX", fontSize = 13.sp, color = C.ink2)
                    Spacer(Modifier.width(8.dp))
                    XTextField(hexText, { v -> hexText = v; parseHex(v)?.let { c -> set { it.copy(color = withAlpha(c, alphaOf(it.color))) } } }, Modifier.weight(1f))
                }
                SliderRow("Alpha", "${(alphaOf(s.color) * 100).roundToInt()}%", alphaOf(s.color), 0f..1f) { v -> set { it.copy(color = withAlpha(it.color, v)) } }
            } else {
                Padded { SecondaryButton("上傳圖片", Modifier.fillMaxWidth()) { pickBg.launch(imageReq) } }
                SliderRow("透明度", "${(s.imageAlpha * 100).roundToInt()}%", s.imageAlpha, 0f..1f) { v -> set { it.copy(imageAlpha = v) } }
            }
            Div()
            SliderRow("圓角半徑", "${(s.radius * s.sizeDp / 2f).roundToInt()} dp", s.radius, 0f..1f) { v -> set { it.copy(radius = v) } }
            SliderRow("按鈕大小", "${s.sizeDp} dp", s.sizeDp.toFloat(), 32f..96f) { v -> set { it.copy(sizeDp = v.roundToInt()) } }
            Div()
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("按鈕圖案", fontSize = 15.sp, color = C.ink)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ButtonIcon.entries.forEach { ic ->
                        val on = s.icon == ic
                        Box(
                            Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(12.dp)).background(if (on) C.accentBg else Color.White)
                                .border(if (on) 2.dp else 1.dp, if (on) C.accent else C.border, RoundedCornerShape(12.dp))
                                .clickable {
                                    if (ic == ButtonIcon.CUSTOM) pickIcon.launch(imageReq) else set { it.copy(icon = ic) }
                                },
                            contentAlignment = Alignment.Center,
                        ) { Icon(painterResource(iconRes(ic)), ic.name, tint = C.ink, modifier = Modifier.size(22.dp)) }
                    }
                }
            }
            // A-11: hidden for a custom image; fixed white for an image background.
            if (s.icon != ButtonIcon.CUSTOM && s.bg == ButtonBg.SOLID) {
                Div()
                val shown = s.iconColor ?: autoIconColor(s.color)
                Row(Modifier.fillMaxWidth().clickable { iconColorDialog = true }.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("圖案顏色", fontSize = 15.sp, color = C.ink, modifier = Modifier.weight(1f))
                    Box(Modifier.size(24.dp).clip(RoundedCornerShape(6.dp)).background(Color(shown)).border(1.dp, C.border, RoundedCornerShape(6.dp)))
                    Spacer(Modifier.width(8.dp))
                    Text(if (s.iconColor == null) "自動" else "${hex(shown)}・${(alphaOf(shown) * 100).roundToInt()}%", fontSize = 14.sp, color = C.ink2)
                    if (s.iconColor != null) {
                        Spacer(Modifier.width(12.dp))
                        Text("重設", fontSize = 14.sp, color = C.accentInk, modifier = Modifier.clickable { set { it.copy(iconColor = null) } })
                    }
                }
            }
            SliderRow("圖案大小", "${s.iconSizeDp} dp", s.iconSizeDp.toFloat(), 12f..64f) { v -> set { it.copy(iconSizeDp = v.roundToInt()) } }
        }
        Section("陰影") {
            ToggleRow("顯示陰影", s.shadow) { v -> set { it.copy(shadow = v) } }
            if (s.shadow) {
                SliderRow("模糊半徑", "${s.shadowBlurDp} dp", s.shadowBlurDp.toFloat(), 0f..32f) { v -> set { it.copy(shadowBlurDp = v.roundToInt()) } }
                SliderRow("向下偏移", "${s.shadowDyDp} dp", s.shadowDyDp.toFloat(), 0f..16f) { v -> set { it.copy(shadowDyDp = v.roundToInt()) } }
                Row(Modifier.fillMaxWidth().clickable { shadowColorDialog = true }.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("陰影顏色", fontSize = 15.sp, color = C.ink, modifier = Modifier.weight(1f))
                    Box(Modifier.size(24.dp).clip(RoundedCornerShape(6.dp)).background(Color(s.shadowColor)).border(1.dp, C.border, RoundedCornerShape(6.dp)))
                    Spacer(Modifier.width(8.dp))
                    Text(hex(s.shadowColor), fontSize = 14.sp, color = C.ink2)
                }
                SliderRow("陰影透明度", "${(s.shadowAlpha * 100).roundToInt()}%", s.shadowAlpha, 0f..1f) { v -> set { it.copy(shadowAlpha = v) } }
            }
        }
        Section("位置") {
            ToggleRow("拖完自動貼邊", s.snapEdge) { v -> set { it.copy(snapEdge = v) } }
            if (s.snapEdge) {
                SliderRow("離邊距離", "${s.edgeDp} dp", s.edgeDp.toFloat(), 0f..48f) { v -> set { it.copy(edgeDp = v.roundToInt()) } }
            }
            SliderRow("離鍵盤距離", "${s.imeGapDp} dp", s.imeGapDp.toFloat(), -24f..48f) { v -> set { it.copy(imeGapDp = v.roundToInt()) } }
            SliderRow("離頂部距離", "${s.topGapDp} dp", s.topGapDp.toFloat(), 0f..48f) { v -> set { it.copy(topGapDp = v.roundToInt()) } }
        }
    }
    if (iconColorDialog) ColorDialog(s.iconColor ?: autoIconColor(s.color), withAlpha = true, onDismiss = { iconColorDialog = false }) { c -> set { it.copy(iconColor = c) } }
    if (shadowColorDialog) ColorDialog(s.shadowColor, withAlpha = false, onDismiss = { shadowColorDialog = false }) { c -> set { it.copy(shadowColor = c) } }
}

@Composable
fun ColorDialog(initial: Int, withAlpha: Boolean, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    var r by remember { mutableFloatStateOf(((initial shr 16) and 0xFF).toFloat()) }
    var g by remember { mutableFloatStateOf(((initial shr 8) and 0xFF).toFloat()) }
    var b by remember { mutableFloatStateOf((initial and 0xFF).toFloat()) }
    var a by remember { mutableFloatStateOf(alphaOf(initial)) }
    val color = withAlpha(0xFF000000.toInt() or (r.toInt() shl 16) or (g.toInt() shl 8) or b.toInt(), if (withAlpha) a else 1f)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("選顏色") },
        text = {
            Column {
                Box(Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(10.dp)).background(Color(color)).border(1.dp, C.border, RoundedCornerShape(10.dp)))
                SliderRow("R", r.toInt().toString(), r, 0f..255f) { r = it }
                SliderRow("G", g.toInt().toString(), g, 0f..255f) { g = it }
                SliderRow("B", b.toInt().toString(), b, 0f..255f) { b = it }
                if (withAlpha) SliderRow("透明度", "${(a * 100).roundToInt()}%", a, 0f..1f) { a = it }
            }
        },
        confirmButton = { TextButton(onClick = { onPick(color); onDismiss() }) { Text("好", color = C.accent) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消", color = C.ink2) } },
        containerColor = Color.White,
    )
}

// ---------------- Crop (C4) ----------------
@Composable
fun CropScreen(pkg: String, forWhat: CropFor, uri: Uri) {
    val nav = LocalNav.current
    val ctx = LocalContext.current
    val density = LocalDensity.current
    val app = Store.current.app(pkg)
    val radiusFraction = if (forWhat == CropFor.BUTTON_BG) app?.button?.radius ?: 1f else 0.2f
    val bitmap by produceState<Bitmap?>(null, uri) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { decodeScaled(ctx, uri, 2048) }
    }
    var scale by remember { mutableFloatStateOf(1f) }
    var rotation by remember { mutableFloatStateOf(0f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val ts = rememberTransformableState { zoom, pan, rot ->
        scale = (scale * zoom).coerceIn(0.3f, 8f); rotation += rot; offset += pan
    }
    Column(Modifier.fillMaxSize().background(Color(0xFF111110)).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("取消", color = Color.White, fontSize = 15.sp, modifier = Modifier.clickable { nav.pop() }.padding(8.dp))
            Text("裁切", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f).wrapContentWidth(Alignment.CenterHorizontally))
            Text("完成", color = Color(0xFFFFB27A), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable {
                val bmp = bitmap ?: return@clickable
                val cropPx = with(density) { 280.dp.toPx() }
                val out = renderCrop(bmp, cropPx, scale, rotation, offset)
                val dir = File(ctx.filesDir, "images").apply { mkdirs() }
                val f = File(dir, "${forWhat.name.lowercase()}_${pkg}_${System.currentTimeMillis()}.png")
                f.outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
                Store.app(pkg) { a ->
                    val old = if (forWhat == CropFor.BUTTON_BG) a.button.imagePath else a.button.customIconPath
                    old?.let { runCatching { File(it).delete() } }
                    if (forWhat == CropFor.BUTTON_BG) a.copy(button = a.button.copy(bg = ButtonBg.IMAGE, imagePath = f.absolutePath))
                    else a.copy(button = a.button.copy(icon = ButtonIcon.CUSTOM, customIconPath = f.absolutePath))
                }
                nav.pop()
            }.padding(8.dp))
        }
        Box(Modifier.fillMaxWidth().weight(1f).transformable(ts), contentAlignment = Alignment.Center) {
            val bmp = bitmap
            val crop = 280.dp
            if (bmp != null) {
                val cropPx = with(density) { crop.toPx() }
                val base = cropPx / minOf(bmp.width, bmp.height)
                val w = with(density) { (bmp.width * base).toDp() }
                val h = with(density) { (bmp.height * base).toDp() }
                Image(bmp.asImageBitmap(), null, Modifier.size(w, h).graphicsLayer {
                    scaleX = scale; scaleY = scale; rotationZ = rotation; translationX = offset.x; translationY = offset.y
                })
            }
            Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
                drawRect(Color.Black.copy(alpha = 0.55f))
                val c = crop.toPx()
                val r = c / 2f * radiusFraction
                drawRoundRect(Color.Black, topLeft = Offset((size.width - c) / 2f, (size.height - c) / 2f), size = Size(c, c),
                    cornerRadius = CornerRadius(r, r), blendMode = BlendMode.Clear)
            }
        }
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.Center) {
            Row(Modifier.clip(RoundedCornerShape(12.dp)).background(Color(0x33FFFFFF)).clickable { scale = 1f; rotation = 0f; offset = Offset.Zero }.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_reset), null, tint = Color.White, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("重設", color = Color.White)
            }
        }
    }
}

private fun decodeScaled(ctx: android.content.Context, uri: Uri, max: Int): Bitmap? = runCatching {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    var sample = 1
    while (opts.outWidth / sample > max || opts.outHeight / sample > max) sample *= 2
    ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
}.getOrNull()

/** Same transform as the on-screen graphicsLayer, mapped into a 512 px square. */
private fun renderCrop(bmp: Bitmap, cropPx: Float, scale: Float, rotation: Float, offset: Offset): Bitmap {
    val out = 512
    val result = Bitmap.createBitmap(out, out, Bitmap.Config.ARGB_8888)
    val base = cropPx / minOf(bmp.width, bmp.height)
    val m = Matrix().apply {
        postTranslate(-bmp.width / 2f, -bmp.height / 2f)
        postScale(base * scale, base * scale)
        postRotate(rotation)
        postTranslate(offset.x, offset.y)
        postScale(out / cropPx, out / cropPx)
        postTranslate(out / 2f, out / 2f)
    }
    AndroidCanvas(result).drawBitmap(bmp, m, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
    return result
}

