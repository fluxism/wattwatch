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
import io.github.fluxism.wattwatch.data.parser.SnapshotDeltaCalculator
import io.github.fluxism.wattwatch.monitor.SleepWatchdogService
import io.github.fluxism.wattwatch.monitor.UnplugState
import io.github.fluxism.wattwatch.shizuku.ProcessSnapshot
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
    SUSPENDED("Suspended"),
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
    val unplug: UnplugState = UnplugState(),
    val unplugDelta: DrainSessionDelta? = null,
    val checkpointThreshold: Int? = null,
    val quarantineRecords: List<QuarantineRecord> = emptyList(),
    val isWatchdogRunning: Boolean = false,
    val inspectedPackage: String? = null,
    val inspectedEntryFallback: AppForensicsEntry? = null,
    val detailPolicy: AppDetailPolicyBundle = AppDetailPolicyBundle(policy = null),
    val pendingActionPackages: Set<String> = emptySet(),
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
            checkpointThreshold = app.unplugMonitor.threshold,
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
        viewModelScope.launch {
            app.unplugMonitor.state.collectLatest { session ->
                _uiState.update { state ->
                    state.copy(unplug = session, unplugDelta = unplugDelta(session, state.forensics))
                }
                session.checkpointId?.let { id ->
                    val snaps = repo.getSavedSnapshots()
                    if (snaps.any { it.id == id }) {
                        _uiState.update { state ->
                            state.copy(
                                savedSnapshots = snaps,
                                selectedBaselineId = id,
                                activeDelta = computeDeltaFor(id, snaps, state.forensics),
                            )
                        }
                    }
                }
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
                    unplugDelta = unplugDelta(state.unplug, snapshot),
                    isRefreshingFull = false,
                    savedSnapshots = snaps,
                    selectedBaselineId = baselineId,
                    activeDelta = delta,
                    quarantineRecords = qRecs,
                )
            }
            // Refresh open detail sheet policy too if one is open
            val inspectedPkg = _uiState.value.inspectedPackage
            if (inspectedPkg != null) {
                val freshEntry = _uiState.value.forensics?.apps?.firstOrNull { it.packageName == inspectedPkg }
                if (freshEntry != null) {
                    _uiState.update { state ->
                        if (state.inspectedPackage == inspectedPkg) {
                            state.copy(inspectedEntryFallback = freshEntry)
                        } else state
                    }
                    loadDetailPolicy(freshEntry)
                } else {
                    val fallback = _uiState.value.inspectedEntryFallback
                        ?.takeIf { it.packageName == inspectedPkg }
                        ?.copy(
                            processes = emptyList(),
                            totalPssKb = 0,
                            totalPrivateDirtyKb = 0,
                            activeWakeLocks = emptyList(),
                            isSuspended = false,
                        )
                    if (fallback != null) {
                        _uiState.update { state ->
                            if (state.inspectedPackage == inspectedPkg) {
                                state.copy(inspectedEntryFallback = fallback)
                            } else state
                        }
                        loadDetailPolicy(fallback)
                    }
                }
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

    fun toggleUnplugCheckpoint(enable: Boolean) {
        setCheckpointThreshold(if (enable) app.unplugMonitor.minimumCharge else null)
    }

    fun setCheckpointThreshold(threshold: Int?) {
        app.unplugMonitor.threshold = threshold
        _uiState.update { it.copy(checkpointThreshold = threshold) }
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
        val existing = _uiState.value.forensics?.apps?.firstOrNull { it.packageName == packageName }
        _uiState.update {
            it.copy(
                inspectedPackage = packageName,
                inspectedEntryFallback = existing,
                detailPolicy = AppDetailPolicyBundle(policy = null, loading = true),
            )
        }
        if (existing != null) {
            loadDetailPolicy(existing)
        } else {
            viewModelScope.launch {
                val fallback = repo.buildFallbackEntry(packageName)
                if (fallback != null) {
                    _uiState.update { state ->
                        if (state.inspectedPackage == packageName) {
                            state.copy(inspectedEntryFallback = fallback)
                        } else state
                    }
                    loadDetailPolicy(fallback)
                } else {
                    _uiState.update { state ->
                        if (state.inspectedPackage == packageName) {
                            state.copy(
                                inspectedPackage = null,
                                inspectedEntryFallback = null,
                                detailPolicy = AppDetailPolicyBundle(policy = null),
                            )
                        } else state
                    }
                }
            }
        }
    }

    fun closeAppInspector() {
        _uiState.update {
            it.copy(
                inspectedPackage = null,
                inspectedEntryFallback = null,
                detailPolicy = AppDetailPolicyBundle(policy = null),
            )
        }
    }

    suspend fun readProcessLogs(process: ProcessSnapshot): String? = repo.readProcessLogs(process)

    private fun loadDetailPolicy(entry: AppForensicsEntry) {
        viewModelScope.launch {
            val policy = repo.getAppPolicy(entry.packageName, entry.uid, entry.userId)
            _uiState.update { state ->
                if (state.inspectedPackage != entry.packageName) state
                else {
                    val syncedFallback = if (policy != null && state.inspectedEntryFallback?.packageName == entry.packageName) {
                        state.inspectedEntryFallback.copy(
                            standbyBucket = policy.standbyBucket,
                            isUserWhitelisted = policy.isUserWhitelisted,
                            isSystemWhitelisted = policy.isSystemWhitelisted,
                            isSuspended = policy.isSuspended,
                        )
                    } else state.inspectedEntryFallback
                    state.copy(
                        inspectedEntryFallback = syncedFallback,
                        detailPolicy = AppDetailPolicyBundle(policy = policy, loading = false),
                    )
                }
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
        if (entry.packageName in _uiState.value.pendingActionPackages) return
        viewModelScope.launch {
            _uiState.update { state ->
                state.copy(
                    pendingActionPackages = state.pendingActionPackages + entry.packageName,
                    detailPolicy = if (state.inspectedPackage == entry.packageName) {
                        state.detailPolicy.copy(actionInFlight = true, statusMessage = null)
                    } else state.detailPolicy,
                )
            }
            val ok = repo.setSuspended(entry.packageName, entry.userId, suspend)
            val msg = if (ok) {
                if (suspend) "Suspended ${entry.appName}." else "Unsuspended ${entry.appName}."
            } else {
                if (suspend) "Failed to suspend ${entry.appName}." else "Failed to unsuspend ${entry.appName}."
            }
            _uiState.update { state ->
                val updatedApps = if (ok) {
                    state.forensics?.apps?.let { apps ->
                        if (apps.any { it.packageName == entry.packageName }) {
                            apps.map { app ->
                                if (app.packageName == entry.packageName) {
                                    app.copy(
                                        isSuspended = suspend,
                                        processes = if (suspend) emptyList() else app.processes,
                                        totalPssKb = if (suspend) 0 else app.totalPssKb,
                                        totalPrivateDirtyKb = if (suspend) 0 else app.totalPrivateDirtyKb,
                                        activeWakeLocks = if (suspend) emptyList() else app.activeWakeLocks,
                                    )
                                } else app
                            }
                        } else if (suspend) {
                            apps + entry.copy(
                                isSuspended = true,
                                processes = emptyList(),
                                totalPssKb = 0,
                                totalPrivateDirtyKb = 0,
                                activeWakeLocks = emptyList(),
                            )
                        } else apps
                    }
                } else null
                val updatedFallback = if (ok && state.inspectedEntryFallback?.packageName == entry.packageName) {
                    state.inspectedEntryFallback.copy(
                        isSuspended = suspend,
                        processes = if (suspend) emptyList() else state.inspectedEntryFallback.processes,
                        totalPssKb = if (suspend) 0 else state.inspectedEntryFallback.totalPssKb,
                        totalPrivateDirtyKb = if (suspend) 0 else state.inspectedEntryFallback.totalPrivateDirtyKb,
                        activeWakeLocks = if (suspend) emptyList() else state.inspectedEntryFallback.activeWakeLocks,
                    )
                } else state.inspectedEntryFallback
                val isInspecting = state.inspectedPackage == entry.packageName
                val updatedPolicy = if (ok && isInspecting) {
                    state.detailPolicy.policy?.copy(isSuspended = suspend)
                } else state.detailPolicy.policy
                state.copy(
                    forensics = if (updatedApps != null) state.forensics?.copy(apps = updatedApps) else state.forensics,
                    inspectedEntryFallback = updatedFallback,
                    pendingActionPackages = state.pendingActionPackages - entry.packageName,
                    snackbarMessage = msg,
                    detailPolicy = if (isInspecting) {
                        state.detailPolicy.copy(
                            policy = updatedPolicy,
                            actionInFlight = false,
                            statusMessage = msg,
                        )
                    } else state.detailPolicy,
                )
            }
            if (ok) {
                delay(250L)
            }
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

    private fun unplugDelta(session: UnplugState, snapshot: FullForensicsSnapshot?): DrainSessionDelta? {
        val base = session.baseline ?: return null
        val now = snapshot?.counters ?: return null
        return SnapshotDeltaCalculator.sinceUnplug(base, now)
    }

    private fun computeDeltaFor(
        baselineId: Long?,
        snapshots: List<ForensicsBaselineSnapshot>,
        forensics: FullForensicsSnapshot?,
    ): DrainSessionDelta? {
        if (baselineId == null || forensics == null) return null
        val base = snapshots.firstOrNull { it.id == baselineId } ?: return null
        val now = forensics.counters
        if (now.timestampMs < base.timestampMs) return SnapshotDeltaCalculator.compute(base, base)
        if (base.statsStartMs > 0 && now.statsStartMs != base.statsStartMs) return null
        return SnapshotDeltaCalculator.compute(base, now)
    }

    companion object {
        private const val PREFS_NAME = "wattwatch_prefs"
        private const val KEY_THEME_MODE = "theme_mode"
    }
}
