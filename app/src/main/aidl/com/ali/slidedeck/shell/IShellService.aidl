package com.ali.slidedeck.shell;

import com.ali.slidedeck.shell.IShellCallback;

interface IShellService {
    /** Shizuku calls this transaction to tear the user service down. */
    void destroy() = 16777114;

    /** Runs a shell command as the Shizuku user (shell/root); returns stdout+stderr. */
    String exec(String command) = 1;

    /** Starts the UiAutomation-based launcher watcher. Returns false if it could not connect. */
    boolean startWatching(IShellCallback callback, in String[] launcherPackages, String slotPrefix) = 2;

    void stopWatching() = 3;

    /** Forces a fresh scan + report (e.g. after the folder config changed). */
    void requestScan() = 4;
}
