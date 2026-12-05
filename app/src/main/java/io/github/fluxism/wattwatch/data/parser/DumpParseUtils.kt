package io.github.fluxism.wattwatch.data.parser

/**
 * Shared parsing utilities for Android dumpsys duration formats and UID specs.
 */
object DumpParseUtils {

    private val durationRegex = Regex(
        """[+-]?(?:(\d+)d)?(?:(\d+)h)?(?:(\d+)m(?!s))?(?:(\d+)s)?(?:(\d+)ms)?"""
    )

    /**
     * Parses Android durations such as "-1d5h44m31s915ms", "+2m49s574ms", "-79ms", "+1m32s138ms".
     */
    fun parseAndroidDurationMs(raw: String): Long {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return 0L
        val match = durationRegex.find(trimmed) ?: return 0L
        if (match.value.isEmpty()) return 0L
        val days = match.groupValues[1].toLongOrNull() ?: 0L
        val hours = match.groupValues[2].toLongOrNull() ?: 0L
        val mins = match.groupValues[3].toLongOrNull() ?: 0L
        val secs = match.groupValues[4].toLongOrNull() ?: 0L
        val millis = match.groupValues[5].toLongOrNull() ?: 0L
        return (((days * 24 + hours) * 60 + mins) * 60 + secs) * 1000L + millis
    }

    /**
     * Parses Android UID tokens like "1000", "u0a315", "u10a109", "u0s1000" into numeric Linux UID.
     */
    fun parseAndroidUidSpec(spec: String): Int? {
        val trimmed = spec.trim()
        trimmed.toIntOrNull()?.let { return it }
        // u<userId>a<appId> -> userId * 100000 + 10000 + appId
        val appMatch = Regex("""^u(\d+)a(\d+)$""").matchEntire(trimmed)
        if (appMatch != null) {
            val userId = appMatch.groupValues[1].toIntOrNull() ?: return null
            val appId = appMatch.groupValues[2].toIntOrNull() ?: return null
            return userId * 100_000 + 10_000 + appId
        }
        // u<userId>s<systemId> -> userId * 100000 + systemId
        val sysMatch = Regex("""^u(\d+)s(\d+)$""").matchEntire(trimmed)
        if (sysMatch != null) {
            val userId = sysMatch.groupValues[1].toIntOrNull() ?: return null
            val sysId = sysMatch.groupValues[2].toIntOrNull() ?: return null
            return userId * 100_000 + sysId
        }
        // u<userId>i<isolatedId>
        val isoMatch = Regex("""^u(\d+)i(\d+)$""").matchEntire(trimmed)
        if (isoMatch != null) {
            val userId = isoMatch.groupValues[1].toIntOrNull() ?: return null
            val isoId = isoMatch.groupValues[2].toIntOrNull() ?: return null
            return userId * 100_000 + 99_000 + isoId
        }
        return null
    }

    /**
     * Splits a single CSV line handling double-quoted fields containing commas.
     */
    fun splitCsvLine(line: String): List<String> {
        val result = ArrayList<String>(16)
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == '"' -> {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                        current.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                c == ',' && !inQuotes -> {
                    result.add(current.toString())
                    current.setLength(0)
                }
                else -> current.append(c)
            }
            i++
        }
        result.add(current.toString())
        return result
    }
}
