package io.github.fluxism.wattwatch.data

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.LruCache
import io.github.fluxism.wattwatch.data.db.WattWatchDatabase
import io.github.fluxism.wattwatch.data.model.ActiveWakeLock
import io.github.fluxism.wattwatch.data.model.AlarmUidStats
import io.github.fluxism.wattwatch.data.model.AlertSeverity
import io.github.fluxism.wattwatch.data.model.AppForensicsEntry
import io.github.fluxism.wattwatch.data.model.BatteryStatsSummary
import io.github.fluxism.wattwatch.data.model.CpuInfoSnapshot
import io.github.fluxism.wattwatch.data.model.CrashOrThermalEvent
import io.github.fluxism.wattwatch.data.model.DiagnosticAlert
import io.github.fluxism.wattwatch.data.model.DrainSessionDelta
import io.github.fluxism.wattwatch.data.model.EventKind
import io.github.fluxism.wattwatch.data.model.ForensicsBaselineSnapshot
import io.github.fluxism.wattwatch.data.model.GuardrailTier
import io.github.fluxism.wattwatch.data.model.KernelWakeLock
import io.github.fluxism.wattwatch.data.model.PowerServiceState
import io.github.fluxism.wattwatch.data.model.QuarantineLevel
import io.github.fluxism.wattwatch.data.model.QuarantineRecord
import io.github.fluxism.wattwatch.data.model.ScheduledJobSummary
import io.github.fluxism.wattwatch.data.parser.AlarmDumpParser
import io.github.fluxism.wattwatch.data.parser.BatteryStatsCheckinParser
import io.github.fluxism.wattwatch.data.parser.CpuInfoParser
import io.github.fluxism.wattwatch.data.parser.CrashEventParser
import io.github.fluxism.wattwatch.data.parser.JobSchedulerDumpParser
import io.github.fluxism.wattwatch.data.parser.OffenderScorer
import io.github.fluxism.wattwatch.data.parser.PowerDumpParser
import io.github.fluxism.wattwatch.data.parser.SnapshotDeltaCalculator
import io.github.fluxism.wattwatch.data.parser.SuspendedPackagesParser
import io.github.fluxism.wattwatch.data.parser.SystemGuardrails
import io.github.fluxism.wattwatch.shizuku.AppPolicyState
import io.github.fluxism.wattwatch.shizuku.IForensicsService
import io.github.fluxism.wattwatch.shizuku.ProcessSnapshot
import io.github.fluxism.wattwatch.shizuku.ShizukuConnectionManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

data class FastPulseSnapshot(
    val powerState: PowerServiceState,
    val runningProcesses: List<ProcessSnapshot>,
    val cpuInfo: CpuInfoSnapshot,
)

data class FullForensicsSnapshot(
    val powerState: PowerServiceState,
    val batteryStats: BatteryStatsSummary,
    val alarmStats: List<AlarmUidStats>,
    val pendingAlarmsPerUid: Map<Int, Int>,
    val scheduledJobs: List<ScheduledJobSummary>,
    val cpuInfo: CpuInfoSnapshot,
    val events: List<CrashOrThermalEvent>,
    val rootKernelWakeLocks: List<KernelWakeLock>,
    val apps: List<AppForensicsEntry>,
    val alerts: List<DiagnosticAlert>,
    val lastUpdatedMs: Long,
)

/**
 * Central orchestrator combining Shizuku privileged dumps, PackageManager metadata,
 * Offender Scoring, Quarantine persistence, and Baseline Delta computation.
 */
class ForensicsRepository(
    private val context: Context,
    private val shizukuManager: ShizukuConnectionManager,
    private val database: WattWatchDatabase,
    private val batteryReader: BatteryTelemetryReader,
) {
    private val pm: PackageManager = context.packageManager

    private data class CachedAppMeta(
        val appName: String,
        val isSystem: Boolean,
        val uid: Int,
    )

    private val appMetaCache = ConcurrentHashMap<String, CachedAppMeta>()
    private val uidPrimaryPkgCache = ConcurrentHashMap<Int, String>()
    private val iconCache = LruCache<String, Bitmap>(160)

    fun resolveAppIcon(packageName: String): Bitmap? {
        iconCache.get(packageName)?.let { return it }
        val drawable = runCatching { pm.getApplicationIcon(packageName) }.getOrNull() ?: return null
        val bmp = drawableToBitmap(drawable, 96)
        iconCache.put(packageName, bmp)
        return bmp
    }

    fun resolveAppName(packageName: String): String {
        return getOrLoadMeta(packageName).appName
    }

    fun resolvePackageForUid(uid: Int, hint: String? = null, uidMap: Map<Int, List<String>> = emptyMap()): String {
        if (!hint.isNullOrBlank() && hint.contains('.')) return hint
        uidPrimaryPkgCache[uid]?.let { return it }
        if (uid == 1000) return "android"
        if (uid == 0) return "root"
        if (uid == 2000) return "com.android.shell"

        val fromPm = runCatching { pm.getPackagesForUid(uid)?.firstOrNull() }.getOrNull()
        if (!fromPm.isNullOrBlank()) {
            uidPrimaryPkgCache[uid] = fromPm
            return fromPm
        }
        val fromStats = uidMap[uid]?.firstOrNull()
        if (!fromStats.isNullOrBlank()) {
            uidPrimaryPkgCache[uid] = fromStats
            return fromStats
        }
        return "uid:$uid"
    }

    private fun getOrLoadMeta(packageName: String): CachedAppMeta {
        appMetaCache[packageName]?.let { return it }
        val meta = runCatching {
            val info = pm.getApplicationInfo(packageName, 0)
            val label = pm.getApplicationLabel(info).toString().takeIf { it.isNotBlank() } ?: packageName
            val isSys = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0 ||
                (info.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
            CachedAppMeta(appName = label, isSystem = isSys, uid = info.uid)
        }.getOrElse {
            val fallbackName = when (packageName) {
                "android" -> "Android System"
                "com.android.shell" -> "ADB Shell"
                "root" -> "Kernel / Root"
                else -> packageName.substringAfterLast('.')
                    .replaceFirstChar { ch -> ch.uppercase() }
            }
            CachedAppMeta(appName = fallbackName, isSystem = true, uid = -1)
        }
        appMetaCache[packageName] = meta
        return meta
    }

    suspend fun readProcessLogs(process: ProcessSnapshot): String? = withContext(Dispatchers.IO) {
        val service = shizukuManager.currentServiceOrNull() ?: return@withContext null
        try {
            service.readProcessLogs(process.pid, process.uid, process.processName)
        } catch (_: android.os.RemoteException) {
            null
        } catch (_: SecurityException) {
            null
        }
    }

    /**
     * Lightweight 2–3s live pulse read (only power wakelocks + running processes + cpuinfo).
     * Never dumps heavy batterystats during rapid polling!
     */
    suspend fun fetchFastPulse(): FastPulseSnapshot? = withContext(Dispatchers.IO) {
        val svc = shizukuManager.currentServiceOrNull() ?: return@withContext null
        coroutineScope {
            val powerDeferred = async {
                ShizukuConnectionManager.readPipeText(
                    runCatching { svc.dumpServicePipe("power", emptyArray()) }.getOrNull()
                )
            }
            val procsDeferred = async {
                runCatching { svc.runningProcesses }.getOrDefault(emptyList())
            }
            val cpuDeferred = async {
                ShizukuConnectionManager.readPipeText(
                    runCatching { svc.dumpServicePipe("cpuinfo", emptyArray()) }.getOrNull()
                )
            }

            FastPulseSnapshot(
                powerState = PowerDumpParser.parse(powerDeferred.await()),
                runningProcesses = procsDeferred.await(),
                cpuInfo = CpuInfoParser.parse(cpuDeferred.await()),
            )
        }
    }

    /**
     * Comprehensive forensics sweep across power, batterystats --checkin, alarm, jobscheduler,
     * cpuinfo, activity processes, standby buckets, Doze whitelist, and crash/thermal events.
     */
    suspend fun fetchFullForensics(): FullForensicsSnapshot? = withContext(Dispatchers.IO) {
        val svc = shizukuManager.currentServiceOrNull() ?: return@withContext null
        coroutineScope {
            val powerDef = async {
                ShizukuConnectionManager.readPipeText(
                    runCatching { svc.dumpServicePipe("power", emptyArray()) }.getOrNull()
                )
            }
            val battDef = async {
                ShizukuConnectionManager.readPipeText(
                    runCatching { svc.dumpServicePipe("batterystats", arrayOf("--checkin")) }.getOrNull()
                )
            }
            val alarmDef = async {
                ShizukuConnectionManager.readPipeText(
                    runCatching { svc.dumpServicePipe("alarm", emptyArray()) }.getOrNull()
                )
            }
            val jobsDef = async {
                ShizukuConnectionManager.readPipeText(
                    runCatching { svc.dumpServicePipe("jobscheduler", emptyArray()) }.getOrNull()
                )
            }
            val cpuDef = async {
                ShizukuConnectionManager.readPipeText(
                    runCatching { svc.dumpServicePipe("cpuinfo", emptyArray()) }.getOrNull()
                )
            }
            val procsDef = async {
                runCatching { svc.runningProcesses }.getOrDefault(emptyList())
            }
            val bucketsDef = async {
                ShizukuConnectionManager.readPipeText(
                    runCatching { svc.standbyBucketsPipe }.getOrNull()
                )
            }
            val userWlDef = async {
                runCatching { svc.userPowerWhitelist.toSet() }.getOrDefault(emptySet())
            }
            val sysWlDef = async {
                runCatching { svc.systemPowerWhitelist.toSet() }.getOrDefault(emptySet())
            }
            val crashDef = async {
                ShizukuConnectionManager.readPipeText(
                    runCatching { svc.readLogsPipe("crash", 180) }.getOrNull()
                )
            }
            val eventsDef = async {
                ShizukuConnectionManager.readPipeText(
                    runCatching { svc.readLogsPipe("events", 260) }.getOrNull()
                )
            }
            val rootKwlDef = async {
                val uid = runCatching { svc.privilegeUid }.getOrDefault(2000)
                if (uid == 0) {
                    val raw = ShizukuConnectionManager.readPipeText(
                        runCatching { svc.readKernelWakeupsPipe() }.getOrNull()
                    )
                    parseSysKernelWakeups(raw)
                } else emptyList()
            }
            val suspendedSvcDef = async {
                runCatching {
                    svc.suspendedPackages.mapNotNull(SuspendedPackagesParser::decodeEntry)
                }.getOrDefault(emptyList())
            }
            val suspendedLocalDef = async {
                queryLocalSuspendedPackages()
            }

            val powerState = PowerDumpParser.parse(powerDef.await())
            val batteryStats = BatteryStatsCheckinParser.parse(battDef.await())
            val alarmResult = AlarmDumpParser.parse(alarmDef.await())
            val scheduledJobs = JobSchedulerDumpParser.parse(jobsDef.await())
            val cpuInfo = CpuInfoParser.parse(cpuDef.await())
            val runningProcs = procsDef.await()
            val standbyBuckets = CrashEventParser.parseStandbyBuckets(bucketsDef.await())
            val userWhitelist = userWlDef.await()
            val sysWhitelist = sysWlDef.await()
            val events = CrashEventParser.parse(crashDef.await(), eventsDef.await())
            val rootKwls = rootKwlDef.await()
            val quarantineByPkg = database.getAllQuarantineRecords().associateBy { it.packageName }

            val suspendedPkgUsers = LinkedHashSet<Pair<String, Int>>()
            val suspendedUidByPkg = LinkedHashMap<String, Int>()
            for ((pkg, uid) in suspendedLocalDef.await()) {
                val userId = if (uid >= 0) uid / 100_000 else 0
                suspendedPkgUsers.add(pkg to userId)
                suspendedUidByPkg[pkg] = uid
            }
            for (info in suspendedSvcDef.await()) {
                suspendedPkgUsers.add(info.packageName to info.userId)
                val existingUid = suspendedUidByPkg[info.packageName]
                if (existingUid == null || (existingUid < 0 && info.uid >= 0)) {
                    suspendedUidByPkg[info.packageName] = info.uid
                }
            }

            val apps = assembleAppEntries(
                powerState = powerState,
                batteryStats = batteryStats,
                alarmStats = alarmResult.stats,
                pendingAlarmsPerUid = alarmResult.pendingPerUid,
                scheduledJobs = scheduledJobs,
                cpuInfo = cpuInfo,
                runningProcs = runningProcs,
                standbyBuckets = standbyBuckets,
                userWhitelist = userWhitelist,
                sysWhitelist = sysWhitelist,
                events = events,
                quarantineByPkg = quarantineByPkg,
                suspendedUidByPkg = suspendedUidByPkg,
                suspendedPkgUsers = suspendedPkgUsers,
            )

            val alerts = buildDiagnosticAlerts(powerState, batteryStats, apps, events)

            FullForensicsSnapshot(
                powerState = powerState,
                batteryStats = batteryStats,
                alarmStats = alarmResult.stats,
                pendingAlarmsPerUid = alarmResult.pendingPerUid,
                scheduledJobs = scheduledJobs,
                cpuInfo = cpuInfo,
                events = events,
                rootKernelWakeLocks = rootKwls,
                apps = apps,
                alerts = alerts,
                lastUpdatedMs = System.currentTimeMillis(),
            )
        }
    }

    private fun assembleAppEntries(
        powerState: PowerServiceState,
        batteryStats: BatteryStatsSummary,
        alarmStats: List<AlarmUidStats>,
        pendingAlarmsPerUid: Map<Int, Int>,
        scheduledJobs: List<ScheduledJobSummary>,
        cpuInfo: CpuInfoSnapshot,
        runningProcs: List<ProcessSnapshot>,
        standbyBuckets: Map<String, Int>,
        userWhitelist: Set<String>,
        sysWhitelist: Set<String>,
        events: List<CrashOrThermalEvent>,
        quarantineByPkg: Map<String, QuarantineRecord>,
        suspendedUidByPkg: Map<String, Int>,
        suspendedPkgUsers: Set<Pair<String, Int>>,
    ): List<AppForensicsEntry> {
        val procsByPkg = HashMap<String, MutableList<ProcessSnapshot>>()
        val pkgToUid = HashMap<String, Int>()

        for (proc in runningProcs) {
            val primaryPkg = proc.pkgList.firstOrNull()
                ?: proc.processName.substringBefore(':')
            procsByPkg.getOrPut(primaryPkg) { mutableListOf() }.add(proc)
            pkgToUid.putIfAbsent(primaryPkg, proc.uid)
        }

        // Map active wakelocks to attributed packages
        val activeWlByPkg = HashMap<String, MutableList<ActiveWakeLock>>()
        for (wl in powerState.activeWakeLocks) {
            val pkg = resolvePackageForUid(wl.attributedUid, wl.attributedPackageHint, batteryStats.uidToPackages)
            activeWlByPkg.getOrPut(pkg) { mutableListOf() }.add(wl)
            pkgToUid.putIfAbsent(pkg, wl.attributedUid)
        }

        // Map cumulative wakelocks by UID
        val cumWlByUid = batteryStats.cumulativeWakeLocks.groupBy { it.uid }
        val jobsByPkg = scheduledJobs.associateBy { it.packageName }
        val jobBattByUid = batteryStats.jobStats.groupBy { it.uid }
        val alarmByPkg = alarmStats.associateBy { it.packageName }
        val cpuByPkg = HashMap<String, Double>()
        for (cp in cpuInfo.processes) {
            val pkg = cp.processName.substringBefore(':')
            cpuByPkg[pkg] = (cpuByPkg[pkg] ?: 0.0) + cp.totalPct
        }
        val crashCountByPkg = events
            .filter { it.kind == EventKind.CRASH || it.kind == EventKind.ANR }
            .groupBy { it.packageOrProcess }
            .mapValues { (_, list) -> list.sumOf { it.occurrences } }

        // Gather union of all interesting packages
        val allPkgs = LinkedHashSet<String>()
        allPkgs.addAll(procsByPkg.keys)
        allPkgs.addAll(activeWlByPkg.keys)
        allPkgs.addAll(quarantineByPkg.keys)
        allPkgs.addAll(suspendedUidByPkg.keys)
        for ((pkg, uid) in suspendedUidByPkg) {
            if (uid >= 0) {
                pkgToUid.putIfAbsent(pkg, uid)
            }
        }
        for ((uid, mah) in batteryStats.uidEnergyMah) {
            if (mah >= 1.0) {
                val pkg = resolvePackageForUid(uid, null, batteryStats.uidToPackages)
                allPkgs.add(pkg)
                pkgToUid.putIfAbsent(pkg, uid)
            }
        }
        for ((uid, wlMs) in batteryStats.uidAggWakeLockMs) {
            if (wlMs >= 30_000L) {
                val pkg = resolvePackageForUid(uid, null, batteryStats.uidToPackages)
                allPkgs.add(pkg)
                pkgToUid.putIfAbsent(pkg, uid)
            }
        }
        for (alarm in alarmStats.take(40)) {
            if (alarm.totalWakeups >= 5) {
                allPkgs.add(alarm.packageName)
                pkgToUid.putIfAbsent(alarm.packageName, alarm.uid)
            }
        }

        val entries = allPkgs.mapNotNull { pkg ->
            if (pkg.isBlank() || pkg.startsWith("uid:-")) return@mapNotNull null
            val meta = getOrLoadMeta(pkg)
            val uid = pkgToUid[pkg] ?: meta.uid.takeIf { it >= 0 } ?: return@mapNotNull null
            val userId = if (uid >= 0) uid / 100_000 else 0
            val procs = procsByPkg[pkg].orEmpty()
            val totalPss = procs.sumOf { it.totalPssKb }
            val totalPriv = procs.sumOf { it.totalPrivateDirtyKb }
            val activeWls = activeWlByPkg[pkg].orEmpty()
            val cumWls = cumWlByUid[uid].orEmpty()
            val cumWlMs = maxOf(
                batteryStats.uidAggWakeLockMs[uid] ?: 0L,
                cumWls.sumOf { it.partialMs }
            )
            val energyMah = batteryStats.uidEnergyMah[uid] ?: 0.0
            val alarmStat = alarmByPkg[pkg]
            val wakeups = maxOf(alarmStat?.totalWakeups ?: 0, batteryStats.uidAlarmWakeups[uid] ?: 0)
            val pendingAlarms = pendingAlarmsPerUid[uid] ?: alarmStat?.pendingCount ?: 0
            val schedJob = jobsByPkg[pkg]
            val jobBatt = jobBattByUid[uid].orEmpty()
            val cpuPct = cpuByPkg[pkg] ?: 0.0
            val crashes = crashCountByPkg[pkg] ?: 0
            val bucket = standbyBuckets[pkg] ?: AppPolicyState.BUCKET_ACTIVE
            val qRec = quarantineByPkg[pkg]

            val scoreRes = OffenderScorer.score(
                activeWakeLocks = activeWls,
                cumulativeWakeLockMs = cumWlMs,
                screenOffRealtimeMs = batteryStats.screenOffRealtimeMs,
                energyMah = energyMah,
                alarmWakeups = wakeups,
                cpuPct = cpuPct,
                crashCount = crashes,
                totalPssKb = totalPss,
            )

            val isSystem = if (meta.uid >= 0) {
                meta.isSystem || (uid % 100_000) < 10_000
            } else {
                (uid % 100_000) < 10_000
            }
            val isSuspended = (pkg to userId) in suspendedPkgUsers

            AppForensicsEntry(
                packageName = pkg,
                appName = meta.appName,
                uid = uid,
                userId = userId,
                isSystemApp = isSystem,
                guardrailTier = SystemGuardrails.classify(pkg, uid, isSystem),
                processes = procs,
                totalPssKb = totalPss,
                totalPrivateDirtyKb = totalPriv,
                cpuPct = cpuPct,
                activeWakeLocks = activeWls,
                cumulativeWakeLockMs = cumWlMs,
                cumulativeWakeLocks = cumWls.take(8),
                energyMah = energyMah,
                alarmWakeups = wakeups,
                pendingAlarms = pendingAlarms,
                alarmStats = alarmStat,
                scheduledJobCount = schedJob?.jobCount ?: 0,
                jobRunTimeMs = jobBatt.sumOf { it.totalMs },
                jobRunCount = jobBatt.sumOf { it.count },
                fgServiceMs = batteryStats.uidFgServiceMs[uid] ?: 0L,
                crashCount = crashes,
                standbyBucket = bucket,
                isUserWhitelisted = pkg in userWhitelist,
                isSystemWhitelisted = pkg in sysWhitelist,
                isSuspended = isSuspended,
                quarantineRecord = qRec,
                offenderScore = scoreRes.score,
                offenderReasons = scoreRes.reasons,
            )
        }

        return entries.sortedWith(
            compareByDescending<AppForensicsEntry> { it.offenderScore }
                .thenByDescending { it.hasActiveWakeLock }
                .thenByDescending { it.energyMah }
                .thenByDescending { it.isSuspended }
                .thenByDescending { it.totalPssKb }
        )
    }

    private fun queryLocalSuspendedPackages(): Map<String, Int> {
        val installed = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledApplications(0)
            }
        }.getOrDefault(emptyList())

        val suspended = LinkedHashMap<String, Int>()
        for (info in installed) {
            if ((info.flags and ApplicationInfo.FLAG_SUSPENDED) != 0) {
                suspended[info.packageName] = info.uid
            }
        }
        return suspended
    }

    private fun isLocallySuspended(packageName: String): Boolean {
        return runCatching {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(packageName, 0)
            }
            (info.flags and ApplicationInfo.FLAG_SUSPENDED) != 0
        }.getOrDefault(false)
    }

    suspend fun buildFallbackEntry(packageName: String): AppForensicsEntry? = withContext(Dispatchers.IO) {
        if (packageName.isBlank()) return@withContext null
        val qRec = database.getQuarantineRecord(packageName)
        val meta = getOrLoadMeta(packageName)
        val uid = qRec?.uid ?: meta.uid.takeIf { it >= 0 } ?: return@withContext null
        val userId = qRec?.userId ?: (uid / 100_000)
        val isSystem = if (meta.uid >= 0) {
            meta.isSystem || (uid % 100_000) < 10_000
        } else {
            (uid % 100_000) < 10_000
        }
        AppForensicsEntry(
            packageName = packageName,
            appName = meta.appName,
            uid = uid,
            userId = userId,
            isSystemApp = isSystem,
            guardrailTier = SystemGuardrails.classify(packageName, uid, isSystem),
            processes = emptyList(),
            totalPssKb = 0,
            totalPrivateDirtyKb = 0,
            cpuPct = 0.0,
            activeWakeLocks = emptyList(),
            cumulativeWakeLockMs = 0L,
            cumulativeWakeLocks = emptyList(),
            energyMah = 0.0,
            alarmWakeups = 0,
            pendingAlarms = 0,
            alarmStats = null,
            scheduledJobCount = 0,
            jobRunTimeMs = 0L,
            jobRunCount = 0,
            fgServiceMs = 0L,
            crashCount = 0,
            standbyBucket = AppPolicyState.BUCKET_ACTIVE,
            isUserWhitelisted = false,
            isSystemWhitelisted = false,
            isSuspended = isLocallySuspended(packageName),
            quarantineRecord = qRec,
            offenderScore = 0,
            offenderReasons = emptyList(),
        )
    }

    private fun buildDiagnosticAlerts(
        powerState: PowerServiceState,
        batteryStats: BatteryStatsSummary,
        apps: List<AppForensicsEntry>,
        events: List<CrashOrThermalEvent>,
    ): List<DiagnosticAlert> {
        val alerts = mutableListOf<DiagnosticAlert>()

        // 1. Stuck wakelock alert (> 15 min active)
        val stuckApp = apps.firstOrNull { app ->
            app.activeWakeLocks.any { it.durationMs >= 900_000L }
        }
        if (stuckApp != null) {
            val wl = stuckApp.activeWakeLocks.maxBy { it.durationMs }
            alerts.add(
                DiagnosticAlert(
                    severity = AlertSeverity.CRITICAL,
                    title = "Stuck Wakelock: ${stuckApp.appName}",
                    detail = "'${wl.tag}' has kept the CPU awake for ${OffenderScorer.formatCompactDuration(wl.durationMs)}.",
                    targetPackage = stuckApp.packageName,
                )
            )
        }

        // 2. Poor deep sleep ratio (< 40% deep sleep while screen off for > 30m)
        if (batteryStats.screenOffRealtimeMs >= 1_800_000L && batteryStats.deepSleepPctOfScreenOff < 40.0) {
            alerts.add(
                DiagnosticAlert(
                    severity = AlertSeverity.WARNING,
                    title = "Low Deep Sleep (${"%.0f".format(batteryStats.deepSleepPctOfScreenOff)}%)",
                    detail = "Device stayed awake ${OffenderScorer.formatCompactDuration(batteryStats.screenOffAwakeMs)} during ${OffenderScorer.formatCompactDuration(batteryStats.screenOffRealtimeMs)} screen-off (${batteryStats.screenOffDischargeMah} mAh drained).",
                    targetPackage = stuckApp?.packageName ?: apps.firstOrNull { !it.isSystemApp }?.packageName,
                )
            )
        }

        // 3. Crash-loop alert
        val crashLoop = events.firstOrNull { it.kind == EventKind.CRASH && it.occurrences >= 2 }
        if (crashLoop != null) {
            alerts.add(
                DiagnosticAlert(
                    severity = AlertSeverity.WARNING,
                    title = "Crash Loop Detected (${crashLoop.occurrences}x)",
                    detail = "${crashLoop.packageOrProcess} crashed repeatedly, burning CPU on respawns.",
                    targetPackage = crashLoop.packageOrProcess.takeIf { it.contains('.') },
                )
            )
        }

        return alerts
    }

    // --- Quarantine & Policy Controls ---

    suspend fun getAppPolicy(packageName: String, uid: Int, userId: Int): AppPolicyState? =
        withContext(Dispatchers.IO) {
            val svc = shizukuManager.currentServiceOrNull() ?: return@withContext null
            runCatching { svc.getAppPolicy(packageName, uid, userId) }.getOrNull()
        }

    suspend fun applyQuarantine(
        entry: AppForensicsEntry,
        level: QuarantineLevel,
        reason: String = entry.offenderReasons.firstOrNull() ?: "Manual quarantine",
    ): Result<QuarantineRecord> = withContext(Dispatchers.IO) {
        if (entry.guardrailTier == GuardrailTier.PROTECTED) {
            return@withContext Result.failure(IllegalStateException("Protected system component cannot be quarantined."))
        }
        val svc = shizukuManager.currentServiceOrNull()
            ?: return@withContext Result.failure(IllegalStateException("Shizuku service not connected."))

        // Snapshot original policy ONLY on first quarantine so rollback always restores true pre-quarantine state
        val existing = database.getQuarantineRecord(entry.packageName)
        val baselinePolicy = if (existing == null) {
            runCatching { svc.getAppPolicy(entry.packageName, entry.uid, entry.userId) }.getOrNull()
        } else null

        val success = when (level) {
            QuarantineLevel.NONE -> return@withContext Result.failure(IllegalArgumentException("Use restoreAppPolicy instead."))
            QuarantineLevel.SOFT_THROTTLE -> {
                val b = svc.setStandbyBucket(entry.packageName, AppPolicyState.BUCKET_RESTRICTED, entry.userId)
                if (entry.isUserWhitelisted) svc.setDozeWhitelist(entry.packageName, false)
                b
            }
            QuarantineLevel.STRICT_QUARANTINE -> {
                svc.setStandbyBucket(entry.packageName, AppPolicyState.BUCKET_RESTRICTED, entry.userId)
                if (entry.isUserWhitelisted) svc.setDozeWhitelist(entry.packageName, false)
                val op1 = svc.setAppOpMode(
                    entry.packageName, entry.uid,
                    "RUN_ANY_IN_BACKGROUND", AppPolicyState.OP_RUN_ANY_IN_BACKGROUND, AppPolicyState.MODE_IGNORED
                )
                val op2 = svc.setAppOpMode(
                    entry.packageName, entry.uid,
                    "WAKE_LOCK", AppPolicyState.OP_WAKE_LOCK, AppPolicyState.MODE_IGNORED
                )
                val killed = svc.forceStopPackage(entry.packageName, entry.userId)
                op1 || op2 || killed
            }
            QuarantineLevel.DEEP_FREEZE -> {
                svc.setStandbyBucket(entry.packageName, AppPolicyState.BUCKET_RESTRICTED, entry.userId)
                svc.setAppOpMode(
                    entry.packageName, entry.uid,
                    "RUN_ANY_IN_BACKGROUND", AppPolicyState.OP_RUN_ANY_IN_BACKGROUND, AppPolicyState.MODE_IGNORED
                )
                svc.setAppOpMode(
                    entry.packageName, entry.uid,
                    "WAKE_LOCK", AppPolicyState.OP_WAKE_LOCK, AppPolicyState.MODE_IGNORED
                )
                svc.forceStopPackage(entry.packageName, entry.userId)
                svc.setPackageSuspended(entry.packageName, entry.userId, true)
            }
        }

        if (!success) {
            return@withContext Result.failure(RuntimeException("Android rejected one or more policy mutations for ${entry.packageName}."))
        }

        val record = QuarantineRecord(
            packageName = entry.packageName,
            uid = entry.uid,
            userId = entry.userId,
            level = level,
            appliedAtMs = System.currentTimeMillis(),
            reason = reason,
            origStandbyBucket = existing?.origStandbyBucket ?: baselinePolicy?.standbyBucket ?: entry.standbyBucket,
            origRunAnyMode = existing?.origRunAnyMode ?: baselinePolicy?.runAnyInBackgroundMode ?: AppPolicyState.MODE_DEFAULT,
            origWakeLockMode = existing?.origWakeLockMode ?: baselinePolicy?.wakeLockMode ?: AppPolicyState.MODE_DEFAULT,
            origUserWhitelisted = existing?.origUserWhitelisted ?: baselinePolicy?.isUserWhitelisted ?: entry.isUserWhitelisted,
            origSuspended = existing?.origSuspended ?: baselinePolicy?.isSuspended ?: false,
        )
        database.upsertQuarantineRecord(record)
        Result.success(record)
    }

    suspend fun restoreQuarantine(packageName: String): Result<Unit> = withContext(Dispatchers.IO) {
        val svc = shizukuManager.currentServiceOrNull()
            ?: return@withContext Result.failure(IllegalStateException("Shizuku service not connected."))
        val record = database.getQuarantineRecord(packageName)
            ?: return@withContext Result.failure(IllegalStateException("No quarantine record found for $packageName."))

        runCatching {
            if (!record.origSuspended) {
                svc.setPackageSuspended(record.packageName, record.userId, false)
            }
            svc.setAppOpMode(
                record.packageName, record.uid,
                "RUN_ANY_IN_BACKGROUND", AppPolicyState.OP_RUN_ANY_IN_BACKGROUND,
                if (record.origRunAnyMode == AppPolicyState.MODE_UNKNOWN) AppPolicyState.MODE_DEFAULT else record.origRunAnyMode
            )
            svc.setAppOpMode(
                record.packageName, record.uid,
                "WAKE_LOCK", AppPolicyState.OP_WAKE_LOCK,
                if (record.origWakeLockMode == AppPolicyState.MODE_UNKNOWN) AppPolicyState.MODE_DEFAULT else record.origWakeLockMode
            )
            val restoreBucket = if (record.origStandbyBucket in 10..45) record.origStandbyBucket else AppPolicyState.BUCKET_ACTIVE
            svc.setStandbyBucket(record.packageName, restoreBucket, record.userId)
            if (record.origUserWhitelisted) {
                svc.setDozeWhitelist(record.packageName, true)
            }
            database.deleteQuarantineRecord(packageName)
        }
    }

    suspend fun restoreAllQuarantined(): Int = withContext(Dispatchers.IO) {
        val all = database.getAllQuarantineRecords()
        var restored = 0
        for (rec in all) {
            if (restoreQuarantine(rec.packageName).isSuccess) restored++
        }
        restored
    }

    suspend fun setIndividualStandbyBucket(pkg: String, bucket: Int, userId: Int): Boolean =
        withContext(Dispatchers.IO) {
            shizukuManager.currentServiceOrNull()?.let { svc ->
                runCatching { svc.setStandbyBucket(pkg, bucket, userId) }.getOrDefault(false)
            } ?: false
        }

    suspend fun setIndividualAppOp(pkg: String, uid: Int, opName: String, opCode: Int, mode: Int): Boolean =
        withContext(Dispatchers.IO) {
            shizukuManager.currentServiceOrNull()?.let { svc ->
                runCatching { svc.setAppOpMode(pkg, uid, opName, opCode, mode) }.getOrDefault(false)
            } ?: false
        }

    suspend fun setIndividualDozeWhitelist(pkg: String, whitelisted: Boolean): Boolean =
        withContext(Dispatchers.IO) {
            shizukuManager.currentServiceOrNull()?.let { svc ->
                runCatching { svc.setDozeWhitelist(pkg, whitelisted) }.getOrDefault(false)
            } ?: false
        }

    suspend fun forceStop(pkg: String, userId: Int): Boolean =
        withContext(Dispatchers.IO) {
            shizukuManager.currentServiceOrNull()?.let { svc ->
                runCatching { svc.forceStopPackage(pkg, userId) }.getOrDefault(false)
            } ?: false
        }

    suspend fun setSuspended(pkg: String, userId: Int, suspended: Boolean): Boolean =
        withContext(Dispatchers.IO) {
            shizukuManager.currentServiceOrNull()?.let { svc ->
                runCatching { svc.setPackageSuspended(pkg, userId, suspended) }.getOrDefault(false)
            } ?: false
        }

    // --- Baseline Snapshots & Drain Deltas ---

    suspend fun captureAndSaveBaseline(label: String): ForensicsBaselineSnapshot? =
        withContext(Dispatchers.IO) {
            val svc = shizukuManager.currentServiceOrNull() ?: return@withContext null
            val raw = ShizukuConnectionManager.readPipeText(
                runCatching { svc.dumpServicePipe("batterystats", arrayOf("--checkin")) }.getOrNull()
            )
            if (raw.isBlank()) return@withContext null
            val stats = BatteryStatsCheckinParser.parse(raw)
            val batt = batteryReader.readSample()
            val snapshot = buildSnapshotFromStats(label, batt.levelPct, stats)
            val id = database.insertSnapshot(snapshot)
            snapshot.copy(id = id)
        }

    fun buildLiveSnapshot(label: String, stats: BatteryStatsSummary): ForensicsBaselineSnapshot {
        val batt = batteryReader.readSample()
        return buildSnapshotFromStats(label, batt.levelPct, stats)
    }

    private fun buildSnapshotFromStats(
        label: String,
        levelPct: Int,
        stats: BatteryStatsSummary,
    ): ForensicsBaselineSnapshot {
        val wlByPkg = HashMap<String, Long>()
        stats.uidAggWakeLockMs.forEach { (uid, ms) ->
            if (ms > 0L) {
                val pkg = resolvePackageForUid(uid, null, stats.uidToPackages)
                wlByPkg[pkg] = (wlByPkg[pkg] ?: 0L) + ms
            }
        }
        val energyByPkg = HashMap<String, Double>()
        stats.uidEnergyMah.forEach { (uid, mah) ->
            if (mah > 0.1) {
                val pkg = resolvePackageForUid(uid, null, stats.uidToPackages)
                energyByPkg[pkg] = (energyByPkg[pkg] ?: 0.0) + mah
            }
        }
        val alarmsByPkg = HashMap<String, Int>()
        stats.uidAlarmWakeups.forEach { (uid, cnt) ->
            if (cnt > 0) {
                val pkg = resolvePackageForUid(uid, null, stats.uidToPackages)
                alarmsByPkg[pkg] = (alarmsByPkg[pkg] ?: 0) + cnt
            }
        }
        return ForensicsBaselineSnapshot(
            label = label,
            timestampMs = System.currentTimeMillis(),
            batteryLevelPct = levelPct,
            batteryRealtimeMs = stats.batteryRealtimeMs,
            screenOffRealtimeMs = stats.screenOffRealtimeMs,
            screenOffUptimeMs = stats.screenOffUptimeMs,
            totalDischargeMah = stats.totalDischargeMah,
            screenOffDischargeMah = stats.screenOffDischargeMah,
            totalPartialWakeLockMs = stats.totalPartialWakeLockMs,
            uidWakeLockMs = wlByPkg,
            uidEnergyMah = energyByPkg,
            uidAlarmWakeups = alarmsByPkg,
        )
    }

    suspend fun getSavedSnapshots(): List<ForensicsBaselineSnapshot> =
        withContext(Dispatchers.IO) { database.getRecentSnapshots() }

    suspend fun deleteSnapshot(id: Long) =
        withContext(Dispatchers.IO) { database.deleteSnapshot(id) }

    suspend fun getQuarantineRecords(): List<QuarantineRecord> =
        withContext(Dispatchers.IO) { database.getAllQuarantineRecords() }

    fun computeDeltaAgainstLatest(
        baseline: ForensicsBaselineSnapshot,
        currentStats: BatteryStatsSummary,
    ): DrainSessionDelta {
        val nowSnap = buildLiveSnapshot("Now", currentStats)
        return SnapshotDeltaCalculator.compute(baseline, nowSnap)
    }

    fun buildMarkdownReport(snapshot: FullForensicsSnapshot): String {
        val bs = snapshot.batteryStats
        return buildString {
            appendLine("# WattWatch Forensics Report")
            appendLine()
            appendLine("## Battery Summary (Since Last Charge)")
            appendLine("- **Total Discharge:** ${bs.totalDischargeMah} mAh (Screen-Off: ${bs.screenOffDischargeMah} mAh, Deep Doze: ${bs.deepDozeDischargeMah} mAh)")
            appendLine("- **Deep Sleep Ratio:** ${"%.1f".format(bs.deepSleepPctOfScreenOff)}% (${OffenderScorer.formatCompactDuration(bs.deepSleepMs)} asleep / ${OffenderScorer.formatCompactDuration(bs.screenOffRealtimeMs)} screen-off)")
            appendLine("- **Total Partial Wakelock Time:** ${OffenderScorer.formatCompactDuration(bs.totalPartialWakeLockMs)}")
            appendLine("- **Wakefulness:** ${snapshot.powerState.wakefulness} | Active Wakelocks: ${snapshot.powerState.activeWakeLocks.size}")
            appendLine()
            appendLine("## Active Wakelocks")
            if (snapshot.powerState.activeWakeLocks.isEmpty()) {
                appendLine("- None")
            } else {
                snapshot.powerState.activeWakeLocks.take(10).forEach { wl ->
                    val pkg = resolvePackageForUid(wl.attributedUid, wl.attributedPackageHint, bs.uidToPackages)
                    appendLine("- `$pkg` · `${wl.tag}` (${OffenderScorer.formatCompactDuration(wl.durationMs)}${if (wl.isLong) ", LONG" else ""})")
                }
            }
            appendLine()
            appendLine("## Top Offenders")
            snapshot.apps.take(10).forEachIndexed { idx, app ->
                appendLine(
                    "${idx + 1}. **${app.appName}** (`${app.packageName}`) — Score **${app.offenderScore}/100** · " +
                        "${"%.1f".format(app.energyMah)} mAh · WL ${OffenderScorer.formatCompactDuration(app.cumulativeWakeLockMs)} · " +
                        "${app.alarmWakeups} wakeups · ${"%.0f".format(app.totalRamMb)} MB"
                )
            }
        }
    }

    private fun parseSysKernelWakeups(raw: String): List<KernelWakeLock> {
        if (raw.isBlank()) return emptyList()
        return raw.lineSequence().mapNotNull { line ->
            val parts = line.split('|')
            if (parts.size < 5) return@mapNotNull null
            val name = parts[0]
            val count = parts[1].toIntOrNull() ?: 0
            val totalMs = parts[2].toLongOrNull() ?: 0L
            val activeMs = parts[4].toLongOrNull() ?: 0L
            if (totalMs <= 0L && activeMs <= 0L) return@mapNotNull null
            KernelWakeLock(name = name, totalMs = totalMs, count = count, activeMs = activeMs)
        }.sortedByDescending { it.totalMs }.toList()
    }

    private fun drawableToBitmap(drawable: Drawable, sizePx: Int): Bitmap {
        if (drawable is BitmapDrawable && drawable.bitmap != null &&
            drawable.bitmap.width <= sizePx * 2
        ) {
            return drawable.bitmap
        }
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return bitmap
    }
}
