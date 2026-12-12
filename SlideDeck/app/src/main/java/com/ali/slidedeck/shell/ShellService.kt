package com.ali.slidedeck.shell

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.UiAutomation
import android.content.Context
import android.content.res.Resources
import android.graphics.Rect
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import kotlin.system.exitProcess

/**
 * Runs inside the Shizuku user-service process (shell uid), NOT in the app process.
 *
 * Engine 1 "uiautomation": builds a UiAutomation (the engine behind `adb uiautomator`) and listens to
 *   window events, so app switches, the shade and home-page swipes are seen instantly and widget
 *   bounds are exact. No AccessibilityService is registered, so OxygenOS has nothing to kill.
 * Engine 2 "polling": if UiAutomation can't be created, polls `dumpsys window` every ~450ms
 *   for the focused window. Slot positions then come from the app's tap-calibration.
 */
class ShellService() : IShellService.Stub() {

    @Suppress("UNUSED_PARAMETER")
    constructor(context: Context) : this()

    private companion object {
        const val OWN = "com.ali.slidedeck"
        const val SYSTEM_UI = "com.android.systemui"
    }

    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var automation: UiAutomation? = null
    private var callback: IShellCallback? = null
    private var launchers: Set<String> = emptySet()
    private var slotPrefix = ""
    private var lastSig: String? = null
    private var lastHome = false

    private val scanRunnable = Runnable { scan() }
    private val pollRunnable = object : Runnable {
        override fun run() {
            pollOnce()
            handler?.postDelayed(this, 450)
        }
    }

    // ── AIDL ──────────────────────────────────────────────────────────

    override fun destroy() {
        stopWatching()
        exitProcess(0)
    }

    override fun exec(command: String): String = try {
        val p = ProcessBuilder("sh", "-c", command).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText()
        p.waitFor()
        out
    } catch (e: Exception) {
        "error: ${e.message}"
    }

    override fun startWatching(callback: IShellCallback, launcherPackages: Array<String>, slotPrefix: String): Boolean {
        stopWatching()
        this.callback = callback
        this.launchers = launcherPackages.toSet()
        this.slotPrefix = slotPrefix
        lastSig = null
        val t = HandlerThread("slidedeck-watch").also { it.start() }
        thread = t
        handler = Handler(t.looper)

        val connected = try {
            connectUiAutomation(t.looper)
            true
        } catch (e: Throwable) {
            engine("polling (uiautomation: ${e.javaClass.simpleName})")
            false
        }
        if (connected) {
            engine("uiautomation")
            schedule(0)
        } else {
            handler?.post(pollRunnable)
        }
        return true
    }

    override fun stopWatching() {
        handler?.removeCallbacksAndMessages(null)
        automation?.let { ua ->
            runCatching { ua.setOnAccessibilityEventListener(null) }
            runCatching {
                UiAutomation::class.java.getDeclaredMethod("destroy").apply { isAccessible = true }.invoke(ua)
            }
        }
        automation = null
        thread?.quitSafely()
        thread = null
        handler = null
        callback = null
    }

    override fun requestScan() {
        handler?.post {
            lastSig = null
            if (automation != null) scan() else pollOnce()
        }
    }

    // ── UiAutomation engine ───────────────────────────────────────────

    private fun connectUiAutomation(looper: Looper) {
        val iface = Class.forName("android.app.IUiAutomationConnection")
        val conn = Class.forName("android.app.UiAutomationConnection")
            .getDeclaredConstructor().apply { isAccessible = true }.newInstance()
        val ua = UiAutomation::class.java
            .getDeclaredConstructor(Looper::class.java, iface)
            .apply { isAccessible = true }
            .newInstance(looper, conn) as UiAutomation

        val connect = try {
            UiAutomation::class.java.getDeclaredMethod("connect")
        } catch (_: NoSuchMethodException) {
            UiAutomation::class.java.getDeclaredMethod("connect", Int::class.javaPrimitiveType)
        }
        connect.isAccessible = true
        if (connect.parameterCount == 0) connect.invoke(ua) else connect.invoke(ua, 0)

        val info = ua.serviceInfo ?: AccessibilityServiceInfo()
        info.flags = info.flags or
            AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
            AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
        info.eventTypes = AccessibilityEvent.TYPES_ALL_MASK
        ua.serviceInfo = info
        ua.setOnAccessibilityEventListener { e -> onEvent(e.eventType, e.packageName?.toString()) }
        automation = ua
    }

    private fun onEvent(type: Int, pkg: String?) {
        if (pkg == OWN) return // our own overlay windows must never trigger a hide
        when (type) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                if (pkg !in launchers) report(false, emptyMap()) // other app / shade / dialog: hide NOW
                schedule(if (pkg in launchers) 40 else 120)
            }
            AccessibilityEvent.TYPE_WINDOWS_CHANGED -> schedule(60)
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> if (pkg in launchers) {
                report(true, emptyMap()) // home page is moving: hide until it settles
                schedule(220)
            }
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> if (pkg in launchers) schedule(140)
        }
    }

    private fun schedule(delayMs: Long) {
        val h = handler ?: return
        h.removeCallbacks(scanRunnable)
        h.postDelayed(scanRunnable, delayMs)
    }

    private fun scan() {
        val ua = automation ?: return
        val ws = runCatching { ua.windows }.getOrNull().orEmpty()
        if (ws.isEmpty()) return
        val screenH = Resources.getSystem().displayMetrics.heightPixels
        val bounds = Rect()
        var blocked = false
        var activePkg: String? = null
        val roots = ArrayList<AccessibilityNodeInfo>()

        for (w in ws) {
            val root = runCatching { w.root }.getOrNull()
            val pkg = root?.packageName?.toString()
            when (w.type) {
                AccessibilityWindowInfo.TYPE_INPUT_METHOD -> blocked = true
                AccessibilityWindowInfo.TYPE_SYSTEM -> {
                    w.getBoundsInScreen(bounds)
                    // Status/nav bars are thin; an open shade or keyguard covers a big part of the screen.
                    if (pkg == SYSTEM_UI && bounds.height() > screenH * 0.25f) blocked = true
                }
            }
            if (w.isActive && pkg != null && pkg != OWN) activePkg = pkg
            if (w.type == AccessibilityWindowInfo.TYPE_APPLICATION && root != null && pkg in launchers) roots += root
        }
        if (activePkg != null) lastHome = activePkg in launchers
        val home = lastHome && !blocked

        val slots = HashMap<Int, Rect>()
        if (home) roots.forEach { collectSlots(it, slots, 0) }
        report(home, slots)
    }

    private fun collectSlots(node: AccessibilityNodeInfo, out: MutableMap<Int, Rect>, depth: Int) {
        if (depth > 48) return
        val desc = node.contentDescription
        if (desc != null && desc.startsWith(slotPrefix)) {
            val id = desc.substring(slotPrefix.length).toIntOrNull()
            if (id != null && node.isVisibleToUser) {
                val r = Rect()
                node.getBoundsInScreen(r)
                if (!r.isEmpty) out[id] = r
            }
            return
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collectSlots(child, out, depth + 1)
        }
    }

    // ── Polling fallback ──────────────────────────────────────────────

    private fun pollOnce() {
        val line = exec("dumpsys window | grep mCurrentFocus | head -1").trim()
        if (line.isEmpty() || line.contains("=null")) return // keep last known state
        val lower = line.lowercase()
        val shade = "notificationshade" in lower || "statusbar" in lower || "keyguard" in lower
        val home = !shade && launchers.any { lower.contains("$it/") }
        lastHome = home
        report(home, emptyMap())
    }

    // ── Reporting ─────────────────────────────────────────────────────

    private fun report(home: Boolean, slots: Map<Int, Rect>) {
        val sorted = slots.entries.sortedBy { it.key }
        val sig = "$home|" + sorted.joinToString(";") { "${it.key}:${it.value.flattenToString()}" }
        if (sig == lastSig) return
        lastSig = sig
        val ids = IntArray(sorted.size) { sorted[it].key }
        val rects = IntArray(sorted.size * 4)
        sorted.forEachIndexed { i, e ->
            rects[i * 4] = e.value.left
            rects[i * 4 + 1] = e.value.top
            rects[i * 4 + 2] = e.value.right
            rects[i * 4 + 3] = e.value.bottom
        }
        runCatching { callback?.onHomeState(home, ids, rects) }
    }

    private fun engine(status: String) {
        runCatching { callback?.onEngine(status) }
    }
}
