package io.github.fluxism.wattwatch.data.parser

import io.github.fluxism.wattwatch.data.model.AlarmTagStat
import io.github.fluxism.wattwatch.data.model.AlarmUidStats

/**
 * Parses `dumpsys alarm` for pending alarm counts per UID and cumulative Alarm Stats wakeups.
 */
object AlarmDumpParser {

    private val pendingEntryRegex = Regex("""([a-zA-Z0-9]+):(\d+)""")
    private val statHeaderRegex = Regex(
        """^\s*([a-zA-Z0-9]+):([^\s]+)\s+\+([0-9dhms]+)\s+running,\s+(\d+)\s+wakeups:"""
    )
    private val statSubRegex = Regex(
        """^\s*\+([0-9dhms]+)\s+(\d+)\s+wakes\s+(\d+)\s+alarms"""
    )

    data class AlarmDumpResult(
        val pendingPerUid: Map<Int, Int>,
        val stats: List<AlarmUidStats>,
    )

    fun parse(raw: String): AlarmDumpResult {
        if (raw.isBlank()) return AlarmDumpResult(emptyMap(), emptyList())

        val pendingPerUid = HashMap<Int, Int>()
        val stats = mutableListOf<AlarmUidStats>()

        var inAlarmStats = false
        var curUid = -1
        var curPkg = ""
        var curRunningMs = 0L
        var curWakeups = 0
        var curTags = mutableListOf<AlarmTagStat>()

        var pendingTagRunningMs = 0L
        var pendingTagWakes = 0
        var pendingTagAlarms = 0
        var expectingTagLine = false

        fun flushCurrent() {
            if (curUid >= 0 && curPkg.isNotBlank()) {
                stats.add(
                    AlarmUidStats(
                        uid = curUid,
                        packageName = curPkg,
                        totalRunningMs = curRunningMs,
                        totalWakeups = curWakeups,
                        pendingCount = pendingPerUid[curUid] ?: 0,
                        topAlarmTags = curTags.sortedByDescending { it.wakeups * 1000L + it.runningMs }.take(8),
                    )
                )
            }
            curUid = -1
            curPkg = ""
            curRunningMs = 0L
            curWakeups = 0
            curTags = mutableListOf()
            expectingTagLine = false
        }

        for (line in raw.lineSequence()) {
            val trimmed = line.trim()

            if (trimmed.startsWith("Pending alarms per uid:")) {
                val bracket = trimmed.substringAfter('[', "").substringBefore(']', "")
                pendingEntryRegex.findAll(bracket).forEach { m ->
                    val uid = DumpParseUtils.parseAndroidUidSpec(m.groupValues[1]) ?: return@forEach
                    val count = m.groupValues[2].toIntOrNull() ?: return@forEach
                    pendingPerUid[uid] = count
                }
                continue
            }

            if (trimmed == "Alarm Stats:") {
                inAlarmStats = true
                continue
            }

            if (!inAlarmStats) continue

            if (expectingTagLine) {
                if (trimmed.isNotEmpty()) {
                    curTags.add(
                        AlarmTagStat(
                            tag = trimmed,
                            wakeups = pendingTagWakes,
                            totalAlarms = pendingTagAlarms,
                            runningMs = pendingTagRunningMs,
                        )
                    )
                }
                expectingTagLine = false
                continue
            }

            val header = statHeaderRegex.find(line)
            if (header != null) {
                flushCurrent()
                curUid = DumpParseUtils.parseAndroidUidSpec(header.groupValues[1]) ?: -1
                curPkg = header.groupValues[2]
                curRunningMs = DumpParseUtils.parseAndroidDurationMs(header.groupValues[3])
                curWakeups = header.groupValues[4].toIntOrNull() ?: 0
                continue
            }

            val sub = statSubRegex.find(line)
            if (sub != null && curUid >= 0) {
                pendingTagRunningMs = DumpParseUtils.parseAndroidDurationMs(sub.groupValues[1])
                pendingTagWakes = sub.groupValues[2].toIntOrNull() ?: 0
                pendingTagAlarms = sub.groupValues[3].toIntOrNull() ?: 0
                expectingTagLine = true
            }
        }
        flushCurrent()

        return AlarmDumpResult(
            pendingPerUid = pendingPerUid,
            stats = stats.sortedByDescending { it.totalWakeups },
        )
    }
}
