package com.ali.slidedeck.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.view.View
import android.widget.RemoteViews
import com.ali.slidedeck.R
import com.ali.slidedeck.data.AppCatalog
import com.ali.slidedeck.data.DeckConfig
import com.ali.slidedeck.data.DeckStore
import com.ali.slidedeck.data.Dims
import com.ali.slidedeck.data.Folder
import com.ali.slidedeck.data.IconArt
import com.ali.slidedeck.data.handleDown
import com.ali.slidedeck.data.swipeDown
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

        private val SWITCHES = intArrayOf(R.id.slot_sw_h, R.id.slot_sw_v, R.id.slot_hsw_h, R.id.slot_hsw_v)

        fun render(context: Context, manager: AppWidgetManager, id: Int, cfg: DeckConfig) {
            val folder = cfg.folderFor(id)
            val views = RemoteViews(context.packageName, R.layout.widget_slot)
            val px = (Dims.ICON * context.resources.displayMetrics.density).roundToInt()

            // Start from a clean state: no swipe switches, no handle.
            for (sw in SWITCHES) views.setViewVisibility(sw, View.GONE)
            views.setViewVisibility(R.id.slot_handle_chev, View.GONE)
            views.setViewVisibility(R.id.slot_handle_img, View.VISIBLE)

            if (folder == null) {
                // Not set up yet: tap opens the widget's configuration.
                views.setImageViewResource(R.id.slot_icon, R.drawable.ic_slot_add)
                views.setTextViewText(R.id.slot_label, "SET UP")
                views.setViewVisibility(R.id.slot_label, View.VISIBLE)
                views.setViewVisibility(R.id.slot_handle, View.GONE)
                views.setOnClickPendingIntent(R.id.slot_icon_area, configIntent(context, id))
            } else {
                val bitmap = IconArt.tile(context, folder, px)
                if (bitmap != null) views.setImageViewBitmap(R.id.slot_icon, bitmap)
                else views.setImageViewResource(R.id.slot_icon, R.drawable.ic_slot_add)

                views.setTextViewText(R.id.slot_label, folder.name)
                views.setViewVisibility(R.id.slot_label, if (folder.showLabel) View.VISIBLE else View.GONE)

                if (folder.isApp) {
                    // Icon launches the app. The handle opens the sub-apps (swipe or tap).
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
                    if (hasSubs) {
                        views.setViewVisibility(R.id.slot_handle_img, if (folder.handleDown()) View.GONE else View.VISIBLE)
                        views.setViewVisibility(R.id.slot_handle_chev, if (folder.handleDown()) View.VISIBLE else View.GONE)
                        wireOpen(context, views, id, folder, fromHandle = true)
                    }
                } else {
                    views.setViewVisibility(R.id.slot_handle, View.GONE)
                    if (folder.apps.isNotEmpty()) wireOpen(context, views, id, folder, fromHandle = false)
                    else views.setOnClickPendingIntent(R.id.slot_icon_area, configIntent(context, id))
                }
            }
            manager.updateAppWidget(id, views)
        }

        /**
         * Android 12+: an invisible Switch covers the tile (or the handle). Dragging it - or just tapping it -
         * flips its state, and the launcher runs the OnCheckedChange response, which opens the drawer.
         * Elsewhere, or with swipe turned off, it is a plain tap.
         */
        private fun wireOpen(context: Context, views: RemoteViews, id: Int, folder: Folder, fromHandle: Boolean) {
            val swipe = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && folder.swipe
            val down = folder.swipeDown()
            val pending = drawerIntent(context, id, folder, fromHandle, rotated = swipe && down)
            if (swipe) {
                val sw = when {
                    fromHandle && down -> R.id.slot_hsw_v
                    fromHandle -> R.id.slot_hsw_h
                    down -> R.id.slot_sw_v
                    else -> R.id.slot_sw_h
                }
                views.setViewVisibility(sw, View.VISIBLE)
                views.setCompoundButtonChecked(sw, true)
                views.setOnCheckedChangeResponse(sw, RemoteViews.RemoteResponse.fromPendingIntent(pending))
            } else {
                views.setOnClickPendingIntent(if (fromHandle) R.id.slot_handle else R.id.slot_icon_area, pending)
            }
        }

        /**
         * After a swipe the Switch is left flipped. Put it back so the next swipe starts from the same place.
         * Cheap partial update, no re-render.
         */
        fun resetSwitches(context: Context, id: Int) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || id <= 0) return
            runCatching {
                val views = RemoteViews(context.packageName, R.layout.widget_slot)
                for (sw in SWITCHES) views.setCompoundButtonChecked(sw, true)
                AppWidgetManager.getInstance(context).partiallyUpdateAppWidget(id, views)
            }
        }

        /**
         * FLAG_MUTABLE is required so the launcher can fill in Intent.sourceBounds, which tells the drawer
         * exactly where this widget is on screen.
         */
        private fun drawerIntent(
            context: Context, id: Int, folder: Folder, fromHandle: Boolean, rotated: Boolean,
        ): PendingIntent {
            val intent = Intent(context, DrawerActivity::class.java).apply {
                action = "com.ali.slidedeck.OPEN.$id.${if (fromHandle) "h" else "i"}"
                putExtra(DrawerActivity.EXTRA_FOLDER, DeckStore.encode(folder))
                putExtra(DrawerActivity.EXTRA_FROM_HANDLE, fromHandle)
                putExtra(DrawerActivity.EXTRA_WIDGET_ID, id)
                putExtra(DrawerActivity.EXTRA_ROTATED, rotated)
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
