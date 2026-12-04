package app.xiaoweiba.a11y

import app.xiaoweiba.data.PasteLog
import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import app.xiaoweiba.collect.DataHub
import app.xiaoweiba.collect.LastAppSource
import app.xiaoweiba.data.DisplayMode
import app.xiaoweiba.data.Store
import app.xiaoweiba.data.TargetApp
import app.xiaoweiba.health.Health
import app.xiaoweiba.overlay.OverlayController
import app.xiaoweiba.service.StatusService
import app.xiaoweiba.service.Wake
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay

enum class SendResult { SENT, PASTED, NO_SEND_KEY, PASTE_FAILED }

/**
 * Detects the foreground target app and its conversation page (event driven, debounced 300 ms),
 * hosts the overlays, and performs paste + send.
 */
class AutoSendService : AccessibilityService() {
    private val main = Handler(Looper.getMainLooper())
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var overlay: OverlayController? = null
    private var imePackages: Set<String> = emptySet()
    private var lastAppPkg: String? = null
    private var hideRunnable: Runnable? = null

    private val check = Runnable { evaluate() }

    override fun onServiceConnected() {
        super.onServiceConnected()
        A11yState.service = this
        A11yState.connected.value = true
        imePackages = LastAppSource.imes(this)
        if (!Store.current.global.onDemand) Wake.enter(this)
        overlay = OverlayController(this).also { it.start() }
        schedule(0)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: return
        // Our own overlay windows produce content events; ignore those, but not our activity opening.
        if (pkg == packageName && event.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) return
        // Another app / home / recents came up: close the clipboard right away, not after the hide delay.
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && pkg != packageName && pkg !in imePackages &&
            pkg != A11yState.foreground.value) overlay?.leftTarget()
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            // Content changes elsewhere are noise; only the current target app matters.
            if (Store.current.app(pkg) == null && A11yState.foreground.value == null) return
            A11yState.contentTick.value = A11yState.contentTick.value + 1
        }
        schedule(300)
    }

    private fun schedule(delayMs: Long) {
        main.removeCallbacks(check)
        main.postDelayed(check, delayMs)
    }

    /** (package of the active app window, its root, IME height). */
    private fun scan(): Triple<String?, AccessibilityNodeInfo?, Int> {
        var root: AccessibilityNodeInfo? = null
        var ime = 0
        val ws = runCatching { windows }.getOrDefault(emptyList())
        val apps = ws.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
        val active = apps.firstOrNull { it.isActive || it.isFocused } ?: apps.firstOrNull()
        root = active?.root
        ws.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }?.let {
            val r = Rect(); it.getBoundsInScreen(r); ime = r.height()
        }
        if (root == null) root = rootInActiveWindow
        var pkg = root?.packageName?.toString()
        if (pkg != null && pkg in imePackages) pkg = A11yState.foreground.value
        return Triple(pkg, root, ime)
    }

    fun targetRoot(pkg: String): AccessibilityNodeInfo? {
        val ws = runCatching { windows }.getOrDefault(emptyList())
        ws.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            .mapNotNull { it.root }.firstOrNull { it.packageName?.toString() == pkg }?.let { return it }
        return rootInActiveWindow?.takeIf { it.packageName?.toString() == pkg }
    }

    private fun evaluate() {
        val (pkg, root, ime) = scan()
        A11yState.imeHeight.value = ime
        if (pkg == null) return
        if (pkg == packageName) {
            Wake.enter(this)
            // Our settings screen is in front: hide overlays.
            setState(null, page = false, conv = false, immediate = true)
            return
        }
        A11yState.anyForeground.value = pkg
        val app = Store.current.app(pkg)
        if (pkg != lastAppPkg && app == null) DataHub.refreshLastApp()
        lastAppPkg = pkg
        if (app != null && app.active) Wake.enter(this)
        else if (pkg !in imePackages && pkg != "com.android.systemui") Wake.leave(this)
        if (app == null || !app.active) {
            setState(null, page = false, conv = false, immediate = true)
            return
        }
        val conv = NodeFinder.find(root, app.convLabels) != null
        val ok = when (app.displayMode) {
            DisplayMode.ALWAYS -> true
            // No labels set up yet: behave like ALWAYS, otherwise nothing would ever show.
            DisplayMode.CONVERSATION -> app.convLabels.isEmpty() || conv
            DisplayMode.CONTENT -> app.sendKeyLabels.isEmpty() || NodeFinder.find(root, app.sendKeyLabels) != null
        }
        setState(pkg, ok, conv, immediate = false)
    }

    private fun setState(pkg: String?, page: Boolean, conv: Boolean, immediate: Boolean) {
        if (A11yState.foreground.value != pkg) {
            DataHub.currentTarget = pkg
            if (pkg != null) app.xiaoweiba.health.VpnAuto.onEnter(this, pkg)
        }
        val apply = {
            A11yState.foreground.value = pkg
            A11yState.pageOk.value = page
            A11yState.conversation.value = conv
            Health.conversationPkg = if (pkg != null && (conv || page)) pkg else null
        }
        hideRunnable?.let { main.removeCallbacks(it) }
        hideRunnable = null
        val wasShowing = A11yState.foreground.value != null && A11yState.pageOk.value
        val nowShowing = pkg != null && page
        if (wasShowing && !nowShowing && !immediate) {
            // Wait 500 ms and re-check before hiding to avoid flicker during animations / IME.
            val r = Runnable { main.removeCallbacks(check); evaluateHideConfirm() }
            hideRunnable = r
            main.postDelayed(r, 500)
            return
        }
        apply()
    }

    private fun evaluateHideConfirm() {
        val (pkg, root, _) = scan()
        val app = Store.current.app(pkg)
        if (app == null || !app.active) {
            A11yState.foreground.value = null; A11yState.pageOk.value = false; A11yState.conversation.value = false
            Health.conversationPkg = null; return
        }
        val conv = NodeFinder.find(root, app.convLabels) != null
        val ok = when (app.displayMode) {
            DisplayMode.ALWAYS -> true
            DisplayMode.CONVERSATION -> app.convLabels.isEmpty() || conv
            DisplayMode.CONTENT -> app.sendKeyLabels.isEmpty() || NodeFinder.find(root, app.sendKeyLabels) != null
        }
        A11yState.foreground.value = pkg
        A11yState.pageOk.value = ok
        A11yState.conversation.value = conv
        Health.conversationPkg = if (conv || ok) pkg else null
    }

    /** 剪貼板: put [text] into the target's input at the cursor, without sending. */
    /**
     * The target's text box. After switching keyboards or coming back from a picker the cached
     * node tree can be stale, so each retry drops the cache, refreshes, and looks in every window
     * of the app plus the system-wide input focus. A box that is editable but momentarily reported
     * as not visible is still used as a last resort.
     */
    private suspend fun findInput(pkg: String, t: PasteLog.Trace?): AccessibilityNodeInfo? {
        var loose: AccessibilityNodeInfo? = null
        for (attempt in 0 until 8) {
            if (attempt > 0) {
                delay(if (attempt < 3) 150L else 250L)
                if (android.os.Build.VERSION.SDK_INT >= 34) runCatching { clearCache() }
            }
            // 1) Whatever holds input focus anywhere, if it belongs to the app.
            runCatching { findFocus(AccessibilityNodeInfo.FOCUS_INPUT) }.getOrNull()
                ?.takeIf { it.isEditable && it.packageName?.toString() == pkg }?.let { f ->
                    f.refresh(); if (attempt > 0) t?.plusAssign("第 ${attempt + 1} 次才找到（輸入焦點）"); return f
                }
            // 2) Every window of the app, then the active one.
            val ws = runCatching { windows }.getOrDefault(emptyList())
            val roots = ws.mapNotNull { w -> w.root?.takeIf { it.packageName?.toString() == pkg } } +
                listOfNotNull(rootInActiveWindow?.takeIf { it.packageName?.toString() == pkg })
            for (r in roots) {
                r.refresh()
                NodeFinder.findEditable(r)?.let { if (attempt > 0) t?.plusAssign("第 ${attempt + 1} 次才找到"); return it }
                if (loose == null) NodeFinder.walk(r) { n -> if (n.isEditable) { loose = n; false } else true }
            }
            if (attempt == 0) t?.plusAssign("視窗：${ws.size} 個，屬於此 app 的 ${roots.size} 個")
        }
        loose?.let { it.refresh(); t?.plusAssign("只找到標為不可見的輸入框，照用"); return it }
        return null
    }

    suspend fun insertText(pkg: String, text: String): Boolean {
        val t = PasteLog.Trace(pkg, "剪貼板")
        val cm = getSystemService(ClipboardManager::class.java)
        cm?.setPrimaryClip(ClipData.newPlainText("Autosign", text))
        t += "目前畫面：${rootInActiveWindow?.packageName ?: "讀不到"}"
        val field = findInput(pkg, t) ?: run { t += "找不到輸入框（試了 8 次）"; return t.done(false) }
        t += "輸入框：${describe(field)}"
        field.refresh()
        val before = if (field.isShowingHintText) "" else field.text?.toString().orEmpty()
        fun squash(x: String) = x.filterNot { it.isWhitespace() }
        val want = squash(before).length + squash(text).length
        t += "聚焦：${field.performAction(AccessibilityNodeInfo.ACTION_FOCUS)}"
        val pasteOk = field.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        t += "貼上動作：${if (pasteOk) "接受" else "被拒"}"
        if (pasteOk) {
            repeat(6) {
                delay(120)
                field.refresh()
                val now = if (field.isShowingHintText) "" else field.text?.toString().orEmpty()
                if (squash(now).length >= want && squash(now).contains(squash(text))) { t += "內容已出現（${(it + 1) * 120}ms）"; return t.done(true) }
            }
            val now = if (field.isShowingHintText) "" else field.text?.toString().orEmpty()
            t += "等了 720ms 內容仍未出現（現有 ${now.length} 字，原本 ${before.length} 字）"
        }
        // Paste didn't land: write the text in at the cursor instead.
        field.refresh()
        val cur = if (field.isShowingHintText) "" else field.text?.toString().orEmpty()
        val s = field.textSelectionStart.let { if (it in 0..cur.length) it else cur.length }
        val e = field.textSelectionEnd.let { if (it in s..cur.length) it else s }
        val next = cur.substring(0, s) + text + cur.substring(e)
        val ok = field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, next)
        })
        t += "改用直接寫入：${if (ok) "成功" else "被拒"}（游標 $s–$e）"
        if (ok) field.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, Bundle().apply {
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, s + text.length)
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, s + text.length)
        })
        return t.done(ok)
    }

    private fun describe(n: AccessibilityNodeInfo): String {
        val cls = n.className?.toString()?.substringAfterLast('.') ?: "?"
        val acts = n.actionList.map { it.id }
        fun has(id: Int) = id in acts
        return "$cls" +
            (n.viewIdResourceName?.let { " #${it.substringAfterLast('/')}" } ?: "") +
            "，可編輯=${n.isEditable}，可見=${n.isVisibleToUser}" +
            "，支援貼上=${has(AccessibilityNodeInfo.ACTION_PASTE)}，支援寫入=${has(AccessibilityNodeInfo.ACTION_SET_TEXT)}"
    }

    /** Paste [payload] into the target's input and press its send key (spec 5.1). */
    suspend fun send(app: TargetApp, payload: String): SendResult {
        val cm = getSystemService(ClipboardManager::class.java)
        // Nothing new to add: just press send.
        if (payload.isEmpty()) return if (app.autoSend) pressSend(app) else SendResult.PASTED
        cm?.setPrimaryClip(ClipData.newPlainText("Autosign", payload))
        val t = PasteLog.Trace(app.pkg, "發送")
        t += "目前畫面：${rootInActiveWindow?.packageName ?: "讀不到"}"
        // The input can be missing for a moment (keyboard opening, list re-layout, stale cache).
        val field = findInput(app.pkg, t) ?: run { t += "找不到輸入框（試了 8 次）"; t.done(false); return SendResult.PASTE_FAILED }
        t += "輸入框：${describe(field)}"
        field.refresh()
        val existing = if (field.isShowingHintText) "" else field.text?.toString().orEmpty()
        // The format's lead (default two line breaks + "— ") already separates it from what was typed.
        val toInsert = payload
        field.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val end = existing.length
        field.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, Bundle().apply {
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, end)
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, end)
        })
        // Compare without spaces/line breaks: some apps tidy those up when text is pasted.
        val probe = payload.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().filterNot { it.isWhitespace() }.take(16)
        suspend fun landed(): Boolean {
            // Some apps (Compose / React Native) update the field a little later, so wait up to ~0.9 s.
            repeat(6) {
                delay(150)
                field.refresh()
                if (field.text?.toString().orEmpty().filterNot { it.isWhitespace() }.contains(probe)) return true
            }
            return false
        }
        val pasteOk = field.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        t += "貼上動作：${if (pasteOk) "接受" else "被拒"}"
        var pasted = pasteOk && landed()
        if (pasteOk) t += if (pasted) "內容已出現" else "等了 900ms 內容仍未出現（找「$probe」）"
        if (!pasted) {
            pasted = field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, existing + toInsert)
            })
            t += "改用直接寫入：${if (pasted) "成功" else "被拒"}"
        }
        t.done(pasted)
        cm?.setPrimaryClip(ClipData.newPlainText("Autosign", payload))
        if (!pasted) return SendResult.PASTE_FAILED
        if (!app.autoSend) return SendResult.PASTED
        return pressSend(app)
    }

    private suspend fun pressSend(app: TargetApp): SendResult {
        repeat(4) {
            delay(300)
            val root = targetRoot(app.pkg)
            val node = NodeFinder.find(root, app.sendKeyLabels)
            val target = node?.let { NodeFinder.clickable(it) }
            if (target != null && target.isEnabled && target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return SendResult.SENT
        }
        return SendResult.NO_SEND_KEY
    }

    fun scanButtons(pkg: String): List<NodeFinder.Labeled> = NodeFinder.buttons(targetRoot(pkg))

    /** Click the first visible, enabled node named [label] in any app window (or only in [pkg]). */
    fun clickLabel(label: String, pkg: String? = null): Boolean {
        val ws = runCatching { windows }.getOrDefault(emptyList())
        val roots = ws.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }.mapNotNull { it.root } + listOfNotNull(rootInActiveWindow)
        for (r in roots) {
            if (pkg != null && r.packageName?.toString() != pkg) continue
            val n = NodeFinder.find(r, listOf(label)) ?: continue
            val c = NodeFinder.clickable(n) ?: continue
            if (!c.isEnabled) return false
            return c.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        }
        return false
    }

    fun recheck() = schedule(0)

    override fun onInterrupt() {}

    override fun onDestroy() {
        teardown()
        super.onDestroy()
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        teardown()
        return super.onUnbind(intent)
    }

    private var torn = false
    private fun teardown() {
        if (torn) return
        torn = true
        main.removeCallbacksAndMessages(null)
        overlay?.destroy(); overlay = null
        A11yState.service = null
        A11yState.connected.value = false
        A11yState.foreground.value = null
        A11yState.pageOk.value = false
        // Background work is owned by Wake now (it keeps running in 常駐 mode).
        scope.cancel()
    }
}
