package com.ali.slidedeck.drawer

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.ali.slidedeck.data.AppCatalog
import com.ali.slidedeck.data.DeckStore

/**
 * Fully transparent screen that exists only while a drawer is open. It sits exactly over the widget the user
 * tapped, so it behaves like the widget itself sliding open: no overlay window, no service, nothing in the
 * background. It closes itself on any outside tap, swipe back, Home, shade, or when an app is launched.
 */
class DrawerActivity : ComponentActivity() {

    companion object {
        const val EXTRA_FOLDER = "folder_json"
        const val EXTRA_FROM_HANDLE = "from_handle"
    }

    private var createdAt = 0L
    private var hadFocus = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        createdAt = SystemClock.uptimeMillis()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        @Suppress("DEPRECATION") overridePendingTransition(0, 0)
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        // Ask for the 90Hz display mode while the drawer animates.
        window.attributes = window.attributes.also { it.preferredRefreshRate = 90f }

        val folder = DeckStore.decode(intent.getStringExtra(EXTRA_FOLDER))
        if (folder == null) {
            finishNow()
            return
        }
        // The launcher fills this in with the on-screen bounds of the tapped widget view.
        val bounds = intent.sourceBounds
        val fromHandle = intent.getBooleanExtra(EXTRA_FROM_HANDLE, false)

        setContent {
            DrawerScreen(
                slot = folder,
                src = bounds,
                fromHandle = fromHandle,
                onLaunch = { launchApp(it) },
                onFinish = { finishNow() },
            )
        }
    }

    private fun launchApp(component: String) {
        AppCatalog.launchIntent(this, component)?.let { runCatching { startActivity(it) } }
        finishNow()
    }

    private fun finishNow() {
        if (!isFinishing) finish()
        @Suppress("DEPRECATION") overridePendingTransition(0, 0)
    }

    // Shade pulled down, dialog on top, etc.: drop the drawer straight away.
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hadFocus = true
        else if (hadFocus && SystemClock.uptimeMillis() - createdAt > 500) finishNow()
    }

    // Home / recents / another app took over.
    override fun onStop() {
        super.onStop()
        finishNow()
    }
}
