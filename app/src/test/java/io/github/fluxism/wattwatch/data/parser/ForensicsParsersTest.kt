package io.github.fluxism.wattwatch.data.parser

import io.github.fluxism.wattwatch.data.model.EventKind
import io.github.fluxism.wattwatch.data.model.ForensicsBaselineSnapshot
import io.github.fluxism.wattwatch.data.model.GuardrailTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ForensicsParsersTest {

    @Test
    fun parseAndroidDurationMs_handlesAllUnits() {
        val ms = DumpParseUtils.parseAndroidDurationMs("-1d5h44m31s915ms")
        val expected = (((1L * 24 + 5) * 60 + 44) * 60 + 31) * 1000L + 915L
        assertEquals(expected, ms)
        assertEquals(169_574L, DumpParseUtils.parseAndroidDurationMs("-2m49s574ms"))
        assertEquals(79L, DumpParseUtils.parseAndroidDurationMs("-79ms"))
        assertEquals(92_138L, DumpParseUtils.parseAndroidDurationMs("+1m32s138ms"))
    }

    @Test
    fun parseAndroidUidSpec_handlesNumericAndUserAppSpecs() {
        assertEquals(1000, DumpParseUtils.parseAndroidUidSpec("1000"))
        assertEquals(10315, DumpParseUtils.parseAndroidUidSpec("u0a315"))
        assertEquals(1_010_109, DumpParseUtils.parseAndroidUidSpec("u10a109"))
        assertEquals(1000, DumpParseUtils.parseAndroidUidSpec("u0s1000"))
    }

    @Test
    fun powerDumpParser_extractsWakeLocksAndWorkSourceBlame() {
        val sample = """
              mWakefulness=Awake
              mIsPowered=true
              mLightDeviceIdleMode=false
              mDeviceIdleMode=false
              mHoldingWakeLockSuspendBlocker=true
              mHoldingDisplaySuspendBlocker=true
            Wake Locks: size=3
              PARTIAL_WAKE_LOCK                 'InfinityRecorder:receiver' ACQ=-1d5h44m31s915ms LONG (uid=10442 isFrozen=false isAttributedUidCached=false pid=16341 powerGroupId=0)
              PARTIAL_WAKE_LOCK                 '*job*r/#AirshipWorker#@androidx.work.systemjobscheduler@com.economist.lamarr/androidx.work.impl.background.systemjob.SystemJobService' ACQ=-2m49s574ms LONG (uid=1000 isFrozen=false isAttributedUidCached=false pid=1395 ws=WorkSource{ chains=WorkChain{(10693), (1000, JobScheduler)}} powerGroupId=0)
              PARTIAL_WAKE_LOCK                 'NotificationManagerService:post:com.google.android.odad' ACQ=-79ms (uid=1000 isFrozen=false isAttributedUidCached=false pid=1395 ws=WorkSource{10186 com.google.android.odad} powerGroupId=0)

            Suspend Blockers: size=2
        """.trimIndent()

        val state = PowerDumpParser.parse(sample)
        assertEquals("Awake", state.wakefulness)
        assertTrue(state.isPowered)
        assertTrue(state.holdingWakeLockSuspendBlocker)
        assertEquals(3, state.activeWakeLocks.size)

        val first = state.activeWakeLocks[0]
        assertEquals("InfinityRecorder:receiver", first.tag)
        assertEquals(10442, first.attributedUid)
        assertTrue(first.isLong)
        assertTrue(first.durationMs > 24 * 3600_000L)

        // WorkChain blame attribution: ownerUid=1000, attributedUid=10693
        val second = state.activeWakeLocks[1]
        assertEquals(1000, second.ownerUid)
        assertEquals(10693, second.attributedUid)
        assertEquals("com.economist.lamarr", second.attributedPackageHint)
        assertTrue(second.isLong)

        // WorkSource attribution: ownerUid=1000, attributedUid=10186
        val third = state.activeWakeLocks[2]
        assertEquals(10186, third.attributedUid)
        assertEquals("com.google.android.odad", third.attributedPackageHint)
        assertFalse(third.isLong)
    }

    @Test
    fun batteryStatsCheckinParser_parsesAndroid17Sample() {
        val sample = """
            9,0,i,uid,10442,com.circlepartnersgroup.infinityrecorder
            9,0,l,bt,0,61512090,61512091,67569315,67569316,1796389308305,45180281,45180280,4675,4678333,4692500,23245161
            9,0,l,dc,105,107,51,56,5095,2551,29,1577,0,1879
            9,0,l,m,16331809,1212968,524272,45180216,24362280,0,15648111,8878153,717,35313565,67,35379799,66
            9,0,l,pwi,wifi,1027,0,0,0
            9,0,l,pwi,cell,774,1,0,0
            9,0,l,pwi,scrn,380,1,0,0
            9,10442,l,pwi,uid,56.3,0,0,61.3
            9,10442,l,awl,45180281,0
            9,10442,l,wl,InfinityRecorder:receiver,0,f,0,0,0,0,37409299,p,0,45180281,45180281,45180281,0,bp,0,0,0,0,0,w,0,0,0,0
            9,0,l,kwl,"wlan_rx_wake",7352055,51290,-1,-1
            9,10442,l,jb,"#DriveWorker#",559,5,0,0
            9,10442,l,apk,14,com.circlepartnersgroup.infinityrecorder,PhoneListenerService,0,0,1
        """.trimIndent()

        val summary = BatteryStatsCheckinParser.parse(sample)
        assertEquals(61512090L, summary.batteryRealtimeMs)
        assertEquals(45180281L, summary.screenOffRealtimeMs)
        assertEquals(4675, summary.estimatedCapacityMah)
        assertEquals(4692, summary.maxLearnedCapacityMah)
        assertEquals(5095, summary.totalDischargeMah)
        assertEquals(2551, summary.screenOffDischargeMah)
        assertEquals(1879, summary.deepDozeDischargeMah)
        assertEquals(16331809L, summary.screenOnMs)
        assertEquals(45180216L, summary.totalPartialWakeLockMs)
        assertEquals(3, summary.subsystems.size)
        assertEquals("Wi-Fi", summary.subsystems.first().label)
        assertEquals(56.3, summary.uidEnergyMah[10442] ?: 0.0, 0.01)
        assertEquals(45180281L, summary.uidAggWakeLockMs[10442])
        assertEquals(1, summary.cumulativeWakeLocks.size)
        assertEquals(45180281L, summary.cumulativeWakeLocks[0].partialMs)
        assertEquals(1, summary.kernelWakeLocks.size)
        assertEquals("wlan_rx_wake", summary.kernelWakeLocks[0].name)
        assertEquals(14, summary.uidAlarmWakeups[10442])
        assertEquals(1, summary.jobStats.size)
    }

    @Test
    fun alarmJobCpuAndCrashParsers_parseRealFormats() {
        val alarmRaw = """
              Pending alarms per uid: [1000:4, u0a315:35, u0a442:2]
              Alarm Stats:
              1000:android +1m32s138ms running, 809 wakeups:
                +14s743ms 159 wakes 159 alarms, last -5m34s294ms:
                  *walarm*:android.appwidget.action.APPWIDGET_UPDATE
              u0a315:com.google.android.gms +45s120ms running, 210 wakeups:
                +12s0ms 90 wakes 120 alarms, last -13s469ms:
                  *walarm*:GCM_HEARTBEAT
        """.trimIndent()
        val alarmRes = AlarmDumpParser.parse(alarmRaw)
        assertEquals(35, alarmRes.pendingPerUid[10315])
        assertEquals(2, alarmRes.stats.size)
        assertEquals(809, alarmRes.stats[0].totalWakeups)
        assertEquals(210, alarmRes.stats[1].totalWakeups)
        assertEquals(35, alarmRes.stats[1].pendingCount)
        assertEquals("*walarm*:GCM_HEARTBEAT", alarmRes.stats[1].topAlarmTags[0].tag)

        val jobRaw = """
              JOB #u0a159/10: 74538d0 com.google.android.carrier/.PhenotypeCommitterService
              JOB #u0a159/13: 1087f32 com.google.android.carrier/.CheckinService
              JOB #u0a159/14: dc9a1d5 com.google.android.carrier/.CheckinService
        """.trimIndent()
        val jobs = JobSchedulerDumpParser.parse(jobRaw)
        assertEquals(1, jobs.size)
        assertEquals(10159, jobs[0].uid)
        assertEquals(3, jobs[0].jobCount)

        val cpuRaw = """
            Load: 10.25 / 9.58 / 5.01
            CPU usage from 303429ms to 3387ms ago:
              64% 1395/system_server: 33% user + 30% kernel / faults: 100 minor
              2.8% 26791/com.sobermirror.app: 2% user + 0.7% kernel / faults: 26738 minor
            TOTAL: 70%
        """.trimIndent()
        val cpu = CpuInfoParser.parse(cpuRaw)
        assertEquals(10.25, cpu.load1m, 0.01)
        assertEquals(2, cpu.processes.size)
        assertEquals(2.8, cpu.processes[1].totalPct, 0.01)

        val crashRaw = """
            12-05 02:10:01.123  4100  4100 E AndroidRuntime: Process: com.example.buggy, PID: 4100
            12-05 02:10:05.456  4200  4200 E AndroidRuntime: Process: com.example.buggy, PID: 4200
        """.trimIndent()
        val eventsRaw = """
            12-05 02:48:58.185  1395  4313 I thermal_changed: [VIRTUAL-SKIN,3,39.200000,0,1]
        """.trimIndent()
        val events = CrashEventParser.parse(crashRaw, eventsRaw)
        assertEquals(2, events.size)
        assertEquals(EventKind.CRASH, events[0].kind)
        assertEquals(2, events[0].occurrences)
        assertEquals(EventKind.THERMAL, events[1].kind)
    }

    @Test
    fun guardrailsAndDeltaCalculator_behaveSafely() {
        assertEquals(GuardrailTier.PROTECTED, SystemGuardrails.classify("com.android.systemui", 10100, true))
        assertEquals(GuardrailTier.PROTECTED, SystemGuardrails.classify("moe.shizuku.privileged.api", 10500, false))
        assertEquals(GuardrailTier.PROTECTED, SystemGuardrails.classify("io.github.fluxism.wattwatch", 10501, false))
        assertEquals(GuardrailTier.CAUTION, SystemGuardrails.classify("com.google.android.gms", 10315, true))
        assertEquals(GuardrailTier.SAFE, SystemGuardrails.classify("com.example.heavyapp", 10442, false))

        val t0 = ForensicsBaselineSnapshot(
            label = "Bedtime",
            timestampMs = 1_000_000L,
            batteryLevelPct = 90,
            batteryRealtimeMs = 10_000_000L,
            screenOffRealtimeMs = 5_000_000L,
            screenOffUptimeMs = 1_000_000L,
            totalDischargeMah = 500,
            screenOffDischargeMah = 100,
            totalPartialWakeLockMs = 1_000_000L,
            uidWakeLockMs = mapOf("com.example.drain" to 100_000L),
            uidEnergyMah = mapOf("com.example.drain" to 10.0),
            uidAlarmWakeups = mapOf("com.example.drain" to 5),
        )
        val t1 = ForensicsBaselineSnapshot(
            label = "Wakeup",
            timestampMs = 29_800_000L,
            batteryLevelPct = 82,
            batteryRealtimeMs = 38_800_000L,
            screenOffRealtimeMs = 33_800_000L,
            screenOffUptimeMs = 8_200_000L,
            totalDischargeMah = 890,
            screenOffDischargeMah = 490,
            totalPartialWakeLockMs = 8_200_000L,
            uidWakeLockMs = mapOf("com.example.drain" to 7_000_000L),
            uidEnergyMah = mapOf("com.example.drain" to 95.0),
            uidAlarmWakeups = mapOf("com.example.drain" to 48),
        )
        val delta = SnapshotDeltaCalculator.compute(t0, t1)
        assertEquals(8, delta.batteryPctDrop)
        assertEquals(390, delta.deltaDischargeMah)
        assertEquals(75.0, delta.deltaDeepSleepPct, 0.5)
        assertEquals(1, delta.topCulprits.size)
        assertEquals(6_900_000L, delta.topCulprits[0].deltaWakeLockMs)
        assertEquals(43, delta.topCulprits[0].deltaAlarmWakeups)
    }

    @Test
    fun suspendedPackagesParser_parsesModernLegacyMultiUserAndIgnoresOtherSections() {
        val sample = """
            Packages:
              Package [com.example.active] (1111111):
                appId=10301
                User 0: ceDataInode=10 installed=true hidden=false suspended=false stopped=false enabled=0
              Package [com.example.suspended.modern] (2222222):
                appId=10442
                User 0: ceDataInode=20 installed=true hidden=false suspended=true appLockEnabled=false stopped=true enabled=0 quarantined=false
              Package [com.example.suspended.legacy] (3333333):
                userId=10315
                User 0: installed=true hidden=false suspended=true stopped=true enabled=0
              Package [com.example.workonly] (4444444):
                appId=10500
                User 0: installed=true hidden=false suspended=false stopped=false enabled=0
                User 10: installed=true hidden=false suspended=true stopped=true enabled=0
              Package [com.example.uninstalled] (5555555):
                appId=10600
                User 0: installed=false hidden=false suspended=true stopped=true enabled=0
            Hidden system packages:
              Package [com.example.hidden] (6666666):
                appId=10700
                User 0: installed=true hidden=false suspended=true stopped=true enabled=0
            Queries:
              User 0:
                com.example.active:
                  suspended=true
        """.trimIndent()

        val parsed = SuspendedPackagesParser.parseSuspendedPackages(sample.lineSequence())
        assertEquals(3, parsed.size)

        assertEquals(
            SuspendedPackagesParser.SuspendedPackageInfo("com.example.suspended.modern", 10442, 0),
            parsed[0]
        )
        assertEquals(
            SuspendedPackagesParser.SuspendedPackageInfo("com.example.suspended.legacy", 10315, 0),
            parsed[1]
        )
        assertEquals(
            SuspendedPackagesParser.SuspendedPackageInfo("com.example.workonly", 1_010_500, 10),
            parsed[2]
        )

        // Single-package dump check must distinguish User 0 vs User 10 accurately
        assertTrue(SuspendedPackagesParser.isPackageSuspendedInDump(sample, "com.example.suspended.modern", 0))
        assertFalse(SuspendedPackagesParser.isPackageSuspendedInDump(sample, "com.example.workonly", 0))
        assertTrue(SuspendedPackagesParser.isPackageSuspendedInDump(sample, "com.example.workonly", 10))
        assertFalse(SuspendedPackagesParser.isPackageSuspendedInDump(sample, "com.example.active", 0))
        assertFalse(SuspendedPackagesParser.isPackageSuspendedInDump(sample, "com.example.uninstalled", 0))
        assertFalse(SuspendedPackagesParser.isPackageSuspendedInDump(sample, "com.example.hidden", 0))

        // IPC string encode/decode round-trip
        val encoded = SuspendedPackagesParser.encodeEntry(parsed[2])
        assertEquals("com.example.workonly|1010500|10", encoded)
        assertEquals(parsed[2], SuspendedPackagesParser.decodeEntry(encoded))
        assertEquals(null, SuspendedPackagesParser.decodeEntry("malformed"))
    }
}
