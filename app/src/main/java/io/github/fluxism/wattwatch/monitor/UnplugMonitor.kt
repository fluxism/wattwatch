package io.github.fluxism.wattwatch.monitor

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.util.Log
import androidx.core.content.edit
import io.github.fluxism.wattwatch.WattWatchApp
import io.github.fluxism.wattwatch.data.model.ForensicsBaselineSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class UnplugState(
    val plugged: Boolean = false,
    val baseline: ForensicsBaselineSnapshot? = null,
    val checkpointId: Long? = null,
    val capturing: Boolean = false,
)

internal enum class PowerEvent { RESTORE, PLUGGED, UNPLUGGED, CHECKPOINT }

internal class ChargeCycle {
    private var wasPlugged: Boolean? = null
    private var peak = 0

    fun update(plugged: Boolean, level: Int, threshold: Int?): PowerEvent? {
        val previous = wasPlugged
        wasPlugged = plugged
        if (plugged) peak = maxOf(peak, level)
        if (previous == plugged) return null
        if (plugged) return PowerEvent.PLUGGED
        if (previous == null) return PowerEvent.RESTORE
        val reached = threshold != null && maxOf(peak, level) >= threshold
        peak = 0
        return if (reached) PowerEvent.CHECKPOINT else PowerEvent.UNPLUGGED
    }
}

/** One listener for the process, including while the optional sleep watchdog keeps it alive. */
class UnplugMonitor(private val app: WattWatchApp) : BroadcastReceiver() {
    private val prefs = app.getSharedPreferences("unplug", Context.MODE_PRIVATE)
    val minimumCharge: Int get() = prefs.getInt("minimum", 80)
    var threshold: Int?
        get() = minimumCharge.takeIf { prefs.getBoolean("enabled", false) }
        set(value) {
            prefs.edit {
                putBoolean("enabled", value != null)
                if (value != null) putInt("minimum", value)
            }
        }

    private val cycle = ChargeCycle()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val lock = Mutex()
    private val _state = MutableStateFlow(UnplugState())
    val state = _state.asStateFlow()

    fun start() {
        app.registerReceiver(this, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    }

    override fun onReceive(context: Context, intent: Intent) {
        // A charge cap can stop charging while external power is still attached.
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1)
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        if (plugged < 0 || scale <= 0 || level !in 0..scale) return
        val pct = level * 100 / scale
        val event = cycle.update(plugged != 0, pct, threshold) ?: return
        val pending = goAsync()
        val initial = UnplugState(plugged = plugged != 0, capturing = plugged == 0)
        _state.value = initial
        scope.launch {
            try {
                // Serialize database writes across rapid reconnects and discard superseded reads.
                lock.withLock {
                    if (_state.value !== initial) return@withLock
                    val result = withContext(Dispatchers.IO) { handle(event, pct) }
                    if (_state.value === initial) _state.value = result
                }
            } catch (e: Exception) {
                Log.w("UnplugMonitor", "Unable to capture battery session", e)
                if (_state.value === initial) _state.value = initial.copy(capturing = false)
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun handle(event: PowerEvent, level: Int): UnplugState {
        val db = app.database
        if (event == PowerEvent.RESTORE) return UnplugState(baseline = db.getUnplug())
        db.clearUnplug()
        if (event == PowerEvent.PLUGGED) return UnplugState(plugged = true)
        val time = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
        val snapshot = app.forensicsRepository.captureBaseline("Unplug $time", level)
            ?: return UnplugState()
        val id = db.saveUnplug(snapshot, checkpoint = event == PowerEvent.CHECKPOINT)
        return UnplugState(baseline = snapshot, checkpointId = id)
    }
}
