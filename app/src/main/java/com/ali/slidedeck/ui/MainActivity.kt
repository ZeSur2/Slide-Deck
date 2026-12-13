package com.ali.slidedeck.ui

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ali.slidedeck.data.AppCatalog
import com.ali.slidedeck.data.AppEntry
import com.ali.slidedeck.data.DeckConfig
import com.ali.slidedeck.data.DeckStore
import com.ali.slidedeck.data.Folder
import com.ali.slidedeck.data.IconArt
import com.ali.slidedeck.widget.SlotWidgetProvider
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val tick = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )
        setContent { App(tick.intValue) }
    }

    override fun onResume() {
        super.onResume()
        tick.intValue++ // re-count placed widgets when coming back from the home screen
    }
}

@Composable
private fun App(tick: Int) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val cfg by DeckStore.flow(ctx).collectAsState(initial = DeckConfig())
    val apps by produceState(emptyList<AppEntry>()) { value = AppCatalog.launchable(ctx) }
    var editing by remember { mutableStateOf<Folder?>(null) }
    var isNew by remember { mutableStateOf(false) }

    BackHandler(enabled = editing != null) { editing = null }

    Box(Modifier.fillMaxSize().background(C.Bg).safeDrawingPadding()) {
        val e = editing
        if (e == null) {
            Home(
                tick = tick,
                cfg = cfg,
                onNew = { isNew = true; editing = Folder(name = "") },
                onEdit = { isNew = false; editing = it },
            )
        } else {
            SlotEditor(
                initial = e,
                isNew = isNew,
                apps = apps,
                onSave = { f ->
                    scope.launch {
                        DeckStore.upsertFolder(ctx, f)
                        SlotWidgetProvider.refreshAll(ctx)
                    }
                    editing = null
                },
                onDelete = if (isNew) null else ({
                    scope.launch {
                        DeckStore.deleteFolder(ctx, e.id)
                        SlotWidgetProvider.refreshAll(ctx)
                    }
                    editing = null
                }),
                onBack = { editing = null },
            )
        }
    }
}

@Composable
private fun Home(tick: Int, cfg: DeckConfig, onNew: () -> Unit, onEdit: (Folder) -> Unit) {
    val ctx = LocalContext.current
    val widgetCount = remember(tick, cfg) { SlotWidgetProvider.allIds(ctx).size }
    val version = remember {
        runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "1.0"
    }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(bottom = 32.dp),
    ) {
        item {
            Header(
                title = "SlideDeck",
                subtitle = "Folders that slide open from your home screen",
                trailing = { RoundButton(Glyph.Plus, onNew) },
            )
        }

        item {
            CardBox {
                Txt("Add to your home screen", size = 18.sp, weight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Txt(
                    "Long-press the home screen, open Widgets, pick SlideDeck. Then hold a placed widget and tap Configure to choose or edit its slot.",
                    size = 14.sp, color = C.Sub,
                )
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("Add widget") {
                        val awm = AppWidgetManager.getInstance(ctx)
                        if (awm.isRequestPinAppWidgetSupported) {
                            awm.requestPinAppWidget(ComponentName(ctx, SlotWidgetProvider::class.java), null, null)
                        } else {
                            Toast.makeText(ctx, "Long-press home, Widgets, SlideDeck", Toast.LENGTH_LONG).show()
                        }
                    }
                    Pill(if (widgetCount == 1) "1 placed" else "$widgetCount placed", enabled = false) {}
                }
            }
        }

        item { SectionLabel("Your slots") }

        if (cfg.folders.isEmpty()) {
            item {
                CardBox {
                    Txt("Nothing here yet", size = 17.sp, weight = FontWeight.Medium)
                    Spacer(Modifier.height(4.dp))
                    Txt("Make a folder or an app slider, then place a widget and pick it.", size = 14.sp, color = C.Sub)
                    Spacer(Modifier.height(14.dp))
                    Row { FilledButton("New slot", onClick = onNew) }
                }
            }
        }

        items(cfg.folders, key = { it.id }) { f ->
            SlotRow(f, used = cfg.bindings.values.count { it == f.id }) { onEdit(f) }
        }

        item {
            CardBox {
                Txt("SlideDeck $version", size = 16.sp, weight = FontWeight.Medium)
                Spacer(Modifier.height(4.dp))
                Txt(
                    "Updates arrive as GitHub releases. Install a newer APK over this one and your slots stay.",
                    size = 13.sp, color = C.Sub,
                )
            }
        }
    }
}

@Composable
fun SlotRow(f: Folder, used: Int, onClick: () -> Unit) {
    val ctx = LocalContext.current
    val px = with(LocalDensity.current) { 46.dp.roundToPx() }
    val bmp = remember(f) {
        (if (f.isApp) AppCatalog.iconSync(ctx, f.primary!!, px)
        else IconArt.folder(f.accent.toInt(), f.apps.size, px))?.asImageBitmap()
    }
    val total = f.apps.size + if (f.isApp) 1 else 0
    CardBox(Modifier.tap(onClick = onClick), pad = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (bmp != null) Image(bmp, null, Modifier.size(46.dp)) else Spacer(Modifier.size(46.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Txt(f.name, size = 19.sp, weight = FontWeight.Medium, maxLines = 1)
                Txt(
                    "${if (f.isApp) "App + apps" else "Folder"} · $total apps · " +
                        (if (used == 0) "not placed" else if (used == 1) "on 1 widget" else "on $used widgets"),
                    size = 13.sp, color = C.Sub, maxLines = 1,
                )
            }
        }
        if (f.apps.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                f.apps.take(8).forEach { AppIcon(it, 28.dp) }
                if (f.apps.size > 8) Txt("+${f.apps.size - 8}", size = 13.sp, color = C.Sub)
            }
        }
    }
}
