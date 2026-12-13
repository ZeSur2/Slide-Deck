package com.ali.slidedeck.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import com.ali.slidedeck.data.ACCENTS
import com.ali.slidedeck.data.AppCatalog
import com.ali.slidedeck.data.AppEntry
import com.ali.slidedeck.data.DeckConfig
import com.ali.slidedeck.data.DeckStore
import com.ali.slidedeck.data.Folder
import com.ali.slidedeck.data.GLYPHS
import com.ali.slidedeck.data.MAX_APPS
import com.ali.slidedeck.data.SlotMode
import com.ali.slidedeck.overlay.SlideDeckOverlayService
import com.ali.slidedeck.overlay.hasUsageAccess
import com.ali.slidedeck.shell.ShizukuClient
import com.ali.slidedeck.widget.SlotWidgetProvider
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val tick = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ShizukuClient.init(this)
        setContent { App(tick.intValue) }
    }

    override fun onResume() {
        super.onResume()
        ShizukuClient.refresh()
        tick.intValue++
    }
}

// ─────────────────────────────────────────────────────────────────────

@Composable
private fun App(tick: Int) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val cfg by DeckStore.flow(ctx).collectAsState(initial = DeckConfig())
    val apps by produceState(emptyList<AppEntry>()) { value = AppCatalog.launchable(ctx) }
    var editing by remember { mutableStateOf<Folder?>(null) }
    var isNew by remember { mutableStateOf(false) }

    // Bring the layer up on open if it can run.
    LaunchedEffect(Unit) {
        if (Settings.canDrawOverlays(ctx) && !SlideDeckOverlayService.running.value) {
            runCatching { SlideDeckOverlayService.start(ctx) }
        }
    }
    BackHandler(enabled = editing != null) { editing = null }

    Box(Modifier.fillMaxSize().background(T.Bg).safeDrawingPadding()) {
        val e = editing
        if (e == null) {
            HomeScreen(
                tick = tick,
                cfg = cfg,
                onNew = { mode ->
                    isNew = true
                    editing = Folder(name = if (mode == SlotMode.APP) "APP" else "FOLDER", mode = mode)
                },
                onEdit = { isNew = false; editing = it },
                onDelete = { f ->
                    scope.launch {
                        DeckStore.deleteFolder(ctx, f.id)
                        SlotWidgetProvider.refreshAll(ctx)
                    }
                },
            )
        } else {
            Editor(
                initial = e,
                isNew = isNew,
                apps = apps,
                onCancel = { editing = null },
                onSave = { f ->
                    scope.launch {
                        DeckStore.upsertFolder(ctx, f)
                        SlotWidgetProvider.refreshAll(ctx)
                    }
                    editing = null
                },
            )
        }
    }
}

// ── Home: onboarding + slot list ─────────────────────────────────────

@Composable
private fun HomeScreen(
    tick: Int,
    cfg: DeckConfig,
    onNew: (SlotMode) -> Unit,
    onEdit: (Folder) -> Unit,
    onDelete: (Folder) -> Unit,
) {
    val ctx = LocalContext.current
    val overlayOk = remember(tick) { Settings.canDrawOverlays(ctx) }
    val usageOk = remember(tick) { hasUsageAccess(ctx) }
    val batteryOk = remember(tick) {
        ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName)
    }
    val shizukuInstalled = remember(tick) { ShizukuClient.isInstalled(ctx) }
    val shizuku by ShizukuClient.status.collectAsState()
    val running by SlideDeckOverlayService.running.collectAsState()
    val engine by SlideDeckOverlayService.engine.collectAsState()
    var confirmDelete by remember { mutableStateOf<String?>(null) }

    val shizukuReady = shizuku == ShizukuClient.Status.READY
    val ready = overlayOk && running && (shizukuReady || usageOk)

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Spacer(Modifier.height(12.dp))
            TText("> slidedeck", color = T.Ok, size = 20.sp, bold = true)
            TText(
                if (ready) "STATUS: READY · engine=$engine" else "STATUS: SETUP NEEDED · engine=$engine",
                color = if (ready) T.Ok else T.Warn, size = 11.sp,
            )
            Spacer(Modifier.height(6.dp))
        }

        // 1 — overlay permission
        item {
            StatusCard("1 · OVERLAY (SYSTEM_ALERT_WINDOW)", overlayOk, if (overlayOk) "GRANTED" else "MISSING",
                "Lets folders draw over the Smart Launcher home screen.") {
                if (!overlayOk) TButton("GRANT", color = T.Warn) {
                    ctx.startActivity(
                        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))
                    )
                }
            }
        }

        // 2 — Shizuku
        item {
            val (state, detail) = when {
                shizukuReady -> "READY" to "Instant launcher/shade detection, exact widget positions."
                !shizukuInstalled -> "NOT INSTALLED" to "Install Shizuku, start it (wireless debugging), then come back."
                shizuku == ShizukuClient.Status.NOT_RUNNING ->
                    "NOT RUNNING" to "Open Shizuku and start it. On OxygenOS it must be restarted after each reboot."
                else -> "NEEDS ACCESS" to "Allow SlideDeck in Shizuku."
            }
            StatusCard("2 · SHIZUKU", shizukuReady, state, detail) {
                when {
                    shizukuReady -> Unit
                    !shizukuInstalled -> TButton("GET SHIZUKU", color = T.Warn) {
                        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/download/")))
                    }
                    shizuku == ShizukuClient.Status.NOT_RUNNING -> TButton("OPEN SHIZUKU", color = T.Warn) {
                        ctx.packageManager.getLaunchIntentForPackage(ShizukuClient.SHIZUKU_PKG)?.let { ctx.startActivity(it) }
                    }
                    else -> TButton("REQUEST ACCESS", color = T.Warn) {
                        if (ShizukuClient.permanentlyDenied()) {
                            Toast.makeText(ctx, "Denied earlier: enable SlideDeck in Shizuku → Authorized apps", Toast.LENGTH_LONG).show()
                            ctx.packageManager.getLaunchIntentForPackage(ShizukuClient.SHIZUKU_PKG)?.let { ctx.startActivity(it) }
                        } else ShizukuClient.requestPermission()
                    }
                }
            }
        }

        // 3 — layer service
        item {
            StatusCard("3 · FOLDER LAYER", running, if (running) "RUNNING" else "STOPPED",
                "Foreground service. Shows folders only while Smart Launcher home is in front.") {
                if (running) TButton("STOP", color = T.Bad) { SlideDeckOverlayService.stop(ctx) }
                else TButton("START", color = T.Ok, enabled = overlayOk) {
                    if (Build.VERSION.SDK_INT >= 33) {
                        (ctx as? ComponentActivity)?.let {
                            ActivityCompat.requestPermissions(it, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
                        }
                    }
                    SlideDeckOverlayService.start(ctx)
                }
            }
        }

        // Optional extras
        item {
            StatusCard("OPTIONAL", batteryOk && (shizukuReady || usageOk),
                "", "Usage access = fallback detection when Shizuku is off. Battery exemption keeps the layer alive.") {
                if (!usageOk) TButton("USAGE") {
                    ctx.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                }
                if (!batteryOk) TButton("BATTERY") {
                    runCatching {
                        ctx.startActivity(
                            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))
                        )
                    }
                }
                if (engine != "uiautomation" && running) TButton("CALIBRATE") {
                    SlideDeckOverlayService.calibrate(ctx)
                    Toast.makeText(ctx, "Go to the Smart Launcher home screen", Toast.LENGTH_LONG).show()
                }
            }
        }

        item {
            Spacer(Modifier.height(6.dp))
            TText("# slots", color = T.Dim, size = 12.sp, bold = true)
            TText(
                "Long-press home → Widgets → “SlideDeck · Folder Slot”. Place one per slot, pick its entry.",
                color = T.Dim, size = 10.sp,
            )
        }

        items(cfg.folders, key = { it.id }) { f ->
            val used = cfg.bindings.values.count { it == f.id }
            Row(
                Modifier.fillMaxWidth()
                    .border(1.dp, T.Line, T.Shape)
                    .background(T.Glass, T.Shape)
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                    if (f.isApp) AppIcon(f.primary!!, 40.dp)
                    else TText(f.glyph, color = Color(f.accent), size = 24.sp)
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    TText(f.name, bold = true, maxLines = 1)
                    TText(
                        "${if (f.isApp) "APP→SUB" else "FOLDER"} · ${f.apps.size}/$MAX_APPS apps · $used slot(s)",
                        color = T.Dim, size = 10.sp, maxLines = 1,
                    )
                }
                TButton("EDIT") { onEdit(f) }
                Spacer(Modifier.width(6.dp))
                if (confirmDelete == f.id) {
                    TButton("SURE?", color = T.Bad) { confirmDelete = null; onDelete(f) }
                } else {
                    TButton("DEL", color = T.Bad) { confirmDelete = f.id }
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TButton("+ NEW FOLDER", color = T.Ok) { onNew(SlotMode.FOLDER) }
                TButton("+ NEW APP SLIDER", color = T.Ok) { onNew(SlotMode.APP) }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun StatusCard(
    title: String,
    ok: Boolean,
    state: String,
    detail: String,
    actions: @Composable RowScope.() -> Unit,
) {
    Column(
        Modifier.fillMaxWidth()
            .border(1.dp, if (ok) T.Ok.copy(alpha = 0.5f) else T.Line, T.Shape)
            .background(T.Glass, T.Shape)
            .padding(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TText(title, bold = true, size = 12.sp, modifier = Modifier.weight(1f))
            if (state.isNotEmpty()) TText(state, color = if (ok) T.Ok else T.Warn, size = 11.sp, bold = true)
        }
        Spacer(Modifier.height(3.dp))
        TText(detail, color = T.Dim, size = 10.sp)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), content = actions)
    }
}

// ── Editor ───────────────────────────────────────────────────────────

@Composable
private fun Editor(
    initial: Folder,
    isNew: Boolean,
    apps: List<AppEntry>,
    onCancel: () -> Unit,
    onSave: (Folder) -> Unit,
) {
    val ctx = LocalContext.current
    var name by remember { mutableStateOf(initial.name) }
    var mode by remember { mutableStateOf(initial.mode) }
    var primary by remember { mutableStateOf(initial.primary) }
    var accent by remember { mutableStateOf(initial.accent) }
    var glyph by remember { mutableStateOf(initial.glyph) }
    var subs by remember { mutableStateOf(initial.apps) }
    var showLabel by remember { mutableStateOf(initial.showLabel) }
    var picker by remember { mutableIntStateOf(0) } // 0 none, 1 primary, 2 sub-apps

    BackHandler(enabled = picker != 0) { picker = 0 }

    if (picker != 0) {
        AppPicker(
            title = if (picker == 1) "PRIMARY APP" else "SUB-APPS (1–$MAX_APPS)",
            apps = apps,
            initial = if (picker == 1) listOfNotNull(primary) else subs,
            max = if (picker == 1) 1 else MAX_APPS,
            onDone = { sel ->
                if (picker == 1) primary = sel.firstOrNull() else subs = sel
                picker = 0
            },
            onCancel = { picker = 0 },
        )
        return
    }

    val valid = name.isNotBlank() && subs.isNotEmpty() && (mode == SlotMode.FOLDER || primary != null)

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TText(if (isNew) "> new slot" else "> edit slot", color = T.Ok, size = 18.sp, bold = true)

        Field("NAME") {
            BasicTextField(
                value = name,
                onValueChange = { name = it.uppercase().take(12) },
                singleLine = true,
                textStyle = TextStyle(color = T.Text, fontSize = 14.sp, fontFamily = T.Mono),
                cursorBrush = SolidColor(T.Ok),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Field("MODE") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TButton("FOLDER ICON", color = if (mode == SlotMode.FOLDER) T.Ok else T.Dim) { mode = SlotMode.FOLDER }
                TButton("APP → SUB-APPS", color = if (mode == SlotMode.APP) T.Ok else T.Dim) { mode = SlotMode.APP }
            }
            TText(
                if (mode == SlotMode.FOLDER) "Folder icon; slide right to reveal sub-apps."
                else "Primary app icon: tap launches it, slide right reveals sub-apps.",
                color = T.Dim, size = 10.sp,
            )
        }

        if (mode == SlotMode.APP) {
            Field("PRIMARY APP") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    primary?.let {
                        AppIcon(it, 40.dp)
                        Spacer(Modifier.width(8.dp))
                        TText(AppCatalog.label(ctx, it), modifier = Modifier.weight(1f), maxLines = 1)
                    } ?: TText("none selected", color = T.Warn, modifier = Modifier.weight(1f))
                    TButton("PICK") { picker = 1 }
                }
            }
        } else {
            Field("GLYPH") {
                androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(GLYPHS) { g ->
                        Box(
                            Modifier.size(34.dp)
                                .border(1.dp, if (g == glyph) Color(accent) else T.LineSoft, T.Shape)
                                .clickable { glyph = g },
                            contentAlignment = Alignment.Center,
                        ) { TText(g, color = Color(accent), size = 16.sp) }
                    }
                }
            }
        }

        Field("ACCENT") {
            androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(ACCENTS) { c ->
                    Box(
                        Modifier.size(30.dp)
                            .background(Color(c))
                            .border(2.dp, if (c == accent) Color.White else Color.Transparent)
                            .clickable { accent = c }
                    )
                }
            }
        }

        Field("SUB-APPS  ${subs.size}/$MAX_APPS") {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                subs.forEach { AppIcon(it, 40.dp) }
                Spacer(Modifier.weight(1f))
                TButton(if (subs.isEmpty()) "PICK" else "CHANGE") { picker = 2 }
            }
        }

        Field("LABEL") {
            TButton(if (showLabel) "SHOWN" else "HIDDEN", color = if (showLabel) T.Ok else T.Dim) { showLabel = !showLabel }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TButton("SAVE", color = T.Ok, enabled = valid) {
                onSave(
                    initial.copy(
                        name = name.trim(), mode = mode, primary = primary.takeIf { mode == SlotMode.APP },
                        accent = accent, glyph = glyph, apps = subs.take(MAX_APPS), showLabel = showLabel,
                    )
                )
            }
            TButton("CANCEL", onClick = onCancel)
        }
        if (!valid) TText("needs a name, 1–$MAX_APPS sub-apps${if (mode == SlotMode.APP) " and a primary app" else ""}", color = T.Warn, size = 10.sp)
    }
}

@Composable
private fun Field(label: String, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().border(1.dp, T.Line, T.Shape).background(T.Glass, T.Shape).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        TText(label, color = T.Dim, size = 10.sp, bold = true)
        content()
    }
}

// ── App picker ───────────────────────────────────────────────────────

@Composable
private fun AppPicker(
    title: String,
    apps: List<AppEntry>,
    initial: List<String>,
    max: Int,
    onDone: (List<String>) -> Unit,
    onCancel: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(initial) }
    val shown = remember(apps, query) { apps.filter { it.label.contains(query, ignoreCase = true) } }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        TText("> pick: $title", color = T.Ok, size = 16.sp, bold = true)
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().border(1.dp, T.Line, T.Shape).background(T.Glass, T.Shape).padding(10.dp)) {
            if (query.isEmpty()) TText("search apps…", color = T.Dim)
            BasicTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                textStyle = TextStyle(color = T.Text, fontSize = 13.sp, fontFamily = T.Mono),
                cursorBrush = SolidColor(T.Ok),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(8.dp))
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(shown, key = { it.component }) { app ->
                val on = app.component in selected
                Row(
                    Modifier.fillMaxWidth()
                        .border(1.dp, if (on) T.Ok else T.LineSoft, T.Shape)
                        .clickable {
                            if (max == 1) { onDone(listOf(app.component)); return@clickable }
                            selected = when {
                                on -> selected - app.component
                                selected.size < max -> selected + app.component
                                else -> selected
                            }
                        }
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppIcon(app.component, 36.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        TText(app.label, maxLines = 1)
                        TText(app.packageName, color = T.Dim, size = 9.sp, maxLines = 1)
                    }
                    if (on) TText("✓", color = T.Ok, size = 16.sp, bold = true)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (max > 1) TButton("DONE (${selected.size}/$max)", color = T.Ok, enabled = selected.isNotEmpty()) { onDone(selected) }
            TButton("CANCEL", onClick = onCancel)
        }
    }
}
