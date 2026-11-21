package app.xiaoweiba.overlay

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView

enum class ToastKind(val color: Int, val glyph: String?) {
    OK(0xFF2E9A4B.toInt(), "✓"),
    WARN(0xFFE08A1E.toInt(), "!"),
    ERROR(0xFFC8352B.toInt(), "✕"),
    INFO(0xFF5E5B55.toInt(), "i"),
    PLAIN(0, null),
}

/** Bottom toast drawn as an overlay (send results T, lock Snackbar, a11y-off X). */
class OverlayToast(private val context: Context, private val wm: WindowManager, private val type: Int) {
    private var view: View? = null
    private val handler = Handler(Looper.getMainLooper())
    private val hide = Runnable { dismiss() }

    fun show(kind: ToastKind, message: String, action: String? = null, onAction: (() -> Unit)? = null) {
        dismiss()
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(context.dpi(8), context.dpi(6), context.dpi(if (action != null) 6 else 14), context.dpi(6))
            background = GradientDrawable().apply { cornerRadius = context.dp(20f); setColor(0xFF2B2A27.toInt()) }
            elevation = context.dp(6f)
        }
        kind.glyph?.let { g ->
            row.addView(TextView(context).apply {
                text = g; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f); gravity = Gravity.CENTER
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(kind.color) }
            }, LinearLayout.LayoutParams(context.dpi(20), context.dpi(20)).apply { marginEnd = context.dpi(8) })
        }
        row.addView(TextView(context).apply {
            text = message; setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f); maxLines = 1
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        if (action != null) {
            row.addView(TextView(context).apply {
                text = action; setTextColor(Color.WHITE); gravity = Gravity.CENTER; isClickable = true
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f); typeface = Typeface.DEFAULT_BOLD
                setPadding(context.dpi(10), 0, context.dpi(10), 0)
                background = GradientDrawable().apply { cornerRadius = context.dp(14f); setColor(Color.argb(41, 255, 255, 255)) }
                setOnClickListener { dismiss(); onAction?.invoke() }
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, context.dpi(28)).apply { marginStart = context.dpi(8) })
        }
        val area = context.screenArea()
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = area.bottom + context.dpi(20)
        }
        runCatching { wm.addView(row, lp); view = row }
        handler.postDelayed(hide, if (action != null) 4000 else 1500)
    }

    /** Small pill for quick confirmations (lock / unlock): short text, gone after 1.2 s. */
    fun showMini(message: String) {
        dismiss()
        val tv = TextView(context).apply {
            text = message; setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(context.dpi(14), context.dpi(7), context.dpi(14), context.dpi(7))
            background = GradientDrawable().apply { cornerRadius = context.dp(16f); setColor(0xE62B2A27.toInt()) }
        }
        val area = context.screenArea()
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = area.bottom + context.dpi(24)
        }
        runCatching { wm.addView(tv, lp); view = tv }
        handler.postDelayed(hide, 1200)
    }

    fun dismiss() {
        handler.removeCallbacks(hide)
        view?.let { runCatching { wm.removeView(it) } }
        view = null
    }
}
