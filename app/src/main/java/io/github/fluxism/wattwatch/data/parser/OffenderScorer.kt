package io.github.fluxism.wattwatch.data.parser

import io.github.fluxism.wattwatch.data.model.ActiveWakeLock
import io.github.fluxism.wattwatch.data.model.AppDeltaCulprit
import io.github.fluxism.wattwatch.data.model.DrainSessionDelta
import io.github.fluxism.wattwatch.data.model.ForensicsBaselineSnapshot
import io.github.fluxism.wattwatch.data.model.GuardrailTier
import kotlin.math.roundToInt

/**
 * Hardcoded safety guardrails so users can never accidentally quarantine or freeze
 * critical Android system components, Shizuku, or WattWatch itself.
 */
object SystemGuardrails {

    private val protectedExact = setOf(
        "android",
        "com.android.systemui",
        "com.android.phone",
        "com.android.providers.settings",
        "com.android.providers.telephony",
        "com.android.providers.contacts",
        "com.android.providers.media",
        "com.android.providers.media.module",
        "com.android.server.telecom",
        "com.android.keychain",
        "com.android.settings",
        "com.android.shell",
        "com.android.networkstack",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.google.android.packageinstaller",
        "com.android.packageinstaller",
        "moe.shizuku.privileged.api",
        "af.shizuku.plus.api",
        "io.github.fluxism.wattwatch",
    )

    private val dynamicProtected = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    fun registerProtectedPackage(packageName: String) {
        if (packageName.isNotBlank()) {
            dynamicProtected.add(packageName)
        }
    }

    private val protectedPrefixes = listOf(
        "com.android.internal.",
        "com.android.overlay.",
        "android.auto_generated",
    )

    private val cautionExact = setOf(
        "com.google.android.gms",
        "com.google.android.gsf",
        "com.android.vending",
        "com.google.android.apps.nexuslauncher",
        "com.google.android.inputmethod.latin",
        "com.google.android.dialer",
        "com.google.android.apps.messaging",
        "com.whatsapp",
        "org.thoughtcrime.securesms",
        "org.telegram.messenger",
    )

    fun classify(packageName: String, uid: Int, isSystemApp: Boolean): GuardrailTier {
        if (uid < 10_000) return GuardrailTier.PROTECTED
        if (packageName in protectedExact || packageName in dynamicProtected) return GuardrailTier.PROTECTED
        if (protectedPrefixes.any { packageName.startsWith(it) }) return GuardrailTier.PROTECTED
        if (packageName in cautionExact) return GuardrailTier.CAUTION
        if (isSystemApp && (packageName.contains("launcher") || packageName.contains("inputmethod"))) {
            return GuardrailTier.PROTECTED
        }
        if (isSystemApp) return GuardrailTier.CAUTION
        return GuardrailTier.SAFE
    }
}

/**
 * Computes a transparent 0–100 Offender Score and human-readable reason tags.
 */
object OffenderScorer {

    data class ScoreResult(
        val score: Int,
        val reasons: List<String>,
    )

    fun score(
        activeWakeLocks: List<ActiveWakeLock>,
        cumulativeWakeLockMs: Long,
        screenOffRealtimeMs: Long,
        energyMah: Double,
        alarmWakeups: Int,
        cpuPct: Double,
        crashCount: Int,
        totalPssKb: Int,
    ): ScoreResult {
        var points = 0.0
        val reasons = mutableListOf<String>()

        // 1. Live stuck / active wakelocks (highest urgency)
        val longestActive = activeWakeLocks.maxByOrNull { it.durationMs }
        if (longestActive != null) {
            when {
                longestActive.durationMs >= 3_600_000L -> {
                    points += 45.0
                    reasons.add("Stuck wakelock (${formatCompactDuration(longestActive.durationMs)})")
                }
                longestActive.isLong || longestActive.durationMs >= 300_000L -> {
                    points += 30.0
                    reasons.add("Long wakelock (${formatCompactDuration(longestActive.durationMs)})")
                }
                else -> {
                    points += 12.0
                    reasons.add("Active wakelock")
                }
            }
        }

        // 2. Cumulative partial wakelock share of screen-off time
        if (cumulativeWakeLockMs >= 60_000L) {
            val ratio = if (screenOffRealtimeMs > 0) {
                (cumulativeWakeLockMs.toDouble() / screenOffRealtimeMs).coerceIn(0.0, 1.0)
            } else {
                (cumulativeWakeLockMs / 3_600_000.0).coerceIn(0.0, 1.0)
            }
            val wlPts = (ratio * 30.0).coerceAtMost(30.0)
            points += wlPts
            if (cumulativeWakeLockMs >= 600_000L) {
                reasons.add("${formatCompactDuration(cumulativeWakeLockMs)} total wakelock")
            }
        }

        // 3. Energy mAh attribution
        if (energyMah >= 15.0) {
            points += (energyMah / 15.0).coerceAtMost(20.0)
            if (energyMah >= 40.0) {
                reasons.add("${energyMah.roundToInt()} mAh battery draw")
            }
        }

        // 4. Wakeup alarm chatter
        if (alarmWakeups >= 20) {
            points += (alarmWakeups / 12.0).coerceAtMost(15.0)
            if (alarmWakeups >= 40) {
                reasons.add("$alarmWakeups alarm wakeups")
            }
        }

        // 5. Live CPU spike
        if (cpuPct >= 3.0) {
            points += (cpuPct * 1.1).coerceAtMost(18.0)
            if (cpuPct >= 6.0) {
                reasons.add("${"%.1f".format(cpuPct)}% CPU usage")
            }
        }

        // 6. Crash-looping background service
        if (crashCount >= 2) {
            points += (crashCount * 6.0).coerceAtMost(20.0)
            reasons.add("Crash loop (${crashCount}x)")
        } else if (crashCount == 1) {
            points += 4.0
            reasons.add("Recent crash")
        }

        // 7. Heavy RAM footprint (gentle tie-breaker)
        val ramMb = totalPssKb / 1024.0
        if (ramMb >= 350.0) {
            points += ((ramMb - 350.0) / 150.0).coerceAtMost(6.0)
        }

        return ScoreResult(
            score = points.roundToInt().coerceIn(0, 100),
            reasons = reasons.take(3),
        )
    }

    fun formatCompactDuration(ms: Long): String {
        if (ms < 1000L) return "${ms}ms"
        val totalSec = ms / 1000L
        val days = totalSec / 86_400L
        val hours = (totalSec % 86_400L) / 3_600L
        val mins = (totalSec % 3_600L) / 60L
        val secs = totalSec % 60L
        return when {
            days > 0 -> "${days}d ${hours}h"
            hours > 0 -> "${hours}h ${mins}m"
            mins > 0 -> "${mins}m ${secs}s"
            else -> "${secs}s"
        }
    }
}

/**
 * Computes an exact DrainSessionDelta between two persisted ForensicsBaselineSnapshot checkpoints.
 */
object SnapshotDeltaCalculator {

    fun sinceUnplug(
        baseline: ForensicsBaselineSnapshot,
        current: ForensicsBaselineSnapshot,
    ): DrainSessionDelta? {
        // A new stats window or additional time on external power means we missed a boundary.
        // The two realtime counters are independently rounded to milliseconds.
        if (baseline.statsStartMs <= 0 || baseline.statsStartMs != current.statsStartMs ||
            baseline.pluggedTimeMs < 0 || current.pluggedTimeMs < 0 ||
            kotlin.math.abs(current.pluggedTimeMs - baseline.pluggedTimeMs) > 2 ||
            current.timestampMs < baseline.timestampMs || current.batteryRealtimeMs < baseline.batteryRealtimeMs ||
            current.totalDischargeMah < baseline.totalDischargeMah ||
            current.screenOffRealtimeMs < baseline.screenOffRealtimeMs
        ) return null
        return compute(baseline, current, includeAllApps = true)
    }

    fun compute(
        baseline: ForensicsBaselineSnapshot,
        current: ForensicsBaselineSnapshot,
        includeAllApps: Boolean = false,
    ): DrainSessionDelta {
        val wallElapsed = (current.timestampMs - baseline.timestampMs).coerceAtLeast(0L)
        val deltaScreenOffReal = (current.screenOffRealtimeMs - baseline.screenOffRealtimeMs).coerceAtLeast(0L)
        val deltaScreenOffUp = (current.screenOffUptimeMs - baseline.screenOffUptimeMs)
            .coerceIn(0L, deltaScreenOffReal)
        val deltaDeepSleepMs = (deltaScreenOffReal - deltaScreenOffUp).coerceAtLeast(0L)
        val deepSleepPct = if (deltaScreenOffReal > 0L) {
            (deltaDeepSleepMs.toDouble() / deltaScreenOffReal) * 100.0
        } else {
            100.0
        }
        val deltaDischarge = (current.totalDischargeMah - baseline.totalDischargeMah).coerceAtLeast(0)
        val deltaPartialWl = (current.totalPartialWakeLockMs - baseline.totalPartialWakeLockMs).coerceAtLeast(0L)
        val pctDrop = (baseline.batteryLevelPct - current.batteryLevelPct).coerceAtLeast(0)

        val allPkgs = (baseline.uidWakeLockMs.keys + current.uidWakeLockMs.keys +
            baseline.uidEnergyMah.keys + current.uidEnergyMah.keys +
            baseline.uidAlarmWakeups.keys + current.uidAlarmWakeups.keys)

        val culprits = allPkgs.mapNotNull { pkg ->
            val dWl = ((current.uidWakeLockMs[pkg] ?: 0L) - (baseline.uidWakeLockMs[pkg] ?: 0L)).coerceAtLeast(0L)
            val dMah = ((current.uidEnergyMah[pkg] ?: 0.0) - (baseline.uidEnergyMah[pkg] ?: 0.0)).coerceAtLeast(0.0)
            val dAlarms = ((current.uidAlarmWakeups[pkg] ?: 0) - (baseline.uidAlarmWakeups[pkg] ?: 0)).coerceAtLeast(0)
            val active = if (includeAllApps) dWl > 0 || dMah > 0 else dWl >= 1_000L || dMah >= 0.5
            if (active || dAlarms >= 1) {
                AppDeltaCulprit(
                    packageName = pkg,
                    deltaWakeLockMs = dWl,
                    deltaEnergyMah = dMah,
                    deltaAlarmWakeups = dAlarms,
                )
            } else {
                null
            }
        }.sortedByDescending { it.deltaWakeLockMs / 1000.0 + it.deltaEnergyMah * 30.0 + it.deltaAlarmWakeups * 10.0 }

        return DrainSessionDelta(
            fromLabel = baseline.label,
            toLabel = current.label,
            startTimestampMs = baseline.timestampMs,
            endTimestampMs = current.timestampMs,
            wallElapsedMs = wallElapsed,
            batteryPctDrop = pctDrop,
            deltaDischargeMah = deltaDischarge,
            deltaScreenOffRealtimeMs = deltaScreenOffReal,
            deltaScreenOffAwakeMs = deltaScreenOffUp,
            deltaDeepSleepPct = deepSleepPct,
            deltaPartialWakeLockMs = deltaPartialWl,
            topCulprits = if (includeAllApps) culprits else culprits.take(15),
        )
    }
}
