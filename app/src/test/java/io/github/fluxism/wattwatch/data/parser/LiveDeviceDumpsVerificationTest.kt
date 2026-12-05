package io.github.fluxism.wattwatch.data.parser

import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Test
import java.io.File
import kotlin.system.measureTimeMillis

/**
 * Optional end-to-end verification test against real full dumpsys captures
 * when `-Dwattwatch.liveDumpsDir=/path/to/dumps` is supplied.
 */
class LiveDeviceDumpsVerificationTest {

    @Test
    fun verifyParsersAgainstFullRealDeviceDumps() {
        val dirPath = System.getProperty("wattwatch.liveDumpsDir")
            ?: System.getenv("WATTWATCH_LIVE_DUMPS_DIR")
        Assume.assumeTrue("Skipping live dump test (no -Dwattwatch.liveDumpsDir)", !dirPath.isNullOrBlank())
        val dir = File(dirPath!!)
        Assume.assumeTrue("Dump directory does not exist", dir.isDirectory)

        val powerRaw = File(dir, "power.txt").readText()
        val battRaw = File(dir, "batterystats_checkin.txt").readText()
        val alarmRaw = File(dir, "alarm.txt").readText()
        val jobRaw = File(dir, "jobscheduler.txt").readText()
        val cpuRaw = File(dir, "cpuinfo.txt").readText()
        val bucketsRaw = File(dir, "buckets.txt").readText()
        val crashRaw = File(dir, "crash.txt").readText()
        val eventsRaw = File(dir, "events.txt").readText()

        lateinit var power: io.github.fluxism.wattwatch.data.model.PowerServiceState
        lateinit var batt: io.github.fluxism.wattwatch.data.model.BatteryStatsSummary
        lateinit var alarm: AlarmDumpParser.AlarmDumpResult
        lateinit var jobs: List<io.github.fluxism.wattwatch.data.model.ScheduledJobSummary>
        lateinit var cpu: io.github.fluxism.wattwatch.data.model.CpuInfoSnapshot
        lateinit var buckets: Map<String, Int>
        lateinit var events: List<io.github.fluxism.wattwatch.data.model.CrashOrThermalEvent>

        val powerMs = measureTimeMillis { power = PowerDumpParser.parse(powerRaw) }
        val battMs = measureTimeMillis { batt = BatteryStatsCheckinParser.parse(battRaw) }
        val alarmMs = measureTimeMillis { alarm = AlarmDumpParser.parse(alarmRaw) }
        val jobsMs = measureTimeMillis { jobs = JobSchedulerDumpParser.parse(jobRaw) }
        val cpuMs = measureTimeMillis { cpu = CpuInfoParser.parse(cpuRaw) }
        val bucketsMs = measureTimeMillis { buckets = CrashEventParser.parseStandbyBuckets(bucketsRaw) }
        val eventsMs = measureTimeMillis { events = CrashEventParser.parse(crashRaw, eventsRaw) }

        println("=== REAL PIXEL 11 PRO FOLD (ANDROID 17) PARSE BENCHMARK ===")
        println("Power (${powerMs}ms): wakefulness=${power.wakefulness}, activeWLs=${power.activeWakeLocks.size}, suspendBlocker=${power.holdingWakeLockSuspendBlocker}")
        power.activeWakeLocks.forEach {
            println("  WL: '${it.tag}' dur=${OffenderScorer.formatCompactDuration(it.durationMs)} long=${it.isLong} owner=${it.ownerUid} attr=${it.attributedUid} hint=${it.attributedPackageHint}")
        }
        println("BatteryStats (${battMs}ms): real=${OffenderScorer.formatCompactDuration(batt.batteryRealtimeMs)}, scrOff=${OffenderScorer.formatCompactDuration(batt.screenOffRealtimeMs)}, deepSleep=${"%.1f".format(batt.deepSleepPctOfScreenOff)}%, discharge=${batt.totalDischargeMah}mAh, scrOffMah=${batt.screenOffDischargeMah}mAh, estCap=${batt.estimatedCapacityMah}, maxCap=${batt.maxLearnedCapacityMah}")
        println("  subsystems=${batt.subsystems.size} (top3=${batt.subsystems.take(3)}), uidMap=${batt.uidToPackages.size}, uidEnergy=${batt.uidEnergyMah.size}, cumWL=${batt.cumulativeWakeLocks.size}, kwl=${batt.kernelWakeLocks.size}, jobs=${batt.jobStats.size}")
        println("Alarms (${alarmMs}ms): pendingUids=${alarm.pendingPerUid.size}, statApps=${alarm.stats.size}, top3=${alarm.stats.take(3).map { "${it.packageName}:${it.totalWakeups}" }}")
        println("JobScheduler (${jobsMs}ms): appsWithJobs=${jobs.size}, top3=${jobs.take(3).map { "${it.packageName}:${it.jobCount}" }}")
        println("CpuInfo (${cpuMs}ms): load=${cpu.load1m}/${cpu.load5m}/${cpu.load15m}, procs=${cpu.processes.size}, top3=${cpu.processes.take(3).map { "${it.processName}:${it.totalPct}%" }}")
        println("StandbyBuckets (${bucketsMs}ms): count=${buckets.size}")
        println("Events (${eventsMs}ms): count=${events.size}, sample=${events.take(3)}")

        assertTrue("Expected battery realtime > 0", batt.batteryRealtimeMs > 0L)
        assertTrue("Expected subsystems parsed", batt.subsystems.isNotEmpty())
        assertTrue("Expected uid mapping parsed", batt.uidToPackages.size > 50)
        assertTrue("Expected cumulative wakelocks parsed", batt.cumulativeWakeLocks.isNotEmpty())
        assertTrue("Expected kernel wakelocks parsed", batt.kernelWakeLocks.isNotEmpty())
        assertTrue("Expected alarms parsed", alarm.stats.isNotEmpty())
        assertTrue("Expected scheduled jobs parsed", jobs.isNotEmpty())
        assertTrue("Expected cpu procs parsed", cpu.processes.isNotEmpty())
        assertTrue("Expected standby buckets parsed", buckets.size > 50)
        assertTrue("Expected total parse time < 2000ms", (powerMs + battMs + alarmMs + jobsMs + cpuMs + bucketsMs + eventsMs) < 2000L)
    }
}
