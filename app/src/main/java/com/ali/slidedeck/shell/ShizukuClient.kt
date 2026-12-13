package com.ali.slidedeck.shell

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import rikka.shizuku.Shizuku

/** App-side Shizuku glue: permission state + binding the [ShellService] user service. */
object ShizukuClient {

    enum class Status { NOT_RUNNING, NO_PERMISSION, READY }

    const val REQUEST_CODE = 4711
    const val SHIZUKU_PKG = "moe.shizuku.privileged.api"

    val status = MutableStateFlow(Status.NOT_RUNNING)

    private val _service = MutableStateFlow<IShellService?>(null)
    val service: StateFlow<IShellService?> = _service

    private var appCtx: Context? = null
    private var wanted = false
    private var bound = false
    private var userArgs: Shizuku.UserServiceArgs? = null

    private val onBinder = Shizuku.OnBinderReceivedListener { refresh() }
    private val onDead = Shizuku.OnBinderDeadListener {
        bound = false
        _service.value = null
        refresh()
    }
    private val onPermission = Shizuku.OnRequestPermissionResultListener { _, _ -> refresh() }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            if (binder != null && binder.pingBinder()) {
                _service.value = IShellService.Stub.asInterface(binder)
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            _service.value = null
            bound = false
        }
    }

    fun init(context: Context) {
        if (appCtx != null) return
        appCtx = context.applicationContext
        Shizuku.addBinderReceivedListenerSticky(onBinder)
        Shizuku.addBinderDeadListener(onDead)
        Shizuku.addRequestPermissionResultListener(onPermission)
        refresh()
    }

    fun isInstalled(context: Context): Boolean = try {
        context.packageManager.getPackageInfo(SHIZUKU_PKG, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    fun refresh() {
        val alive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        status.value = when {
            !alive -> Status.NOT_RUNNING
            runCatching { Shizuku.isPreV11() }.getOrDefault(false) -> Status.NOT_RUNNING
            Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED -> Status.NO_PERMISSION
            else -> Status.READY
        }
        if (status.value == Status.READY && wanted && !bound) bind()
    }

    fun requestPermission() {
        runCatching { Shizuku.requestPermission(REQUEST_CODE) }
    }

    /** True when the user picked "deny and don't ask again" in Shizuku. */
    fun permanentlyDenied(): Boolean =
        runCatching { Shizuku.shouldShowRequestPermissionRationale() }.getOrDefault(false)

    /** The overlay service sets this while it runs; the helper process only exists then. */
    fun setWanted(want: Boolean) {
        wanted = want
        if (want) refresh() else unbind()
    }

    private fun bind() {
        val ctx = appCtx ?: return
        bound = true
        val args = Shizuku.UserServiceArgs(ComponentName(ctx.packageName, ShellService::class.java.name))
            .processNameSuffix("shell")
            .daemon(false)
            .version(1)
            .tag("slidedeck-shell")
        userArgs = args
        runCatching { Shizuku.bindUserService(args, connection) }.onFailure { bound = false }
    }

    private fun unbind() {
        userArgs?.let { runCatching { Shizuku.unbindUserService(it, connection, true) } }
        bound = false
        _service.value = null
    }
}
