package io.github.fluxism.wattwatch.data.parser

import io.github.fluxism.wattwatch.data.model.BatteryStatsSummary
import io.github.fluxism.wattwatch.data.model.CumulativeWakeLock
import io.github.fluxism.wattwatch.data.model.JobBatteryStat
import io.github.fluxism.wattwatch.data.model.KernelWakeLock
import io.github.fluxism.wattwatch.data.model.SubsystemDrain

/**
 * Parses `dumpsys batterystats -c` CSV output (stable across Android 10–17).
 *
 * Extracts:
 *  - `uid`: UID -> package list
 *  - `bt`: Battery realtime/uptime, screen-off realtime/uptime, capacity, screen doze
 *  - `dc`: Discharge mAh breakdown (total, screen-off, screen-doze, deep-doze)
 *  - `m`: Screen-on time, total partial wakelock time, deep idle time, connectivity changes
 *  - `pwi`: Subsystem mAh & per-UID mAh
 *  - `wl` / `awl`: Per-UID wakelocks
 *  - `kwl`: Kernel wakelocks (works without root!)
 *  - `jb`: JobScheduler execution durations & counts
 *  - `cpu`: Per-UID user/system CPU ms
 *  - `fgs`: Foreground service time
 *  - `apk`: Alarm wakeups per UID
 */
object BatteryStatsCheckinParser {

    private val subsystemLabels = mapOf(
        "scrn" to "Display",
        "cpu" to "CPU",
        "cell" to "Cellular Radio",
        "wifi" to "Wi-Fi",
        "audio" to "Audio",
        "camera" to "Camera",
        "gnss" to "GPS / GNSS",
        "ambi" to "Ambient Display",
        "phone" to "Phone Calls",
        "blue" to "Bluetooth",
        "video" to "Video Codec",
        "sensors" to "Sensors",
        "flashlight" to "Flashlight",
        "memory" to "Memory",
        "idle" to "Device Idle",
    )

    fun parse(raw: String): BatteryStatsSummary {
        if (raw.isBlank()) return BatteryStatsSummary()

        var batteryRealtimeMs = 0L
        var statsStartMs = 0L
        var pluggedTimeMs = -1L
        var batteryUptimeMs = 0L
        var screenOffRealtimeMs = 0L
        var screenOffUptimeMs = 0L
        var screenOnMs = 0L
        var screenDozeMs = 0L
        var deepDozeMs = 0L
        var totalPartialWakeLockMs = 0L
        var estimatedCapacityMah = 0
        var minLearnedCapacityMah = 0
        var maxLearnedCapacityMah = 0
        var totalDischargeMah = 0
        var screenOffDischargeMah = 0
        var screenDozeDischargeMah = 0
        var deepDozeDischargeMah = 0
        var connectivityChanges = 0

        val uidToPackages = HashMap<Int, LinkedHashSet<String>>()
        val subsystemMap = LinkedHashMap<String, Double>()
        val uidEnergyMah = HashMap<Int, Double>()
        val uidAggWakeLockMs = HashMap<Int, Long>()
        val uidFgServiceMs = HashMap<Int, Long>()
        val uidCpuUserMs = HashMap<Int, Long>()
        val uidCpuSysMs = HashMap<Int, Long>()
        val uidAlarmWakeups = HashMap<Int, Int>()
        val wakeLocks = ArrayList<CumulativeWakeLock>()
        val kernelWakeLocks = ArrayList<KernelWakeLock>()
        val jobStats = ArrayList<JobBatteryStat>()

        for (line in raw.lineSequence()) {
            if (line.isEmpty()) continue
            val cols = DumpParseUtils.splitCsvLine(line)
            if (cols.size < 5) continue

            val uid = cols[1].toIntOrNull() ?: continue
            val aggregation = cols[2]
            val tag = cols[3]

            // UID -> package mapping lives in "i" (info) rows
            if (aggregation == "i" && tag == "uid" && cols.size >= 6) {
                val mappedUid = cols[4].toIntOrNull() ?: continue
                val pkg = cols[5]
                if (pkg.isNotBlank()) {
                    uidToPackages.getOrPut(mappedUid) { LinkedHashSet() }.add(pkg)
                }
                continue
            }

            // The "l" reporting period may span multiple unplug events.
            if (aggregation != "l") continue

            when (tag) {
                "bt" -> {
                    // 9,0,l,bt,startCount,battReal,battUp,totalReal,totalUp,startClock,
                    //   battScreenOffReal,battScreenOffUp,estCapMah,minLearnedUah,maxLearnedUah,screenDozeMs
                    batteryRealtimeMs = cols.getOrNull(5)?.toLongOrNull() ?: continue
                    val totalRealtimeMs = cols.getOrNull(7)?.toLongOrNull() ?: continue
                    statsStartMs = cols.getOrNull(9)?.toLongOrNull() ?: 0L
                    pluggedTimeMs = totalRealtimeMs - batteryRealtimeMs
                    batteryUptimeMs = cols.getOrNull(6)?.toLongOrNull() ?: batteryUptimeMs
                    screenOffRealtimeMs = cols.getOrNull(10)?.toLongOrNull() ?: screenOffRealtimeMs
                    screenOffUptimeMs = cols.getOrNull(11)?.toLongOrNull() ?: screenOffUptimeMs
                    estimatedCapacityMah = cols.getOrNull(12)?.toIntOrNull() ?: estimatedCapacityMah
                    val minUah = cols.getOrNull(13)?.toLongOrNull() ?: 0L
                    val maxUah = cols.getOrNull(14)?.toLongOrNull() ?: 0L
                    if (minUah > 0) minLearnedCapacityMah = (minUah / 1000L).toInt()
                    if (maxUah > 0) maxLearnedCapacityMah = (maxUah / 1000L).toInt()
                    screenDozeMs = cols.getOrNull(15)?.toLongOrNull() ?: screenDozeMs
                }

                "dc" -> {
                    // 9,0,l,dc,low,high,scrOnStep,scrOffStep,totalMah,scrOffMah,scrDozePct,scrDozeMah,lightDozeMah,deepDozeMah
                    totalDischargeMah = cols.getOrNull(8)?.toIntOrNull() ?: totalDischargeMah
                    screenOffDischargeMah = cols.getOrNull(9)?.toIntOrNull() ?: screenOffDischargeMah
                    screenDozeDischargeMah = cols.getOrNull(11)?.toIntOrNull() ?: screenDozeDischargeMah
                    deepDozeDischargeMah = cols.getOrNull(13)?.toIntOrNull() ?: deepDozeDischargeMah
                }

                "m" -> {
                    // 9,0,l,m,screenOnMs,phoneOnMs,fullWlMs,partialWlMs,...,connChanges,deepIdleMs,...
                    screenOnMs = cols.getOrNull(4)?.toLongOrNull() ?: screenOnMs
                    totalPartialWakeLockMs = cols.getOrNull(7)?.toLongOrNull() ?: totalPartialWakeLockMs
                    connectivityChanges = cols.getOrNull(12)?.toIntOrNull() ?: connectivityChanges
                    deepDozeMs = cols.getOrNull(13)?.toLongOrNull() ?: deepDozeMs
                }

                "pwi" -> {
                    val component = cols.getOrNull(4) ?: continue
                    val mah = cols.getOrNull(5)?.toDoubleOrNull() ?: continue
                    if (mah <= 0.0) continue
                    if (component == "uid") {
                        if (uid >= 0) {
                            uidEnergyMah[uid] = (uidEnergyMah[uid] ?: 0.0) + mah
                        }
                    } else if (component != "???") {
                        subsystemMap[component] = (subsystemMap[component] ?: 0.0) + mah
                    }
                }

                "awl" -> {
                    // Aggregated partial wakelock ms per UID
                    val totalMs = cols.getOrNull(4)?.toLongOrNull() ?: 0L
                    if (totalMs > 0L) {
                        uidAggWakeLockMs[uid] = totalMs
                    }
                }

                "wl" -> {
                    parseWakeLockRow(uid, cols)?.let { wl ->
                        if (wl.partialMs > 0L || wl.fullMs > 0L || wl.currentMs > 0L) {
                            wakeLocks.add(wl)
                        }
                    }
                }

                "kwl" -> {
                    val name = cols.getOrNull(4).orEmpty()
                    val totalMs = cols.getOrNull(5)?.toLongOrNull() ?: 0L
                    val count = cols.getOrNull(6)?.toIntOrNull() ?: 0
                    if (name.isNotBlank() && totalMs > 0L) {
                        kernelWakeLocks.add(KernelWakeLock(name = name, totalMs = totalMs, count = count))
                    }
                }

                "jb" -> {
                    val jobName = cols.getOrNull(4).orEmpty()
                    val totalMs = cols.getOrNull(5)?.toLongOrNull() ?: 0L
                    val count = cols.getOrNull(6)?.toIntOrNull() ?: 0
                    val bgMs = cols.getOrNull(7)?.toLongOrNull() ?: 0L
                    if (jobName.isNotBlank() && (totalMs > 0L || count > 0)) {
                        jobStats.add(
                            JobBatteryStat(
                                uid = uid,
                                jobName = jobName,
                                totalMs = totalMs,
                                count = count,
                                backgroundMs = bgMs,
                            )
                        )
                    }
                }

                "cpu" -> {
                    val userMs = cols.getOrNull(4)?.toLongOrNull() ?: 0L
                    val sysMs = cols.getOrNull(5)?.toLongOrNull() ?: 0L
                    uidCpuUserMs[uid] = userMs
                    uidCpuSysMs[uid] = sysMs
                }

                "fgs" -> {
                    val fgMs = cols.getOrNull(4)?.toLongOrNull() ?: 0L
                    if (fgMs > 0L) uidFgServiceMs[uid] = fgMs
                }

                "apk" -> {
                    // 9,<uid>,l,apk,<wakeups>,<pkgName>,<serviceName>,<startTimeMs>,<starts>,<launches>
                    val wakeups = cols.getOrNull(4)?.toIntOrNull() ?: 0
                    val pkg = cols.getOrNull(5).orEmpty()
                    if (pkg.isNotBlank()) {
                        uidToPackages.getOrPut(uid) { LinkedHashSet() }.add(pkg)
                    }
                    // Each service row for the same package repeats the package's wakeup count, so keep max per UID+pkg
                    if (wakeups > 0) {
                        uidAlarmWakeups[uid] = maxOf(uidAlarmWakeups[uid] ?: 0, wakeups)
                    }
                }
            }
        }

        // Fallback: if screenOnMs wasn't populated from `m`, derive from battRealtime - screenOffRealtime
        if (screenOnMs == 0L && batteryRealtimeMs > screenOffRealtimeMs) {
            screenOnMs = batteryRealtimeMs - screenOffRealtimeMs
        }

        val subsystems = subsystemMap.entries
            .map { (k, v) ->
                SubsystemDrain(
                    key = k,
                    label = subsystemLabels[k] ?: k.replaceFirstChar { it.uppercase() },
                    mah = v,
                )
            }
            .sortedByDescending { it.mah }

        return BatteryStatsSummary(
            statsStartMs = statsStartMs,
            pluggedTimeMs = pluggedTimeMs,
            batteryRealtimeMs = batteryRealtimeMs,
            batteryUptimeMs = batteryUptimeMs,
            screenOffRealtimeMs = screenOffRealtimeMs,
            screenOffUptimeMs = screenOffUptimeMs,
            screenOnMs = screenOnMs,
            screenDozeMs = screenDozeMs,
            deepDozeMs = deepDozeMs,
            totalPartialWakeLockMs = totalPartialWakeLockMs,
            estimatedCapacityMah = estimatedCapacityMah,
            minLearnedCapacityMah = minLearnedCapacityMah,
            maxLearnedCapacityMah = maxLearnedCapacityMah,
            totalDischargeMah = totalDischargeMah,
            screenOffDischargeMah = screenOffDischargeMah,
            screenDozeDischargeMah = screenDozeDischargeMah,
            deepDozeDischargeMah = deepDozeDischargeMah,
            connectivityChanges = connectivityChanges,
            subsystems = subsystems,
            uidToPackages = uidToPackages.mapValues { it.value.toList() },
            uidEnergyMah = uidEnergyMah,
            uidAggWakeLockMs = uidAggWakeLockMs,
            uidFgServiceMs = uidFgServiceMs,
            uidCpuUserMs = uidCpuUserMs,
            uidCpuSysMs = uidCpuSysMs,
            uidAlarmWakeups = uidAlarmWakeups,
            cumulativeWakeLocks = wakeLocks.sortedByDescending { maxOf(it.partialMs, it.currentMs, it.fullMs) },
            kernelWakeLocks = kernelWakeLocks.sortedByDescending { it.totalMs },
            jobStats = jobStats.sortedByDescending { it.totalMs },
        )
    }

    private fun parseWakeLockRow(uid: Int, cols: List<String>): CumulativeWakeLock? {
        val tag = cols.getOrNull(4) ?: return null

        var fullMs = 0L
        var fullCount = 0
        var partialMs = 0L
        var partialCount = 0
        var currentMs = 0L

        // Dynamically locate 'f' and 'p' marker tokens so variations across API levels never misalign
        for (i in 6 until cols.size) {
            when (cols[i]) {
                "f" -> {
                    val beforeMs = cols.getOrNull(i - 1)?.toLongOrNull() ?: 0L
                    fullCount = cols.getOrNull(i + 1)?.toIntOrNull() ?: 0
                    val totalDur = cols.getOrNull(i + 4)?.toLongOrNull() ?: 0L
                    fullMs = maxOf(beforeMs, totalDur)
                }
                "p" -> {
                    val beforeMs = cols.getOrNull(i - 1)?.toLongOrNull() ?: 0L
                    partialCount = cols.getOrNull(i + 1)?.toIntOrNull() ?: 0
                    val cur = cols.getOrNull(i + 2)?.toLongOrNull() ?: 0L
                    val maxDur = cols.getOrNull(i + 3)?.toLongOrNull() ?: 0L
                    val totalDur = cols.getOrNull(i + 4)?.toLongOrNull() ?: 0L
                    currentMs = cur
                    partialMs = maxOf(beforeMs, totalDur, maxDur, cur)
                }
            }
        }

        return CumulativeWakeLock(
            uid = uid,
            tag = tag,
            partialMs = partialMs,
            partialCount = partialCount,
            fullMs = fullMs,
            fullCount = fullCount,
            currentMs = currentMs,
        )
    }
}
