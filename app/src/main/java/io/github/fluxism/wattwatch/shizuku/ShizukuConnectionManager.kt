package io.github.fluxism.wattwatch.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.util.Log
import io.github.fluxism.wattwatch.BuildConfig
import io.github.fluxism.wattwatch.data.parser.SystemGuardrails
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
        val resolvedPkg = getShizukuPackageName(appContext)
        if (resolvedPkg != null) {
            SystemGuardrails.registerProtectedPackage(resolvedPkg)
        }
        val binderAlive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        if (!binderAlive) {
            _status.value = if (resolvedPkg != null) {
                ShizukuStatus.NotRunning
            } else {
                ShizukuStatus.NotInstalled
            }
            return
        }
        if (runCatching { Shizuku.isPreV11() }.getOrDefault(false)) {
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

    private fun isShizukuInstalled(): Boolean =
        runCatching { Shizuku.pingBinder() }.getOrDefault(false) || getShizukuPackageName(appContext) != null

    companion object {
        private const val TAG = "ShizukuConnMgr"
        const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
        const val SHIZUKU_REQUEST_BINDER_ACTION = "rikka.shizuku.intent.action.REQUEST_BINDER"
        val KNOWN_SHIZUKU_PACKAGES: List<String> = listOf(
            SHIZUKU_PACKAGE,
            "af.shizuku.plus.api",
        )
        const val SHIZUKU_PLAY_STORE_URL = "https://play.google.com/store/apps/details?id=moe.shizuku.privileged.api"
        const val SHIZUKU_GITHUB_RELEASES_URL = "https://github.com/thedjchi/Shizuku/releases"
        const val SHIZUKU_SETUP_GUIDE_URL = "https://github.com/thedjchi/Shizuku/wiki/Setup"
        private const val REQUEST_CODE_SHIZUKU = 4201

        internal fun resolveShizukuPackage(
            permissionPackage: String?,
            binderHandlerPackages: List<String>,
            knownInstalledPackages: List<String>,
            hasLauncherIntent: (String) -> Boolean,
        ): String? {
            val candidates = LinkedHashSet<String>()
            if (!permissionPackage.isNullOrBlank()) {
                candidates.add(permissionPackage)
            }
            binderHandlerPackages.filterTo(candidates) { it.isNotBlank() }
            knownInstalledPackages.filterTo(candidates) { it.isNotBlank() }
            if (candidates.isEmpty()) return null
            return candidates.firstOrNull(hasLauncherIntent) ?: candidates.first()
        }

        fun getShizukuPackageName(context: Context): String? {
            val pm = context.packageManager
            val fromPermission = runCatching {
                pm.getPermissionInfo(ShizukuProvider.PERMISSION, 0).packageName
            }.getOrNull()

            val binderIntent = Intent(SHIZUKU_REQUEST_BINDER_ACTION)
            val binderHandlers = buildList {
                runCatching {
                    pm.queryIntentActivities(binderIntent, PackageManager.MATCH_DEFAULT_ONLY)
                        .mapNotNull { it.activityInfo?.packageName }
                }.getOrNull()?.let { addAll(it) }
                runCatching {
                    pm.queryBroadcastReceivers(binderIntent, 0)
                        .mapNotNull { it.activityInfo?.packageName }
                }.getOrNull()?.let { addAll(it) }
            }

            val knownInstalled = KNOWN_SHIZUKU_PACKAGES.filter { pkg ->
                runCatching { pm.getPackageInfo(pkg, 0) }.isSuccess
            }

            return resolveShizukuPackage(
                permissionPackage = fromPermission,
                binderHandlerPackages = binderHandlers,
                knownInstalledPackages = knownInstalled,
                hasLauncherIntent = { pkg ->
                    runCatching { pm.getLaunchIntentForPackage(pkg) != null }.getOrDefault(false)
                },
            )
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
