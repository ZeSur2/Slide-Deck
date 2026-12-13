package com.ali.slidedeck.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.ali.slidedeck.R
import com.ali.slidedeck.data.AppCatalog
import com.ali.slidedeck.data.DeckConfig
import com.ali.slidedeck.data.DeckStore
import com.ali.slidedeck.data.Dims
import com.ali.slidedeck.data.Folder
import com.ali.slidedeck.data.IconArt
import com.ali.slidedeck.drawer.DrawerActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * The "Folder Slot" widget. A plain RemoteViews widget: nothing runs in the background.
 * It draws the icon; tapping it opens [DrawerActivity] over the same spot.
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
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        fun allIds(context: Context): IntArray =
            AppWidgetManager.getInstance(context)
                .getAppWidgetIds(ComponentName(context, SlotWidgetProvider::class.java))

        suspend fun refreshAll(context: Context) {
            val cfg = DeckStore.get(context)
            val manager = AppWidgetManager.getInstance(context)
            allIds(context).forEach { render(context, manager, it, cfg) }
        }

        fun render(context: Context, manager: AppWidgetManager, id: Int, cfg: DeckConfig) {
            val folder = cfg.folderFor(id)
            val views = RemoteViews(context.packageName, R.layout.widget_slot)
            val px = (Dims.ICON * context.resources.displayMetrics.density).roundToInt()

            if (folder == null) {
                // Not set up yet: tap opens the widget's configuration.
                views.setImageViewResource(R.id.slot_icon, R.drawable.ic_slot_add)
                views.setTextViewText(R.id.slot_label, "SET UP")
                views.setViewVisibility(R.id.slot_label, View.VISIBLE)
                views.setViewVisibility(R.id.slot_handle, View.GONE)
                views.setOnClickPendingIntent(R.id.slot_icon_area, configIntent(context, id))
            } else {
                val bitmap = if (folder.isApp) AppCatalog.iconSync(context, folder.primary!!, px)
                else IconArt.folder(folder.accent.toInt(), folder.apps.size, px)
                if (bitmap != null) views.setImageViewBitmap(R.id.slot_icon, bitmap)
                else views.setImageViewResource(R.id.slot_icon, R.drawable.ic_slot_add)

                views.setTextViewText(R.id.slot_label, folder.name)
                views.setViewVisibility(R.id.slot_label, if (folder.showLabel) View.VISIBLE else View.GONE)

                if (folder.isApp) {
                    // Icon launches the app. The handle opens the sub-apps.
                    val launch = AppCatalog.launchIntent(context, folder.primary!!)
                    views.setOnClickPendingIntent(
                        R.id.slot_icon_area,
                        if (launch != null) PendingIntent.getActivity(
                            context, id * 4 + 2, launch,
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                        ) else configIntent(context, id)
                    )
                    val hasSubs = folder.apps.isNotEmpty()
                    views.setViewVisibility(R.id.slot_handle, if (hasSubs) View.VISIBLE else View.GONE)
                    if (hasSubs) views.setOnClickPendingIntent(R.id.slot_handle, drawerIntent(context, id, folder, true))
                } else {
                    views.setViewVisibility(R.id.slot_handle, View.GONE)
                    views.setOnClickPendingIntent(
                        R.id.slot_icon_area,
                        if (folder.apps.isNotEmpty()) drawerIntent(context, id, folder, false) else configIntent(context, id)
                    )
                }
            }
            manager.updateAppWidget(id, views)
        }

        /**
         * FLAG_MUTABLE is required so the launcher can fill in Intent.sourceBounds, which tells the drawer
         * exactly where this widget is on screen.
         */
        private fun drawerIntent(context: Context, id: Int, folder: Folder, fromHandle: Boolean): PendingIntent {
            val intent = Intent(context, DrawerActivity::class.java).apply {
                action = "com.ali.slidedeck.OPEN.$id.${if (fromHandle) "h" else "i"}"
                putExtra(DrawerActivity.EXTRA_FOLDER, DeckStore.encode(folder))
                putExtra(DrawerActivity.EXTRA_FROM_HANDLE, fromHandle)
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_NO_ANIMATION or
                        Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
                )
            }
            return PendingIntent.getActivity(
                context, id * 4 + (if (fromHandle) 1 else 0), intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            )
        }

        private fun configIntent(context: Context, id: Int): PendingIntent {
            val intent = Intent(context, SlotConfigActivity::class.java)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            return PendingIntent.getActivity(
                context, id * 4 + 3, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
