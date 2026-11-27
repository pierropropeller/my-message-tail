package app.xiaoweiba.overlay

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Tap / drag / long-press handling for an overlay window (spec C-01..C-05).
 * Movement under 8 dp is a tap; long press (500 ms) toggles lock.
 */
@SuppressLint("ClickableViewAccessibility")
class Drag(
    private val view: View,
    private val wm: WindowManager,
    private val params: WindowManager.LayoutParams,
    private val locked: () -> Boolean,
    private val clamp: (WindowManager.LayoutParams) -> Unit,
    private val onTap: () -> Unit,
    private val onLongPress: () -> Unit,
    private val onDragEnd: () -> Unit,
    /** Long press that keeps tracking the finger (lock / clipboard gesture). Return false to fall back to [onLongPress]. */
    private val hold: Hold? = null,
) : View.OnTouchListener {
    interface Hold {
        fun start(): Boolean
        fun move(dx: Float, dy: Float)
        fun end(dx: Float, dy: Float, cancelled: Boolean)
    }
    private var holding = false
    private val slop = view.context.dp(8f)
    private val handler = Handler(Looper.getMainLooper())
    private var downX = 0f; private var downY = 0f
    private var startX = 0; private var startY = 0
    private var dragging = false
    private var longFired = false
    private val longPress = Runnable {
        if (!dragging) {
            longFired = true
            if (hold?.start() == true) holding = true else onLongPress()
        }
    }

    init { view.setOnTouchListener(this) }

    override fun onTouch(v: View, e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.rawX; downY = e.rawY
                startX = params.x; startY = params.y
                dragging = false; longFired = false; holding = false
                handler.postDelayed(longPress, 500)
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = e.rawX - downX; val dy = e.rawY - downY
                if (holding) { hold?.move(dx, dy); return true }
                if (!dragging && hypot(dx, dy) > slop && !longFired) {
                    handler.removeCallbacks(longPress)
                    if (!locked()) dragging = true
                }
                if (dragging) {
                    params.x = startX + dx.toInt()
                    params.y = startY + dy.toInt()
                    clamp(params)
                    runCatching { wm.updateViewLayout(view, params) }
                }
            }
            MotionEvent.ACTION_UP -> {
                handler.removeCallbacks(longPress)
                if (holding) { holding = false; hold?.end(e.rawX - downX, e.rawY - downY, false); return true }
                if (dragging) onDragEnd()
                else if (!longFired && abs(e.rawX - downX) <= slop && abs(e.rawY - downY) <= slop) onTap()
                dragging = false
            }
            MotionEvent.ACTION_CANCEL -> {
                handler.removeCallbacks(longPress); dragging = false
                if (holding) { holding = false; hold?.end(0f, 0f, true) }
            }
        }
        return true
    }
}
