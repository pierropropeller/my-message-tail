package app.xiaoweiba.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import app.xiaoweiba.R
import app.xiaoweiba.collect.Format
import app.xiaoweiba.collect.NetType
import app.xiaoweiba.collect.Snapshot
import app.xiaoweiba.collect.Weather
import app.xiaoweiba.collect.WeatherIcon
import app.xiaoweiba.collect.LocKind
import app.xiaoweiba.data.BarOutline
import app.xiaoweiba.data.BarStyle
import app.xiaoweiba.data.Field
import app.xiaoweiba.data.GlobalCfg
import app.xiaoweiba.health.Marker

/**
 * The floating status bar (狀態列). Two lines:
 *  1: health marker · time · location · battery · weather
 *  2: music · last app · next event
 * Also used inside the settings preview so both always look the same.
 */
@SuppressLint("ViewConstructor")
class StatusBarView(context: Context) : FrameLayout(context) {
    private val content = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private var colors: BarColors? = null
    private var style = BarStyle()
    private val radius = context.dp(18f)
    /** Room around the card for the shadow. */
    var shadowPad = context.dpi(10)
        private set
    /** Almost no background: draw a halo behind the text so it stays readable. */
    private val bare get() = style.bgAlpha < 0.15f
    private val rect = RectF()

    var minContentWidth = 0
        private set

    /** Used when measured with AT_MOST (settings preview): 0 = narrowest, 1 = full width. */
    var widthFraction = 1f

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.AT_MOST) {
            val max = MeasureSpec.getSize(widthMeasureSpec)
            val min = minContentWidth.coerceAtMost(max)
            val target = (min + (max - min) * widthFraction.coerceIn(0f, 1f)).toInt()
            super.onMeasure(MeasureSpec.makeMeasureSpec(target, MeasureSpec.EXACTLY), heightMeasureSpec)
        } else super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    init {
        setWillNotDraw(false)
        setLayerType(View.LAYER_TYPE_SOFTWARE, null)
        addView(content, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        clipToPadding = false
        clipChildren = false
    }

    fun bind(s: Snapshot, g: GlobalCfg, style: BarStyle, marker: Marker?) {
        val c = barColors(context, style)
        colors = c
        this.style = style
        shadowPad = if (style.shadow) context.dpi((style.shadowBlurDp / 2 + style.shadowDyDp).coerceIn(6, 26)) else context.dpi(6)
        val padH = context.dpi(14); val padV = context.dpi(10)
        setPadding(shadowPad + padH, shadowPad + padV, shadowPad + padH, shadowPad + padV + context.dpi(4))
        content.removeAllViews()
        val shown = style.fields.filter { g.available(it) }.toSet()
        val size1 = style.textSp
        val size2 = (style.textSp - 1f).coerceAtLeast(9f)
        val textColor = c.text
        val minW = intArrayOf(0, 0)

        val row1 = row()
        marker?.let { row1.addView(markerView(it)); minW[0] += context.dpi(24) }
        if (Field.TIME in shown) { row1.addView(text(Format.clock(), size1, textColor, bold = true)); minW[0] += measure("00:00", size1) + context.dpi(8) }
        if (Field.LOCATION in shown) {
            val loc = Format.loc(s, g)
            val icon = when (loc.kind) {
                LocKind.WIFI, LocKind.NEARBY -> R.drawable.ic_wifi
                LocKind.OFFLINE -> R.drawable.ic_wifi_off
                else -> R.drawable.ic_pin
            }
            row1.addView(icon(icon, 14, textColor))
            row1.addView(text(loc.text, size1, if (s.addressStale && loc.kind == LocKind.ADDRESS) c.text2 else textColor, flexible = true))
            minW[0] += context.dpi(20) + measure("彌敦", size1)
        }
        if (Field.BATTERY in shown) Format.battery(s, g)?.let {
            row1.addView(icon(R.drawable.ic_battery, 18, textColor, h = 10))
            row1.addView(text(it, size1, textColor))
            minW[0] += context.dpi(24) + measure("82", size1)
        }
        val sky = if (Field.SKY in shown) Format.skySymbol(s, g) else null
        val temp = if (Field.TEMP in shown) Format.temp(s, g) else null
        val sw = Format.shownWeather(s, g)
        val warnText = if (Field.WARNING in shown) (sw?.let { w ->
            when (val i = Weather.icon(w, Format.nowMinutes())) {
                WeatherIcon.BlackRain -> "黑雨"; WeatherIcon.RedRain -> "紅雨"; WeatherIcon.AmberRain -> "黃雨"
                is WeatherIcon.Typhoon -> i.signal; is WeatherIcon.OtherWarning -> i.short
                else -> null
            }
        }) else null
        if (sky != null || temp != null || warnText != null) {
            val wi = Weather.icon(sw, Format.nowMinutes())
            if (warnText != null) row1.addView(weatherIcon(wi, c.dark))
            if (warnText != null && wi !is WeatherIcon.Typhoon) row1.addView(text(warnText, size1, textColor, bold = true))
            if (sky != null) row1.addView(text(sky, size1, textColor))
            if (temp != null) row1.addView(text(temp, size1, textColor, bold = true))
            minW[0] += context.dpi(24) + measure((sky ?: "") + (temp ?: "24°"), size1)
            if (Field.WARNING in shown && Weather.stopWork(sw)) row1.addView(tag("停工"))
        }

        val row2 = row()
        if (Field.MUSIC in shown) Format.music(s, g)?.let {
            row2.addView(icon(R.drawable.ic_music, 13, c.text2))
            row2.addView(text(it, size2, c.text2, flexible = true))
            minW[1] += context.dpi(19) + measure("Le", size2)
        }
        if (Field.LAST_APP in shown) s.lastApp?.let {
            row2.addView(icon(R.drawable.ic_last_app, 12, c.text2))
            row2.addView(text(it, size2, c.text2))
            minW[1] += context.dpi(18) + measure("Ch", size2)
        }
        if (Field.CALENDAR in shown) Format.event(s)?.let {
            row2.addView(icon(R.drawable.ic_calendar, 13, c.text2))
            row2.addView(text(it, size2, c.text2, flexible = row2.childCount == 1))
            minW[1] += context.dpi(19) + measure("25", size2)
        }
        if (row1.childCount == 0 && row2.childCount == 0) row1.addView(text("Autosign", size1, textColor))
        if (row1.childCount > 0) content.addView(row1)
        if (row2.childCount > 0) {
            content.addView(row2, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = if (row1.childCount > 0) context.dpi(6) else 0
            })
        }
        minContentWidth = maxOf(minW[0], minW[1]) + paddingLeft + paddingRight
        invalidate()
    }

    private fun measure(s: String, sizeSp: Float): Int {
        val p = Paint().apply { textSize = context.sp(sizeSp) }
        return p.measureText(s).toInt() + context.dpi(4)
    }

    private fun row() = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    private fun text(s: String, sizeSp: Float, color: Int, bold: Boolean = false, flexible: Boolean = false): TextView =
        TextView(context).apply {
            text = s
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
            setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            if (bare) setShadowLayer(context.dp(3f), 0f, 0f, if (colors?.dark == true) Color.argb(160, 0, 0, 0) else Color.argb(160, 255, 255, 255))
            layoutParams = LinearLayout.LayoutParams(
                if (flexible) 0 else LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT, if (flexible) 1f else 0f,
            ).apply { marginEnd = context.dpi(8) }
        }

    private fun icon(res: Int, sizeDp: Int, tint: Int, h: Int = sizeDp): ImageView = ImageView(context).apply {
        setImageResource(res)
        setColorFilter(tint)
        layoutParams = LinearLayout.LayoutParams(context.dpi(sizeDp), context.dpi(h)).apply { marginEnd = context.dpi(4) }
    }

    private fun weatherIcon(i: WeatherIcon, dark: Boolean): View {
        val (res, tint) = when (i) {
            WeatherIcon.BlackRain -> R.drawable.ic_rain_cloud to (if (dark) Color.WHITE else 0xFF1B1B1A.toInt())
            WeatherIcon.RedRain -> R.drawable.ic_rain_cloud to 0xFFE0453A.toInt()
            WeatherIcon.AmberRain -> R.drawable.ic_rain_cloud to 0xFFE0A21E.toInt()
            is WeatherIcon.Typhoon -> return typhoon(i.signal)
            WeatherIcon.Thunder -> R.drawable.ic_thunder to 0xFFE0A21E.toInt()
            is WeatherIcon.OtherWarning -> R.drawable.ic_warning to 0xFFE08A1E.toInt()
            WeatherIcon.Rain -> R.drawable.ic_drop to 0xFF4A90D9.toInt()
            WeatherIcon.Sun -> R.drawable.ic_sun to (if (dark) 0xFFFFC94A.toInt() else 0xFFE08A1E.toInt())
            WeatherIcon.Moon -> R.drawable.ic_moon to (if (dark) 0xFFE6E2DA.toInt() else 0xFF55524C.toInt())
        }
        return icon(res, 16, tint)
    }

    private fun typhoon(signal: String): TextView = TextView(context).apply {
        text = signal
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xFF2B2A27.toInt()); setStroke(context.dpi(1), Color.WHITE) }
        layoutParams = LinearLayout.LayoutParams(context.dpi(18), context.dpi(18)).apply { marginEnd = context.dpi(4) }
    }

    private fun tag(s: String): TextView = TextView(context).apply {
        text = s
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(Color.WHITE)
        setPadding(context.dpi(6), context.dpi(1), context.dpi(6), context.dpi(1))
        background = GradientDrawable().apply { cornerRadius = context.dp(6f); setColor(0xFFC8352B.toInt()) }
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
    }

    private fun markerView(m: Marker): View {
        val frame = FrameLayout(context)
        val color = if (m == Marker.PROXY) 0xFFC8352B.toInt() else 0xFFE08A1E.toInt()
        frame.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(color) }
        if (m == Marker.PROXY) {
            frame.addView(ImageView(context).apply { setImageResource(R.drawable.ic_link_off); setColorFilter(Color.WHITE) },
                LayoutParams(context.dpi(11), context.dpi(11), Gravity.CENTER))
        } else {
            frame.addView(TextView(context).apply {
                text = "!"; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f); gravity = Gravity.CENTER
            }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        }
        frame.layoutParams = LinearLayout.LayoutParams(context.dpi(18), context.dpi(18)).apply { marginEnd = context.dpi(6) }
        return frame
    }

    override fun onDraw(canvas: Canvas) {
        val c = colors ?: return
        val s = style
        rect.set(shadowPad.toFloat(), shadowPad.toFloat(), (width - shadowPad).toFloat(), height - shadowPad - context.dp(4f))
        if (s.shadow && s.shadowAlpha > 0f) {
            // Shadow from an opaque shape, then cleared inside so a see-through background stays see-through.
            val sc = Color.argb((s.shadowAlpha.coerceIn(0f, 1f) * 255).toInt(), Color.red(s.shadowColor), Color.green(s.shadowColor), Color.blue(s.shadowColor))
            paint.color = Color.BLACK
            paint.setShadowLayer(context.dp(s.shadowBlurDp / 2f).coerceAtLeast(0.1f), 0f, context.dp(s.shadowDyDp.toFloat()), sc)
            canvas.drawRoundRect(rect, radius, radius, paint)
            paint.clearShadowLayer()
            paint.xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.CLEAR)
            canvas.drawRoundRect(rect, radius, radius, paint)
            paint.xfermode = null
        }
        if (bare) return
        paint.color = c.bg
        canvas.drawRoundRect(rect, radius, radius, paint)
        c.border?.let {
            borderPaint.color = it
            borderPaint.strokeWidth = context.dp(1f)
            canvas.drawRoundRect(rect, radius, radius, borderPaint)
        }
    }
}
