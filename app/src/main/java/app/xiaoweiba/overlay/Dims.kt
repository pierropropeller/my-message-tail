package app.xiaoweiba.overlay

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Rect
import android.os.Build
import android.util.TypedValue
import android.view.WindowInsets
import android.view.WindowManager
import app.xiaoweiba.data.BarStyle
import app.xiaoweiba.data.BarTheme
import app.xiaoweiba.data.LightBg

fun Context.dp(v: Float): Float = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics)
fun Context.dpi(v: Int): Int = dp(v.toFloat()).toInt()
fun Context.sp(v: Float): Float = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics)

/** Screen size and the system bar insets overlays must stay inside (spec C-07). */
data class ScreenArea(val width: Int, val height: Int, val top: Int, val bottom: Int, val left: Int, val right: Int)

fun Context.screenArea(): ScreenArea {
    val wm = getSystemService(WindowManager::class.java)
    if (Build.VERSION.SDK_INT >= 30) {
        val m = wm.currentWindowMetrics
        val ins = m.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
        val b: Rect = m.bounds
        return ScreenArea(b.width(), b.height(), ins.top, ins.bottom, ins.left, ins.right)
    }
    val dm = resources.displayMetrics
    fun dimen(name: String): Int {
        val id = resources.getIdentifier(name, "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else 0
    }
    @Suppress("DEPRECATION")
    val real = android.util.DisplayMetrics().also { wm.defaultDisplay.getRealMetrics(it) }
    return ScreenArea(real.widthPixels.coerceAtLeast(dm.widthPixels), real.heightPixels.coerceAtLeast(dm.heightPixels),
        dimen("status_bar_height"), dimen("navigation_bar_height"), 0, 0)
}

data class BarColors(val bg: Int, val border: Int?, val text: Int, val text2: Int, val shadow: Int, val dark: Boolean)

fun barColors(context: Context, style: BarStyle): BarColors {
    val night = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    val dark = when (style.theme) { BarTheme.DARK -> true; BarTheme.LIGHT -> false; BarTheme.SYSTEM -> night }
    val a = (style.bgAlpha.coerceIn(0f, 1f) * 255).toInt()
    return if (dark) BarColors(Color.argb(a, 24, 24, 22), Color.argb(20, 255, 255, 255), Color.WHITE, Color.argb(225, 255, 255, 255), Color.argb(120, 0, 0, 0), true)
    else if (style.lightBg == LightBg.WHITE) BarColors(Color.argb(a, 255, 255, 255), 0xFFE4E2DD.toInt(), 0xFF1B1B1A.toInt(), 0xFF55524C.toInt(), Color.argb(31, 0, 0, 0), false)
    else BarColors(Color.argb(a, 250, 247, 240), 0xFFE2DBCB.toInt(), 0xFF1B1B1A.toInt(), 0xFF55524C.toInt(), Color.argb(31, 60, 45, 20), false)
}

/** Relative luminance decides automatic icon colour: white on dark, black on light. */
fun autoIconColor(bg: Int): Int {
    val r = Color.red(bg) / 255.0; val g = Color.green(bg) / 255.0; val b = Color.blue(bg) / 255.0
    val l = 0.2126 * r + 0.7152 * g + 0.0722 * b
    return if (l > 0.6) 0xFF1B1B1A.toInt() else Color.WHITE
}
