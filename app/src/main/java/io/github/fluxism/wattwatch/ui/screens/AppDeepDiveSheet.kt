package io.github.fluxism.wattwatch.ui.screens

import android.app.ActivityManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.fluxism.wattwatch.data.model.AppDetailPolicyBundle
import io.github.fluxism.wattwatch.data.model.AppForensicsEntry
import io.github.fluxism.wattwatch.data.model.GuardrailTier
import io.github.fluxism.wattwatch.data.model.QuarantineLevel
import io.github.fluxism.wattwatch.data.parser.OffenderScorer
import io.github.fluxism.wattwatch.shizuku.AppPolicyState
import io.github.fluxism.wattwatch.shizuku.ProcessSnapshot
import io.github.fluxism.wattwatch.ui.WattWatchViewModel
import io.github.fluxism.wattwatch.ui.components.AppIconBadge
import io.github.fluxism.wattwatch.ui.components.HelpHeading
import io.github.fluxism.wattwatch.ui.components.HelpLink
import io.github.fluxism.wattwatch.ui.components.HelpTopic
import io.github.fluxism.wattwatch.ui.components.MetricWell
import io.github.fluxism.wattwatch.ui.components.OffenderScorePill
import io.github.fluxism.wattwatch.ui.components.StatusPill
import io.github.fluxism.wattwatch.ui.components.SuspendedBadge
import io.github.fluxism.wattwatch.ui.components.TelemetryCard
import io.github.fluxism.wattwatch.ui.theme.WattColors
import io.github.fluxism.wattwatch.ui.theme.WattType

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppDeepDiveSheet(
    entry: AppForensicsEntry,
    policyBundle: AppDetailPolicyBundle,
    viewModel: WattWatchViewModel,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isProtected = entry.guardrailTier == GuardrailTier.PROTECTED
    val livePolicy = policyBundle.policy
    val isSuspended = livePolicy?.isSuspended ?: entry.isSuspended

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = WattColors.CanvasBg,
        contentColor = WattColors.InkPrimary,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppIconBadge(
                    bitmap = viewModel.resolveIcon(entry.packageName),
                    appName = entry.appName,
                    size = 52.dp,
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.appName,
                        style = MaterialTheme.typography.headlineSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${entry.packageName} · UID ${entry.uid} (u${entry.userId})",
                        style = WattType.MicroMono,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (isSuspended) {
                        Spacer(Modifier.height(4.dp))
                        SuspendedBadge()
                    }
                }
                HelpLink(HelpTopic.PROCESSES, showIcon = false) {
                    OffenderScorePill(score = entry.offenderScore)
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = WattColors.InkMuted)
                }
            }

            if (policyBundle.loading || policyBundle.actionInFlight) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(999.dp)),
                    color = WattColors.Cobalt,
                    trackColor = WattColors.CobaltSoft,
                )
            }

            // 2x2 telemetry summary grid (spacious, never truncates on compact screens)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MetricWell(
                        help = HelpTopic.ENERGY,
                        label = "Energy Draw",
                        value = if (entry.energyMah >= 10.0) "${"%.0f".format(entry.energyMah)} mAh"
                        else "${"%.1f".format(entry.energyMah)} mAh",
                        subtext = "CPU ${"%.1f".format(entry.cpuPct)}%",
                        modifier = Modifier.weight(1f),
                    )
                    MetricWell(
                        help = HelpTopic.MEMORY,
                        label = "Memory (PSS)",
                        value = if (entry.totalPssKb > 0) "${"%.0f".format(entry.totalRamMb)} MB" else "0 MB",
                        valueColor = WattColors.Violet,
                        subtext = "${entry.processes.size} active proc(s)",
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MetricWell(
                        help = HelpTopic.LOCKS,
                        label = "Cumulative Wakelocks",
                        value = OffenderScorer.formatCompactDuration(entry.cumulativeWakeLockMs),
                        valueColor = if (entry.hasLongWakeLock) WattColors.Crimson else WattColors.InkPrimary,
                        subtext = "${entry.activeWakeLocks.size} currently held",
                        modifier = Modifier.weight(1f),
                    )
                    MetricWell(
                        help = HelpTopic.ATTRIBUTION,
                        label = "Alarm Wakeups",
                        value = entry.alarmWakeups.toString(),
                        subtext = "${entry.pendingAlarms} pending · ${entry.scheduledJobCount} jobs",
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            // Quarantine Presets & Guardrail Notice
            TelemetryCard {
                HelpLink(HelpTopic.PRESETS, Modifier.fillMaxWidth()) {
                    Text(HelpTopic.PRESETS.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    when (entry.guardrailTier) {
                        GuardrailTier.PROTECTED -> StatusPill("Protected", WattColors.Emerald, WattColors.EmeraldSoft, icon = Icons.Rounded.Lock)
                        GuardrailTier.CAUTION -> StatusPill("Caution", WattColors.Amber, WattColors.AmberSoft)
                        GuardrailTier.SAFE -> StatusPill("Standard", WattColors.Cobalt, WattColors.CobaltSoft, icon = Icons.Rounded.Shield)
                    }
                }
                Spacer(Modifier.height(8.dp))

                if (isProtected) {
                    Text(
                        text = "WattWatch locks this app against changes to protect core Android functionality.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                } else {
                    Text(
                        text = "Presets take effect immediately—tap the info icon to compare them before choosing.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = { viewModel.applyQuarantine(entry, QuarantineLevel.SOFT_THROTTLE) },
                            enabled = !policyBundle.actionInFlight,
                            modifier = Modifier.weight(1f),
                            border = BorderStroke(1.dp, WattColors.CobaltBorder),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(vertical = 10.dp),
                        ) {
                            Text("Soft", color = WattColors.CobaltDark)
                        }
                        Button(
                            onClick = { viewModel.applyQuarantine(entry, QuarantineLevel.STRICT_QUARANTINE) },
                            enabled = !policyBundle.actionInFlight,
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = WattColors.Crimson),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(vertical = 10.dp),
                        ) {
                            Text("Strict")
                        }
                        Button(
                            onClick = { viewModel.applyQuarantine(entry, QuarantineLevel.DEEP_FREEZE) },
                            enabled = !policyBundle.actionInFlight,
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = WattColors.Violet),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(vertical = 10.dp),
                        ) {
                            Text("Freeze")
                        }
                    }

                    if (entry.isQuarantined) {
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = { viewModel.restoreQuarantine(entry.packageName) },
                            enabled = !policyBundle.actionInFlight,
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = WattColors.Emerald),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Restore Pre-Quarantine Defaults")
                        }
                    }
                }
            }

            // Granular OS Policy Controls (via Shizuku Binder IPC)
            if (!isProtected) {
                TelemetryCard {
                    HelpHeading(HelpTopic.CONTROLS)
                    Spacer(Modifier.height(10.dp))

                    val currentBucket = livePolicy?.standbyBucket ?: entry.standbyBucket
                    HelpHeading(HelpTopic.BUCKETS, style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.height(6.dp))
                    val buckets = listOf(
                        AppPolicyState.BUCKET_ACTIVE to "Active",
                        AppPolicyState.BUCKET_WORKING_SET to "Working",
                        AppPolicyState.BUCKET_FREQUENT to "Frequent",
                        AppPolicyState.BUCKET_RARE to "Rare",
                        AppPolicyState.BUCKET_RESTRICTED to "Restricted",
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        buckets.forEach { (code, label) ->
                            val selected = currentBucket == code
                            FilterChip(
                                selected = selected,
                                enabled = !policyBundle.actionInFlight,
                                onClick = { viewModel.setStandbyBucket(entry, code) },
                                label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = if (code == AppPolicyState.BUCKET_RESTRICTED)
                                        WattColors.CrimsonSoft else WattColors.CobaltSoft,
                                    selectedLabelColor = if (code == AppPolicyState.BUCKET_RESTRICTED)
                                        WattColors.Crimson else WattColors.CobaltDark,
                                ),
                            )
                        }
                    }

                    HorizontalDivider(color = WattColors.BorderHairline, modifier = Modifier.padding(vertical = 10.dp))

                    val runAnyAllowed = (livePolicy?.runAnyInBackgroundMode ?: AppPolicyState.MODE_DEFAULT) != AppPolicyState.MODE_IGNORED
                    PolicySwitchRow(
                        help = HelpTopic.BACKGROUND,
                        subtitle = "Run tasks while the app isn’t open",
                        checked = runAnyAllowed,
                        enabled = !policyBundle.actionInFlight,
                        onCheckedChange = { allow ->
                            viewModel.toggleAppOp(entry, "RUN_ANY_IN_BACKGROUND", AppPolicyState.OP_RUN_ANY_IN_BACKGROUND, allow)
                        },
                    )

                    val wakeLockAllowed = (livePolicy?.wakeLockMode ?: AppPolicyState.MODE_DEFAULT) != AppPolicyState.MODE_IGNORED
                    PolicySwitchRow(
                        help = HelpTopic.WAKE_PERMISSION,
                        subtitle = "Prevent the CPU from sleeping",
                        checked = wakeLockAllowed,
                        enabled = !policyBundle.actionInFlight,
                        onCheckedChange = { allow ->
                            viewModel.toggleAppOp(entry, "WAKE_LOCK", AppPolicyState.OP_WAKE_LOCK, allow)
                        },
                    )

                    val isSystemExempt = livePolicy?.isSystemWhitelisted == true || entry.isSystemWhitelisted
                    val dozeWhitelisted = (livePolicy?.isUserWhitelisted ?: entry.isUserWhitelisted) || isSystemExempt
                    PolicySwitchRow(
                        help = HelpTopic.DOZE,
                        subtitle = if (isSystemExempt) "Managed by Android (locked)"
                        else "Bypass Android’s Doze idle limits",
                        checked = dozeWhitelisted,
                        enabled = !policyBundle.actionInFlight && !isSystemExempt,
                        onCheckedChange = { wl -> viewModel.toggleDozeWhitelist(entry, wl) },
                    )

                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = { viewModel.forceStopApp(entry) },
                            enabled = !policyBundle.actionInFlight,
                            modifier = Modifier.weight(1f),
                            border = BorderStroke(1.dp, WattColors.CrimsonBorder),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null, tint = WattColors.Crimson, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Force Stop", color = WattColors.Crimson)
                        }
                        if (isSuspended) {
                            Button(
                                onClick = { viewModel.toggleSuspended(entry, false) },
                                enabled = !policyBundle.actionInFlight,
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = WattColors.Violet),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Unsuspend")
                            }
                        } else {
                            OutlinedButton(
                                onClick = { viewModel.toggleSuspended(entry, true) },
                                enabled = !policyBundle.actionInFlight,
                                modifier = Modifier.weight(1f),
                                border = BorderStroke(1.dp, WattColors.VioletBorder),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Icon(Icons.Rounded.AcUnit, contentDescription = null, tint = WattColors.Violet, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Suspend App", color = WattColors.Violet)
                            }
                        }
                    }
                }
            }

            // Evidence: Active Wakelocks
            if (entry.activeWakeLocks.isNotEmpty()) {
                TelemetryCard(borderColor = WattColors.CrimsonBorder) {
                    HelpHeading(HelpTopic.LOCKS, title = "Currently Held Wakelocks (${entry.activeWakeLocks.size})")
                    Spacer(Modifier.height(8.dp))
                    entry.activeWakeLocks.forEach { wl ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(wl.tag, style = WattType.CompactMono, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text("${wl.type} · PID ${wl.pid}", style = MaterialTheme.typography.labelSmall)
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = OffenderScorer.formatCompactDuration(wl.durationMs),
                                style = WattType.CompactMono.copy(color = WattColors.Crimson, fontWeight = FontWeight.Bold),
                            )
                        }
                    }
                }
            }

            // Evidence: Live Running Processes
            if (entry.processes.isNotEmpty()) {
                TelemetryCard {
                    HelpHeading(HelpTopic.MEMORY, title = "Running Processes (${entry.processes.size})")
                    Spacer(Modifier.height(8.dp))
                    entry.processes.forEach { p ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(WattColors.CanvasBg)
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(p.processName, style = WattType.CompactMono, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("PID ${p.pid} · ${importanceLabel(p.importance)}", style = MaterialTheme.typography.labelSmall)
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(horizontalAlignment = Alignment.End) {
                                Text("${"%.1f".format(p.totalPssKb / 1024.0)} MB PSS", style = WattType.CompactMono.copy(color = WattColors.Violet))
                                Text("${"%.1f".format(p.totalPrivateDirtyKb / 1024.0)} MB dirty", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                    }
                }
            }

            ProcessLogcat(entry.processes, viewModel)

            // Evidence: Cumulative Wakelocks & Alarms
            if (entry.cumulativeWakeLocks.isNotEmpty() || entry.alarmStats != null) {
                TelemetryCard {
                    HelpHeading(HelpTopic.ATTRIBUTION, title = "Forensic History")
                    if (entry.cumulativeWakeLocks.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text("Top Cumulative Wakelocks", style = MaterialTheme.typography.labelMedium)
                        Spacer(Modifier.height(4.dp))
                        entry.cumulativeWakeLocks.take(5).forEach { wl ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(wl.tag, style = WattType.MicroMono, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                Spacer(Modifier.width(8.dp))
                                Text("${OffenderScorer.formatCompactDuration(wl.partialMs)} (${wl.partialCount}x)", style = WattType.MicroMono.copy(color = WattColors.InkPrimary))
                            }
                        }
                    }
                    entry.alarmStats?.topAlarmTags?.takeIf { it.isNotEmpty() }?.let { tags ->
                        Spacer(Modifier.height(10.dp))
                        Text("Top Alarm Tags", style = MaterialTheme.typography.labelMedium)
                        Spacer(Modifier.height(4.dp))
                        tags.take(5).forEach { tag ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    tag.tag.removePrefix("*walarm*:").removePrefix("*alarm*:"),
                                    style = WattType.MicroMono,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("${tag.wakeups} wakes / ${tag.totalAlarms}", style = WattType.MicroMono.copy(color = WattColors.InkPrimary))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PolicySwitchRow(
    help: HelpTopic,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        HelpLink(help, Modifier.weight(1f)) {
            Column(modifier = Modifier.weight(1f)) {
                Text(help.title, style = MaterialTheme.typography.titleSmall)
                Text(subtitle, style = MaterialTheme.typography.bodySmall)
            }
        }
        Spacer(Modifier.width(8.dp))
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                checkedTrackColor = WattColors.Cobalt,
                uncheckedThumbColor = if (WattColors.isDark) WattColors.InkMuted else Color.White,
                uncheckedTrackColor = WattColors.SurfaceHover,
                uncheckedBorderColor = WattColors.BorderStrong,
                disabledCheckedThumbColor = MaterialTheme.colorScheme.onPrimary,
                disabledCheckedTrackColor = WattColors.Cobalt.copy(alpha = 0.45f),
            ),
        )
    }
}

private fun importanceLabel(importance: Int): String = when {
    importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND -> "Foreground"
    importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE -> "Foreground Service"
    importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE -> "Visible"
    importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_PERCEPTIBLE -> "Perceptible"
    importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_SERVICE -> "Background Service"
    else -> "Cached"
}

@Composable
private fun ProcessLogcat(processes: List<ProcessSnapshot>, viewModel: WattWatchViewModel) {
    TelemetryCard {
        if (processes.isEmpty()) {
            HelpHeading(HelpTopic.LOGCAT, title = "Logcat")
            Text("No running processes in this snapshot.", style = MaterialTheme.typography.bodySmall)
            return@TelemetryCard
        }

        var selectedPid by remember { mutableIntStateOf(processes.first().pid) }
        val process = processes.firstOrNull { it.pid == selectedPid } ?: processes.first()
        if (processes.size > 1) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                processes.forEach { item ->
                    FilterChip(
                        selected = item.pid == process.pid,
                        onClick = { selectedPid = item.pid },
                        label = { Text("PID ${item.pid}") },
                    )
                }
            }
        }

        var refresh by remember { mutableIntStateOf(0) }
        // Discard the previous text and scroll position on every process change or refresh.
        key(process.uid, process.pid, process.processName, refresh) {
            val logs by produceState<String?>(initialValue = null) {
                value = viewModel.readProcessLogs(process)?.ifBlank { "No recent log entries." }
                    ?: "Logs are unavailable—check that Shizuku is connected and refresh the process list."
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                HelpHeading(HelpTopic.LOGCAT, Modifier.weight(1f), "Logcat · PID ${process.pid}")
                Spacer(Modifier.width(8.dp))
                OutlinedButton(onClick = { refresh++ }, enabled = logs != null) {
                    Text("Refresh")
                }
            }
            Text(process.processName, style = WattType.CompactMono)
            Spacer(Modifier.height(8.dp))
            SelectionContainer {
                Text(
                    text = logs ?: "Loading logs…",
                    style = WattType.MicroMono.copy(color = WattColors.InkPrimary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 300.dp)
                        .background(WattColors.CanvasBg, RoundedCornerShape(10.dp))
                        .verticalScroll(rememberScrollState(), reverseScrolling = true)
                        .padding(10.dp),
                )
            }
        }
    }
}
