package app.xiaoweiba.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import androidx.core.content.ContextCompat
import app.xiaoweiba.R
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

enum class HoldZone { NONE, LOCK, CLIP, CANCEL }

/**
 * Long-press hints drawn around the button (G1/G2): lock track above, clipboard track below,
 * 取消 to the left. Full-screen, not touchable: the button's own window keeps the finger.
 */
@SuppressLint("ViewConstructor")
class GestureView(
    context: Context,
    /** Button centre on screen and its visible diameter. */
    private val cx: Float,
    private val cy: Float,
    private val buttonPx: Float,
    /** 拉動距離 in px (centre of the button → centre of the end icon). */
    private val dist: Float,
    private val showLock: Boolean,
    private val showClip: Boolean,
    private val locked: Boolean,
    /** The button itself, drawn on top of the tracks (this window sits above the button's). */
    private val button: View?,
) : View(context) {
    var zone = HoldZone.NONE
        private set

    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; setShadowLayer(context.dp(9f), 0f, context.dp(3f), 0x40000000) }
    private val hot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE2703A.toInt() }
    private val pill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = context.sp(14f); typeface = Typeface.DEFAULT_BOLD }
    private val w = min(buttonPx, context.dp(50f))
    private val loc = IntArray(2)
    private val r = RectF()

    init { setLayerType(LAYER_TYPE_SOFTWARE, null) }

    /** Zone for a finger offset; returns true when it changed. */
    fun update(dx: Float, dy: Float): Boolean {
        val reach = dist * 0.7f
        val z = when {
            showLock && dy <= -reach && abs(dy) > abs(dx) -> HoldZone.LOCK
            showClip && dy >= reach && abs(dy) > abs(dx) -> HoldZone.CLIP
            dx <= -max(reach, context.dp(48f)) && abs(dx) > abs(dy) -> HoldZone.CANCEL
            else -> HoldZone.NONE
        }
        if (z == zone) return false
        zone = z; invalidate(); return true
    }

    private fun icon(c: Canvas, res: Int, x: Float, y: Float, sizeDp: Float, tint: Int) {
        val d = ContextCompat.getDrawable(context, res)?.mutate() ?: return
        val h = context.dp(sizeDp) / 2f
        d.colorFilter = PorterDuffColorFilter(tint, PorterDuff.Mode.SRC_IN)
        d.setBounds((x - h).toInt(), (y - h).toInt(), (x + h).toInt(), (y + h).toInt())
        d.draw(c)
    }

    override fun onDraw(c: Canvas) {
        getLocationOnScreen(loc)
        val x = cx - loc[0]; val y = cy - loc[1]
        val ink = 0xFF3B3A36.toInt()
        val iconDp = if (w < context.dp(44f)) 18f else 22f
        if (showLock) {
            r.set(x - w / 2, y - dist - w / 2, x + w / 2, y)
            c.drawRoundRect(r, w / 2, w / 2, track)
            val on = zone == HoldZone.LOCK
            if (on) c.drawCircle(x, y - dist, w / 2, hot)
            // Show what letting go here will do.
            val res = if (locked != on) R.drawable.ic_lock_closed else R.drawable.ic_lock_open
            icon(c, res, x, y - dist, iconDp, if (on) Color.WHITE else ink)
        }
        if (showClip) {
            r.set(x - w / 2, y, x + w / 2, y + dist + w / 2)
            c.drawRoundRect(r, w / 2, w / 2, track)
            val on = zone == HoldZone.CLIP
            if (on) c.drawCircle(x, y + dist, w / 2, hot)
            icon(c, R.drawable.ic_clipboard, x, y + dist, iconDp, if (on) Color.WHITE else ink)
        }
        button?.let { b ->
            c.save(); c.translate(x - b.width / 2f, y - b.height / 2f); b.draw(c); c.restore()
        }
        // 取消 pill to the left of the button.
        val label = "取消"
        val tw = text.measureText(label)
        val ph = context.dp(36f)
        val pw = tw + context.dp(44f)
        val right = x - buttonPx / 2 - context.dp(14f)
        r.set(right - pw, y - ph / 2, right, y + ph / 2)
        pill.color = if (zone == HoldZone.CANCEL) 0xF0C8352B.toInt() else 0xC8181816.toInt()
        c.drawRoundRect(r, ph / 2, ph / 2, pill)
        icon(c, R.drawable.ic_back, r.left + context.dp(18f), y, 16f, Color.WHITE)
        c.drawText(label, r.left + context.dp(30f), y - (text.descent() + text.ascent()) / 2, text)
    }
}
