package io.github.fluxism.wattwatch.data.parser

/**
 * Streaming parser for `dumpsys package packages` and `dumpsys package <pkg>` output
 * to discover suspended apps across all Android users (primary user, work profile, etc.).
 */
object SuspendedPackagesParser {

    data class SuspendedPackageInfo(
        val packageName: String,
        val uid: Int,
        val userId: Int,
    )

    private val packageLineRegex = Regex("""^\s{2}Package \[([^\]]+)]""")
    private val appIdRegex = Regex("""^\s+(?:appId|userId)=(\d+)\b""")
    private val userStateRegex = Regex("""^\s+User\s+(\d+):\s*(.*)$""")

    /**
     * Parses all currently installed & suspended package entries from a line stream.
     * Consumes the entire sequence so callers streaming from a pipe never trigger broken-pipe writes.
     */
    fun parseSuspendedPackages(lines: Sequence<String>): List<SuspendedPackageInfo> {
        val result = ArrayList<SuspendedPackageInfo>()
        var sawPackagesHeader = false
        var inPackagesSection = false
        var currentPkg: String? = null
        var currentAppId = -1

        for (line in lines) {
            if (line == "Packages:") {
                sawPackagesHeader = true
                inPackagesSection = true
                currentPkg = null
                currentAppId = -1
                continue
            }

            if (line.isNotEmpty() && !line[0].isWhitespace()) {
                if (inPackagesSection) {
                    inPackagesSection = false
                    currentPkg = null
                    currentAppId = -1
                }
                continue
            }

            if (!inPackagesSection && sawPackagesHeader) {
                continue
            }

            val pkgMatch = packageLineRegex.find(line)
            if (pkgMatch != null) {
                inPackagesSection = true
                currentPkg = pkgMatch.groupValues[1].trim()
                currentAppId = -1
                continue
            }

            val pkg = currentPkg ?: continue

            if (currentAppId < 0) {
                val idMatch = appIdRegex.find(line)
                if (idMatch != null) {
                    currentAppId = idMatch.groupValues[1].toIntOrNull() ?: -1
                    continue
                }
            }

            val userMatch = userStateRegex.find(line)
            if (userMatch != null) {
                val userId = userMatch.groupValues[1].toIntOrNull() ?: continue
                val attrs = userMatch.groupValues[2]
                val isSuspended = attrs.contains("suspended=true")
                val isUninstalled = attrs.contains("installed=false")
                if (isSuspended && !isUninstalled) {
                    val uid = if (currentAppId >= 0) userId * 100_000 + currentAppId else -1
                    result.add(
                        SuspendedPackageInfo(
                            packageName = pkg,
                            uid = uid,
                            userId = userId,
                        )
                    )
                }
            }
        }

        return result
    }

    fun isPackageSuspendedInDump(dumpText: String, packageName: String, userId: Int): Boolean {
        if (dumpText.isBlank()) return false
        return parseSuspendedPackages(dumpText.lineSequence()).any {
            it.packageName == packageName && it.userId == userId
        }
    }

    fun encodeEntry(info: SuspendedPackageInfo): String =
        "${info.packageName}|${info.uid}|${info.userId}"

    fun decodeEntry(raw: String): SuspendedPackageInfo? {
        val parts = raw.split('|')
        if (parts.size < 3) return null
        val pkg = parts[0].trim()
        val uid = parts[1].toIntOrNull() ?: return null
        val userId = parts[2].toIntOrNull() ?: return null
        if (pkg.isBlank()) return null
        return SuspendedPackageInfo(packageName = pkg, uid = uid, userId = userId)
    }
}
