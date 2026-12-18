package io.github.fluxism.wattwatch.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import io.github.fluxism.wattwatch.data.parser.OffenderScorer
import io.github.fluxism.wattwatch.ui.ProcessFilter
import io.github.fluxism.wattwatch.ui.ProcessSort
import io.github.fluxism.wattwatch.ui.WattWatchUiState
import io.github.fluxism.wattwatch.ui.WattWatchViewModel
import io.github.fluxism.wattwatch.ui.components.ActiveWakeLockDot
import io.github.fluxism.wattwatch.ui.components.AppIconBadge
import io.github.fluxism.wattwatch.ui.components.HelpLink
import io.github.fluxism.wattwatch.ui.components.HelpTopic
import io.github.fluxism.wattwatch.ui.components.MetricWell
import io.github.fluxism.wattwatch.ui.components.OffenderScorePill
import io.github.fluxism.wattwatch.ui.components.QuarantinedBadge
import io.github.fluxism.wattwatch.ui.components.StandbyBucketChip
import io.github.fluxism.wattwatch.ui.components.SuspendedBadge
import io.github.fluxism.wattwatch.ui.components.TelemetryCard
import io.github.fluxism.wattwatch.ui.theme.WattColors
import io.github.fluxism.wattwatch.ui.theme.WattType

@Composable
fun ProcessExplorerScreen(
    state: WattWatchUiState,
    viewModel: WattWatchViewModel,
    modifier: Modifier = Modifier,
) {
    val allApps = state.forensics?.apps.orEmpty()
    val filtered = remember(allApps, state.processQuery, state.processFilter, state.processSort) {
        val q = state.processQuery.trim().lowercase()
        allApps.filter { app ->
            val matchesFilter = when (state.processFilter) {
                ProcessFilter.ALL -> true
                ProcessFilter.USER -> !app.isSystemApp
                ProcessFilter.SUSPENDED -> app.isSuspended
                ProcessFilter.WAKELOCK -> app.hasActiveWakeLock || app.cumulativeWakeLockMs >= 60_000L
                ProcessFilter.QUARANTINED -> app.isQuarantined
                ProcessFilter.SYSTEM -> app.isSystemApp
            }
            val matchesQuery = q.isEmpty() ||
                app.appName.lowercase().contains(q) ||
                app.packageName.lowercase().contains(q)
            matchesFilter && matchesQuery
        }.let { list ->
            when (state.processSort) {
                ProcessSort.OFFENDER -> list.sortedWith(
                    compareByDescending<AppForensicsEntry> { it.offenderScore }
                        .thenByDescending { it.energyMah }
                        .thenByDescending { it.isSuspended }
                        .thenByDescending { it.totalPssKb }
                )
                ProcessSort.RAM -> list.sortedByDescending { it.totalPssKb }
                ProcessSort.CPU -> list.sortedByDescending { it.cpuPct }
                ProcessSort.ENERGY -> list.sortedByDescending { it.energyMah }
                ProcessSort.WAKELOCK -> list.sortedByDescending {
                    maxOf(it.activeWakeLocks.maxOfOrNull { w -> w.durationMs } ?: 0L, it.cumulativeWakeLockMs)
                }
            }
        }
    }

    val totalProcs = allApps.sumOf { it.processes.size }
    val totalRamGb = allApps.sumOf { it.totalPssKb } / (1024.0 * 1024.0)
    val activeWlCount = allApps.count { it.hasActiveWakeLock }
    val suspendedCount = allApps.count { it.isSuspended }

    var sortMenuExpanded by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxSize()) {
        // Sticky search + filter + sort bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(WattColors.CanvasBg)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = state.processQuery,
                    onValueChange = viewModel::setProcessQuery,
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Find an app…", style = MaterialTheme.typography.bodyMedium) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = WattColors.InkMuted) },
                    trailingIcon = {
                        if (state.processQuery.isNotEmpty()) {
                            IconButton(onClick = { viewModel.setProcessQuery("") }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear", tint = WattColors.InkMuted)
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = WattColors.SurfaceCard,
                        unfocusedContainerColor = WattColors.SurfaceCard,
                        focusedBorderColor = WattColors.Cobalt,
                        unfocusedBorderColor = WattColors.BorderHairline,
                    ),
                )

                Box {
                    Surface(
                        onClick = { sortMenuExpanded = true },
                        shape = RoundedCornerShape(14.dp),
                        color = WattColors.SurfaceCard,
                        border = BorderStroke(1.dp, WattColors.BorderHairline),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 15.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(Icons.Rounded.SwapVert, contentDescription = "Sort", tint = WattColors.Cobalt, modifier = Modifier.size(18.dp))
                            Text(
                                text = state.processSort.label.substringBefore(' '),
                                style = MaterialTheme.typography.labelMedium.copy(color = WattColors.InkPrimary),
                            )
                        }
                    }
                    DropdownMenu(
                        expanded = sortMenuExpanded,
                        onDismissRequest = { sortMenuExpanded = false },
                        containerColor = WattColors.SurfaceCard,
                    ) {
                        ProcessSort.entries.forEach { option ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        option.label,
                                        fontWeight = if (option == state.processSort) FontWeight.Bold else FontWeight.Normal,
                                        color = if (option == state.processSort) WattColors.Cobalt else WattColors.InkPrimary,
                                    )
                                },
                                onClick = {
                                    viewModel.setProcessSort(option)
                                    sortMenuExpanded = false
                                }
                            )
                        }
                    }
                }
                HelpLink(HelpTopic.PROCESSES)
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ProcessFilter.entries.forEach { f ->
                    val selected = f == state.processFilter
                    val isSuspendedChip = f == ProcessFilter.SUSPENDED
                    val chipLabel = if (isSuspendedChip && suspendedCount > 0) {
                        "${f.label} ($suspendedCount)"
                    } else {
                        f.label
                    }
                    FilterChip(
                        selected = selected,
                        onClick = { viewModel.setProcessFilter(f) },
                        label = { Text(chipLabel, style = MaterialTheme.typography.labelMedium) },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = WattColors.SurfaceCard,
                            selectedContainerColor = if (isSuspendedChip) WattColors.VioletSoft else WattColors.CobaltSoft,
                            selectedLabelColor = if (isSuspendedChip) WattColors.Violet else WattColors.CobaltDark,
                            labelColor = if (isSuspendedChip && suspendedCount > 0) WattColors.Violet else WattColors.InkSecondary,
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            borderColor = if (isSuspendedChip && suspendedCount > 0) WattColors.VioletBorder else WattColors.BorderHairline,
                            selectedBorderColor = if (isSuspendedChip) WattColors.VioletBorder else WattColors.CobaltBorder,
                        ),
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "summary_ribbon") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    MetricWell(
                        help = HelpTopic.MEMORY,
                        label = "Running PIDs",
                        value = totalProcs.toString(),
                        modifier = Modifier.weight(1f),
                    )
                    MetricWell(
                        help = HelpTopic.MEMORY,
                        label = "Tracked PSS",
                        value = "${"%.2f".format(totalRamGb)} GB",
                        valueColor = WattColors.Violet,
                        modifier = Modifier.weight(1f),
                    )
                    MetricWell(
                        help = HelpTopic.LOCKS,
                        label = "Active WL Apps",
                        value = activeWlCount.toString(),
                        valueColor = if (activeWlCount > 0) WattColors.Crimson else WattColors.Emerald,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            if (filtered.isEmpty()) {
                item(key = "empty") {
                    if (allApps.isEmpty()) {
                        TelemetryCard(
                            containerColor = WattColors.CobaltSoft,
                            borderColor = WattColors.CobaltBorder,
                        ) {
                            Text(
                                text = "Shizuku Required to Inspect Processes",
                                style = MaterialTheme.typography.titleSmall.copy(color = WattColors.CobaltDark),
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Android blocks regular apps from inspecting running processes and memory. Install and start the free Shizuku helper app (no root or PC needed) from the Live Pulse tab.",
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
                                text = if (state.processFilter == ProcessFilter.SUSPENDED) {
                                    "No suspended apps right now."
                                } else {
                                    "No apps match your current filter."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
            } else {
                items(filtered, key = { it.packageName }) { entry ->
                    ProcessAppRow(
                        entry = entry,
                        icon = viewModel.resolveIcon(entry.packageName),
                        isActionInFlight = entry.packageName in state.pendingActionPackages,
                        onClick = { viewModel.openAppInspector(entry.packageName) },
                        onUnsuspend = { viewModel.toggleSuspended(entry, false) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ProcessAppRow(
    entry: AppForensicsEntry,
    icon: android.graphics.Bitmap?,
    isActionInFlight: Boolean,
    onClick: () -> Unit,
    onUnsuspend: () -> Unit,
) {
    TelemetryCard(
        contentPadding = 14.dp,
        borderColor = when {
            entry.hasLongWakeLock -> WattColors.CrimsonBorder
            entry.isSuspended -> WattColors.VioletBorder
            else -> WattColors.BorderHairline
        },
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppIconBadge(bitmap = icon, appName = entry.appName, size = 44.dp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = entry.appName,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (entry.hasActiveWakeLock) ActiveWakeLockDot()
                    if (entry.isQuarantined) QuarantinedBadge(entry.quarantineRecord?.level?.label?.substringBefore(' ') ?: "Shield")
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = entry.packageName,
                    style = WattType.MicroMono,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            OffenderScorePill(score = entry.offenderScore)
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CompactStat("RAM", if (entry.totalPssKb > 0) "${"%.0f".format(entry.totalRamMb)} MB" else "—")
                CompactStat("CPU", if (entry.cpuPct > 0.05) "${"%.1f".format(entry.cpuPct)}%" else "0%")
                CompactStat("Energy", if (entry.energyMah >= 0.5) "${"%.1f".format(entry.energyMah)} mAh" else "—")
                if (entry.cumulativeWakeLockMs >= 1_000L) {
                    CompactStat("WL", OffenderScorer.formatCompactDuration(entry.cumulativeWakeLockMs))
                }
            }
            StandbyBucketChip(bucket = entry.standbyBucket)
        }

        if (entry.isSuspended) {
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SuspendedBadge()
                Spacer(Modifier.width(8.dp))
                OutlinedButton(
                    onClick = onUnsuspend,
                    enabled = !isActionInFlight,
                    border = BorderStroke(1.dp, WattColors.VioletBorder),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = WattColors.Violet,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (isActionInFlight) "Unsuspending…" else "Unsuspend",
                        style = MaterialTheme.typography.labelMedium.copy(color = WattColors.Violet),
                    )
                }
            }
        }

        if (entry.offenderReasons.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = entry.offenderReasons.joinToString(" · "),
                style = MaterialTheme.typography.labelSmall.copy(
                    color = if (entry.offenderScore >= 50) WattColors.Crimson else WattColors.CobaltDark,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun CompactStat(label: String, value: String) {
    Column {
        Text(text = label, style = MaterialTheme.typography.labelSmall)
        Text(text = value, style = WattType.CompactMono)
    }
}
