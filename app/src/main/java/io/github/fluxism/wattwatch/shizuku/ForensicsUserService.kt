package io.github.fluxism.wattwatch.shizuku

import android.app.IActivityManager
import android.app.usage.IUsageStatsManager
import android.os.IDeviceIdleController
import android.os.ParcelFileDescriptor
import android.os.Process
import android.os.ServiceManager
import android.util.Log
import androidx.annotation.Keep
import com.android.internal.app.IAppOpsService
import io.github.fluxism.wattwatch.data.parser.SuspendedPackagesParser
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors
import kotlin.system.exitProcess

/**
 * Privileged Shizuku UserService executing directly under UID 2000 (ADB shell) or UID 0 (root).
 *
 * Uses direct Binder IPC (IActivityManager, IUsageStatsManager, IAppOpsService, IDeviceIdleController)
 * and IBinder.dump() over ParcelFileDescriptor pipes to bypass the 1 MB Binder transaction cap
 * without spawning shell subprocesses for system dumps.
 */
@Keep
class ForensicsUserService() : IForensicsService.Stub() {

    private val ioExecutor = Executors.newCachedThreadPool { r ->
        Thread(r, "wattwatch-pipe-io").apply { isDaemon = true }
    }

    private val activityManager: IActivityManager? by lazy {
        ServiceManager.getService("activity")?.let { IActivityManager.Stub.asInterface(it) }
    }

    private val usageStatsManager: IUsageStatsManager? by lazy {
        ServiceManager.getService("usagestats")?.let { IUsageStatsManager.Stub.asInterface(it) }
    }

    private val appOpsService: IAppOpsService? by lazy {
        ServiceManager.getService("appops")?.let { IAppOpsService.Stub.asInterface(it) }
    }

    private val deviceIdleController: IDeviceIdleController? by lazy {
        ServiceManager.getService("deviceidle")?.let { IDeviceIdleController.Stub.asInterface(it) }
    }

    override fun destroy() {
        ioExecutor.shutdownNow()
        exitProcess(0)
    }

    override fun getPrivilegeUid(): Int = Process.myUid()

    override fun dumpServicePipe(serviceName: String, args: Array<String>?): ParcelFileDescriptor? {
        val binder = ServiceManager.getService(serviceName) ?: return null
        val pipe = ParcelFileDescriptor.createPipe()
        val readFd = pipe[0]
        val writeFd = pipe[1]
        val dumpArgs = args ?: emptyArray()

        ioExecutor.execute {
            try {
                writeFd.use { fd ->
                    binder.dump(fd.fileDescriptor, dumpArgs)
                }
            } catch (t: Throwable) {
                Log.w(TAG, "dumpServicePipe failed for $serviceName", t)
                runCatching { writeFd.close() }
            }
        }
        return readFd
    }

    override fun getRunningProcesses(): List<ProcessSnapshot> {
        val am = activityManager ?: return emptyList()
        val running = runCatching { am.runningAppProcesses }.getOrNull() ?: return emptyList()
        if (running.isEmpty()) return emptyList()

        // Batch PIDs in chunks of 40 to keep Binder transactions lean and fast
        val pssMap = HashMap<Int, Triple<Int, Int, Int>>(running.size)
        val pids = running.map { it.pid }
        for (chunk in pids.chunked(40)) {
            val memInfos = runCatching { am.getProcessMemoryInfo(chunk.toIntArray()) }.getOrNull()
            if (memInfos != null && memInfos.size == chunk.size) {
                for (i in chunk.indices) {
                    val info = memInfos[i]
                    pssMap[chunk[i]] = Triple(
                        info.totalPss,
                        info.totalPrivateDirty,
                        info.totalSharedDirty
                    )
                }
            }
        }

        return running.map { proc ->
            val mem = pssMap[proc.pid]
            ProcessSnapshot(
                pid = proc.pid,
                uid = proc.uid,
                processName = proc.processName ?: "unknown",
                pkgList = proc.pkgList?.toList() ?: emptyList(),
                importance = proc.importance,
                totalPssKb = mem?.first ?: 0,
                totalPrivateDirtyKb = mem?.second ?: 0,
                totalSharedDirtyKb = mem?.third ?: 0,
            )
        }
    }

    override fun getStandbyBucketsPipe(): ParcelFileDescriptor? {
        return runCommandToPipe(listOf("am", "get-standby-bucket"))
    }

    override fun getSystemPowerWhitelist(): Array<String> {
        return runCatching { deviceIdleController?.systemPowerWhitelist ?: emptyArray() }
            .getOrDefault(emptyArray())
    }

    override fun getUserPowerWhitelist(): Array<String> {
        return runCatching { deviceIdleController?.userPowerWhitelist ?: emptyArray() }
            .getOrDefault(emptyArray())
    }

    override fun readLogsPipe(buffer: String, tailLines: Int): ParcelFileDescriptor? {
        val safeBuffer = when (buffer) {
            "crash", "events", "system", "main" -> buffer
            else -> "crash"
        }
        val clampedLines = tailLines.coerceIn(20, 600)
        return runCommandToPipe(
            listOf("logcat", "-b", safeBuffer, "-d", "-v", "threadtime", "-t", clampedLines.toString())
        )
    }

    override fun readProcessLogs(pid: Int, uid: Int, processName: String): String? {
        if (pid <= 0 || uid < 0) return null
        // The process list may have changed while the sheet was open.
        val running = activityManager?.runningAppProcesses ?: return null
        if (running.none { it.pid == pid && it.uid == uid && it.processName == processName }) return null

        val (exit, output) = runCommandCaptureWithExit(
            listOf("logcat", "-d", "-v", "threadtime", "--pid=$pid", "--uid=$uid", "-t", "80")
        )
        if (exit != 0) return null
        // Keep even large multiline messages well below the Binder transaction limit.
        return output.lineSequence()
            .filterNot { it.startsWith("--------- beginning of ") || it.startsWith("--------- switch to ") }
            .joinToString("\n").trimEnd().takeLast(32_768)
    }

    override fun readKernelWakeupsPipe(): ParcelFileDescriptor? {
        val wakeupDir = File("/sys/class/wakeup")
        val pipe = ParcelFileDescriptor.createPipe()
        val readFd = pipe[0]
        val writeFd = pipe[1]
        ioExecutor.execute {
            try {
                FileOutputStream(writeFd.fileDescriptor).bufferedWriter().use { out ->
                    if (wakeupDir.exists() && wakeupDir.canRead()) {
                        wakeupDir.listFiles()?.forEach { entry ->
                            if (entry.isDirectory) {
                                val name = readSysFile(File(entry, "name")) ?: return@forEach
                                val activeCount = readSysFile(File(entry, "active_count")) ?: "0"
                                val totalTimeMs = readSysFile(File(entry, "total_time_ms")) ?: "0"
                                val maxTimeMs = readSysFile(File(entry, "max_time_ms")) ?: "0"
                                val activeTimeMs = readSysFile(File(entry, "active_time_ms")) ?: "0"
                                out.write("$name|$activeCount|$totalTimeMs|$maxTimeMs|$activeTimeMs\n")
                            }
                        }
                    }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "readKernelWakeupsPipe failed", t)
            } finally {
                runCatching { writeFd.close() }
            }
        }
        return readFd
    }

    override fun getAppPolicy(packageName: String, uid: Int, userId: Int): AppPolicyState {
        val bucket = queryStandbyBucket(packageName, userId)
        val runAnyMode = queryAppOpMode(packageName, uid, "RUN_ANY_IN_BACKGROUND", AppPolicyState.OP_RUN_ANY_IN_BACKGROUND)
        val wakeLockMode = queryAppOpMode(packageName, uid, "WAKE_LOCK", AppPolicyState.OP_WAKE_LOCK)
        val userWl = getUserPowerWhitelist().contains(packageName)
        val sysWl = getSystemPowerWhitelist().contains(packageName)
        val suspended = queryIsSuspended(packageName, userId)

        return AppPolicyState(
            packageName = packageName,
            uid = uid,
            userId = userId,
            standbyBucket = bucket,
            runAnyInBackgroundMode = runAnyMode,
            wakeLockMode = wakeLockMode,
            isUserWhitelisted = userWl,
            isSystemWhitelisted = sysWl,
            isSuspended = suspended,
        )
    }

    override fun setStandbyBucket(packageName: String, bucket: Int, userId: Int): Boolean {
        val direct = runCatching {
            usageStatsManager?.setAppStandbyBucket(packageName, bucket, userId)
            true
        }.getOrDefault(false)
        if (direct) return true

        val bucketArg = when (bucket) {
            AppPolicyState.BUCKET_ACTIVE -> "active"
            AppPolicyState.BUCKET_WORKING_SET -> "working_set"
            AppPolicyState.BUCKET_FREQUENT -> "frequent"
            AppPolicyState.BUCKET_RARE -> "rare"
            AppPolicyState.BUCKET_RESTRICTED -> "restricted"
            else -> bucket.toString()
        }
        return runCommandExitZero(listOf("am", "set-standby-bucket", "--user", userId.toString(), packageName, bucketArg))
    }

    override fun setAppOpMode(
        packageName: String,
        uid: Int,
        opName: String,
        opCode: Int,
        mode: Int
    ): Boolean {
        val direct = runCatching {
            val svc = appOpsService ?: return@runCatching false
            svc.setMode(opCode, uid, packageName, mode)
            true
        }.getOrDefault(false)
        if (direct) return true

        val modeStr = when (mode) {
            AppPolicyState.MODE_ALLOWED -> "allow"
            AppPolicyState.MODE_IGNORED -> "ignore"
            AppPolicyState.MODE_ERRORED -> "deny"
            else -> "default"
        }
        val userId = uid / 100_000
        return runCommandExitZero(
            listOf("cmd", "appops", "set", "--user", userId.toString(), packageName, opName, modeStr)
        )
    }

    override fun setDozeWhitelist(packageName: String, whitelisted: Boolean): Boolean {
        val direct = runCatching {
            val svc = deviceIdleController ?: return@runCatching false
            if (whitelisted) svc.addPowerSaveWhitelistApp(packageName)
            else svc.removePowerSaveWhitelistApp(packageName)
            true
        }.getOrDefault(false)
        if (direct) return true

        val op = if (whitelisted) "+$packageName" else "-$packageName"
        return runCommandExitZero(listOf("dumpsys", "deviceidle", "whitelist", op))
    }

    override fun forceStopPackage(packageName: String, userId: Int): Boolean {
        val direct = runCatching {
            val am = activityManager ?: return@runCatching false
            am.forceStopPackage(packageName, userId)
            true
        }.getOrDefault(false)
        if (direct) return true

        return runCommandExitZero(listOf("am", "force-stop", "--user", userId.toString(), packageName))
    }

    override fun setPackageSuspended(packageName: String, userId: Int, suspended: Boolean): Boolean {
        val cmd = if (suspended) "suspend" else "unsuspend"
        val (exitCode, output) = runCommandCaptureWithExit(
            listOf("pm", cmd, "--user", userId.toString(), packageName)
        )
        if (exitCode != 0) return false
        if (output.contains("new suspended state:")) {
            return output.contains("new suspended state: $suspended")
        }
        return queryIsSuspended(packageName, userId) == suspended
    }

    override fun getSuspendedPackages(): Array<String> {
        val binder = ServiceManager.getService("package") ?: return emptyArray()
        val pipe = ParcelFileDescriptor.createPipe()
        val readFd = pipe[0]
        val writeFd = pipe[1]
        ioExecutor.execute {
            try {
                writeFd.use { fd ->
                    binder.dump(fd.fileDescriptor, arrayOf("packages"))
                }
            } catch (t: Throwable) {
                Log.w(TAG, "getSuspendedPackages dump failed", t)
                runCatching { writeFd.close() }
            }
        }
        return runCatching {
            readFd.use { descriptor ->
                ParcelFileDescriptor.AutoCloseInputStream(descriptor).bufferedReader(Charsets.UTF_8).use { reader ->
                    SuspendedPackagesParser.parseSuspendedPackages(reader.lineSequence())
                        .map(SuspendedPackagesParser::encodeEntry)
                        .toTypedArray()
                }
            }
        }.getOrDefault(emptyArray())
    }

    private fun queryStandbyBucket(packageName: String, userId: Int): Int {
        runCatching {
            val svc = usageStatsManager ?: return@runCatching null
            svc.getAppStandbyBucket(packageName, "com.android.shell", userId)
        }.getOrNull()?.let { if (it > 0) return it }

        val out = runCommandCapture(listOf("am", "get-standby-bucket", "--user", userId.toString(), packageName))
        return out.trim().toIntOrNull() ?: AppPolicyState.BUCKET_ACTIVE
    }

    private fun queryAppOpMode(packageName: String, uid: Int, opName: String, opCode: Int): Int {
        // Prefer `cmd appops get` for accurate explicit mode vs default distinction
        val userId = uid / 100_000
        val out = runCommandCapture(
            listOf("cmd", "appops", "get", "--user", userId.toString(), packageName, opName)
        )
        if (out.isNotBlank()) {
            val lower = out.lowercase()
            return when {
                lower.contains(": ignore") -> AppPolicyState.MODE_IGNORED
                lower.contains(": deny") -> AppPolicyState.MODE_ERRORED
                lower.contains(": allow") -> AppPolicyState.MODE_ALLOWED
                lower.contains("default mode: allow") || lower.contains("no operations") -> AppPolicyState.MODE_DEFAULT
                else -> AppPolicyState.MODE_DEFAULT
            }
        }
        return runCatching {
            appOpsService?.checkOperation(opCode, uid, packageName) ?: AppPolicyState.MODE_DEFAULT
        }.getOrDefault(AppPolicyState.MODE_DEFAULT)
    }

    private fun queryIsSuspended(packageName: String, userId: Int): Boolean {
        val pkgOut = runCommandCapture(listOf("dumpsys", "package", packageName))
        return SuspendedPackagesParser.isPackageSuspendedInDump(pkgOut, packageName, userId)
    }

    private fun runCommandToPipe(command: List<String>): ParcelFileDescriptor? {
        val pipe = ParcelFileDescriptor.createPipe()
        val readFd = pipe[0]
        val writeFd = pipe[1]
        ioExecutor.execute {
            var process: java.lang.Process? = null
            try {
                process = ProcessBuilder(command).redirectErrorStream(true).start()
                FileOutputStream(writeFd.fileDescriptor).use { out ->
                    process.inputStream.copyTo(out)
                }
                process.waitFor()
            } catch (t: Throwable) {
                Log.w(TAG, "runCommandToPipe failed: $command", t)
            } finally {
                process?.destroy()
                runCatching { writeFd.close() }
            }
        }
        return readFd
    }

    private fun runCommandCapture(command: List<String>): String {
        return runCatching {
            val proc = ProcessBuilder(command).redirectErrorStream(true).start()
            val text = proc.inputStream.bufferedReader().use { it.readText() }
            proc.waitFor()
            text
        }.getOrDefault("")
    }

    private fun runCommandCaptureWithExit(command: List<String>): Pair<Int, String> {
        return runCatching {
            val proc = ProcessBuilder(command).redirectErrorStream(true).start()
            val text = proc.inputStream.bufferedReader().use { it.readText() }
            val code = proc.waitFor()
            code to text
        }.getOrDefault(-1 to "")
    }

    private fun runCommandExitZero(command: List<String>): Boolean {
        return runCommandCaptureWithExit(command).first == 0
    }

    private fun readSysFile(file: File): String? {
        return runCatching {
            if (file.canRead()) file.readText().trim() else null
        }.getOrNull()
    }

    companion object {
        private const val TAG = "ForensicsUserService"
    }
}
