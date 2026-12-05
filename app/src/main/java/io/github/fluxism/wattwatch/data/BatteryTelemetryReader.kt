package io.github.fluxism.wattwatch.data

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager
import io.github.fluxism.wattwatch.data.model.BatteryTelemetrySample
import kotlin.math.abs

/**
 * Reads live hardware battery current (mA), voltage (V), wattage (W), temperature (°C),
 * charge counter, and thermal throttling status via standard Android APIs (works even
 * before Shizuku is authorized!).
 */
class BatteryTelemetryReader(private val context: Context) {

    private val batteryManager = context.getSystemService(BatteryManager::class.java)
    private val powerManager = context.getSystemService(PowerManager::class.java)

    fun readSample(): BatteryTelemetrySample {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else 0

        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
            ?: BatteryManager.BATTERY_STATUS_UNKNOWN
        val plugged = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL ||
            plugged != 0

        val voltageMv = intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 3900) ?: 3900
        val voltageV = if (voltageMv > 100) voltageMv / 1000.0 else voltageMv.toDouble()

        val tempTenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 250) ?: 250
        val tempC = tempTenths / 10.0

        // BATTERY_PROPERTY_CURRENT_NOW is in microamperes (uA) on modern Pixels / AOSP.
        // Sign convention varies across OEMs; normalize so positive = discharging, negative = charging.
        val rawCurrentUa = batteryManager?.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: 0L
        val absCurrentMa = if (abs(rawCurrentUa) > 20_000L) {
            abs(rawCurrentUa) / 1000.0
        } else {
            abs(rawCurrentUa).toDouble()
        }
        val signedCurrentMa = if (isCharging) -absCurrentMa else absCurrentMa
        val powerWatts = (signedCurrentMa * voltageV) / 1000.0

        val chargeCounterUah = batteryManager?.getLongProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
        val chargeCounterMah = if (chargeCounterUah != null && chargeCounterUah > 0 && chargeCounterUah != Long.MIN_VALUE) {
            chargeCounterUah / 1000.0
        } else null

        val thermalStatus = runCatching {
            powerManager?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE
        }.getOrDefault(PowerManager.THERMAL_STATUS_NONE)

        return BatteryTelemetrySample(
            timestampMs = System.currentTimeMillis(),
            levelPct = pct,
            currentMa = signedCurrentMa,
            voltageVolts = voltageV,
            powerWatts = powerWatts,
            temperatureC = tempC,
            isCharging = isCharging,
            thermalStatus = thermalStatus,
            chargeCounterMah = chargeCounterMah,
        )
    }

    companion object {
        fun thermalStatusLabel(status: Int): String = when (status) {
            PowerManager.THERMAL_STATUS_NONE -> "Nominal"
            PowerManager.THERMAL_STATUS_LIGHT -> "Warm"
            PowerManager.THERMAL_STATUS_MODERATE -> "Moderate Throttle"
            PowerManager.THERMAL_STATUS_SEVERE -> "Severe Throttle"
            PowerManager.THERMAL_STATUS_CRITICAL -> "Critical Heat"
            PowerManager.THERMAL_STATUS_EMERGENCY -> "Emergency"
            PowerManager.THERMAL_STATUS_SHUTDOWN -> "Shutdown"
            else -> "Nominal"
        }
    }
}
