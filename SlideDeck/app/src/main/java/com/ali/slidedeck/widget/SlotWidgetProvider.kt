package com.ali.slidedeck.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.ali.slidedeck.R
import com.ali.slidedeck.data.DeckConfig
import com.ali.slidedeck.data.DeckStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * "Folder Slot" anchor widget. It draws almost nothing itself: the accessibility
 * service finds it by its contentDescription and renders the live folder card on top.
 */
class SlotWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        scope.launch {
            try {
                val cfg = DeckStore.get(context)
                ids.forEach { render(context, manager, it, cfg) }
            } finally {
                pending.finish()
            }
        }
    }

    override fun onDeleted(context: Context, ids: IntArray) {
        val pending = goAsync()
        scope.launch {
            try { DeckStore.unbind(context, ids) } finally { pending.finish() }
        }
    }

    companion object {
        const val SLOT_PREFIX = "SD_SLOT:"
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        fun allIds(context: Context): IntArray =
            AppWidgetManager.getInstance(context)
                .getAppWidgetIds(ComponentName(context, SlotWidgetProvider::class.java))

        fun render(context: Context, manager: AppWidgetManager, id: Int, cfg: DeckConfig) {
            val folder = cfg.folderFor(id)
            val views = RemoteViews(context.packageName, R.layout.widget_slot).apply {
                setTextViewText(R.id.slot_label, folder?.let { "${it.glyph} ${it.name}" } ?: "+ SLOT")
                setContentDescription(R.id.slot_label, "$SLOT_PREFIX$id")
                val tap = Intent(context, SlotConfigActivity::class.java)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                val pi = PendingIntent.getActivity(
                    context, id, tap,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                setOnClickPendingIntent(R.id.slot_label, pi)
            }
            manager.updateAppWidget(id, views)
        }

        /** Re-render every placed slot (call after folders change). */
        suspend fun refreshAll(context: Context) {
            val cfg = DeckStore.get(context)
            val manager = AppWidgetManager.getInstance(context)
            allIds(context).forEach { render(context, manager, it, cfg) }
        }
    }
}
