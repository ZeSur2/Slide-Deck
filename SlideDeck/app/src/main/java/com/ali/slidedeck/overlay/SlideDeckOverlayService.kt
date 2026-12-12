package com.ali.slidedeck.overlay

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.Typeface
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.core.content.ContextCompat
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.ali.slidedeck.R
import com.ali.slidedeck.data.AppCatalog
import com.ali.slidedeck.data.DeckConfig
import com.ali.slidedeck.data.DeckStore
import com.ali.slidedeck.data.Folder
import com.ali.slidedeck.shell.IShellCallback
import com.ali.slidedeck.shell.IShellService
import com.ali.slidedeck.shell.ShizukuClient
import com.ali.slidedeck.widget.SlotWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Lightweight foreground host for the folder layer.
 *
 * Detection: the Shizuku helper (see ShellService) reports "Smart Launcher home is in front" plus exact
 * widget bounds. If Shizuku isn't running, UsageStatsManager tells us the foreground package and
 * tap-calibrated bounds are used. Folder windows exist ONLY while home is confirmed; any other app, the
 * shade, the keyboard or a home-page swipe removes them immediately.
 */
class SlideDeckOverlayService : Service() {

    companion object {
        const val ACTION_CALIBRATE = "com.ali.slidedeck.CALIBRATE"
        private const val CHANNEL = "slidedeck_layer"
        private const val NOTIF_ID = 7
        val LAUNCHERS = setOf("ginlemon.flowerfree", "ginlemon.flowerpro")

        val running = MutableStateFlow(false)
        val engine = MutableStateFlow("off")

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, SlideDeckOverlayService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, SlideDeckOverlayService::class.java))
        }

        fun calibrate(context: Context) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, SlideDeckOverlayService::class.java).setAction(ACTION_CALIBRATE),
            )
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var wm: WindowManager

    private var config = DeckConfig()
    private var shell: IShellService? = null
    private var shellHome = false
    private var liveSlots: Map<Int, Rect> = emptyMap()
    private var usageHome = false
    private var lastUsagePkg: String? = null

    private val windows = HashMap<Int, SlotWindow>()
    private var calibration: View? = null
    private var pendingCalibration = false

    /** appWidgetId of the open (or opening) slot, null if none. */
    val expanded = MutableStateFlow<Int?>(null)

    private val modeId: Int by lazy { pickHighRefreshMode() }

    private val callback = object : IShellCallback.Stub() {
        override fun onHomeState(onHome: Boolean, slotIds: IntArray, rects: IntArray) {
            val map = HashMap<Int, Rect>()
            slotIds.forEachIndexed { i, id ->
                map[id] = Rect(rects[i * 4], rects[i * 4 + 1], rects[i * 4 + 2], rects[i * 4 + 3])
            }
            main.post {
                shellHome = onHome
                liveSlots = map
                evaluate()
            }
        }

        override fun onEngine(status: String) {
            main.post { engine.value = status }
        }
    }

    private val usagePoll = object : Runnable {
        override fun run() {
            if (shell == null) {
                usageHome = detectUsageHome()
                evaluate()
            }
            main.postDelayed(this, 500)
        }
    }

    // ── Lifecycle ─────────────────────────────────────────────────────

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WindowManager::class.java)
        running.value = true
        engine.value = "starting"
        startAsForeground()

        ShizukuClient.init(this)
        ShizukuClient.setWanted(true)

        scope.launch {
            DeckStore.flow(this@SlideDeckOverlayService).collect {
                config = it
                evaluate()
                runCatching { shell?.requestScan() }
            }
        }
        scope.launch {
            ShizukuClient.service.collect { svc ->
                shell = svc
                if (svc == null) {
                    shellHome = false
                    liveSlots = emptyMap()
                    engine.value = if (hasUsageAccess(this@SlideDeckOverlayService)) "usagestats" else "none"
                    evaluate()
                } else {
                    runCatching {
                        svc.startWatching(callback, LAUNCHERS.toTypedArray(), SlotWidgetProvider.SLOT_PREFIX)
                    }
                }
            }
        }
        main.post(usagePoll)
        scope.launch(Dispatchers.IO) { SlotWidgetProvider.refreshAll(this@SlideDeckOverlayService) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startAsForeground()
        if (intent?.action == ACTION_CALIBRATE) pendingCalibration = true
        evaluate()
        return START_STICKY
    }

    override fun onDestroy() {
        running.value = false
        engine.value = "off"
        main.removeCallbacksAndMessages(null)
        runCatching { shell?.stopWatching() }
        ShizukuClient.setWanted(false)
        closeCalibration()
        hideAll()
        scope.cancel()
        super.onDestroy()
    }

    private fun startAsForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.notif_channel), NotificationManager.IMPORTANCE_MIN)
        )
        val n = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.notif_text))
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, n)
        }
    }

    // ── Visibility logic ──────────────────────────────────────────────

    private fun evaluate() {
        val home = if (shell != null) shellHome else usageHome
        if (!home || !Settings.canDrawOverlays(this)) {
            hideAll()
            if (!home) closeCalibration()
            return
        }
        if (calibration != null) { hideAll(); return }
        if (pendingCalibration) {
            pendingCalibration = false
            showCalibration()
            if (calibration != null) { hideAll(); return }
        }

        val live = shell != null && engine.value == "uiautomation"
        val targets = HashMap<Int, Rect>()
        for (id in config.bindings.keys) {
            if (config.folderFor(id) == null) continue
            val r = liveSlots[id] ?: if (live) null else config.slotBounds[id]
                ?.takeIf { it.size == 4 }?.let { Rect(it[0], it[1], it[2], it[3]) }
            if (r != null && !r.isEmpty) targets[id] = r
        }
        for ((id, r) in targets) {
            val folder = config.folderFor(id) ?: continue
            val existing = windows[id]
            if (existing == null) {
                runCatching { SlotWindow(id, folder, r) }.getOrNull()?.let { windows[id] = it }
            } else {
                existing.setFolder(folder)
                existing.place(r)
            }
        }
        windows.keys.filter { it !in targets }.toList().forEach { removeWindow(it) }
    }

    private fun hideAll() {
        expanded.value = null
        windows.keys.toList().forEach { removeWindow(it) }
    }

    private fun removeWindow(id: Int) {
        windows.remove(id)?.dispose()
    }

    private fun launchApp(component: String) {
        val intent = AppCatalog.launchIntent(this, component) ?: return
        expanded.value = null
        runCatching { startActivity(intent) }
    }

    // ── UsageStats fallback ───────────────────────────────────────────

    private fun detectUsageHome(): Boolean {
        if (!hasUsageAccess(this)) return false
        val usm = getSystemService(UsageStatsManager::class.java) ?: return false
        val now = System.currentTimeMillis()
        val events = usm.queryEvents(now - 15_000, now)
        val e = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            if (e.eventType == UsageEvents.Event.ACTIVITY_RESUMED && e.packageName != packageName) {
                lastUsagePkg = e.packageName
            }
        }
        return lastUsagePkg in LAUNCHERS
    }

    // ── Overlay windows ───────────────────────────────────────────────

    private fun screenWidth(): Int = resources.displayMetrics.widthPixels

    private fun maxWidthPx(rect: Rect, folder: Folder): Int {
        val wanted = rect.width() + drawerExtraDp(folder.apps.size) * resources.displayMetrics.density
        return min(wanted.roundToInt(), screenWidth() - rect.left).coerceAtLeast(rect.width())
    }

    private fun baseFlags() =
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED

    /** Prefer an exact 90Hz mode at the current resolution, else the highest available. */
    private fun pickHighRefreshMode(): Int {
        val display = getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY) ?: return 0
        val cur = display.mode
        val same = display.supportedModes.filter {
            it.physicalWidth == cur.physicalWidth && it.physicalHeight == cur.physicalHeight
        }
        return (same.firstOrNull { abs(it.refreshRate - 90f) < 1f } ?: same.maxByOrNull { it.refreshRate } ?: cur).modeId
    }

    private inner class SlotWindow(val widgetId: Int, folder: Folder, rect: Rect) {
        private val folderState = mutableStateOf(folder)
        private val rectState = mutableStateOf(Rect(rect))
        private val owner = OverlayOwner()
        private var grown = false
        private var disposed = false

        private val params = WindowManager.LayoutParams(
            rect.width(), rect.height(),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            baseFlags(),
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = rect.left
            y = rect.top
            title = "SlideDeck slot"
            preferredDisplayModeId = modeId
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }

        val root = SlotRootView(this@SlideDeckOverlayService) {
            if (expanded.value == widgetId) expanded.value = null // tap outside collapses
        }

        init {
            root.setViewTreeLifecycleOwner(owner)
            root.setViewTreeSavedStateRegistryOwner(owner)
            val compose = ComposeView(this@SlideDeckOverlayService).apply {
                setContent {
                    val f by folderState
                    val r by rectState
                    val d = LocalDensity.current
                    SlotCard(
                        slot = f,
                        slotId = widgetId,
                        tileW = with(d) { r.width().toDp() },
                        tileH = with(d) { r.height().toDp() },
                        maxW = with(d) { maxWidthPx(r, f).toDp() },
                        expandedId = expanded,
                        onRequestExpand = {
                            expanded.value = widgetId
                            setGrown(true)
                        },
                        onSettledCollapsed = {
                            if (expanded.value == widgetId) expanded.value = null
                            setGrown(false)
                        },
                        onLaunch = { launchApp(it) },
                    )
                }
            }
            root.addView(
                compose,
                ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
            )
            owner.start()
            wm.addView(root, params)
        }

        fun setFolder(folder: Folder) {
            if (folderState.value != folder) {
                folderState.value = folder
                if (grown) relayout()
            }
        }

        fun place(rect: Rect) {
            if (rect == rectState.value) return
            rectState.value = Rect(rect)
            relayout()
        }

        private fun setGrown(g: Boolean) {
            if (grown == g || disposed) return
            grown = g
            relayout()
        }

        private fun relayout() {
            if (disposed) return
            val r = rectState.value
            params.x = r.left
            params.y = r.top
            params.height = r.height()
            params.width = if (grown) maxWidthPx(r, folderState.value) else r.width()
            runCatching { wm.updateViewLayout(root, params) }
        }

        fun dispose() {
            if (disposed) return
            disposed = true
            runCatching { wm.removeViewImmediate(root) }
            owner.destroy()
        }
    }

    // ── Tap-to-calibrate (fallback engine only) ───────────────────────

    private fun showCalibration() {
        if (calibration != null) return
        val slots = config.bindings.keys.mapNotNull { id -> config.folderFor(id)?.let { id to it.name } }
        if (slots.isEmpty()) return
        val view = CalibrationView(
            this, slots,
            onSave = { id, r ->
                scope.launch { DeckStore.saveBounds(this@SlideDeckOverlayService, id, r.left, r.top, r.right, r.bottom) }
            },
            onClose = { closeCalibration(); evaluate() },
        )
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply { title = "SlideDeck calibrate" }
        if (runCatching { wm.addView(view, lp) }.isSuccess) calibration = view
    }

    private fun closeCalibration() {
        calibration?.let { runCatching { wm.removeViewImmediate(it) } }
        calibration = null
    }
}

fun hasUsageAccess(context: Context): Boolean {
    val aom = context.getSystemService(android.app.AppOpsManager::class.java)
    val mode = aom.unsafeCheckOpNoThrow(
        android.app.AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), context.packageName
    )
    return mode == android.app.AppOpsManager.MODE_ALLOWED
}

/**
 * Full-screen helper: for each slot, tap its top-left then bottom-right corner on the home screen.
 * Long-press anywhere to cancel.
 */
@SuppressLint("ViewConstructor")
private class CalibrationView(
    context: Context,
    private val slots: List<Pair<Int, String>>,
    private val onSave: (Int, Rect) -> Unit,
    private val onClose: () -> Unit,
) : View(context) {

    private val d = resources.displayMetrics.density
    private var index = 0
    private var first: PointF? = null
    private var downAt = 0L

    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.MONOSPACE
        textSize = 14f * d
        color = Color.parseColor("#D6DCE2")
        textAlign = Paint.Align.CENTER
    }
    private val mark = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#7FD48A")
        style = Paint.Style.STROKE
        strokeWidth = 2f * d
    }

    override fun onDraw(c: Canvas) {
        c.drawColor(Color.parseColor("#B30B0C0E"))
        val cx = width / 2f
        val y = height * 0.38f
        val (_, name) = slots[index]
        c.drawText("CALIBRATE ${index + 1}/${slots.size}  ·  $name", cx, y, text)
        c.drawText(
            if (first == null) "tap the slot's TOP-LEFT corner" else "now tap its BOTTOM-RIGHT corner",
            cx, y + 26f * d, text,
        )
        c.drawText("long-press anywhere to cancel", cx, y + 52f * d, text.apply { alpha = 150 })
        text.alpha = 255
        first?.let { c.drawCircle(it.x, it.y, 10f * d, mark) }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> downAt = e.eventTime
            MotionEvent.ACTION_UP -> {
                if (e.eventTime - downAt > 700) { onClose(); return true }
                val p = PointF(e.rawX, e.rawY)
                val a = first
                if (a == null) {
                    first = p
                } else {
                    val r = Rect(
                        min(a.x, p.x).toInt(), min(a.y, p.y).toInt(),
                        max(a.x, p.x).toInt(), max(a.y, p.y).toInt(),
                    )
                    first = null
                    if (r.width() >= 40 * d && r.height() >= 40 * d) {
                        onSave(slots[index].first, r)
                        index++
                        if (index >= slots.size) { onClose(); return true }
                    }
                }
                invalidate()
            }
        }
        return true
    }
}
