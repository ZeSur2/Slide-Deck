package com.ali.slidedeck.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ali.slidedeck.data.AppCatalog
import com.ali.slidedeck.data.AppEntry
import com.ali.slidedeck.data.DeckConfig
import com.ali.slidedeck.data.DeckStore
import com.ali.slidedeck.data.Folder
import com.ali.slidedeck.ui.C
import com.ali.slidedeck.ui.CardBox
import com.ali.slidedeck.ui.FilledButton
import com.ali.slidedeck.ui.Header
import com.ali.slidedeck.ui.Pill
import com.ali.slidedeck.ui.SectionLabel
import com.ali.slidedeck.ui.SlotEditor
import com.ali.slidedeck.ui.SlotRow
import com.ali.slidedeck.ui.Txt
import kotlinx.coroutines.launch

/**
 * The launcher's own "Configure" entry (long-press the widget) opens this. It is also what opens the
 * first time you drop the widget. Pick a slot, switch to another, or edit it in place.
 */
class SlotConfigActivity : ComponentActivity() {

    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )
        widgetId = intent?.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        // Cancelled until a slot is bound: dropping the widget and backing out removes it.
        setResult(RESULT_CANCELED, resultIntent())
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        setContent {
            ConfigApp(
                widgetId = widgetId,
                onBound = { setResult(RESULT_OK, resultIntent()) },
                onClose = { finish() },
            )
        }
    }

    private fun resultIntent() = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
}

@Composable
private fun ConfigApp(widgetId: Int, onBound: () -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val cfgOrNull by DeckStore.flow(ctx).collectAsState<DeckConfig, DeckConfig?>(null)
    val apps by produceState(emptyList<AppEntry>()) { value = AppCatalog.launchable(ctx) }
    var editing by remember { mutableStateOf<Folder?>(null) }
    var isNew by remember { mutableStateOf(false) }

    BackHandler(enabled = editing != null) { editing = null }

    val cfg = cfgOrNull
    if (cfg == null) {
        Box(Modifier.fillMaxSize().background(C.Bg))
        return
    }
    val bound = cfg.folderFor(widgetId)

    Box(Modifier.fillMaxSize().background(C.Bg).safeDrawingPadding()) {
        val e = editing
        if (e != null) {
            val wasNew = isNew
            SlotEditor(
                initial = e,
                isNew = wasNew,
                apps = apps,
                onSave = { f ->
                    editing = null
                    scope.launch {
                        DeckStore.upsertFolder(ctx, f)
                        DeckStore.bind(ctx, widgetId, f.id)
                        SlotWidgetProvider.refreshAll(ctx)
                        onBound()
                        if (wasNew) onClose()
                    }
                },
                onDelete = if (wasNew) null else ({
                    editing = null
                    scope.launch {
                        DeckStore.deleteFolder(ctx, e.id)
                        SlotWidgetProvider.refreshAll(ctx)
                    }
                }),
                onBack = { editing = null },
            )
        } else {
            Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
                Header("Widget", "Choose what this widget shows", onBack = onClose)
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (bound != null) {
                        item {
                            SectionLabel("Showing now")
                            Spacer(Modifier.height(6.dp))
                            CardBox {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Txt(bound.name, size = 20.sp, weight = FontWeight.Medium, maxLines = 1)
                                        Txt("${bound.apps.size + if (bound.isApp) 1 else 0} apps", size = 13.sp, color = C.Sub)
                                    }
                                    Pill("Edit") { isNew = false; editing = bound }
                                }
                            }
                        }
                    }
                    item {
                        SectionLabel(if (bound != null) "Switch to" else "Pick a slot")
                    }
                    val others = cfg.folders.filter { it.id != bound?.id }
                    if (others.isEmpty() && bound == null) {
                        item { Txt("No slots yet. Make your first one below.", color = C.Sub, size = 14.sp, modifier = Modifier.padding(start = 6.dp)) }
                    }
                    items(others, key = { it.id }) { f ->
                        SlotRow(f, used = cfg.bindings.values.count { it == f.id }) {
                            scope.launch {
                                DeckStore.bind(ctx, widgetId, f.id)
                                SlotWidgetProvider.refreshAll(ctx)
                                onBound()
                                onClose()
                            }
                        }
                    }
                    item {
                        Spacer(Modifier.height(4.dp))
                        Row { Pill("+ New slot") { isNew = true; editing = Folder(name = "") } }
                    }
                }
                if (bound != null) {
                    FilledButton("Done", Modifier.fillMaxWidth().padding(vertical = 14.dp)) { onClose() }
                }
            }
        }
    }
}
