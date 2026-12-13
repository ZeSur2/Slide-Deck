package com.ali.slidedeck.overlay

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings

/** Restarts the folder layer after reboot / app update (needs overlay permission). */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (Settings.canDrawOverlays(context)) {
            runCatching { SlideDeckOverlayService.start(context) }
        }
    }
}
