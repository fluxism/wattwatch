package io.github.fluxism.wattwatch.ui

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.fluxism.wattwatch.WattWatchApp
import io.github.fluxism.wattwatch.ui.theme.ThemeMode
import io.github.fluxism.wattwatch.data.FullForensicsSnapshot
import io.github.fluxism.wattwatch.data.model.AppDetailPolicyBundle
import io.github.fluxism.wattwatch.data.model.AppForensicsEntry
import io.github.fluxism.wattwatch.data.model.BatteryTelemetrySample
import io.github.fluxism.wattwatch.data.model.DrainSessionDelta
import io.github.fluxism.wattwatch.data.model.ForensicsBaselineSnapshot
import io.github.fluxism.wattwatch.data.model.QuarantineLevel
import io.github.fluxism.wattwatch.data.model.QuarantineRecord
import io.github.fluxism.wattwatch.monitor.SleepWatchdogService
import io.github.fluxism.wattwatch.shizuku.AppPolicyState
import io.github.fluxism.wattwatch.shizuku.ShizukuStatus
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class AppTab(val label: String) {
    PULSE("Pulse"),
    PROCESSES("Processes"),
    FORENSICS("Forensics"),
    QUARANTINE("Quarantine"),
}

enum class ProcessFilter(val label: String) {
    ALL("All"),
    USER("User Apps"),
    WAKELOCK("Wakelock"),
    QUARANTINED("Quarantined"),
    SYSTEM("System"),
}

enum class ProcessSort(val label: String) {
    OFFENDER("Offender Score"),
    RAM("RAM (PSS)"),
    CPU("CPU %"),
    ENERGY("Energy (mAh)"),
    WAKELOCK("Wakelock Time"),
}

enum class ForensicsSubTab(val label: String) {
    APP_WAKELOCKS("App Wakelocks"),
    KERNEL_WAKEUPS("Kernel"),
    ALARMS("Alarms"),
    JOBS("Jobs"),
}

data class WattWatchUiState(
    val selectedTab: AppTab = AppTab.PULSE,
    val themeMode: ThemeMode = ThemeMode.LIGHT,
    val shizukuStatus: ShizukuStatus = ShizukuStatus.NotRunning,
    val latestBattery: BatteryTelemetrySample? = null,
    val batteryHistory: List<BatteryTelemetrySample> = emptyList(),
    val forensics: FullForensicsSnapshot? = null,
    val isRefreshingFull: Boolean = false,
    val isLivePollingPaused: Boolean = false,
    val processQuery: String = "",
    val processFilter: ProcessFilter = ProcessFilter.ALL,
    val processSort: ProcessSort = ProcessSort.OFFENDER,
    val forensicsSubTab: ForensicsSubTab = ForensicsSubTab.APP_WAKELOCKS,
    val savedSnapshots: List<ForensicsBaselineSnapshot> = emptyList(),
    val selectedBaselineId: Long? = null,
    val activeDelta: DrainSessionDelta? = null,
    val quarantineRecords: List<QuarantineRecord> = emptyList(),
    val isWatchdogRunning: Boolean = false,
    val inspectedPackage: String? = null,
    val detailPolicy: AppDetailPolicyBundle = AppDetailPolicyBundle(policy = null),
    val snackbarMessage: String? = null,
)

class WattWatchViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as WattWatchApp
    private val shizuku = app.shizukuManager
    private val repo = app.forensicsRepository
    private val batteryReader = app.batteryReader
    private val prefs = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _uiState = MutableStateFlow(
        WattWatchUiState(
            themeMode = ThemeMode.fromKey(prefs.getString(KEY_THEME_MODE, null)),
        )
    )
    val uiState: StateFlow<WattWatchUiState> = _uiState.asStateFlow()

    private var batteryLoopJob: Job? = null
    private var fastPulseJob: Job? = null

    init {
        viewModelScope.launch {
            shizuku.status.collectLatest { status ->
                _uiState.update { it.copy(shizukuStatus = status) }
                if (status is ShizukuStatus.Connected) {
                    refreshFullForensics()
                    startFastPulseLoop()
                } else {
                    fastPulseJob?.cancel()
                }
            }
        }
        viewModelScope.launch {
            SleepWatchdogService.isRunning.collectLatest { running ->
                _uiState.update { it.copy(isWatchdogRunning = running) }
            }
        }
        loadPersistedState()
        startBatterySamplingLoop()
    }

    private fun loadPersistedState() {
        viewModelScope.launch {
            val snaps = repo.getSavedSnapshots()
            val qRecs = repo.getQuarantineRecords()
            _uiState.update { state ->
                val baselineId = state.selectedBaselineId ?: snaps.firstOrNull()?.id
                val delta = computeDeltaFor(baselineId, snaps, state.forensics)
                state.copy(
                    savedSnapshots = snaps,
                    selectedBaselineId = baselineId,
                    activeDelta = delta,
                    quarantineRecords = qRecs,
                )
            }
        }
    }

    private fun startBatterySamplingLoop() {
        batteryLoopJob?.cancel()
        batteryLoopJob = viewModelScope.launch {
            while (isActive) {
                if (!_uiState.value.isLivePollingPaused) {
                    val sample = batteryReader.readSample()
                    _uiState.update { state ->
                        val updated = (state.batteryHistory + sample).takeLast(60)
                        state.copy(
                            latestBattery = sample,
                            batteryHistory = updated,
                        )
                    }
                }
                delay(2_000L)
            }
        }
    }

    private fun startFastPulseLoop() {
        fastPulseJob?.cancel()
        fastPulseJob = viewModelScope.launch {
            while (isActive) {
                delay(3_500L)
                val state = _uiState.value
                if (state.isLivePollingPaused || state.isRefreshingFull) continue
                if (state.shizukuStatus !is ShizukuStatus.Connected) continue
                // Only run fast live power/cpu polling when Pulse tab is visible
                if (state.selectedTab != AppTab.PULSE) continue

                val pulse = repo.fetchFastPulse() ?: continue
                _uiState.update { cur ->
                    val existing = cur.forensics ?: return@update cur
                    cur.copy(
                        forensics = existing.copy(
                            powerState = pulse.powerState,
                            cpuInfo = pulse.cpuInfo,
                            lastUpdatedMs = System.currentTimeMillis(),
                        )
                    )
                }
            }
        }
    }

    fun selectTab(tab: AppTab) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.key).apply()
        _uiState.update { it.copy(themeMode = mode) }
    }

    fun toggleLivePause() {
        _uiState.update { it.copy(isLivePollingPaused = !it.isLivePollingPaused) }
    }

    fun requestShizukuPermission() {
        shizuku.requestPermission()
    }

    fun refreshShizukuState() {
        shizuku.refreshState()
    }

    fun refreshFullForensics() {
        if (_uiState.value.shizukuStatus !is ShizukuStatus.Connected) {
            shizuku.refreshState()
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshingFull = true) }
            val snapshot = repo.fetchFullForensics()
            val snaps = repo.getSavedSnapshots()
            val qRecs = repo.getQuarantineRecords()
            _uiState.update { state ->
                val baselineId = state.selectedBaselineId ?: snaps.firstOrNull()?.id
                val delta = computeDeltaFor(baselineId, snaps, snapshot)
                state.copy(
                    forensics = snapshot ?: state.forensics,
                    isRefreshingFull = false,
                    savedSnapshots = snaps,
                    selectedBaselineId = baselineId,
                    activeDelta = delta,
                    quarantineRecords = qRecs,
                )
            }
            // Refresh open detail sheet policy too if one is open
            _uiState.value.inspectedPackage?.let { pkg ->
                val entry = _uiState.value.forensics?.apps?.firstOrNull { it.packageName == pkg }
                if (entry != null) loadDetailPolicy(entry)
            }
        }
    }

    fun setProcessQuery(query: String) {
        _uiState.update { it.copy(processQuery = query) }
    }

    fun setProcessFilter(filter: ProcessFilter) {
        _uiState.update { it.copy(processFilter = filter) }
    }

    fun setProcessSort(sort: ProcessSort) {
        _uiState.update { it.copy(processSort = sort) }
    }

    fun setForensicsSubTab(subTab: ForensicsSubTab) {
        _uiState.update { it.copy(forensicsSubTab = subTab) }
    }

    fun captureBaseline(label: String = "Manual Checkpoint") {
        viewModelScope.launch {
            val saved = repo.captureAndSaveBaseline(label)
            if (saved != null) {
                val snaps = repo.getSavedSnapshots()
                _uiState.update { state ->
                    val delta = computeDeltaFor(saved.id, snaps, state.forensics)
                    state.copy(
                        savedSnapshots = snaps,
                        selectedBaselineId = saved.id,
                        activeDelta = delta,
                        snackbarMessage = "Baseline \"$label\" saved (${saved.batteryLevelPct}%).",
                    )
                }
            } else {
                _uiState.update { it.copy(snackbarMessage = "Connect Shizuku to save a baseline snapshot.") }
            }
        }
    }

    fun selectBaseline(snapshotId: Long) {
        _uiState.update { state ->
            val delta = computeDeltaFor(snapshotId, state.savedSnapshots, state.forensics)
            state.copy(selectedBaselineId = snapshotId, activeDelta = delta)
        }
    }

    fun deleteBaseline(snapshotId: Long) {
        viewModelScope.launch {
            repo.deleteSnapshot(snapshotId)
            val snaps = repo.getSavedSnapshots()
            _uiState.update { state ->
                val nextId = if (state.selectedBaselineId == snapshotId) snaps.firstOrNull()?.id else state.selectedBaselineId
                state.copy(
                    savedSnapshots = snaps,
                    selectedBaselineId = nextId,
                    activeDelta = computeDeltaFor(nextId, snaps, state.forensics),
                )
            }
        }
    }

    fun toggleWatchdog(enable: Boolean) {
        if (enable) {
            SleepWatchdogService.start(app)
            _uiState.update { it.copy(snackbarMessage = "Zero-polling Sleep Watchdog started.") }
        } else {
            SleepWatchdogService.stop(app)
            _uiState.update { it.copy(snackbarMessage = "Sleep Watchdog stopped.") }
        }
    }

    fun openAppInspector(packageName: String) {
        _uiState.update {
            it.copy(
                inspectedPackage = packageName,
                detailPolicy = AppDetailPolicyBundle(policy = null, loading = true),
            )
        }
        val entry = _uiState.value.forensics?.apps?.firstOrNull { it.packageName == packageName }
        if (entry != null) {
            loadDetailPolicy(entry)
        }
    }

    fun closeAppInspector() {
        _uiState.update {
            it.copy(
                inspectedPackage = null,
                detailPolicy = AppDetailPolicyBundle(policy = null),
            )
        }
    }

    private fun loadDetailPolicy(entry: AppForensicsEntry) {
        viewModelScope.launch {
            val policy = repo.getAppPolicy(entry.packageName, entry.uid, entry.userId)
            _uiState.update { state ->
                if (state.inspectedPackage != entry.packageName) state
                else state.copy(detailPolicy = AppDetailPolicyBundle(policy = policy, loading = false))
            }
        }
    }

    fun applyQuarantine(entry: AppForensicsEntry, level: QuarantineLevel) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(detailPolicy = it.detailPolicy.copy(actionInFlight = true, statusMessage = null))
            }
            val result = repo.applyQuarantine(entry, level)
            val msg = result.fold(
                onSuccess = { "${entry.appName} set to ${level.label}." },
                onFailure = { it.message ?: "Quarantine failed." }
            )
            _uiState.update {
                it.copy(
                    snackbarMessage = msg,
                    detailPolicy = it.detailPolicy.copy(actionInFlight = false, statusMessage = msg),
                )
            }
            refreshFullForensics()
        }
    }

    fun restoreQuarantine(packageName: String) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(detailPolicy = it.detailPolicy.copy(actionInFlight = true, statusMessage = null))
            }
            val name = repo.resolveAppName(packageName)
            val result = repo.restoreQuarantine(packageName)
            val msg = result.fold(
                onSuccess = { "Restored original policies for $name." },
                onFailure = { it.message ?: "Restore failed." }
            )
            _uiState.update {
                it.copy(
                    snackbarMessage = msg,
                    detailPolicy = it.detailPolicy.copy(actionInFlight = false, statusMessage = msg),
                )
            }
            refreshFullForensics()
        }
    }

    fun restoreAllQuarantined() {
        viewModelScope.launch {
            val count = repo.restoreAllQuarantined()
            _uiState.update {
                it.copy(snackbarMessage = "Restored original policies for $count app(s).")
            }
            refreshFullForensics()
        }
    }

    fun setStandbyBucket(entry: AppForensicsEntry, bucket: Int) {
        viewModelScope.launch {
            _uiState.update { it.copy(detailPolicy = it.detailPolicy.copy(actionInFlight = true)) }
            val ok = repo.setIndividualStandbyBucket(entry.packageName, bucket, entry.userId)
            val msg = if (ok) "Standby bucket updated." else "Unable to update standby bucket."
            _uiState.update {
                it.copy(
                    snackbarMessage = msg,
                    detailPolicy = it.detailPolicy.copy(actionInFlight = false, statusMessage = msg),
                )
            }
            loadDetailPolicy(entry)
            refreshFullForensics()
        }
    }

    fun toggleAppOp(entry: AppForensicsEntry, opName: String, opCode: Int, allow: Boolean) {
        viewModelScope.launch {
            _uiState.update { it.copy(detailPolicy = it.detailPolicy.copy(actionInFlight = true)) }
            val mode = if (allow) AppPolicyState.MODE_DEFAULT else AppPolicyState.MODE_IGNORED
            val ok = repo.setIndividualAppOp(entry.packageName, entry.uid, opName, opCode, mode)
            val msg = if (ok) "$opName set to ${if (allow) "default" else "ignored"}." else "Failed to update $opName."
            _uiState.update {
                it.copy(
                    snackbarMessage = msg,
                    detailPolicy = it.detailPolicy.copy(actionInFlight = false, statusMessage = msg),
                )
            }
            loadDetailPolicy(entry)
        }
    }

    fun toggleDozeWhitelist(entry: AppForensicsEntry, whitelisted: Boolean) {
        viewModelScope.launch {
            _uiState.update { it.copy(detailPolicy = it.detailPolicy.copy(actionInFlight = true)) }
            val ok = repo.setIndividualDozeWhitelist(entry.packageName, whitelisted)
            val msg = if (ok) {
                if (whitelisted) "Added to Doze whitelist." else "Removed from Doze whitelist."
            } else "Failed to change Doze whitelist."
            _uiState.update {
                it.copy(
                    snackbarMessage = msg,
                    detailPolicy = it.detailPolicy.copy(actionInFlight = false, statusMessage = msg),
                )
            }
            loadDetailPolicy(entry)
            refreshFullForensics()
        }
    }

    fun forceStopApp(entry: AppForensicsEntry) {
        viewModelScope.launch {
            _uiState.update { it.copy(detailPolicy = it.detailPolicy.copy(actionInFlight = true)) }
            val ok = repo.forceStop(entry.packageName, entry.userId)
            val msg = if (ok) "Force-stopped ${entry.appName}." else "Force-stop failed."
            _uiState.update {
                it.copy(
                    snackbarMessage = msg,
                    detailPolicy = it.detailPolicy.copy(actionInFlight = false, statusMessage = msg),
                )
            }
            delay(350L)
            refreshFullForensics()
        }
    }

    fun toggleSuspended(entry: AppForensicsEntry, suspend: Boolean) {
        viewModelScope.launch {
            _uiState.update { it.copy(detailPolicy = it.detailPolicy.copy(actionInFlight = true)) }
            val ok = repo.setSuspended(entry.packageName, entry.userId, suspend)
            val msg = if (ok) {
                if (suspend) "Suspended ${entry.appName}." else "Unsuspended ${entry.appName}."
            } else "Failed to toggle suspension."
            _uiState.update {
                it.copy(
                    snackbarMessage = msg,
                    detailPolicy = it.detailPolicy.copy(actionInFlight = false, statusMessage = msg),
                )
            }
            loadDetailPolicy(entry)
            refreshFullForensics()
        }
    }

    fun resolveIcon(packageName: String): Bitmap? = repo.resolveAppIcon(packageName)

    fun resolveName(packageName: String): String = repo.resolveAppName(packageName)

    fun resolvePackageForUid(uid: Int, hint: String? = null): String {
        val map = _uiState.value.forensics?.batteryStats?.uidToPackages ?: emptyMap()
        return repo.resolvePackageForUid(uid, hint, map)
    }

    fun buildExportMarkdown(): String? {
        val snap = _uiState.value.forensics ?: return null
        return repo.buildMarkdownReport(snap)
    }

    fun clearSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    private fun computeDeltaFor(
        baselineId: Long?,
        snapshots: List<ForensicsBaselineSnapshot>,
        forensics: FullForensicsSnapshot?,
    ): DrainSessionDelta? {
        if (baselineId == null || forensics == null) return null
        val base = snapshots.firstOrNull { it.id == baselineId } ?: return null
        return repo.computeDeltaAgainstLatest(base, forensics.batteryStats)
    }

    companion object {
        private const val PREFS_NAME = "wattwatch_prefs"
        private const val KEY_THEME_MODE = "theme_mode"
    }
}
