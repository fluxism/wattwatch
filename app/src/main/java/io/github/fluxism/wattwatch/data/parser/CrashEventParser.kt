package io.github.fluxism.wattwatch.data.parser

import io.github.fluxism.wattwatch.data.model.CrashOrThermalEvent
import io.github.fluxism.wattwatch.data.model.EventKind

/**
 * Parses `logcat -b crash` and `logcat -b events` to spot silent background crash loops,
 * ANRs, and skin thermal throttling transitions.
 */
object CrashEventParser {

    private val threadtimePrefix = Regex("""^(\d{2}-\d{2}\s+\d{2}:\d{2}:\d{2})\.\d+\s+\d+\s+\d+\s+[A-Z]\s+([^:]+):\s*(.*)$""")
    private val javaProcessRegex = Regex("""Process:\s*([^,\s]+),\s*PID:\s*(\d+)""")
    private val nativeSignalRegex = Regex("""Fatal signal\s+\d+\s+\(([^)]+)\).*in tid\s+\d+\s+\(([^)]+)\)""")
    private val amCrashRegex = Regex("""\[\d+,\d+,([^,\]]+),""")
    private val thermalRegex = Regex("""\[([^,\]]+),(\d+),([0-9.]+),""")

    fun parse(crashLog: String, eventsLog: String): List<CrashOrThermalEvent> {
        val rawEvents = mutableListOf<CrashOrThermalEvent>()

        // 1. Parse crash buffer (Java exceptions + native tombstones)
        for (line in crashLog.lineSequence()) {
            val m = threadtimePrefix.find(line) ?: continue
            val ts = m.groupValues[1]
            val tag = m.groupValues[2].trim()
            val msg = m.groupValues[3]

            if (tag == "AndroidRuntime" && msg.contains("Process:")) {
                val proc = javaProcessRegex.find(msg)?.groupValues?.get(1) ?: continue
                rawEvents.add(
                    CrashOrThermalEvent(
                        timestampLabel = ts,
                        kind = EventKind.CRASH,
                        packageOrProcess = proc.substringBefore(':'),
                        summary = "Fatal Java exception in $proc",
                    )
                )
            } else if (tag == "libc" && msg.contains("Fatal signal")) {
                val sigMatch = nativeSignalRegex.find(msg)
                val sig = sigMatch?.groupValues?.get(1) ?: "SIGNAL"
                val proc = sigMatch?.groupValues?.get(2) ?: "native"
                rawEvents.add(
                    CrashOrThermalEvent(
                        timestampLabel = ts,
                        kind = EventKind.CRASH,
                        packageOrProcess = proc,
                        summary = "Native crash ($sig) in $proc",
                    )
                )
            }
        }

        // 2. Parse events buffer (am_crash, am_anr, thermal_changed)
        for (line in eventsLog.lineSequence()) {
            val m = threadtimePrefix.find(line) ?: continue
            val ts = m.groupValues[1]
            val tag = m.groupValues[2].trim()
            val msg = m.groupValues[3]

            when (tag) {
                "am_crash" -> {
                    val proc = amCrashRegex.find(msg)?.groupValues?.get(1) ?: continue
                    rawEvents.add(
                        CrashOrThermalEvent(
                            timestampLabel = ts,
                            kind = EventKind.CRASH,
                            packageOrProcess = proc.substringBefore(':'),
                            summary = "App process crashed ($proc)",
                        )
                    )
                }
                "am_anr" -> {
                    val proc = amCrashRegex.find(msg)?.groupValues?.get(1) ?: continue
                    rawEvents.add(
                        CrashOrThermalEvent(
                            timestampLabel = ts,
                            kind = EventKind.ANR,
                            packageOrProcess = proc.substringBefore(':'),
                            summary = "Application Not Responding ($proc)",
                        )
                    )
                }
                "thermal_changed" -> {
                    val tm = thermalRegex.find(msg) ?: continue
                    val sensor = tm.groupValues[1]
                    val tempC = tm.groupValues[3].toDoubleOrNull() ?: continue
                    if (tempC >= 37.5) {
                        rawEvents.add(
                            CrashOrThermalEvent(
                                timestampLabel = ts,
                                kind = EventKind.THERMAL,
                                packageOrProcess = sensor,
                                summary = "Thermal sensor $sensor reached ${"%.1f".format(tempC)}°C",
                            )
                        )
                    }
                }
            }
        }

        // Group repeated events for the same (kind, packageOrProcess) to surface crash loops cleanly
        val grouped = LinkedHashMap<Pair<EventKind, String>, CrashOrThermalEvent>()
        for (ev in rawEvents) {
            val key = ev.kind to ev.packageOrProcess
            val prev = grouped[key]
            if (prev == null) {
                grouped[key] = ev
            } else {
                grouped[key] = prev.copy(
                    timestampLabel = ev.timestampLabel,
                    occurrences = prev.occurrences + 1,
                )
            }
        }

        return grouped.values.sortedWith(
            compareByDescending<CrashOrThermalEvent> { it.kind == EventKind.CRASH && it.occurrences >= 2 }
                .thenByDescending { it.occurrences }
        )
    }

    fun parseStandbyBuckets(raw: String): Map<String, Int> {
        val result = HashMap<String, Int>()
        for (line in raw.lineSequence()) {
            val colon = line.indexOf(':')
            if (colon <= 0) continue
            val pkg = line.substring(0, colon).trim()
            val bucket = line.substring(colon + 1).trim().toIntOrNull() ?: continue
            result[pkg] = bucket
        }
        return result
    }
}
