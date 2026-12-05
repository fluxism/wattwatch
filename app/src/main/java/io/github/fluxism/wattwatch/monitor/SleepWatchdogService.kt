package io.github.fluxism.wattwatch.monitor

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.IBinder
import androidx.core.app.NotificationCompat
import io.github.fluxism.wattwatch.MainActivity
import io.github.fluxism.wattwatch.WattWatchApp
import io.github.fluxism.wattwatch.data.parser.OffenderScorer
import io.github.fluxism.wattwatch.data.parser.SnapshotDeltaCalculator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Zero-polling background sleep watchdog:
 * Registers only for ACTION_SCREEN_OFF and ACTION_SCREEN_ON broadcasts so it consumes
 * virtually 0% battery while asleep, capturing two BatteryStats baselines and alerting
 * you if an app held the CPU awake while the screen was off.
 */
class SleepWatchdogService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val app = application as? WattWatchApp ?: return
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    scope.launch {
                        app.forensicsRepository.captureAndSaveBaseline("Screen Off")
                    }
                }
                Intent.ACTION_SCREEN_ON -> {
                    scope.launch {
                        val before = app.forensicsRepository.getSavedSnapshots()
                            .firstOrNull { it.label == "Screen Off" } ?: return@launch
                        val after = app.forensicsRepository.captureAndSaveBaseline("Screen On")
                            ?: return@launch
                        val delta = SnapshotDeltaCalculator.compute(before, after)
                        // Notify only if screen-off interval >= 15 min AND poor deep sleep or heavy drain
                        if (delta.deltaScreenOffRealtimeMs >= 900_000L &&
                            (delta.deltaDeepSleepPct < 55.0 || delta.deltaDischargeMah >= 120)
                        ) {
                            val top = delta.topCulprits.firstOrNull()
                            val topText = if (top != null) {
                                "${app.forensicsRepository.resolveAppName(top.packageName)} held wakelocks for ${
                                    OffenderScorer.formatCompactDuration(top.deltaWakeLockMs)
                                }"
                            } else {
                                "Deep sleep dropped to ${"%.0f".format(delta.deltaDeepSleepPct)}%"
                            }
                            postDrainAlertNotification(
                                title = "Screen-Off Drain: ${delta.deltaDischargeMah} mAh",
                                body = topText,
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        ensureChannels()
        startForeground(NOTIF_ID_ONGOING, buildOngoingNotification())
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        registerReceiver(screenReceiver, filter)
        _isRunning.value = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(screenReceiver) }
        scope.cancel()
        _isRunning.value = false
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun ensureChannels() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_WATCHDOG,
                "Sleep Drain Watchdog",
                NotificationManager.IMPORTANCE_MIN
            ).apply {
                description = "Zero-polling screen-off/on baseline capture for overnight drain reports"
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ALERTS,
                "Drain Alerts",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Alerts when an app prevents deep sleep while your screen is off"
            }
        )
    }

    private fun buildOngoingNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this, 1,
            Intent(this, SleepWatchdogService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_WATCHDOG)
            .setSmallIcon(android.R.drawable.ic_lock_idle_charging)
            .setContentTitle("WattWatch Sleep Watchdog Active")
            .setContentText("Zero-polling · snapshots only on screen off/on")
            .setContentIntent(openIntent)
            .addAction(0, "Stop", stopIntent)
            .setOngoing(true)
            .setSilent(true)
            .build()
    }

    private fun postDrainAlertNotification(title: String, body: String) {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val openIntent = PendingIntent.getActivity(
            this, 2,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notif = NotificationCompat.Builder(this, CHANNEL_ALERTS)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(openIntent)
            .setAutoCancel(true)
            .build()
        nm.notify(NOTIF_ID_ALERT, notif)
    }

    companion object {
        private const val CHANNEL_WATCHDOG = "wattwatch_sleep_watchdog"
        private const val CHANNEL_ALERTS = "wattwatch_drain_alerts"
        private const val NOTIF_ID_ONGOING = 7101
        private const val NOTIF_ID_ALERT = 7102
        const val ACTION_STOP = "io.github.fluxism.wattwatch.STOP_WATCHDOG"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun start(context: Context) {
            val intent = Intent(context, SleepWatchdogService::class.java)
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, SleepWatchdogService::class.java))
        }
    }
}
