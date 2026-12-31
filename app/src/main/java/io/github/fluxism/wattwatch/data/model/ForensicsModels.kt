package io.github.fluxism.wattwatch.data.model

import io.github.fluxism.wattwatch.shizuku.AppPolicyState
import io.github.fluxism.wattwatch.shizuku.ProcessSnapshot

data class BatteryTelemetrySample(
    val timestampMs: Long,
    val levelPct: Int,
    val currentMa: Double,          // Positive = discharging (drain), Negative = charging
    val voltageVolts: Double,
    val powerWatts: Double,         // Positive = discharging Watts, Negative = charging Watts
    val temperatureC: Double,
    val isCharging: Boolean,
    val thermalStatus: Int,         // PowerManager.THERMAL_STATUS_*
    val chargeCounterMah: Double?,
)

data class ActiveWakeLock(
    val type: String,               // PARTIAL_WAKE_LOCK, FULL_WAKE_LOCK, DOZE_WAKE_LOCK, etc.
    val tag: String,
    val durationMs: Long,
    val isLong: Boolean,
    val ownerUid: Int,
    val attributedUid: Int,         // Resolved from WorkSource when ownerUid == 1000
    val attributedPackageHint: String?,
    val pid: Int,
)

data class PowerServiceState(
    val wakefulness: String = "Unknown",
    val isPowered: Boolean = false,
    val isLightDoze: Boolean = false,
    val isDeepDoze: Boolean = false,
    val holdingWakeLockSuspendBlocker: Boolean = false,
    val holdingDisplaySuspendBlocker: Boolean = false,
    val activeWakeLocks: List<ActiveWakeLock> = emptyList(),
)

data class SubsystemDrain(
    val key: String,
    val label: String,
    val mah: Double,
)

data class CumulativeWakeLock(
    val uid: Int,
    val tag: String,
    val partialMs: Long,
    val partialCount: Int,
    val fullMs: Long,
    val fullCount: Int,
    val currentMs: Long,
)

data class KernelWakeLock(
    val name: String,
    val totalMs: Long,
    val count: Int,
    val activeMs: Long = 0L,
)

data class AlarmUidStats(
    val uid: Int,
    val packageName: String,
    val totalRunningMs: Long,
    val totalWakeups: Int,
    val pendingCount: Int,
    val topAlarmTags: List<AlarmTagStat>,
)

data class AlarmTagStat(
    val tag: String,
    val wakeups: Int,
    val totalAlarms: Int,
    val runningMs: Long,
)

data class ScheduledJobSummary(
    val uid: Int,
    val packageName: String,
    val jobCount: Int,
    val sampleServices: List<String>,
)

data class JobBatteryStat(
    val uid: Int,
    val jobName: String,
    val totalMs: Long,
    val count: Int,
    val backgroundMs: Long,
)

data class CpuProcessStat(
    val pid: Int,
    val processName: String,
    val totalPct: Double,
    val userPct: Double,
    val kernelPct: Double,
)

data class CpuInfoSnapshot(
    val load1m: Double = 0.0,
    val load5m: Double = 0.0,
    val load15m: Double = 0.0,
    val windowLabel: String = "",
    val processes: List<CpuProcessStat> = emptyList(),
)

data class CrashOrThermalEvent(
    val timestampLabel: String,
    val kind: EventKind,
    val packageOrProcess: String,
    val summary: String,
    val occurrences: Int = 1,
)

enum class EventKind { CRASH, ANR, THERMAL }

data class BatteryStatsSummary(
    val batteryRealtimeMs: Long = 0L,
    val batteryUptimeMs: Long = 0L,
    val screenOffRealtimeMs: Long = 0L,
    val screenOffUptimeMs: Long = 0L,
    val screenOnMs: Long = 0L,
    val screenDozeMs: Long = 0L,
    val deepDozeMs: Long = 0L,
    val totalPartialWakeLockMs: Long = 0L,
    val estimatedCapacityMah: Int = 0,
    val minLearnedCapacityMah: Int = 0,
    val maxLearnedCapacityMah: Int = 0,
    val totalDischargeMah: Int = 0,
    val screenOffDischargeMah: Int = 0,
    val screenDozeDischargeMah: Int = 0,
    val deepDozeDischargeMah: Int = 0,
    val connectivityChanges: Int = 0,
    val subsystems: List<SubsystemDrain> = emptyList(),
    val uidToPackages: Map<Int, List<String>> = emptyMap(),
    val uidEnergyMah: Map<Int, Double> = emptyMap(),
    val uidAggWakeLockMs: Map<Int, Long> = emptyMap(),
    val uidFgServiceMs: Map<Int, Long> = emptyMap(),
    val uidCpuUserMs: Map<Int, Long> = emptyMap(),
    val uidCpuSysMs: Map<Int, Long> = emptyMap(),
    val uidAlarmWakeups: Map<Int, Int> = emptyMap(),
    val cumulativeWakeLocks: List<CumulativeWakeLock> = emptyList(),
    val kernelWakeLocks: List<KernelWakeLock> = emptyList(),
    val jobStats: List<JobBatteryStat> = emptyList(),
    val statsStartMs: Long = 0L,
    val pluggedTimeMs: Long = -1L,
) {
    val screenOffAwakeMs: Long
        get() = (screenOffUptimeMs.coerceAtMost(screenOffRealtimeMs)).coerceAtLeast(0L)

    val deepSleepMs: Long
        get() = (screenOffRealtimeMs - screenOffAwakeMs).coerceAtLeast(0L)

    val deepSleepPctOfScreenOff: Double
        get() = if (screenOffRealtimeMs > 0) (deepSleepMs.toDouble() / screenOffRealtimeMs) * 100.0 else 0.0

    val screenOffAwakePct: Double
        get() = if (screenOffRealtimeMs > 0) (screenOffAwakeMs.toDouble() / screenOffRealtimeMs) * 100.0 else 0.0

    val screenOnDrainMah: Int
        get() = (totalDischargeMah - screenOffDischargeMah).coerceAtLeast(0)

    val batteryHealthPct: Double?
        get() = if (estimatedCapacityMah > 0 && maxLearnedCapacityMah > 0) {
            ((maxLearnedCapacityMah.toDouble() / estimatedCapacityMah) * 100.0).coerceIn(0.0, 105.0)
        } else null
}

enum class QuarantineLevel(val code: Int, val label: String) {
    NONE(0, "None"),
    SOFT_THROTTLE(1, "Soft Throttle"),
    STRICT_QUARANTINE(2, "Strict Quarantine"),
    DEEP_FREEZE(3, "Deep Freeze");

    companion object {
        fun fromCode(code: Int): QuarantineLevel =
            entries.firstOrNull { it.code == code } ?: NONE
    }
}

data class QuarantineRecord(
    val packageName: String,
    val uid: Int,
    val userId: Int,
    val level: QuarantineLevel,
    val appliedAtMs: Long,
    val reason: String,
    val origStandbyBucket: Int,
    val origRunAnyMode: Int,
    val origWakeLockMode: Int,
    val origUserWhitelisted: Boolean,
    val origSuspended: Boolean,
)

enum class GuardrailTier { SAFE, CAUTION, PROTECTED }

data class AppForensicsEntry(
    val packageName: String,
    val appName: String,
    val uid: Int,
    val userId: Int,
    val isSystemApp: Boolean,
    val guardrailTier: GuardrailTier,
    val processes: List<ProcessSnapshot>,
    val totalPssKb: Int,
    val totalPrivateDirtyKb: Int,
    val cpuPct: Double,
    val activeWakeLocks: List<ActiveWakeLock>,
    val cumulativeWakeLockMs: Long,
    val cumulativeWakeLocks: List<CumulativeWakeLock>,
    val energyMah: Double,
    val alarmWakeups: Int,
    val pendingAlarms: Int,
    val alarmStats: AlarmUidStats?,
    val scheduledJobCount: Int,
    val jobRunTimeMs: Long,
    val jobRunCount: Int,
    val fgServiceMs: Long,
    val crashCount: Int,
    val standbyBucket: Int,
    val isUserWhitelisted: Boolean,
    val isSystemWhitelisted: Boolean,
    val isSuspended: Boolean = false,
    val quarantineRecord: QuarantineRecord?,
    val offenderScore: Int,
    val offenderReasons: List<String>,
) {
    val hasActiveWakeLock: Boolean get() = activeWakeLocks.isNotEmpty()
    val hasLongWakeLock: Boolean get() = activeWakeLocks.any { it.isLong || it.durationMs >= 600_000L }
    val isQuarantined: Boolean get() = quarantineRecord != null && quarantineRecord.level != QuarantineLevel.NONE
    val totalRamMb: Double get() = totalPssKb / 1024.0
}

data class ForensicsBaselineSnapshot(
    val id: Long = 0L,
    val label: String,
    val timestampMs: Long,
    val batteryLevelPct: Int,
    val batteryRealtimeMs: Long,
    val screenOffRealtimeMs: Long,
    val screenOffUptimeMs: Long,
    val totalDischargeMah: Int,
    val screenOffDischargeMah: Int,
    val totalPartialWakeLockMs: Long,
    val uidWakeLockMs: Map<String, Long>,
    val uidEnergyMah: Map<String, Double>,
    val uidAlarmWakeups: Map<String, Int>,
    val statsStartMs: Long = 0L,
    val pluggedTimeMs: Long = -1L,
)

data class AppDeltaCulprit(
    val packageName: String,
    val deltaWakeLockMs: Long,
    val deltaEnergyMah: Double,
    val deltaAlarmWakeups: Int,
)

data class DrainSessionDelta(
    val fromLabel: String,
    val toLabel: String,
    val startTimestampMs: Long,
    val endTimestampMs: Long,
    val wallElapsedMs: Long,
    val batteryPctDrop: Int,
    val deltaDischargeMah: Int,
    val deltaScreenOffRealtimeMs: Long,
    val deltaScreenOffAwakeMs: Long,
    val deltaDeepSleepPct: Double,
    val deltaPartialWakeLockMs: Long,
    val topCulprits: List<AppDeltaCulprit>,
)

data class DiagnosticAlert(
    val severity: AlertSeverity,
    val title: String,
    val detail: String,
    val targetPackage: String?,
)

enum class AlertSeverity { INFO, WARNING, CRITICAL }

data class AppDetailPolicyBundle(
    val policy: AppPolicyState?,
    val loading: Boolean = false,
    val actionInFlight: Boolean = false,
    val statusMessage: String? = null,
)
