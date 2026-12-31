package io.github.fluxism.wattwatch.monitor

import io.github.fluxism.wattwatch.data.model.ForensicsBaselineSnapshot
import io.github.fluxism.wattwatch.data.parser.BatteryStatsCheckinParser
import io.github.fluxism.wattwatch.data.parser.SnapshotDeltaCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UnplugTest {
    @Test
    fun stickyBatteryReadingAndDuplicateUpdatesNeverStartSessions() {
        val cycle = ChargeCycle()
        assertEquals(PowerEvent.RESTORE, cycle.update(false, 85, 80))
        assertNull(cycle.update(false, 84, 80))
        assertEquals(PowerEvent.PLUGGED, cycle.update(true, 84, 80))
        assertNull(cycle.update(true, 85, 80))
        assertEquals(PowerEvent.CHECKPOINT, cycle.update(false, 85, 80))
        assertNull(cycle.update(false, 85, 80))
    }

    @Test
    fun capUsesPeakForThisConnectionOnly() {
        val cycle = ChargeCycle()
        cycle.update(true, 76, 80)
        cycle.update(true, 80, 80)
        cycle.update(true, 79, 80)
        assertEquals(PowerEvent.CHECKPOINT, cycle.update(false, 79, 80))
        cycle.update(true, 79, 80)
        assertEquals(PowerEvent.UNPLUGGED, cycle.update(false, 79, 80))
        cycle.update(true, 80, 85)
        assertEquals(PowerEvent.UNPLUGGED, cycle.update(false, 80, 85))
        cycle.update(true, 90, null)
        assertEquals(PowerEvent.UNPLUGGED, cycle.update(false, 100, null))
        cycle.update(true, 75, 80)
        assertEquals(PowerEvent.CHECKPOINT, cycle.update(false, 80, 80))
    }

    @Test
    fun readsReportingPeriodAndTimeOnPower() {
        val stats = BatteryStatsCheckinParser.parse("9,0,l,bt,10,390571465,390571465,390610018,390610018,1796058470600,45362,45362,3000,3000000,3000000,0")
        assertEquals(1796058470600L, stats.statsStartMs)
        assertEquals(38553L, stats.pluggedTimeMs)
    }

    private val base = ForensicsBaselineSnapshot(
        label = "Unplug", timestampMs = 1000L, batteryLevelPct = 80,
        batteryRealtimeMs = 10000L, screenOffRealtimeMs = 5000L, screenOffUptimeMs = 2000L,
        totalDischargeMah = 87, screenOffDischargeMah = 23, totalPartialWakeLockMs = 700L,
        uidWakeLockMs = mapOf("old" to 300L), uidEnergyMah = mapOf("old" to 0.09),
        uidAlarmWakeups = mapOf("old" to 5), statsStartMs = 500L, pluggedTimeMs = 1000L,
    )

    @Test
    fun deltaExcludesPreviousUsageAndIncludesSmallAndNewConsumers() {
        val now = base.copy(
            timestampMs = 11000L, batteryLevelPct = 77, batteryRealtimeMs = 20000L,
            screenOffRealtimeMs = 12000L, screenOffUptimeMs = 4000L,
            totalDischargeMah = 100, totalPartialWakeLockMs = 2000L,
            uidWakeLockMs = mapOf("old" to 300L, "new" to 550L),
            uidEnergyMah = mapOf("old" to 0.11), uidAlarmWakeups = mapOf("old" to 5, "alarm" to 1),
        )
        val delta = requireNotNull(SnapshotDeltaCalculator.sinceUnplug(base, now))
        assertEquals(3, delta.batteryPctDrop)
        assertEquals(13, delta.deltaDischargeMah)
        assertEquals(2000L, delta.deltaScreenOffAwakeMs)
        assertEquals(1300L, delta.deltaPartialWakeLockMs)
        val apps = delta.topCulprits.associateBy { it.packageName }
        assertEquals(0.02, apps.getValue("old").deltaEnergyMah, 0.0001)
        assertEquals(0L, apps.getValue("old").deltaWakeLockMs)
        assertEquals(550L, apps.getValue("new").deltaWakeLockMs)
        assertEquals(1, apps.values.sumOf { it.deltaAlarmWakeups })
    }

    @Test
    fun neverMixesReportingPeriodsOrUnobservedCharges() {
        for (other in listOf(
            base.copy(statsStartMs = 800L), base.copy(pluggedTimeMs = 1200L),
            base.copy(batteryRealtimeMs = 0L), base.copy(timestampMs = 990L),
            base.copy(totalDischargeMah = 0),
        )) assertNull(SnapshotDeltaCalculator.sinceUnplug(base, other))
        assertEquals(0, SnapshotDeltaCalculator.sinceUnplug(base, base)?.topCulprits?.size)
    }
}
