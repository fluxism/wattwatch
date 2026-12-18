package io.github.fluxism.wattwatch.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.fluxism.wattwatch.data.model.AppForensicsEntry
import io.github.fluxism.wattwatch.data.model.GuardrailTier
import io.github.fluxism.wattwatch.data.model.QuarantineLevel
import io.github.fluxism.wattwatch.data.model.QuarantineRecord
import io.github.fluxism.wattwatch.ui.WattWatchUiState
import io.github.fluxism.wattwatch.ui.WattWatchViewModel
import io.github.fluxism.wattwatch.ui.components.AppIconBadge
import io.github.fluxism.wattwatch.ui.components.HelpHeading
import io.github.fluxism.wattwatch.ui.components.HelpTopic
import io.github.fluxism.wattwatch.ui.components.OffenderScorePill
import io.github.fluxism.wattwatch.ui.components.SectionHeader
import io.github.fluxism.wattwatch.ui.components.StatusPill
import io.github.fluxism.wattwatch.ui.components.SuspendedBadge
import io.github.fluxism.wattwatch.ui.components.TelemetryCard
import io.github.fluxism.wattwatch.ui.components.standbyBucketShortName
import io.github.fluxism.wattwatch.ui.theme.WattColors
import io.github.fluxism.wattwatch.ui.theme.WattType
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun QuarantineScreen(
    state: WattWatchUiState,
    viewModel: WattWatchViewModel,
    modifier: Modifier = Modifier,
) {
    val activeRecords = state.quarantineRecords
    val activePkgs = remember(activeRecords) { activeRecords.map { it.packageName }.toSet() }
    val suspendedApps = remember(state.forensics) {
        state.forensics?.apps.orEmpty().filter { it.isSuspended }
    }
    val suspendedPkgs = remember(suspendedApps) { suspendedApps.map { it.packageName }.toSet() }
    val standaloneSuspendedApps = remember(suspendedApps, activePkgs) {
        suspendedApps.filter { it.packageName !in activePkgs }
    }
    val recommendations = remember(state.forensics, activePkgs) {
        state.forensics?.apps.orEmpty()
            .filter { app ->
                app.packageName !in activePkgs &&
                    !app.isSuspended &&
                    app.guardrailTier != GuardrailTier.PROTECTED &&
                    (app.offenderScore >= 22 || app.hasLongWakeLock || app.isUserWhitelisted)
            }
            .sortedByDescending { it.offenderScore + if (it.hasLongWakeLock) 40 else 0 }
            .take(12)
    }

    var showRestoreAllDialog by remember { mutableStateOf(false) }

    if (showRestoreAllDialog) {
        AlertDialog(
            onDismissRequest = { showRestoreAllDialog = false },
            containerColor = WattColors.SurfaceCard,
            title = { Text("Restore All Quarantined Apps?") },
            text = {
                Text(
                    "WattWatch will restore the saved original Standby Bucket, AppOps modes, Doze whitelist, and suspension state for all ${activeRecords.size} quarantined app(s)."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showRestoreAllDialog = false
                        viewModel.restoreAllQuarantined()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = WattColors.Cobalt),
                ) {
                    Text("Restore All")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRestoreAllDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // 1. Quarantine Shield Overview Header
        item(key = "shield_header") {
            val headerTitle = when {
                activeRecords.isNotEmpty() && standaloneSuspendedApps.isNotEmpty() ->
                    "${activeRecords.size} Quarantined · ${standaloneSuspendedApps.size} Suspended"
                activeRecords.isNotEmpty() -> "${activeRecords.size} App(s) Contained"
                standaloneSuspendedApps.isNotEmpty() -> "${standaloneSuspendedApps.size} App(s) Suspended"
                else -> "No Apps Quarantined"
            }
            val headerBg = when {
                activeRecords.isNotEmpty() -> WattColors.CobaltSoft
                standaloneSuspendedApps.isNotEmpty() -> WattColors.VioletSoft
                else -> WattColors.SurfaceCard
            }
            val headerBorder = when {
                activeRecords.isNotEmpty() -> WattColors.CobaltBorder
                standaloneSuspendedApps.isNotEmpty() -> WattColors.VioletBorder
                else -> WattColors.BorderHairline
            }
            val headerTitleColor = when {
                activeRecords.isNotEmpty() -> WattColors.CobaltDark
                standaloneSuspendedApps.isNotEmpty() -> WattColors.Violet
                else -> WattColors.InkPrimary
            }
            TelemetryCard(
                containerColor = headerBg,
                borderColor = headerBorder,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        HelpHeading(
                            HelpTopic.RESTORE,
                            title = headerTitle,
                            style = MaterialTheme.typography.titleMedium.copy(color = headerTitleColor),
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "Presets save an app’s original settings for one-tap rollback; individual switches take effect without a restore point.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    if (activeRecords.isNotEmpty()) {
                        Spacer(Modifier.width(10.dp))
                        OutlinedButton(
                            onClick = { showRestoreAllDialog = true },
                            border = BorderStroke(1.dp, WattColors.CobaltBorder),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(16.dp), tint = WattColors.CobaltDark)
                            Spacer(Modifier.width(4.dp))
                            Text("Restore All", color = WattColors.CobaltDark)
                        }
                    }
                }
            }
        }

        // 2. Currently Quarantined Apps
        if (activeRecords.isNotEmpty()) {
            item(key = "active_header") {
                SectionHeader(
                    help = HelpTopic.RESTORE,
                    title = "Active Quarantine",
                    subtitle = "Tap Restore Original to roll back to the settings saved before the first preset.",
                )
            }
            items(activeRecords, key = { "q_${it.packageName}" }) { record ->
                QuarantineActiveCard(
                    record = record,
                    appName = viewModel.resolveName(record.packageName),
                    icon = viewModel.resolveIcon(record.packageName),
                    isSuspended = record.packageName in suspendedPkgs,
                    onInspect = { viewModel.openAppInspector(record.packageName) },
                    onRestore = { viewModel.restoreQuarantine(record.packageName) },
                )
            }
        }

        // 2b. Standalone Suspended Apps (not in quarantine_records)
        if (standaloneSuspendedApps.isNotEmpty()) {
            item(key = "suspended_header") {
                SectionHeader(
                    help = HelpTopic.RESTORE,
                    title = "Suspended Apps",
                    subtitle = "Paused via Android package manager · tap Unsuspend to re-enable",
                )
            }
            items(standaloneSuspendedApps, key = { "susp_${it.packageName}" }) { app ->
                SuspendedAppCard(
                    entry = app,
                    icon = viewModel.resolveIcon(app.packageName),
                    isActionInFlight = app.packageName in state.pendingActionPackages,
                    onInspect = { viewModel.openAppInspector(app.packageName) },
                    onUnsuspend = { viewModel.toggleSuspended(app, false) },
                )
            }
        }

        // 3. Recommended Offenders to Contain
        item(key = "rec_header") {
            SectionHeader(
                help = HelpTopic.TARGETS,
                title = "Recommended Targets",
                subtitle = "Tap an app to review its activity first—the preset buttons below take effect immediately.",
            )
        }

        if (recommendations.isEmpty()) {
            item(key = "rec_empty") {
                if (state.forensics == null) {
                    TelemetryCard(
                        containerColor = WattColors.CobaltSoft,
                        borderColor = WattColors.CobaltBorder,
                    ) {
                        Text(
                            text = "Shizuku Required for Quarantine Controls",
                            style = MaterialTheme.typography.titleSmall.copy(color = WattColors.CobaltDark),
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Android blocks regular apps from analyzing drain offenders or throttling background apps. Install and start the free Shizuku helper app (no root or PC needed) from the Live Pulse tab.",
                            style = MaterialTheme.typography.bodySmall.copy(color = WattColors.InkPrimary),
                        )
                        Spacer(Modifier.height(10.dp))
                        androidx.compose.material3.Button(
                            onClick = { viewModel.selectTab(io.github.fluxism.wattwatch.ui.AppTab.PULSE) },
                            colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = WattColors.Cobalt),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text("Open Shizuku Setup")
                        }
                    }
                } else {
                    TelemetryCard {
                        Text(
                            text = "Everything looks healthy — no high-offender user apps detected right now.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Spacer(Modifier.height(12.dp))
                        OutlinedButton(
                            onClick = { viewModel.selectTab(io.github.fluxism.wattwatch.ui.AppTab.PROCESSES) },
                            border = BorderStroke(1.dp, WattColors.CobaltBorder),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text("Browse All Processes to Throttle", color = WattColors.CobaltDark)
                        }
                    }
                }
            }
        } else {
            items(recommendations, key = { "rec_${it.packageName}" }) { app ->
                RecommendedTargetCard(
                    entry = app,
                    icon = viewModel.resolveIcon(app.packageName),
                    onInspect = { viewModel.openAppInspector(app.packageName) },
                    onSoftThrottle = { viewModel.applyQuarantine(app, QuarantineLevel.SOFT_THROTTLE) },
                    onStrictQuarantine = { viewModel.applyQuarantine(app, QuarantineLevel.STRICT_QUARANTINE) },
                )
            }
        }

        // 4. Safety Guardrail Info Card
        item(key = "guardrail_note") {
            TelemetryCard(
                containerColor = WattColors.CanvasBg,
                borderColor = WattColors.BorderHairline,
            ) {
                Row(verticalAlignment = Alignment.Top) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = WattColors.Emerald,
                        modifier = Modifier.size(18.dp).padding(top = 2.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Column {
                        HelpHeading(HelpTopic.SAFETY, title = "Protected Apps", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "Core services like Phone, Settings, and Shizuku are locked against changes so your device stays usable, though other apps may still matter to you.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuarantineActiveCard(
    record: QuarantineRecord,
    appName: String,
    icon: android.graphics.Bitmap?,
    isSuspended: Boolean,
    onInspect: () -> Unit,
    onRestore: () -> Unit,
) {
    val dateLabel = remember(record.appliedAtMs) {
        SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(record.appliedAtMs))
    }
    val (fg, bg) = when (record.level) {
        QuarantineLevel.DEEP_FREEZE -> WattColors.Violet to WattColors.VioletSoft
        QuarantineLevel.STRICT_QUARANTINE -> WattColors.Crimson to WattColors.CrimsonSoft
        else -> WattColors.Cobalt to WattColors.CobaltSoft
    }

    TelemetryCard(
        contentPadding = 14.dp,
        borderColor = fg.copy(alpha = 0.35f),
        onClick = onInspect,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppIconBadge(bitmap = icon, appName = appName, size = 42.dp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(appName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(record.packageName, style = WattType.MicroMono, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(8.dp))
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                StatusPill(text = record.level.label, fgColor = fg, bgColor = bg, icon = Icons.Rounded.Shield)
                if (isSuspended) {
                    SuspendedBadge()
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Reason: ${record.reason} · Since $dateLabel",
            style = MaterialTheme.typography.bodySmall,
        )
        Text(
            text = "Saved baseline: Bucket ${standbyBucketShortName(record.origStandbyBucket)}" +
                if (record.origUserWhitelisted) " · Was Doze whitelisted" else "",
            style = WattType.MicroMono,
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = onRestore,
                colors = ButtonDefaults.buttonColors(containerColor = WattColors.Emerald),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Restore Original")
            }
            OutlinedButton(
                onClick = onInspect,
                border = BorderStroke(1.dp, WattColors.BorderHairline),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text("Adjust", color = WattColors.InkPrimary)
            }
        }
    }
}

@Composable
private fun SuspendedAppCard(
    entry: AppForensicsEntry,
    icon: android.graphics.Bitmap?,
    isActionInFlight: Boolean,
    onInspect: () -> Unit,
    onUnsuspend: () -> Unit,
) {
    TelemetryCard(
        contentPadding = 14.dp,
        borderColor = WattColors.VioletBorder,
        onClick = onInspect,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppIconBadge(bitmap = icon, appName = entry.appName, size = 42.dp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(entry.appName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text = "${entry.packageName} · UID ${entry.uid} (u${entry.userId})",
                    style = WattType.MicroMono,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            SuspendedBadge()
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = onUnsuspend,
                enabled = !isActionInFlight,
                colors = ButtonDefaults.buttonColors(containerColor = WattColors.Violet),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (isActionInFlight) "Unsuspending…" else "Unsuspend")
            }
            OutlinedButton(
                onClick = onInspect,
                border = BorderStroke(1.dp, WattColors.BorderHairline),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text("Inspect", color = WattColors.InkPrimary)
            }
        }
    }
}

@Composable
private fun RecommendedTargetCard(
    entry: AppForensicsEntry,
    icon: android.graphics.Bitmap?,
    onInspect: () -> Unit,
    onSoftThrottle: () -> Unit,
    onStrictQuarantine: () -> Unit,
) {
    TelemetryCard(
        contentPadding = 14.dp,
        borderColor = if (entry.hasLongWakeLock) WattColors.CrimsonBorder else WattColors.BorderHairline,
        onClick = onInspect,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppIconBadge(bitmap = icon, appName = entry.appName, size = 42.dp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(entry.appName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (entry.guardrailTier == GuardrailTier.CAUTION) {
                        StatusPill("Caution", WattColors.Amber, WattColors.AmberSoft)
                    }
                }
                Text(
                    text = entry.offenderReasons.joinToString(" · ").ifBlank {
                        if (entry.isUserWhitelisted) "Bypasses Android Doze whitelist" else entry.packageName
                    },
                    style = MaterialTheme.typography.bodySmall.copy(
                        color = if (entry.hasLongWakeLock) WattColors.Crimson else WattColors.InkSecondary,
                        fontWeight = if (entry.hasLongWakeLock) FontWeight.Medium else FontWeight.Normal,
                    ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            OffenderScorePill(score = entry.offenderScore)
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = onSoftThrottle,
                border = BorderStroke(1.dp, WattColors.CobaltBorder),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text("Soft Throttle", style = MaterialTheme.typography.labelMedium.copy(color = WattColors.CobaltDark))
            }
            Button(
                onClick = onStrictQuarantine,
                colors = ButtonDefaults.buttonColors(containerColor = WattColors.Crimson),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text("Strict Quarantine", style = MaterialTheme.typography.labelMedium.copy(color = MaterialTheme.colorScheme.onPrimary))
            }
        }
    }
}
