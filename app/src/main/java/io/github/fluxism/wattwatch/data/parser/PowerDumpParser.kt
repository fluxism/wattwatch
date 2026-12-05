package io.github.fluxism.wattwatch.data.parser

import io.github.fluxism.wattwatch.data.model.ActiveWakeLock
import io.github.fluxism.wattwatch.data.model.PowerServiceState

/**
 * Parses `dumpsys power` output for wakefulness, Doze status, suspend blockers,
 * and currently held wakelocks—including WorkSource / WorkChain blame attribution.
 */
object PowerDumpParser {

    private val wakeLockRegex = Regex(
        """^\s*([A-Z0-9_]+_WAKE_LOCK|DOZE_WAKE_LOCK|DRAW_WAKE_LOCK|PROXIMITY_SCREEN_OFF_WAKE_LOCK)\s+'([^']*)'\s+ACQ=([+-]?[0-9dhms]+)(.*)$"""
    )
    private val uidRegex = Regex("""uid=(\d+)""")
    private val pidRegex = Regex("""pid=(\d+)""")
    private val workChainUidRegex = Regex("""WorkChain\{\((\d+)(?:,\s*([^)]+))?\)""")
    private val workSourceSimpleRegex = Regex("""WorkSource\{(\d+)(?:\s+([a-zA-Z0-9._]+))?""")
    private val jobPkgHintRegex = Regex("""(?:@|\b)([a-zA-Z][a-zA-Z0-9_]*(?:\.[a-zA-Z0-9_]+)+)/""")

    fun parse(raw: String): PowerServiceState {
        if (raw.isBlank()) return PowerServiceState()

        var wakefulness = "Unknown"
        var isPowered = false
        var isLightDoze = false
        var isDeepDoze = false
        var holdingWakeBlocker = false
        var holdingDisplayBlocker = false
        val activeWakeLocks = mutableListOf<ActiveWakeLock>()

        var inWakeLocksSection = false

        for (line in raw.lineSequence()) {
            val trimmed = line.trim()

            if (trimmed.startsWith("mWakefulness=") && !trimmed.substringAfter('=').all { it.isDigit() }) {
                wakefulness = trimmed.substringAfter('=')
            } else if (trimmed.startsWith("mIsPowered=")) {
                isPowered = trimmed.substringAfter('=') == "true"
            } else if (trimmed.startsWith("mLightDeviceIdleMode=")) {
                isLightDoze = trimmed.substringAfter('=') == "true"
            } else if (trimmed.startsWith("mDeviceIdleMode=")) {
                isDeepDoze = trimmed.substringAfter('=') == "true"
            } else if (trimmed.startsWith("mHoldingWakeLockSuspendBlocker=")) {
                holdingWakeBlocker = trimmed.substringAfter('=') == "true"
            } else if (trimmed.startsWith("mHoldingDisplaySuspendBlocker=")) {
                holdingDisplayBlocker = trimmed.substringAfter('=') == "true"
            }

            if (trimmed.startsWith("Wake Locks:")) {
                inWakeLocksSection = true
                continue
            }
            if (inWakeLocksSection) {
                if (trimmed.isEmpty() || trimmed.startsWith("Suspend Blockers:") || trimmed.startsWith("Display Power:")) {
                    inWakeLocksSection = false
                    continue
                }
                parseWakeLockLine(line)?.let { activeWakeLocks.add(it) }
            }
        }

        return PowerServiceState(
            wakefulness = wakefulness,
            isPowered = isPowered,
            isLightDoze = isLightDoze,
            isDeepDoze = isDeepDoze,
            holdingWakeLockSuspendBlocker = holdingWakeBlocker,
            holdingDisplaySuspendBlocker = holdingDisplayBlocker,
            activeWakeLocks = activeWakeLocks.sortedByDescending { it.durationMs },
        )
    }

    internal fun parseWakeLockLine(line: String): ActiveWakeLock? {
        val m = wakeLockRegex.matchEntire(line) ?: return null
        val type = m.groupValues[1]
        val tag = m.groupValues[2]
        val acqToken = m.groupValues[3]
        val rest = m.groupValues[4]

        val durationMs = DumpParseUtils.parseAndroidDurationMs(acqToken)
        val isLong = rest.contains(" LONG ") || rest.trimStart().startsWith("LONG")
        val ownerUid = uidRegex.find(rest)?.groupValues?.get(1)?.toIntOrNull() ?: -1
        val pid = pidRegex.find(rest)?.groupValues?.get(1)?.toIntOrNull() ?: -1

        // Resolve true blame UID from WorkSource / WorkChain when system_server (1000) proxies a wakelock
        var attributedUid = ownerUid
        var pkgHint: String? = null

        val chainMatch = workChainUidRegex.find(rest)
        if (chainMatch != null) {
            chainMatch.groupValues[1].toIntOrNull()?.let { attributedUid = it }
            chainMatch.groupValues[2].takeIf { it.contains('.') }?.let { pkgHint = it }
        } else {
            val wsMatch = workSourceSimpleRegex.find(rest)
            if (wsMatch != null) {
                wsMatch.groupValues[1].toIntOrNull()?.let { attributedUid = it }
                wsMatch.groupValues[2].takeIf { it.isNotBlank() }?.let { pkgHint = it }
            }
        }

        if (pkgHint == null) {
            jobPkgHintRegex.find(tag)?.groupValues?.get(1)?.let { pkgHint = it }
        }

        return ActiveWakeLock(
            type = type,
            tag = tag,
            durationMs = durationMs,
            isLong = isLong,
            ownerUid = ownerUid,
            attributedUid = attributedUid,
            attributedPackageHint = pkgHint,
            pid = pid,
        )
    }
}
