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
                    !id.isNullOrEmpty() -> Labeled(id, "id", n)
                    else -> null
                }
                if (pick != null && pick.label.lowercase() !in out) out[pick.label.lowercase()] = pick
            }
            true
        }
        return out.values.toList()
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
