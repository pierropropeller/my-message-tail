package app.xiaoweiba.overlay

import app.xiaoweiba.a11y.NodeFinder
import kotlinx.coroutines.flow.first
import android.content.Intent
import android.graphics.PixelFormat
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import app.xiaoweiba.a11y.A11yState
import app.xiaoweiba.a11y.AutoSendService
import app.xiaoweiba.a11y.SendResult
import app.xiaoweiba.collect.DataHub
import app.xiaoweiba.collect.Format
import app.xiaoweiba.collect.Payload
import app.xiaoweiba.data.DisplayMode
import app.xiaoweiba.data.Field
import app.xiaoweiba.data.Pos
import app.xiaoweiba.data.Store
import app.xiaoweiba.data.TargetApp
import app.xiaoweiba.health.Health
import app.xiaoweiba.health.Marker
import app.xiaoweiba.ui.MainActivity
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Owns every overlay window. Lives inside the accessibility service (TYPE_ACCESSIBILITY_OVERLAY). */
class OverlayController(private val service: AutoSendService) {
    private val ctx = service
    private val wm = service.getSystemService(WindowManager::class.java)
    private val type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
    private val toast = OverlayToast(ctx, wm, type)
    private val jobs = mutableListOf<Job>()

    private var bar: StatusBarView? = null
    private var barParams: WindowManager.LayoutParams? = null
    private var button: FloatButtonView? = null
    private var buttonParams: WindowManager.LayoutParams? = null
    private var buttonPkg: String? = null
    private var detect: DetectOverlay? = null
    private var busy = false

    fun start() {
        fun <T> watch(f: Flow<T>) { jobs += service.scope.launch { f.collect { render() } } }
        watch(Store.state)
        watch(A11yState.foreground)
        watch(A11yState.pageOk)
        watch(A11yState.imeHeight)
        watch(A11yState.detectPkg)
        watch(A11yState.anyForeground)
        watch(DataHub.snapshot)
        watch(Health.proxy)
        watch(Health.claude)
        jobs += service.scope.launch { while (isActive) { delay(30_000); render() } }
    }

    fun destroy() {
        jobs.forEach { it.cancel() }
        removeBar(); closeClip(); holdEnd(true); removeButton(); toast.dismiss(); detect?.dismiss(); detect = null
    }

    private fun currentApp(): TargetApp? = Store.current.app(A11yState.foreground.value)

    private fun flags() = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN

    private fun render() {
        val app = currentApp()
        val visible = app != null && A11yState.pageOk.value
        val marker = Health.marker(app?.pkg)
        if (visible && app!!.barOn) showBar(app, marker) else removeBar()
        if (visible && app!!.buttonOn) showButton(app, marker) else { closeClip(); removeButton() }
        if (clip != null && (clipPkg != app?.pkg || (clipIme > 0 && A11yState.imeHeight.value == 0))) closeClip()
        renderDetect(app)
    }

    // ---------- status bar ----------
    private fun showBar(app: TargetApp, marker: Marker?) {
        val g = Store.current.global
        val v = bar ?: StatusBarView(ctx).also { bar = it }
        v.bind(DataHub.snapshot.value, g, app.bar, marker)
        val area = ctx.screenArea()
        val maxW = area.width - area.left - area.right - ctx.dpi(16) + v.shadowPad * 2
        val minW = v.minContentWidth.coerceAtMost(maxW)
        val w = (minW + (maxW - minW) * app.bar.width.coerceIn(0f, 1f)).toInt()
        val p = barParams ?: WindowManager.LayoutParams(w, WindowManager.LayoutParams.WRAP_CONTENT, type, flags(), PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.START
        }.also { barParams = it }
        p.width = w
        if (v.parent == null) {
            val pos = g.barPos
            v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            val h = v.measuredHeight
            if (pos == null) {
                p.x = (area.width - w) / 2
                p.y = area.top + ctx.dpi(56) - v.shadowPad
            } else {
                p.x = (pos.x * (area.width - w)).toInt()
                p.y = (pos.y * (area.height - h)).toInt()
            }
            clamp(p, w, h)
            Drag(v, wm, p, locked = { lockOf(bar = true) },
                clamp = { clamp(it, v.width, v.height) },
                onTap = { onBarTap() },
                onLongPress = { toggleLock(bar = true) },
                onDragEnd = {
                    val a = ctx.screenArea()
                    Store.global { it.copy(barPos = Pos(p.x / (a.width - v.width).coerceAtLeast(1).toFloat(), p.y / (a.height - v.height).coerceAtLeast(1).toFloat())) }
                })
            runCatching { wm.addView(v, p) }
        } else {
            runCatching { wm.updateViewLayout(v, p) }
        }
    }

    private fun removeBar() {
        bar?.let { if (it.parent != null) runCatching { wm.removeView(it) } }
        bar = null; barParams = null
    }

    private fun onBarTap() {
        val app = currentApp() ?: return
        // Only the bar is on: tapping it does the button's job (spec 6.1).
        if (!app.buttonOn) send(app)
    }

    // ---------- button ----------
    private fun showButton(app: TargetApp, marker: Marker?) {
        if (buttonPkg != app.pkg) removeButton()
        val v = button ?: FloatButtonView(ctx).also { button = it; buttonPkg = app.pkg }
        v.bind(app.button, marker, a11yOff = false)
        v.busy = busy
        val size = v.totalSize
        val area = ctx.screenArea()
        // NO_LIMITS: the window's transparent shadow margin may hang off the screen, so the
        // circle itself can touch the edge (otherwise the system pushes the window back in).
        val p = buttonParams ?: WindowManager.LayoutParams(size, size, type, flags() or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.START
        }.also { buttonParams = it }
        p.width = size; p.height = size
        val base = app.buttonPos?.let { Pair((it.x * (area.width - size)).toInt(), (it.y * (area.height - size)).toInt()) }
            ?: Pair(area.width - area.right - size + v.pad - ctx.dpi(app.button.edgeDp), area.height - area.bottom - size - ctx.dpi(120))
        if (v.parent == null || !draggingButton) {
            p.x = base.first; p.y = base.second
            // Keyboard up: lift the button above it, put it back when the keyboard closes.
            clampButton(p, v, app.button)
        }
        if (v.parent == null) {
            Drag(v, wm, p, locked = { lockOf(bar = false) },
                clamp = { draggingButton = true; clampButton(it, v, Store.current.app(app.pkg)?.button ?: app.button) },
                onTap = { if (clip != null) closeClip() else currentApp()?.let { send(it) } },
                onLongPress = { if (clip == null) toggleLock(bar = false) },
                onDragEnd = { draggingButton = false; snapAndSave(v, p) },
                hold = object : Drag.Hold {
                    override fun start() = holdStart(v)
                    override fun move(dx: Float, dy: Float) {
                        main.removeCallbacks(holdTimeout); main.postDelayed(holdTimeout, HOLD_MAX_MS)
                        if (gesture?.update(dx, dy) == true) vibrate(10)
                    }
                    override fun end(dx: Float, dy: Float, cancelled: Boolean) = holdEnd(cancelled)
                })
            runCatching { wm.addView(v, p) }
        } else runCatching { wm.updateViewLayout(v, p) }
    }

    private var draggingButton = false

    // ---------- long press: lock / 取消 / 剪貼板 (G1–G3) ----------
    private var gesture: GestureView? = null
    private var clip: ClipPanel? = null
    private var clipPkg: String? = null

    private fun holdStart(v: FloatButtonView): Boolean {
        if (clip != null || busy) return false
        val g = Store.current.global
        val showLock = g.lockGesture
        val showClip = g.clip.tabs.isNotEmpty()
        if (!showLock && !showClip) return false
        val loc = IntArray(2).also { v.getLocationOnScreen(it) }
        val gv = GestureView(ctx, loc[0] + v.width / 2f, loc[1] + v.height / 2f, ctx.dp(v.style.sizeDp.toFloat()),
            ctx.dp(g.clip.distanceDp().toFloat()), showLock, showClip, lockOf(bar = false), v)
        val f = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or flags() or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        val lp = WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, type, f, PixelFormat.TRANSLUCENT)
            .apply { gravity = Gravity.TOP or Gravity.START }
        if (runCatching { wm.addView(gv, lp) }.isFailure) return false
        gesture = gv
        vibrate(20)
        // Safety net: if the finger's events stop (home / recents gesture took the touch), don't
        // leave the hints on screen.
        main.removeCallbacks(holdTimeout); main.postDelayed(holdTimeout, HOLD_MAX_MS)
        return true
    }

    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private val holdTimeout = Runnable { holdEnd(true) }
    private val HOLD_MAX_MS = 8_000L

    private fun holdEnd(cancelled: Boolean) {
        main.removeCallbacks(holdTimeout)
        val gv = gesture ?: return
        gesture = null
        runCatching { wm.removeView(gv) }
        if (cancelled) return
        when (gv.zone) {
            HoldZone.LOCK -> toggleLock(bar = false)
            HoldZone.CLIP -> openClip()
            else -> {}
        }
    }

    private fun openClip() {
        val pkg = A11yState.foreground.value ?: return
        closeClip()
        val g = Store.current.global
        val area = ctx.screenArea()
        val ime = A11yState.imeHeight.value
        val h = if (ime > ctx.dpi(120)) ime else ctx.dpi(300) + area.bottom
        val panel = ClipPanel(ctx, g.clip, bottomInset = if (ime > ctx.dpi(120)) 0 else area.bottom,
            onPick = { text ->
                closeClip()
                service.scope.launch {
                    if (service.insertText(pkg, text)) vibrate(20) else toast.show(ToastKind.ERROR, "貼不上，已複製", "原因") { openPasteLog() }
                }
            },
            onClose = { closeClip() },
            onAddTab = {
                closeClip()
                ctx.startActivity(Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, 1)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
            },
            onTabItems = { t, list ->
                Store.global { gl -> gl.copy(clip = gl.clip.copy(tabs = gl.clip.tabs.mapIndexed { i, tb -> if (i == t) tb.copy(items = list) else tb })) }
            },
            onTabChosen = { t -> Store.global { gl -> gl.copy(clip = gl.clip.copy(lastTab = t)) } },
        )
        val lp = WindowManager.LayoutParams(area.width, h, type, flags() or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0; y = area.height - h
        }
        if (runCatching { wm.addView(panel, lp) }.isFailure) return
        clip = panel; clipPkg = pkg; clipIme = ime
        // Keep the button above the panel, showing ✕.
        button?.let { b ->
            b.closeMode = true
            buttonParams?.let { bp -> runCatching { wm.removeView(b); wm.addView(b, bp) } }
        }
    }

    /** The target app is no longer in front (home, recents, another app). */
    fun leftTarget() { holdEnd(true); closeClip() }

    /** Keyboard height when the panel opened; the panel closes when that keyboard goes away. */
    private var clipIme = 0

    private fun closeClip() {
        val p = clip ?: return
        clip = null; clipPkg = null
        runCatching { wm.removeView(p) }
        button?.closeMode = false
    }

    private fun snapAndSave(v: FloatButtonView, p: WindowManager.LayoutParams) {
        val area = ctx.screenArea()
        val size = v.totalSize
        val style = buttonPkg?.let { Store.current.app(it) }?.button
        if (style == null || style.snapEdge) {
            val edge = ctx.dpi(style?.edgeDp ?: 8)
            val leftX = area.left - v.pad + edge
            val rightX = area.width - area.right - size + v.pad - edge
            p.x = if (p.x + size / 2 < area.width / 2) leftX else rightX
        }
        style?.let { clampButton(p, v, it) } ?: clamp(p, size, size)
        runCatching { wm.updateViewLayout(v, p) }
        val pkg = buttonPkg ?: return
        val pos = Pos(p.x / (area.width - size).coerceAtLeast(1).toFloat(), p.y / (area.height - size).coerceAtLeast(1).toFloat())
        Store.app(pkg) { it.copy(buttonPos = pos) }
    }

    private fun removeButton() {
        holdEnd(true)
        button?.let { if (it.parent != null) runCatching { wm.removeView(it) } }
        button = null; buttonParams = null; buttonPkg = null
    }

    /**
     * The button's window has a transparent shadow margin ([FloatButtonView.pad]) around the
     * visible circle, so bounds are measured from the circle: 0 dp = touching the keyboard /
     * the top of the screen (overlapping the target app's own send key is fine).
     */
    private fun clampButton(p: WindowManager.LayoutParams, v: FloatButtonView, style: app.xiaoweiba.data.ButtonStyle) {
        val a = ctx.screenArea()
        val size = v.totalSize
        val pad = v.pad
        val slack = ctx.dpi(12)
        p.x = p.x.coerceIn(a.left - pad - slack, (a.width - a.right - size + pad + slack).coerceAtLeast(a.left - pad - slack))
        val ime = A11yState.imeHeight.value
        val bottom = if (ime > 0) a.height - ime - ctx.dpi(style.imeGapDp) else a.height - a.bottom
        val minY = -pad + ctx.dpi(style.topGapDp)
        val maxY = (bottom - size + pad).coerceAtLeast(minY)
        p.y = p.y.coerceIn(minY, maxY)
    }

    private fun clamp(p: WindowManager.LayoutParams, w: Int, h: Int) {
        val a = ctx.screenArea()
        val slack = ctx.dpi(12)
        p.x = p.x.coerceIn(a.left - slack, (a.width - a.right - w + slack).coerceAtLeast(a.left - slack))
        p.y = p.y.coerceIn(a.top - slack, (a.height - a.bottom - h + slack).coerceAtLeast(a.top - slack))
    }

    /** Lock of the bar / button in the app in front (each app has its own). */
    private fun lockOf(bar: Boolean): Boolean {
        val g = Store.current.global
        val app = A11yState.foreground.value?.let { Store.current.app(it) } ?: return if (bar) g.barLocked else g.buttonLocked
        return if (bar) app.barLock(g) else app.buttonLock(g)
    }

    /** Each element locks on its own (long press the bar → only the bar), per app. */
    private fun toggleLock(bar: Boolean) {
        val g = Store.current.global
        if (!g.lockGesture) return
        val pkg = A11yState.foreground.value ?: return
        val nowLocked = !lockOf(bar)
        Store.app(pkg) { if (bar) it.copy(barLocked = nowLocked) else it.copy(buttonLocked = nowLocked) }
        vibrate(20)
        toast.showMini(if (nowLocked) "已鎖定" else "已解鎖")
    }

    // ---------- send ----------
    fun send(app: TargetApp, skipHealth: Boolean = false) {
        if (busy) return
        if (!skipHealth) {
            when (Health.marker(app.pkg)) {
                Marker.PROXY -> { toast.show(ToastKind.ERROR, "Proxy 異常", "仍送出") { send(app, true) }; return }
                Marker.CLAUDE -> {
                    val c = Store.current.global.claude
                    val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
                    // Already pressed 仍送出 today: don't ask again until tomorrow.
                    if (!(c.oncePerDay && c.skipDay == today)) {
                        toast.show(ToastKind.WARN, "Claude 異常", "仍送出") {
                            Store.global { it.copy(claude = it.claude.copy(skipDay = today)) }
                            send(app, true)
                        }
                        return
                    }
                }
                null -> {}
            }
        }
        if (app.displayMode != DisplayMode.ALWAYS && app.convLabels.isNotEmpty() && !A11yState.conversation.value) {
            toast.show(ToastKind.INFO, "不在對話頁"); return
        }
        busy = true; button?.busy = true
        service.scope.launch {
            // F2-01: read fresh data (cached network values are reused within their refresh period).
            withTimeoutOrNull(2500) { DataHub.refreshAll(forceNetwork = false) }
            val g = Store.current.global
            val snap = DataHub.snapshot.value
            val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
            val cur = Store.current.app(app.pkg) ?: app
            val now = app.sendFields.filter { g.available(it) }.associateWith { Format.value(it, snap, g) }
            val fields = if (!cur.onlyChanged) app.sendFields else {
                val prev = if (cur.sentDay == today) cur.sentValues else emptyMap()
                // Time always differs, so it only goes out together with something that changed.
                val changed = now.filter { (f, v) -> f != Field.TIME && v != null && v != prev[f.name] }.keys
                if (changed.isEmpty()) emptySet() else changed + (if (Field.TIME in app.sendFields) setOf(Field.TIME) else emptySet())
            }
            val text = Payload.build(snap, g, fields)
            val sentLastApp = snap.lastApp?.takeIf { Field.LAST_APP in app.sendFields && g.available(Field.LAST_APP) && text.contains(it) }
            val res = runCatching { service.send(app, text) }.getOrDefault(SendResult.PASTE_FAILED)
            busy = false; button?.busy = false
            if (cur.onlyChanged && (res == SendResult.SENT || res == SendResult.PASTED)) {
                Store.app(app.pkg) { a ->
                    val base = if (a.sentDay == today) a.sentValues else emptyMap()
                    a.copy(sentDay = today, sentValues = base + now.filterValues { it != null }.map { (f, v) -> f.name to v!! })
                }
            }
            if (res == SendResult.SENT || res == SendResult.PASTED) startTts(app.pkg)
            when (res) {
                SendResult.SENT -> { vibrate(30); sentLastApp?.let { DataHub.markLastAppSent(it) }; toast.show(ToastKind.OK, "已送出") }
                SendResult.PASTED -> { vibrate(30); sentLastApp?.let { DataHub.markLastAppSent(it) }; toast.show(ToastKind.OK, "已貼上") }
                SendResult.NO_SEND_KEY -> toast.show(ToastKind.WARN, "找不到發送鍵", "偵測") { A11yState.detectPkg.value = app.pkg }
                SendResult.PASTE_FAILED -> toast.show(ToastKind.ERROR, "貼不上，已複製", "原因") { openPasteLog() }
            }
        }
    }

    // ---------- 自動朗讀 ----------
    private var ttsJob: kotlinx.coroutines.Job? = null

    /**
     * Wait for the reply to finish (stop key shows up, then stays gone for 1.5 s), then press the
     * lowest read-aloud key. Wakes on content-change events, with a 1 s fallback, instead of polling fast.
     */
    private fun startTts(pkg: String) {
        val cfg = Store.current.app(pkg)?.tts ?: return
        if (!cfg.enabled) return
        ttsJob?.cancel()
        ttsJob = service.scope.launch {
            val stops = cfg.stops()
            val reads = cfg.reads()
            val start = System.currentTimeMillis()
            val deadline = start + cfg.maxMin.coerceIn(1, 10) * 60_000L
            var seen = false
            var goneSince = 0L
            var tick = A11yState.contentTick.value
            while (System.currentTimeMillis() < deadline) {
                withTimeoutOrNull(1000) { A11yState.contentTick.first { it != tick } }
                tick = A11yState.contentTick.value
                kotlinx.coroutines.delay(150)
                if (A11yState.anyForeground.value != pkg) return@launch
                val root = service.targetRoot(pkg) ?: continue
                val now = System.currentTimeMillis()
                if (NodeFinder.find(root, stops)?.isVisibleToUser == true) { seen = true; goneSince = 0L; continue }
                // The reply never started (or the stop key isn't set up right): give up after 20 s.
                if (!seen) { if (now - start > 20_000) return@launch else continue }
                if (goneSince == 0L) goneSince = now
                if (now - goneSince < 1500) continue
                if (cfg.skipMuted && mediaMuted()) return@launch
                if (cfg.scrollBottom) scrollToBottom(pkg, cfg)
                val key = NodeFinder.findLowest(service.targetRoot(pkg), reads)
                val target = key?.let { NodeFinder.clickable(it) }
                if (target != null && target.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)) vibrate(15)
                else toast.showMini("找不到朗讀鍵")
                return@launch
            }
        }
    }

    /**
     * Bring the newest reply into view. Only accessibility scroll actions on the app's own list,
     * never a swipe gesture, and only while that app is the active window (so nothing can land
     * on recents / home and close an app).
     */
    private fun openPasteLog() {
        ctx.startActivity(Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_PASTE_LOG, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
    }

    private suspend fun scrollToBottom(pkg: String, cfg: app.xiaoweiba.data.TtsCfg) {
        val conv = Store.current.app(pkg)?.convLabels.orEmpty()
        // Only on the chat itself: the app must be the active window AND show its conversation page
        // (the same labels used for 只在對話頁顯示), not settings / memory / any other page of the app.
        fun front(): Boolean {
            if (A11yState.anyForeground.value != pkg) return false
            val root = service.rootInActiveWindow ?: return false
            if (root.packageName?.toString() != pkg) return false
            return conv.isEmpty() || NodeFinder.find(root, conv) != null
        }
        if (!front()) return
        NodeFinder.find(service.targetRoot(pkg), cfg.jumps())?.takeIf { it.isVisibleToUser }?.let { n ->
            NodeFinder.clickable(n)?.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
            kotlinx.coroutines.delay(600)
        }
        val down = android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN.id
        val fwd = android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
        repeat(25) {
            if (!front()) return
            val list = NodeFinder.mainScroller(service.targetRoot(pkg)) ?: return
            val ids = list.actionList.map { it.id }
            // SCROLL_DOWN says the direction outright; FORWARD is the fallback. Neither offered = already at the end.
            val act = when { down in ids -> down; fwd in ids -> fwd; else -> return }
            val before = childTops(list)
            if (!list.performAction(act)) return
            kotlinx.coroutines.delay(250)
            if (act == fwd && before.isNotEmpty()) {
                // Some chat lists are upside down: "forward" goes to older messages. Undo and stop.
                list.refresh()
                val after = childTops(list)
                val moved = before.keys.firstOrNull { it in after }?.let { k -> after.getValue(k) - before.getValue(k) }
                if (moved != null && moved > 0) {
                    list.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
                    return
                }
            }
        }
    }

    /** (signature, top) of each child of the list, to see which way it moved. */
    private fun childTops(list: android.view.accessibility.AccessibilityNodeInfo): Map<String, Int> {
        val out = HashMap<String, Int>()
        val r = android.graphics.Rect()
        for (i in 0 until list.childCount) {
            val c = list.getChild(i) ?: continue
            val sig = (c.text ?: c.contentDescription)?.toString()?.take(40) ?: continue
            c.getBoundsInScreen(r); out[sig] = r.top
        }
        return out
    }

    private fun mediaMuted(): Boolean {
        val am = ctx.getSystemService(android.media.AudioManager::class.java) ?: return false
        return am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) == 0
    }

    private fun vibrate(ms: Long) {
        val g = Store.current.global
        if (!g.vibrate) return
        val v = ctx.getSystemService(Vibrator::class.java) ?: return
        val amp = (g.vibeStrength.coerceIn(1, 100) * 255 / 100).coerceIn(1, 255)
        // Without amplitude control, a stronger setting means a longer pulse.
        val len = if (v.hasAmplitudeControl()) ms else (ms * g.vibeStrength.coerceIn(10, 100) / 50).coerceAtLeast(5)
        runCatching { v.vibrate(VibrationEffect.createOneShot(len, if (v.hasAmplitudeControl()) amp else VibrationEffect.DEFAULT_AMPLITUDE)) }
    }

    // ---------- detect test (C1d) ----------
    private fun renderDetect(app: TargetApp?) {
        val pkg = A11yState.detectPkg.value
        // The detect target may not have any overlay enabled yet, so use the raw foreground app.
        val fg = A11yState.anyForeground.value
        if (pkg != null && (fg == pkg || app?.pkg == pkg)) {
            val d = detect ?: DetectOverlay(ctx, wm, type, pkg,
                scan = { service.scanButtons(pkg) },
                onDone = {
                    A11yState.detectPkg.value = null
                    A11yState.detectSlot.value = null
                    ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
                    service.recheck()
                }).also { detect = it }
            d.showPill()
        } else {
            detect?.dismiss(); detect = null
        }
    }
}
