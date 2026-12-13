package com.ali.slidedeck.shell;

interface IShellCallback {
    /**
     * onHome: Smart Launcher home is in front and nothing (shade, keyguard, IME, other app) covers it.
     * slotIds[i] is an appWidgetId; rects holds 4 ints (left, top, right, bottom) per slot, in screen px.
     */
    oneway void onHomeState(boolean onHome, in int[] slotIds, in int[] rects);

    /** Human-readable engine status, e.g. "uiautomation" or "error: ...". */
    oneway void onEngine(String status);
}
