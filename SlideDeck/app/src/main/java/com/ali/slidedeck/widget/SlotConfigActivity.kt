package com.ali.slidedeck.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.ali.slidedeck.data.DeckConfig
import com.ali.slidedeck.data.DeckStore
import com.ali.slidedeck.ui.MainActivity
import com.ali.slidedeck.ui.T
import com.ali.slidedeck.ui.TButton
import com.ali.slidedeck.ui.TText
import kotlinx.coroutines.launch

/** Shown when a Folder Slot is placed (or tapped while the overlay is off): pick its folder. */
class SlotConfigActivity : ComponentActivity() {

    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        widgetId = intent?.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        setResult(Activity.RESULT_CANCELED, resultIntent())
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) { finish(); return }

        setContent {
            val cfg by DeckStore.flow(this).collectAsState(initial = DeckConfig())
            val scope = rememberCoroutineScope()
            Column(
                Modifier.fillMaxSize().background(T.Bg).safeDrawingPadding().padding(16.dp)
            ) {
                TText("> slidedeck --bind-slot $widgetId", color = T.Ok, size = 14.sp, bold = true)
                Spacer(Modifier.height(4.dp))
                TText("Pick the folder this slot shows.", color = T.Dim, size = 12.sp)
                Spacer(Modifier.height(14.dp))

                if (cfg.folders.isEmpty()) {
                    TText("no folders yet.", color = T.Warn)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TButton("SEED MOVIES/ANIME/MANGA", color = T.Ok) {
                            scope.launch { DeckStore.seedDefaults(this@SlotConfigActivity) }
                        }
                        TButton("OPEN CONFIG") {
                            startActivity(Intent(this@SlotConfigActivity, MainActivity::class.java))
                        }
                    }
                }

                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(cfg.folders, key = { it.id }) { f ->
                        val bound = cfg.bindings[widgetId] == f.id
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .border(1.dp, if (bound) Color(f.accent) else T.Line, T.Shape)
                                .background(T.Glass, T.Shape)
                                .clickable { choose(f.id) }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TText(f.glyph, color = Color(f.accent), size = 16.sp)
                            Spacer(Modifier.width(10.dp))
                            TText(f.name, bold = true, modifier = Modifier.weight(1f))
                            TText("${f.apps.size}/4 apps", color = T.Dim, size = 11.sp)
                        }
                    }
                }
            }
        }
    }

    private fun choose(folderId: String) {
        lifecycleScope.launch {
            DeckStore.bind(this@SlotConfigActivity, widgetId, folderId)
            SlotWidgetProvider.refreshAll(this@SlotConfigActivity)
            setResult(Activity.RESULT_OK, resultIntent())
            finish()
        }
    }

    private fun resultIntent() = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
}
