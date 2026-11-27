package app.xiaoweiba.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.view.View
import androidx.core.content.ContextCompat
import app.xiaoweiba.R
import app.xiaoweiba.data.ButtonBg
import app.xiaoweiba.data.ButtonIcon
import app.xiaoweiba.data.ButtonStyle
import app.xiaoweiba.health.Marker
import java.io.File

object BitmapCache {
    private val cache = HashMap<String, Pair<Long, Bitmap>>()
    fun get(path: String?): Bitmap? {
        if (path == null) return null
        val f = File(path)
        if (!f.exists()) return null
        cache[path]?.let { (m, b) -> if (m == f.lastModified()) return b }
        val b = runCatching { BitmapFactory.decodeFile(path) }.getOrNull() ?: return null
        cache[path] = f.lastModified() to b
        return b
    }
}

fun iconRes(i: ButtonIcon): Int = when (i) {
    ButtonIcon.PLANE_OUTLINE -> R.drawable.ic_plane_outline
    ButtonIcon.PLANE_FILLED -> R.drawable.ic_plane_filled
    ButtonIcon.ARROW_UP -> R.drawable.ic_arrow_up
    ButtonIcon.ARROW_RIGHT -> R.drawable.ic_arrow_right
    ButtonIcon.HEART -> R.drawable.ic_heart
    ButtonIcon.CUSTOM -> R.drawable.ic_image
}

/** The floating send button (按鈕): colour or image, radius, icon, custom shadow, health badge. */
@SuppressLint("ViewConstructor")
class FloatButtonView(context: Context) : View(context) {
    var style = ButtonStyle(); private set
    private var marker: Marker? = null
    private var a11yOff = false
    /** 剪貼板 is open: the button shows ✕ and closes it. */
    var closeMode = false
        set(v) { field = v; invalidate() }
    var busy = false
        set(v) { field = v; alpha = if (v) 0.5f else 1f }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER }
    private val rect = RectF()
    private var icon: Drawable? = null

    init { setLayerType(LAYER_TYPE_SOFTWARE, null) }

    /** Space around the button for the shadow and the badge. */
    val pad: Int get() = context.dpi(if (style.shadow) (style.shadowBlurDp / 2 + style.shadowDyDp).coerceIn(8, 24) else 8)

    val totalSize: Int get() = context.dpi(style.sizeDp) + pad * 2

    fun bind(style: ButtonStyle, marker: Marker?, a11yOff: Boolean) {
        val sizeChanged = style.sizeDp != this.style.sizeDp || style.shadow != this.style.shadow || style.shadowBlurDp != this.style.shadowBlurDp || style.shadowDyDp != this.style.shadowDyDp
        this.style = style
        this.marker = marker
        this.a11yOff = a11yOff
        icon = if (style.icon == ButtonIcon.CUSTOM) null else ContextCompat.getDrawable(context, iconRes(style.icon))?.mutate()
        if (sizeChanged) requestLayout()
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(totalSize, totalSize)
    }

    override fun onDraw(canvas: Canvas) {
        val s = style
        val size = context.dp(s.sizeDp.toFloat())
        val p = pad.toFloat()
        rect.set(p, p, p + size, p + size)
        val r = (size / 2f) * s.radius.coerceIn(0f, 1f)

        val baseColor = if (a11yOff) 0xFFB9B5AC.toInt() else s.color
        // shadow
        if (s.shadow) {
            val sc = Color.argb((s.shadowAlpha.coerceIn(0f, 1f) * 255).toInt(), Color.red(s.shadowColor), Color.green(s.shadowColor), Color.blue(s.shadowColor))
            paint.shader = null
            paint.color = Color.argb(255, 0, 0, 0)
            paint.setShadowLayer(context.dp(s.shadowBlurDp / 2f).coerceAtLeast(0.1f), 0f, context.dp(s.shadowDyDp.toFloat()), sc)
            // Draw shadow only (the shape itself is painted transparent-ish below by the fill).
            paint.alpha = if (s.bg == ButtonBg.SOLID) Color.alpha(baseColor).coerceAtLeast(1) else (s.imageAlpha * 255).toInt().coerceAtLeast(1)
            canvas.drawRoundRect(rect, r, r, paint)
            paint.clearShadowLayer()
        }
        // fill (drawn over the shadow source so the real colour/alpha shows)
        val bmp = if (s.bg == ButtonBg.IMAGE && !a11yOff) BitmapCache.get(s.imagePath) else null
        if (s.shadow) {
            // Clear the black shadow source inside the shape.
            paint.xfermode = android.graphics.PorterDuffXfermode(PorterDuff.Mode.CLEAR)
            canvas.drawRoundRect(rect, r, r, paint)
            paint.xfermode = null
        }
        if (bmp != null) {
            val shader = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            val m = Matrix()
            val scale = maxOf(size / bmp.width, size / bmp.height)
            m.setScale(scale, scale)
            m.postTranslate(p + (size - bmp.width * scale) / 2f, p + (size - bmp.height * scale) / 2f)
            shader.setLocalMatrix(m)
            paint.shader = shader
            paint.color = Color.WHITE
            paint.alpha = (s.imageAlpha.coerceIn(0f, 1f) * 255).toInt()
        } else {
            paint.shader = null
            paint.color = if (s.bg == ButtonBg.IMAGE && !a11yOff) 0xFF8C887F.toInt() else baseColor
        }
        canvas.drawRoundRect(rect, r, r, paint)
        paint.shader = null

        // icon
        val iconSize = context.dp(s.iconSizeDp.toFloat()).coerceAtMost(size)
        val left = p + (size - iconSize) / 2f
        val top = p + (size - iconSize) / 2f
        if (closeMode) {
            ContextCompat.getDrawable(context, R.drawable.ic_close)?.mutate()?.let { d ->
                val tint = if (s.bg == ButtonBg.IMAGE) Color.WHITE else s.iconColor ?: autoIconColor(baseColor)
                d.colorFilter = PorterDuffColorFilter(tint, PorterDuff.Mode.SRC_IN)
                d.setBounds(left.toInt(), top.toInt(), (left + iconSize).toInt(), (top + iconSize).toInt())
                d.draw(canvas)
            }
        } else if (s.icon == ButtonIcon.CUSTOM) {
            BitmapCache.get(s.customIconPath)?.let { b ->
                canvas.drawBitmap(b, null, RectF(left, top, left + iconSize, top + iconSize), Paint(Paint.FILTER_BITMAP_FLAG))
            }
        } else icon?.let { d ->
            val tint = when {
                s.bg == ButtonBg.IMAGE -> Color.WHITE
                s.iconColor != null -> s.iconColor
                else -> autoIconColor(baseColor)
            }
            d.colorFilter = PorterDuffColorFilter(tint, PorterDuff.Mode.SRC_IN)
            d.setBounds(left.toInt(), top.toInt(), (left + iconSize).toInt(), (top + iconSize).toInt())
            d.draw(canvas)
        }

        // badge (top-right)
        val badge = when {
            a11yOff -> 0xFFC8352B.toInt() to "!"
            marker == Marker.PROXY -> 0xFFC8352B.toInt() to null
            marker == Marker.CLAUDE -> 0xFFE08A1E.toInt() to "!"
            else -> null
        }
        if (badge != null) {
            val br = context.dp(10f)
            val cx = p + size - br * 0.4f
            val cy = p + br * 0.4f
            badgePaint.color = Color.WHITE
            canvas.drawCircle(cx, cy, br + context.dp(2f), badgePaint)
            badgePaint.color = badge.first
            canvas.drawCircle(cx, cy, br, badgePaint)
            if (badge.second != null) {
                textPaint.textSize = context.sp(12f)
                canvas.drawText(badge.second!!, cx, cy - (textPaint.descent() + textPaint.ascent()) / 2f, textPaint)
            } else {
                ContextCompat.getDrawable(context, R.drawable.ic_link_off)?.mutate()?.let { d ->
                    val h = context.dp(6f)
                    d.colorFilter = PorterDuffColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN)
                    d.setBounds((cx - h).toInt(), (cy - h).toInt(), (cx + h).toInt(), (cy + h).toInt())
                    d.draw(canvas)
                }
            }
        }
    }
}
