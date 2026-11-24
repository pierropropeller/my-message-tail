package app.xiaoweiba.overlay

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import app.xiaoweiba.a11y.A11yState
import app.xiaoweiba.a11y.NodeFinder
import app.xiaoweiba.data.Store

const val SLOT_CONNECT = "connect"
const val SLOT_STOP = "stop"
const val SLOT_CONFIRM = "confirm"
const val SLOT_TTS_STOP = "tts_stop"
const val SLOT_TTS_READ = "tts_read"

/** Detect test (C1d): a temporary "⌖ 偵測" pill; tapping it lists every button name on screen. */
class DetectOverlay(
    private val ctx: Context,
    private val wm: WindowManager,
    private val type: Int,
    private val pkg: String,
    private val scan: () -> List<NodeFinder.Labeled>,
    private val onDone: () -> Unit,
) {
    private var pill: View? = null
    private var panel: View? = null
    private var results: List<NodeFinder.Labeled> = emptyList()

    private val accent = 0xFFC65A26.toInt()
    private val ink = 0xFF1B1B1A.toInt()
    private val ink2 = 0xFF5E5B55.toInt()

    private fun params(w: Int, h: Int, gravity: Int) = WindowManager.LayoutParams(
        w, h, type,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT,
    ).apply { this.gravity = gravity }

    fun showPill() {
        if (pill != null || panel != null) return
        val v = TextView(ctx).apply {
            text = "⌖ 偵測"
            setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            gravity = Gravity.CENTER
            setPadding(ctx.dpi(18), ctx.dpi(10), ctx.dpi(18), ctx.dpi(10))
            background = GradientDrawable().apply { cornerRadius = ctx.dp(22f); setColor(accent) }
            elevation = ctx.dp(6f)
            setOnClickListener { openPanel() }
        }
        val area = ctx.screenArea()
        val lp = params(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END).apply {
            x = ctx.dpi(16); y = area.height / 3
        }
        runCatching { wm.addView(v, lp); pill = v }
    }

    private fun openPanel() {
        results = scan()
        pill?.let { runCatching { wm.removeView(it) } }; pill = null
        drawPanel()
    }

    private fun drawPanel() {
        panel?.let { runCatching { wm.removeView(it) } }; panel = null
        val app = Store.current.app(pkg)
        val conv = app?.convLabels.orEmpty().map { it.lowercase() }
        val send = app?.sendKeyLabels.orEmpty().map { it.lowercase() }
        val slot = A11yState.detectSlot.value
        val auto = Store.current.global.proxy.auto
        val picked = when (slot) {
            SLOT_CONNECT -> auto.connectLabel; SLOT_STOP -> auto.stopLabel; SLOT_CONFIRM -> auto.confirmLabel
            SLOT_TTS_STOP -> app?.tts?.stopLabel; SLOT_TTS_READ -> app?.tts?.readLabel
            else -> null
        }?.lowercase()

        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ctx.dpi(16), ctx.dpi(14), ctx.dpi(16), ctx.dpi(14))
            background = GradientDrawable().apply {
                cornerRadii = floatArrayOf(ctx.dp(20f), ctx.dp(20f), ctx.dp(20f), ctx.dp(20f), 0f, 0f, 0f, 0f)
                setColor(0xFFF4F2EE.toInt())
            }
            elevation = ctx.dp(12f)
        }
        val header = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        header.addView(label("找到 ${results.size} 個按鈕", 16f, ink, bold = true), LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(smallButton("重新掃描", filled = false) { results = scan(); drawPanel() })
        root.addView(header)

        val list = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        results.forEach { r ->
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(ctx.dpi(12), ctx.dpi(8), ctx.dpi(8), ctx.dpi(8))
                background = GradientDrawable().apply { cornerRadius = ctx.dp(12f); setColor(Color.WHITE) }
            }
            val known = r.label.lowercase() in conv
            val isSend = r.label.lowercase() in send
            val texts = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            texts.addView(label(r.label, 14f, ink, bold = true))
            row.addView(texts, LinearLayout.LayoutParams(0, -2, 1f))
            if (slot != null) {
                row.addView(if (r.label.lowercase() == picked) doneTag("✓ 已選") else smallButton("選這個", filled = true) {
                    if (slot == SLOT_TTS_STOP || slot == SLOT_TTS_READ) {
                        Store.app(pkg) { it.copy(tts = if (slot == SLOT_TTS_STOP) it.tts.copy(stopLabel = r.label) else it.tts.copy(readLabel = r.label)) }
                        drawPanel(); return@smallButton
                    }
                    Store.global { g ->
                        val a = g.proxy.auto
                        g.copy(proxy = g.proxy.copy(auto = when (slot) {
                            SLOT_CONNECT -> a.copy(connectLabel = r.label)
                            SLOT_STOP -> a.copy(stopLabel = r.label)
                            else -> a.copy(confirmLabel = r.label)
                        }))
                    }
                    drawPanel()
                })
                list.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ctx.dpi(8) })
                return@forEach
            }
            // Done states stay in place of the button, in green, so it's clear what happened.
            row.addView(if (known) doneTag("✓ 已在清單") else smallButton("加進辨識", filled = false) {
                Store.app(pkg) { it.copy(convLabels = (it.convLabels + r.label).distinct()) }; drawPanel()
            })
            row.addView(if (isSend) doneTag("✓ 發送鍵") else smallButton("設成發送鍵", filled = true) {
                Store.app(pkg) { it.copy(sendKeyLabels = listOf(r.label)) }; drawPanel()
            })
            list.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ctx.dpi(8) })
        }
        val area = ctx.screenArea()
        val scroll = ScrollView(ctx).apply { addView(list) }
        root.addView(scroll, LinearLayout.LayoutParams(-1, minOf(area.height / 2, ctx.dpi(60) * results.size.coerceAtLeast(1) + ctx.dpi(16))))
        val done = TextView(ctx).apply {
            text = "完成，回 Autosign"; gravity = Gravity.CENTER; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f); isClickable = true
            background = GradientDrawable().apply { cornerRadius = ctx.dp(14f); setColor(ink) }
            setOnClickListener { dismiss(); onDone() }
        }
        root.addView(done, LinearLayout.LayoutParams(-1, ctx.dpi(48)).apply { topMargin = ctx.dpi(12); bottomMargin = area.bottom })
        val lp = params(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM)
        runCatching { wm.addView(root, lp); panel = root }
    }

    private fun label(s: String, size: Float, color: Int, bold: Boolean = false) = TextView(ctx).apply {
        text = s; setTextColor(color); setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        if (bold) typeface = Typeface.DEFAULT_BOLD
        maxLines = 2
    }

    private fun doneTag(s: String) = TextView(ctx).apply {
        text = s; gravity = Gravity.CENTER
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f); typeface = Typeface.DEFAULT_BOLD
        setTextColor(0xFF1E6B34.toInt())
        setPadding(ctx.dpi(10), 0, ctx.dpi(10), 0)
        background = GradientDrawable().apply { cornerRadius = ctx.dp(10f); setColor(0xFFE6F4EA.toInt()) }
        layoutParams = LinearLayout.LayoutParams(-2, ctx.dpi(36)).apply { marginStart = ctx.dpi(6) }
    }

    /** Plain TextView, not Button: Button's built-in elevation drew a grey shadow around the corners. */
    private fun smallButton(s: String, filled: Boolean, onClick: () -> Unit) = TextView(ctx).apply {
        text = s; gravity = Gravity.CENTER
        isClickable = true; isFocusable = true
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        setTextColor(if (filled) Color.WHITE else 0xFF8A3E15.toInt())
        setPadding(ctx.dpi(10), 0, ctx.dpi(10), 0)
        background = GradientDrawable().apply {
            cornerRadius = ctx.dp(10f)
            if (filled) setColor(accent) else { setColor(0xFFFBEEE6.toInt()); setStroke(ctx.dpi(1), accent) }
        }
        layoutParams = LinearLayout.LayoutParams(-2, ctx.dpi(36)).apply { marginStart = ctx.dpi(6) }
        setOnClickListener { onClick() }
    }

    fun dismiss() {
        pill?.let { runCatching { wm.removeView(it) } }; pill = null
        panel?.let { runCatching { wm.removeView(it) } }; panel = null
    }
}
