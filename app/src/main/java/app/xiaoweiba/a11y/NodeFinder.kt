package app.xiaoweiba.a11y

import android.view.accessibility.AccessibilityNodeInfo

/** Exact, case-insensitive label matching on the accessibility tree (spec 6.3). */
object NodeFinder {
    data class Labeled(val label: String, val kind: String, val node: AccessibilityNodeInfo)

    private fun idOf(n: AccessibilityNodeInfo): String? = n.viewIdResourceName?.substringAfter(":id/")

    fun matches(n: AccessibilityNodeInfo, label: String): Boolean {
        val l = label.trim()
        if (l.isEmpty()) return false
        return n.contentDescription?.toString()?.trim()?.equals(l, true) == true ||
            (n.text?.toString()?.trim()?.equals(l, true) == true && !n.isEditable) ||
            idOf(n)?.equals(l, true) == true ||
            n.viewIdResourceName?.equals(l, true) == true
    }

    inline fun walk(root: AccessibilityNodeInfo?, limit: Int = 4000, visit: (AccessibilityNodeInfo) -> Boolean) {
        if (root == null) return
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var count = 0
        while (queue.isNotEmpty() && count < limit) {
            val n = queue.removeFirst()
            count++
            if (!visit(n)) return
            for (i in 0 until n.childCount) n.getChild(i)?.let { queue.add(it) }
        }
    }

    /** The biggest visible scrollable view (the conversation list). */
    fun mainScroller(root: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        var best: AccessibilityNodeInfo? = null
        var bestArea = 0L
        val r = android.graphics.Rect()
        walk(root) { n ->
            if (n.isScrollable && n.isVisibleToUser) {
                n.getBoundsInScreen(r)
                val a = r.width().toLong() * r.height()
                if (a > bestArea) { bestArea = a; best = n }
            }
            true
        }
        return best
    }

    /** The visible match lowest on screen (e.g. the read-aloud key of the newest reply). */
    fun findLowest(root: AccessibilityNodeInfo?, labels: List<String>): AccessibilityNodeInfo? {
        if (labels.isEmpty()) return null
        var best: AccessibilityNodeInfo? = null
        var bestY = Int.MIN_VALUE
        val r = android.graphics.Rect()
        walk(root) { n ->
            if (n.isVisibleToUser && labels.any { matches(n, it) }) {
                n.getBoundsInScreen(r)
                if (r.bottom > bestY) { bestY = r.bottom; best = n }
            }
            true
        }
        return best
    }

    fun find(root: AccessibilityNodeInfo?, labels: List<String>): AccessibilityNodeInfo? {
        if (labels.isEmpty()) return null
        var hit: AccessibilityNodeInfo? = null
        walk(root) { n ->
            if (n.isVisibleToUser && labels.any { matches(n, it) }) { hit = n; false } else true
        }
        return hit
    }

    fun findEditable(root: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        root?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.let { if (it.isEditable) return it }
        var hit: AccessibilityNodeInfo? = null
        walk(root) { n -> if (n.isEditable && n.isVisibleToUser) { hit = n; false } else true }
        return hit
    }

    /** Every button-ish node with a usable name, for the detect test (C1d). */
    fun buttons(root: AccessibilityNodeInfo?): List<Labeled> {
        val out = LinkedHashMap<String, Labeled>()
        walk(root) { n ->
            if (n.isVisibleToUser && (n.isClickable || n.className?.contains("Button") == true) && !n.isEditable) {
                val desc = n.contentDescription?.toString()?.trim()
                val text = n.text?.toString()?.trim()
                val id = idOf(n)
                val pick = when {
                    !desc.isNullOrEmpty() -> Labeled(desc, "desc", n)
                    !text.isNullOrEmpty() && text.length <= 40 -> Labeled(text, "text", n)
                    // Cards / list rows: the click target has no name itself, its children carry the text.
                    else -> childText(n)?.let { Labeled(it, "text", n) } ?: id?.takeIf { it.isNotEmpty() }?.let { Labeled(it, "id", n) }
                }
                if (pick != null && pick.label.lowercase() !in out) out[pick.label.lowercase()] = pick
            }
            true
        }
        return out.values.toList()
    }

    /** First short text (or description) inside [n], e.g. "Stopped" on a status card. */
    private fun childText(n: AccessibilityNodeInfo): String? {
        var hit: String? = null
        walk(n, limit = 60) { c ->
            if (c !== n && c.isVisibleToUser && !c.isEditable) {
                val t = c.text?.toString()?.trim()?.takeIf { it.isNotEmpty() && it.length <= 40 }
                    ?: c.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() && it.length <= 40 }
                if (t != null) { hit = t; return@walk false }
            }
            true
        }
        return hit
    }

    fun clickable(n: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var cur: AccessibilityNodeInfo? = n
        var depth = 0
        while (cur != null && depth < 6) {
            if (cur.isClickable) return cur
            cur = cur.parent; depth++
        }
        return null
    }
}
