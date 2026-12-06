package io.github.fluxism.wattwatch.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.util.Log
import io.github.fluxism.wattwatch.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuProvider
import java.io.BufferedReader
import java.io.InputStreamReader

sealed interface ShizukuStatus {
    data object NotInstalled : ShizukuStatus
    data object NotRunning : ShizukuStatus
    data object PermissionRequired : ShizukuStatus
    data object Binding : ShizukuStatus
    data class Connected(
        val privilegeUid: Int,
        val service: IForensicsService,
    ) : ShizukuStatus {
        val isRoot: Boolean get() = privilegeUid == 0
        val privilegeLabel: String get() = if (isRoot) "UID 0 · Root" else "UID $privilegeUid · ADB Shell"
    }
    data class Error(val message: String) : ShizukuStatus
}

class ShizukuConnectionManager(private val appContext: Context) {

    private val _status = MutableStateFlow<ShizukuStatus>(ShizukuStatus.NotRunning)
    val status: StateFlow<ShizukuStatus> = _status.asStateFlow()

    @Volatile
    private var forensicsService: IForensicsService? = null

    private var bound = false

    private val userServiceArgs: Shizuku.UserServiceArgs by lazy {
        Shizuku.UserServiceArgs(
            ComponentName(appContext.packageName, ForensicsUserService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("forensics")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            if (binder == null || !binder.pingBinder()) {
                _status.value = ShizukuStatus.Error("Privileged service binder became unresponsive.")
                return
            }
            val svc = IForensicsService.Stub.asInterface(binder)
            forensicsService = svc
            bound = true
            val uid = runCatching { svc.privilegeUid }.getOrDefault(2000)
            _status.value = ShizukuStatus.Connected(privilegeUid = uid, service = svc)
            Log.i(TAG, "ForensicsUserService connected with UID=$uid")
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            forensicsService = null
            bound = false
            Log.w(TAG, "ForensicsUserService disconnected")
            refreshState()
        }
    }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        refreshState()
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        forensicsService = null
        bound = false
        _status.value = ShizukuStatus.NotRunning
    }

    private val permissionResultListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == REQUEST_CODE_SHIZUKU) {
                if (grantResult == PackageManager.PERMISSION_GRANTED) {
                    bindUserService()
                } else {
                    _status.value = ShizukuStatus.PermissionRequired
                }
            }
        }

    fun start() {
        Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
        Shizuku.addBinderDeadListener(binderDeadListener)
        Shizuku.addRequestPermissionResultListener(permissionResultListener)
        refreshState()
    }

    fun stop() {
        runCatching { Shizuku.removeBinderReceivedListener(binderReceivedListener) }
        runCatching { Shizuku.removeBinderDeadListener(binderDeadListener) }
        runCatching { Shizuku.removeRequestPermissionResultListener(permissionResultListener) }
        if (bound) {
            runCatching { Shizuku.unbindUserService(userServiceArgs, serviceConnection, true) }
            bound = false
            forensicsService = null
        }
    }

    fun refreshState() {
        if (!isShizukuInstalled()) {
            _status.value = ShizukuStatus.NotInstalled
            return
        }
        if (!Shizuku.pingBinder()) {
            _status.value = ShizukuStatus.NotRunning
            return
        }
        if (Shizuku.isPreV11()) {
            _status.value = ShizukuStatus.Error("Shizuku v11+ is required.")
            return
        }
        val granted = runCatching {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)

        if (!granted) {
            _status.value = ShizukuStatus.PermissionRequired
            return
        }

        val current = forensicsService
        if (current != null && current.asBinder().pingBinder()) {
            val uid = runCatching { current.privilegeUid }.getOrDefault(2000)
            _status.value = ShizukuStatus.Connected(uid, current)
        } else {
            bindUserService()
        }
    }

    fun requestPermission() {
        if (!Shizuku.pingBinder()) {
            _status.value = ShizukuStatus.NotRunning
            return
        }
        if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
            bindUserService()
        } else {
            Shizuku.requestPermission(REQUEST_CODE_SHIZUKU)
        }
    }

    private fun bindUserService() {
        _status.value = ShizukuStatus.Binding
        runCatching {
            Shizuku.bindUserService(userServiceArgs, serviceConnection)
        }.onFailure { err ->
            Log.e(TAG, "Failed to bind ForensicsUserService", err)
            _status.value = ShizukuStatus.Error(err.message ?: "Failed to bind UserService")
        }
    }

    fun currentServiceOrNull(): IForensicsService? {
        val svc = forensicsService ?: return null
        return if (svc.asBinder().pingBinder()) svc else null
    }

    private fun isShizukuInstalled(): Boolean = getShizukuPackageName(appContext) != null

    companion object {
        private const val TAG = "ShizukuConnMgr"
        const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
        const val SHIZUKU_PLAY_STORE_URL = "https://play.google.com/store/apps/details?id=moe.shizuku.privileged.api"
        const val SHIZUKU_GITHUB_RELEASES_URL = "https://github.com/thedjchi/Shizuku/releases"
        const val SHIZUKU_SETUP_GUIDE_URL = "https://github.com/thedjchi/Shizuku/wiki/Setup"
        private const val REQUEST_CODE_SHIZUKU = 4201

        fun getShizukuPackageName(context: Context): String? {
            val pm = context.packageManager
            val fromPermission = runCatching {
                pm.getPermissionInfo(ShizukuProvider.PERMISSION, 0).packageName
            }.getOrNull()
            if (!fromPermission.isNullOrBlank()) {
                return fromPermission
            }
            return runCatching {
                pm.getPackageInfo(SHIZUKU_PACKAGE, 0)
                SHIZUKU_PACKAGE
            }.getOrNull()
        }

        suspend fun readPipeText(pfd: ParcelFileDescriptor?): String = withContext(Dispatchers.IO) {
            if (pfd == null) return@withContext ""
            pfd.use { descriptor ->
                ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { stream ->
                    BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { reader ->
                        reader.readText()
                    }
                }
            }
        }
    }
}
