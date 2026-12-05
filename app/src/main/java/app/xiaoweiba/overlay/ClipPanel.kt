package app.xiaoweiba.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import app.xiaoweiba.R
import app.xiaoweiba.data.ClipCfg
import kotlin.math.abs

/**
 * 剪貼板 panel (G3–G5): covers the keyboard, tabs on top, 4-column tiles that scroll.
 * Tap = paste and close. Long press = trash in the middle of the tile (tap it to delete, tap
 * anywhere else to cancel); keep holding and move = drag to reorder (auto-scrolls at the edges).
 * Pull down = close.
 */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class ClipPanel(
    context: Context,
    private var cfg: ClipCfg,
    private val bottomInset: Int,
    private val onPick: (String) -> Unit,
    private val onClose: () -> Unit,
    private val onAddTab: () -> Unit,
    private val onTabItems: (tab: Int, items: List<String>) -> Unit,
    private val onTabChosen: (Int) -> Unit,
) : FrameLayout(context) {
    private var tab = cfg.lastTab.coerceIn(0, (cfg.tabs.size - 1).coerceAtLeast(0))
    private val items = ArrayList<String>()
    private var trashPos = -1
    private var dragging = false
    private var moved = false

    private val tabRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private val rv = RecyclerView(context)
    private val adapter = TileAdapter()

    private fun dp(v: Int) = context.dpi(v)

    init {
        background = GradientDrawable().apply {
            setColor(0xFF202124.toInt())
            cornerRadii = floatArrayOf(dp(16).toFloat(), dp(16).toFloat(), dp(16).toFloat(), dp(16).toFloat(), 0f, 0f, 0f, 0f)
        }
        elevation = dp(8).toFloat()
        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(8), dp(10), 0)
        }
        // drag handle
        col.addView(View(context).apply {
            background = GradientDrawable().apply { setColor(0xFF5F6368.toInt()); cornerRadius = dp(2).toFloat() }
        }, LinearLayout.LayoutParams(dp(36), dp(4)).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = dp(6) })
        // tabs + ＋
        val head = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val hs = HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false; addView(tabRow) }
        head.addView(hs, LinearLayout.LayoutParams(0, dp(38), 1f))
        head.addView(ImageView(context).apply {
            setImageResource(R.drawable.ic_plus)
            setColorFilter(0xFFE8EAED.toInt())
            setPadding(dp(8), dp(8), dp(8), dp(8))
            background = GradientDrawable().apply { setColor(0xFF3C4043.toInt()); cornerRadius = dp(17).toFloat() }
            contentDescription = "新增分頁"
            setOnClickListener { onAddTab() }
        }, LinearLayout.LayoutParams(dp(34), dp(34)).apply { leftMargin = dp(6) })
        col.addView(head, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40)))
        // tiles
        rv.layoutManager = GridLayoutManager(context, 4)
        rv.adapter = adapter
        rv.clipToPadding = false
        rv.setPadding(0, dp(8), 0, dp(8) + bottomInset)
        rv.isVerticalScrollBarEnabled = true
        rv.overScrollMode = View.OVER_SCROLL_NEVER
        rv.addItemDecoration(object : RecyclerView.ItemDecoration() {
            override fun getItemOffsets(out: Rect, view: View, parent: RecyclerView, state: RecyclerView.State) {
                val h = dp(5) / 2f
                out.set(h.toInt(), h.toInt(), (dp(5) - h).toInt(), (dp(5) - h).toInt())
            }
        })
        rv.addOnItemTouchListener(object : RecyclerView.SimpleOnItemTouchListener() {
            override fun onInterceptTouchEvent(r: RecyclerView, e: MotionEvent): Boolean {
                if (trashPos < 0 || dragging || e.actionMasked != MotionEvent.ACTION_DOWN) return false
                val child = r.findChildViewUnder(e.x, e.y)
                if (child != null && r.getChildAdapterPosition(child) == trashPos) return false
                setTrash(-1)
                return true
            }
        })
        ItemTouchHelper(object : ItemTouchHelper.Callback() {
            override fun getMovementFlags(r: RecyclerView, vh: RecyclerView.ViewHolder) =
                makeMovementFlags(ItemTouchHelper.UP or ItemTouchHelper.DOWN or ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT, 0)
            override fun isLongPressDragEnabled() = true
            override fun isItemViewSwipeEnabled() = false
            override fun onSwiped(vh: RecyclerView.ViewHolder, direction: Int) {}
            override fun onMove(r: RecyclerView, from: RecyclerView.ViewHolder, to: RecyclerView.ViewHolder): Boolean {
                val a = from.bindingAdapterPosition; val b = to.bindingAdapterPosition
                if (a < 0 || b < 0) return false
                if (trashPos >= 0) setTrash(-1, from as TileHolder)
                val it = items.removeAt(a); items.add(b, it)
                adapter.notifyItemMoved(a, b)
                moved = true
                return true
            }
            override fun onSelectedChanged(vh: RecyclerView.ViewHolder?, actionState: Int) {
                super.onSelectedChanged(vh, actionState)
                if (actionState == ItemTouchHelper.ACTION_STATE_DRAG && vh is TileHolder) {
                    dragging = true; moved = false
                    vh.itemView.animate().scaleX(1.08f).scaleY(1.08f).setDuration(120).start()
                    vh.itemView.elevation = dp(10).toFloat()
                    vibrate()
                    setTrash(vh.bindingAdapterPosition, vh)
                }
            }
            override fun clearView(r: RecyclerView, vh: RecyclerView.ViewHolder) {
                super.clearView(r, vh)
                vh.itemView.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
                vh.itemView.elevation = 0f
                dragging = false
                if (moved) { moved = false; onTabItems(tab, items.toList()) }
            }
        }).attachToRecyclerView(rv)
        col.addView(rv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        addView(col, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        showTab(tab)
    }

    private fun vibrate() = performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)

    private fun showTab(i: Int) {
        tab = i
        trashPos = -1
        items.clear()
        cfg.tabs.getOrNull(i)?.let { items.addAll(it.items) }
        adapter.notifyDataSetChanged()
        rv.scrollToPosition(0)
        tabRow.removeAllViews()
        cfg.tabs.forEachIndexed { idx, t ->
            val on = idx == i
            tabRow.addView(TextView(context).apply {
                text = t.name
                textSize = 15f
                setTextColor(if (on) 0xFFE2703A.toInt() else 0xFFBDC1C6.toInt())
                if (on) setTypeface(typeface, android.graphics.Typeface.BOLD)
                gravity = Gravity.CENTER
                setPadding(dp(8), 0, dp(8), 0)
                background = if (on) UnderlineDrawable(0xFFE2703A.toInt(), dp(2)) else null
                setOnClickListener { if (idx != tab) { showTab(idx); onTabChosen(idx) } }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)))
        }
    }

    /** Show the trash on one tile (or none) and dim the rest. */
    private fun setTrash(pos: Int, holder: TileHolder? = null) {
        trashPos = pos
        for (k in 0 until rv.childCount) {
            val h = rv.getChildViewHolder(rv.getChildAt(k)) as? TileHolder ?: continue
            h.apply(h.bindingAdapterPosition)
        }
        holder?.apply(if (pos >= 0) pos else holder.bindingAdapterPosition)
    }

    // ---------- pull down to close ----------
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downY = 0f; private var downX = 0f
    private var pulling = false
    private var vt: VelocityTracker? = null

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; pulling = false }
            MotionEvent.ACTION_MOVE -> {
                val dy = e.rawY - downY; val dx = e.rawX - downX
                val onTiles = e.y > rv.top
                if (!dragging && dy > slop && dy > abs(dx) * 1.5f && (!onTiles || !rv.canScrollVertically(-1))) {
                    pulling = true
                    vt = VelocityTracker.obtain()
                    return true
                }
            }
        }
        return false
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!pulling) return true
        vt?.addMovement(e)
        val dy = (e.rawY - downY).coerceAtLeast(0f)
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> translationY = dy
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                vt?.computeCurrentVelocity(1000)
                val fast = (vt?.yVelocity ?: 0f) > dp(800)
                vt?.recycle(); vt = null
                pulling = false
                if (e.actionMasked == MotionEvent.ACTION_UP && (dy > dp(80) || fast)) {
                    animate().translationY(height.toFloat()).setDuration(150).withEndAction { onClose() }.start()
                } else animate().translationY(0f).setDuration(150).start()
            }
        }
        return true
    }

    // ---------- tiles ----------
    private inner class TileHolder(val box: FrameLayout, val label: TextView, val trash: FrameLayout) : RecyclerView.ViewHolder(box) {
        fun apply(pos: Int) {
            val t = items.getOrNull(pos) ?: return
            label.text = t
            (box.background as GradientDrawable).setColor(cfg.colorOf(t) ?: 0xFF3C4043.toInt())
            val withTrash = trashPos >= 0 && pos == trashPos
            trash.visibility = if (withTrash) View.VISIBLE else View.GONE
            label.alpha = if (withTrash) 0.35f else 1f
            box.alpha = if (trashPos >= 0 && !withTrash) 0.55f else 1f
        }
    }

    private inner class TileAdapter : RecyclerView.Adapter<TileHolder>() {
        override fun getItemCount() = items.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): TileHolder {
            val box = FrameLayout(context).apply {
                background = GradientDrawable().apply { cornerRadius = dp(8).toFloat() }
                layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42))
            }
            val label = TextView(context).apply {
                setTextColor(Color.WHITE); textSize = 13f; gravity = Gravity.CENTER
                maxLines = 1; ellipsize = TextUtils.TruncateAt.END
                setPadding(dp(4), 0, dp(4), 0)
            }
            box.addView(label, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            val trash = FrameLayout(context).apply {
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xFFD93025.toInt()) }
                contentDescription = "刪除"
                addView(ImageView(context).apply { setImageResource(R.drawable.ic_trash); setColorFilter(Color.WHITE) },
                    FrameLayout.LayoutParams(dp(16), dp(16), Gravity.CENTER))
                visibility = View.GONE
            }
            box.addView(trash, FrameLayout.LayoutParams(dp(30), dp(30), Gravity.CENTER))
            val h = TileHolder(box, label, trash)
            box.setOnClickListener {
                val p = h.bindingAdapterPosition
                if (p < 0) return@setOnClickListener
                if (trashPos >= 0) setTrash(-1) else onPick(items[p])
            }
            trash.setOnClickListener {
                val p = h.bindingAdapterPosition
                if (p < 0 || p != trashPos) return@setOnClickListener
                items.removeAt(p)
                trashPos = -1
                notifyItemRemoved(p)
                setTrash(-1)
                onTabItems(tab, items.toList())
            }
            return h
        }
        override fun onBindViewHolder(h: TileHolder, position: Int) = h.apply(position)
    }

    private class UnderlineDrawable(color: Int, private val thick: Int) : android.graphics.drawable.Drawable() {
        private val p = android.graphics.Paint().apply { this.color = color }
        override fun draw(c: android.graphics.Canvas) {
            val b = bounds
            c.drawRect(b.left + b.width() * 0.15f, (b.bottom - thick).toFloat(), b.right - b.width() * 0.15f, b.bottom.toFloat(), p)
        }
        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(cf: android.graphics.ColorFilter?) {}
        @Deprecated("Deprecated in Java")
        override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
    }
}
