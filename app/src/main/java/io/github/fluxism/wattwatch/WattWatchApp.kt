package io.github.fluxism.wattwatch

import android.app.Application
import io.github.fluxism.wattwatch.data.BatteryTelemetryReader
import io.github.fluxism.wattwatch.data.ForensicsRepository
import io.github.fluxism.wattwatch.data.db.WattWatchDatabase
import io.github.fluxism.wattwatch.monitor.UnplugMonitor
import io.github.fluxism.wattwatch.shizuku.ShizukuConnectionManager

class WattWatchApp : Application() {

    lateinit var shizukuManager: ShizukuConnectionManager
        private set

    lateinit var database: WattWatchDatabase
        private set

    lateinit var batteryReader: BatteryTelemetryReader
        private set

    lateinit var forensicsRepository: ForensicsRepository
        private set

    lateinit var unplugMonitor: UnplugMonitor
        private set

    override fun onCreate() {
        super.onCreate()
        database = WattWatchDatabase(this)
        batteryReader = BatteryTelemetryReader(this)
        shizukuManager = ShizukuConnectionManager(this)
        forensicsRepository = ForensicsRepository(
            context = this,
            shizukuManager = shizukuManager,
            database = database,
            batteryReader = batteryReader,
        )
        shizukuManager.start()
        unplugMonitor = UnplugMonitor(this)
        unplugMonitor.start()
    }
}
