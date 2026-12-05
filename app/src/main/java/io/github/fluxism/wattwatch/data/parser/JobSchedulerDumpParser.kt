package io.github.fluxism.wattwatch.data.parser

import io.github.fluxism.wattwatch.data.model.ScheduledJobSummary

/**
 * Parses `dumpsys jobscheduler` for registered & active jobs per package/UID.
 */
object JobSchedulerDumpParser {

    // Example: JOB #u0a159/10: 74538d0 com.google.android.carrier/.PhenotypeCommitterService
    private val jobLineRegex = Regex(
        """^\s*JOB\s+#([a-zA-Z0-9]+)/-?\d+:\s+[0-9a-fA-F]+\s+([a-zA-Z0-9._]+)/([^\s]+)"""
    )

    fun parse(raw: String): List<ScheduledJobSummary> {
        if (raw.isBlank()) return emptyList()

        val counts = LinkedHashMap<Pair<Int, String>, MutableSet<String>>()
        val totalJobCount = HashMap<Pair<Int, String>, Int>()

        for (line in raw.lineSequence()) {
            if (!line.contains("JOB #")) continue
            val m = jobLineRegex.find(line) ?: continue
            val uid = DumpParseUtils.parseAndroidUidSpec(m.groupValues[1]) ?: continue
            val pkg = m.groupValues[2]
            val svc = m.groupValues[3]
            val key = uid to pkg
            totalJobCount[key] = (totalJobCount[key] ?: 0) + 1
            counts.getOrPut(key) { LinkedHashSet() }.add(svc)
        }

        return totalJobCount.entries
            .map { (key, count) ->
                ScheduledJobSummary(
                    uid = key.first,
                    packageName = key.second,
                    jobCount = count,
                    sampleServices = counts[key]?.take(6)?.toList() ?: emptyList(),
                )
            }
            .sortedByDescending { it.jobCount }
    }
}
