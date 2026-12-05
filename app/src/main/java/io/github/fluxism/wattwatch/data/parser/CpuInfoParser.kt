package io.github.fluxism.wattwatch.data.parser

import io.github.fluxism.wattwatch.data.model.CpuInfoSnapshot
import io.github.fluxism.wattwatch.data.model.CpuProcessStat

/**
 * Parses `dumpsys cpuinfo` load averages and per-process CPU percentage breakdown.
 */
object CpuInfoParser {

    private val loadRegex = Regex("""Load:\s*([0-9.]+)\s*/\s*([0-9.]+)\s*/\s*([0-9.]+)""")
    private val procRegex = Regex(
        """^\s*([0-9.]+)%\s+(\d+)/([^:]+):\s*([0-9.]+)%\s+user\s*\+\s*([0-9.]+)%\s+kernel"""
    )

    fun parse(raw: String): CpuInfoSnapshot {
        if (raw.isBlank()) return CpuInfoSnapshot()

        var load1 = 0.0
        var load5 = 0.0
        var load15 = 0.0
        var window = ""
        val procs = mutableListOf<CpuProcessStat>()

        for (line in raw.lineSequence()) {
            if (line.startsWith("Load:")) {
                loadRegex.find(line)?.let { m ->
                    load1 = m.groupValues[1].toDoubleOrNull() ?: 0.0
                    load5 = m.groupValues[2].toDoubleOrNull() ?: 0.0
                    load15 = m.groupValues[3].toDoubleOrNull() ?: 0.0
                }
                continue
            }
            if (line.startsWith("CPU usage from")) {
                window = line.trim().removeSuffix(":")
                continue
            }
            // Stop at TOTAL line so we don't duplicate summary entries
            if (line.contains("TOTAL:")) break

            procRegex.find(line)?.let { m ->
                val total = m.groupValues[1].toDoubleOrNull() ?: return@let
                val pid = m.groupValues[2].toIntOrNull() ?: return@let
                val name = m.groupValues[3].trim()
                val user = m.groupValues[4].toDoubleOrNull() ?: 0.0
                val kernel = m.groupValues[5].toDoubleOrNull() ?: 0.0
                procs.add(
                    CpuProcessStat(
                        pid = pid,
                        processName = name,
                        totalPct = total,
                        userPct = user,
                        kernelPct = kernel,
                    )
                )
            }
        }

        return CpuInfoSnapshot(
            load1m = load1,
            load5m = load5,
            load15m = load15,
            windowLabel = window,
            processes = procs.sortedByDescending { it.totalPct },
        )
    }
}
