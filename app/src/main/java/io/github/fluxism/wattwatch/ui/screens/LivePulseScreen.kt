package io.github.fluxism.wattwatch.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.fluxism.wattwatch.data.BatteryTelemetryReader
import io.github.fluxism.wattwatch.data.model.AlertSeverity
import io.github.fluxism.wattwatch.data.model.DiagnosticAlert
import io.github.fluxism.wattwatch.data.model.EventKind
import io.github.fluxism.wattwatch.data.parser.OffenderScorer
import io.github.fluxism.wattwatch.shizuku.ShizukuConnectionManager
import io.github.fluxism.wattwatch.shizuku.ShizukuStatus
import io.github.fluxism.wattwatch.ui.WattWatchUiState
import io.github.fluxism.wattwatch.ui.WattWatchViewModel
import io.github.fluxism.wattwatch.ui.components.AppIconBadge
import io.github.fluxism.wattwatch.ui.components.HorizontalBarRow
import io.github.fluxism.wattwatch.ui.components.LivePowerSparkline
import io.github.fluxism.wattwatch.ui.components.MetricWell
import io.github.fluxism.wattwatch.ui.components.SectionHeader
import io.github.fluxism.wattwatch.ui.components.StatusPill
import io.github.fluxism.wattwatch.ui.components.TelemetryCard
import io.github.fluxism.wattwatch.ui.theme.WattColors
import io.github.fluxism.wattwatch.ui.theme.WattType
import kotlin.math.abs

@Composable
fun LivePulseScreen(
    state: WattWatchUiState,
    viewModel: WattWatchViewModel,
    isExpandedWidth: Boolean,
    modifier: Modifier = Modifier,
) {
    val forensics = state.forensics
    val latest = state.latestBattery

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // 1. Shizuku onboarding / connection card when not yet connected
        if (state.shizukuStatus !is ShizukuStatus.Connected) {
            item(key = "shizuku_banner") {
                ShizukuOnboardingCard(
                    status = state.shizukuStatus,
                    onRequestPermission = viewModel::requestShizukuPermission,
                    onRefresh = viewModel::refreshShizukuState,
                )
            }
        }

        // 2. Smart Diagnostic Alerts (Stuck wakelocks, Low deep sleep, Crash loops)
        val alerts = forensics?.alerts.orEmpty()
        if (alerts.isNotEmpty()) {
            items(alerts, key = { "alert_${it.title}" }) { alert ->
                DiagnosticAlertCard(
                    alert = alert,
                    onInspect = { pkg -> viewModel.openAppInspector(pkg) },
                )
            }
        }

        // 3. Hero Live Telemetry Card (Power draw, Sparkline, Temp, Thermal, Doze)
        item(key = "hero_power") {
            TelemetryCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top,
                ) {
                    Column {
                        Text(
                            text = if (latest?.isCharging == true) "CHARGING POWER" else "LIVE POWER DRAW",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                color = WattColors.InkMuted,
                            ),
                        )
                        Spacer(Modifier.height(4.dp))
                        val powerVal = latest?.powerWatts ?: 0.0
                        val powerColor = when {
                            latest == null -> WattColors.InkPrimary
                            latest.isCharging -> WattColors.Emerald
                            abs(powerVal) >= 4.5 -> WattColors.Crimson
                            abs(powerVal) >= 2.2 -> WattColors.Amber
                            else -> WattColors.InkPrimary
                        }
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                text = if (latest != null) "${"%.2f".format(abs(powerVal))} W" else "— W",
                                style = WattType.HeroMono.copy(color = powerColor),
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = if (latest != null) "${"%.0f".format(abs(latest.currentMa))} mA" else "",
                                style = WattType.MetricMono.copy(color = WattColors.InkSecondary),
                                modifier = Modifier.padding(bottom = 4.dp),
                            )
                        }
                    }

                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (latest != null) {
                            StatusPill(
                                text = if (latest.isCharging) "Charging · ${latest.levelPct}%" else "Battery · ${latest.levelPct}%",
                                fgColor = if (latest.isCharging) WattColors.Emerald else WattColors.Cobalt,
                                bgColor = if (latest.isCharging) WattColors.EmeraldSoft else WattColors.CobaltSoft,
                                icon = Icons.Rounded.BatteryChargingFull,
                            )
                        }
                        val powerState = forensics?.powerState
                        if (powerState != null) {
                            val dozeLabel = when {
                                powerState.isDeepDoze -> "Deep Doze"
                                powerState.isLightDoze -> "Light Doze"
                                else -> powerState.wakefulness
                            }
                            StatusPill(
                                text = dozeLabel,
                                fgColor = if (powerState.isDeepDoze) WattColors.Emerald else WattColors.InkSecondary,
                                bgColor = if (powerState.isDeepDoze) WattColors.EmeraldSoft else WattColors.SurfaceMuted,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                LivePowerSparkline(samples = state.batteryHistory)
                Spacer(Modifier.height(14.dp))

                // 3-up or 4-up metric wells
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    val tempC = latest?.temperatureC ?: 0.0
                    val tempColor = when {
                        tempC >= 41.0 -> WattColors.Crimson
                        tempC >= 37.5 -> WattColors.Amber
                        else -> WattColors.InkPrimary
                    }
                    val thermalStatus = latest?.thermalStatus ?: PowerManager.THERMAL_STATUS_NONE
                    MetricWell(
                        label = "Battery Temp",
                        value = if (latest != null) "${"%.1f".format(tempC)}°C" else "—",
                        valueColor = tempColor,
                        subtext = BatteryTelemetryReader.thermalStatusLabel(thermalStatus),
                        modifier = Modifier.weight(1f),
                    )
                    MetricWell(
                        label = "Voltage",
                        value = if (latest != null) "${"%.2f".format(latest.voltageVolts)} V" else "—",
                        subtext = latest?.chargeCounterMah?.let { "${"%.0f".format(it)} mAh left" } ?: "Live rail",
                        modifier = Modifier.weight(1f),
                    )
                    MetricWell(
                        label = "Wake Locks",
                        value = forensics?.powerState?.activeWakeLocks?.size?.toString() ?: "—",
                        valueColor = if ((forensics?.powerState?.activeWakeLocks?.any { it.isLong } == true))
                            WattColors.Crimson else WattColors.Cobalt,
                        subtext = if (forensics?.powerState?.holdingWakeLockSuspendBlocker == true)
                            "CPU held awake" else "Can deep sleep",
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // 4. Active System Wakelocks Card
        if (forensics != null) {
            item(key = "active_wakelocks") {
                val activeWls = forensics.powerState.activeWakeLocks
                TelemetryCard {
                    SectionHeader(
                        title = "Active System Wakelocks",
                        subtitle = if (activeWls.isEmpty()) "No active locks holding CPU awake"
                        else "${activeWls.size} lock(s) currently acquired · tap to inspect",
                        trailing = {
                            if (activeWls.any { it.isLong }) {
                                StatusPill(
                                    text = "LONG LOCK",
                                    fgColor = WattColors.Crimson,
                                    bgColor = WattColors.CrimsonSoft,
                                    icon = Icons.Rounded.Bolt,
                                )
                            }
                        }
                    )
                    Spacer(Modifier.height(12.dp))
                    if (activeWls.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(WattColors.EmeraldSoft)
                                .padding(14.dp),
                        ) {
                            Text(
                                text = "All clear — no wakelocks currently blocking deep sleep.",
                                style = MaterialTheme.typography.bodyMedium.copy(color = WattColors.Emerald),
                            )
                        }
                    } else {
                        activeWls.take(10).forEachIndexed { idx, wl ->
                            val pkg = viewModel.resolvePackageForUid(wl.attributedUid, wl.attributedPackageHint)
                            val appName = viewModel.resolveName(pkg)
                            val icon = viewModel.resolveIcon(pkg)
                            if (idx > 0) {
                                HorizontalDivider(
                                    color = WattColors.BorderHairline,
                                    modifier = Modifier.padding(vertical = 8.dp),
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { viewModel.openAppInspector(pkg) }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                AppIconBadge(bitmap = icon, appName = appName, size = 38.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = appName,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false),
                                        )
                                        if (wl.isLong) {
                                            StatusPill(
                                                text = "LONG",
                                                fgColor = WattColors.Crimson,
                                                bgColor = WattColors.CrimsonSoft,
                                            )
                                        }
                                        if (wl.ownerUid == 1000 && wl.attributedUid != 1000) {
                                            StatusPill(
                                                text = "WorkSource",
                                                fgColor = WattColors.Violet,
                                                bgColor = WattColors.VioletSoft,
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = wl.tag,
                                        style = WattType.MicroMono,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = OffenderScorer.formatCompactDuration(wl.durationMs),
                                        style = WattType.CompactMono.copy(
                                            color = if (wl.isLong || wl.durationMs >= 600_000L) WattColors.Crimson else WattColors.InkPrimary,
                                            fontWeight = FontWeight.Bold,
                                        ),
                                    )
                                    Text(
                                        text = wl.type.removeSuffix("_WAKE_LOCK"),
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 5. Live CPU Load & Top Processes + Crash/Thermal Events (side-by-side on unfolded Pixel Fold!)
            item(key = "cpu_and_events") {
                if (isExpandedWidth) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        CpuLoadCard(forensics = forensics, viewModel = viewModel, modifier = Modifier.weight(1f))
                        CrashEventsCard(forensics = forensics, viewModel = viewModel, modifier = Modifier.weight(1f))
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        CpuLoadCard(forensics = forensics, viewModel = viewModel)
                        CrashEventsCard(forensics = forensics, viewModel = viewModel)
                    }
                }
            }
        }
    }
}

@Composable
private fun CpuLoadCard(
    forensics: io.github.fluxism.wattwatch.data.FullForensicsSnapshot,
    viewModel: WattWatchViewModel,
    modifier: Modifier = Modifier,
) {
    val cpu = forensics.cpuInfo
    val topProcs = cpu.processes.take(7)
    val maxPct = (topProcs.maxOfOrNull { it.totalPct } ?: 10.0).coerceAtLeast(1.0)

    TelemetryCard(modifier = modifier) {
        SectionHeader(
            title = "Live CPU Activity",
            subtitle = "${cpu.processes.size} sampled processes · user + kernel %",
            trailing = {
                StatusPill(
                    text = "Load ${"%.1f".format(cpu.load1m)} / ${"%.1f".format(cpu.load5m)}",
                    fgColor = if (cpu.load1m >= 8.0) WattColors.Amber else WattColors.Cobalt,
                    bgColor = if (cpu.load1m >= 8.0) WattColors.AmberSoft else WattColors.CobaltSoft,
                    icon = Icons.Rounded.Memory,
                )
            }
        )
        Spacer(Modifier.height(12.dp))
        if (topProcs.isEmpty()) {
            Text(
                text = "Sampling CPU activity…",
                style = MaterialTheme.typography.bodyMedium,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                topProcs.forEach { proc ->
                    val pkg = proc.processName.substringBefore(':')
                    val label = if (pkg.contains('.')) viewModel.resolveName(pkg) else proc.processName
                    val barColor = when {
                        proc.totalPct >= 25.0 -> WattColors.Crimson
                        proc.totalPct >= 10.0 -> WattColors.Amber
                        else -> WattColors.Cobalt
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(enabled = pkg.contains('.')) { viewModel.openAppInspector(pkg) }
                            .padding(vertical = 2.dp),
                    ) {
                        HorizontalBarRow(
                            label = label,
                            valueText = "${"%.1f".format(proc.totalPct)}%",
                            fraction = (proc.totalPct / maxPct).toFloat(),
                            barColor = barColor,
                            secondaryText = "PID ${proc.pid} · ${"%.1f".format(proc.userPct)}% user + ${"%.1f".format(proc.kernelPct)}% kernel",
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CrashEventsCard(
    forensics: io.github.fluxism.wattwatch.data.FullForensicsSnapshot,
    viewModel: WattWatchViewModel,
    modifier: Modifier = Modifier,
) {
    val events = forensics.events.take(8)
    TelemetryCard(modifier = modifier) {
        SectionHeader(
            title = "Crash Loops & Thermal Events",
            subtitle = "Live logcat crash + events buffer (READ_LOGS)",
        )
        Spacer(Modifier.height(12.dp))
        if (events.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(WattColors.EmeraldSoft)
                    .padding(14.dp),
            ) {
                Text(
                    text = "No recent crash loops, ANRs, or thermal spikes detected.",
                    style = MaterialTheme.typography.bodyMedium.copy(color = WattColors.Emerald),
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                events.forEach { ev ->
                    val (fg, bg, badge) = when (ev.kind) {
                        EventKind.CRASH -> Triple(WattColors.Crimson, WattColors.CrimsonSoft, "CRASH ×${ev.occurrences}")
                        EventKind.ANR -> Triple(WattColors.Amber, WattColors.AmberSoft, "ANR ×${ev.occurrences}")
                        EventKind.THERMAL -> Triple(WattColors.Amber, WattColors.AmberSoft, "THERMAL")
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(WattColors.CanvasBg)
                            .clickable(enabled = ev.packageOrProcess.contains('.')) {
                                viewModel.openAppInspector(ev.packageOrProcess)
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                StatusPill(
                                    text = badge,
                                    fgColor = fg,
                                    bgColor = bg,
                                    icon = if (ev.kind == EventKind.THERMAL) Icons.Rounded.Thermostat else Icons.Rounded.ErrorOutline,
                                )
                                Text(
                                    text = ev.timestampLabel,
                                    style = WattType.MicroMono,
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = ev.summary,
                                style = MaterialTheme.typography.bodySmall.copy(color = WattColors.InkPrimary),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagnosticAlertCard(
    alert: DiagnosticAlert,
    onInspect: (String) -> Unit,
) {
    val (accent, softBg, border) = when (alert.severity) {
        AlertSeverity.CRITICAL -> Triple(WattColors.Crimson, WattColors.CrimsonSoft, WattColors.CrimsonBorder)
        AlertSeverity.WARNING -> Triple(WattColors.Amber, WattColors.AmberSoft, WattColors.AmberBorder)
        AlertSeverity.INFO -> Triple(WattColors.Cobalt, WattColors.CobaltSoft, WattColors.CobaltBorder)
    }

    TelemetryCard(
        containerColor = softBg,
        borderColor = border,
        contentPadding = 14.dp,
        onClick = alert.targetPackage?.let { pkg -> { onInspect(pkg) } },
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = alert.title,
                    style = MaterialTheme.typography.titleSmall.copy(color = accent),
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = alert.detail,
                    style = MaterialTheme.typography.bodySmall.copy(color = WattColors.InkPrimary),
                )
                if (alert.targetPackage != null) {
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Inspect & Quarantine",
                            style = MaterialTheme.typography.labelMedium.copy(color = accent),
                        )
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ShizukuOnboardingCard(
    status: ShizukuStatus,
    onRequestPermission: () -> Unit,
    onRefresh: () -> Unit,
) {
    val context = LocalContext.current
    val (title, body, primaryLabel, primaryAction) = when (status) {
        ShizukuStatus.NotInstalled -> OnboardingSpec(
            "Shizuku Not Installed",
            "Install Shizuku to unlock live system wakelocks, process RAM/CPU forensics, alarm wakeups, and reversible Quarantine controls—no root required.",
            "Get Shizuku",
            {
                try {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/RikkaApps/Shizuku/releases"))
                    )
                } catch (_: Throwable) {
                }
            },
        )
        ShizukuStatus.NotRunning -> OnboardingSpec(
            "Shizuku Service Is Not Running",
            "Open Shizuku and start the service via Wireless Debugging (or Root), then tap Retry here. Live hardware battery wattage still works below.",
            "Open Shizuku",
            {
                val launch = context.packageManager.getLaunchIntentForPackage(ShizukuConnectionManager.SHIZUKU_PACKAGE)
                if (launch != null) context.startActivity(launch)
            },
        )
        ShizukuStatus.PermissionRequired -> OnboardingSpec(
            "Authorize WattWatch in Shizuku",
            "Shizuku is running! Grant permission so WattWatch can start its privileged ForensicsUserService (UID 2000).",
            "Authorize Shizuku",
            onRequestPermission,
        )
        ShizukuStatus.Binding -> OnboardingSpec(
            "Connecting to ForensicsUserService…",
            "Binding privileged Binder IPC channel via Shizuku.",
            "",
            {},
        )
        is ShizukuStatus.Error -> OnboardingSpec(
            "Shizuku Connection Error",
            status.message,
            "Retry Connection",
            onRefresh,
        )
        is ShizukuStatus.Connected -> return
    }

    TelemetryCard(
        containerColor = WattColors.CobaltSoft,
        borderColor = WattColors.CobaltBorder,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(WattColors.Cobalt),
                contentAlignment = Alignment.Center,
            ) {
                if (status is ShizukuStatus.Binding) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(20.dp),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Key,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.titleMedium.copy(color = WattColors.CobaltDark))
                Spacer(Modifier.height(2.dp))
                Text(text = body, style = MaterialTheme.typography.bodySmall.copy(color = WattColors.InkPrimary))
            }
        }
        if (primaryLabel.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = primaryAction,
                    colors = ButtonDefaults.buttonColors(containerColor = WattColors.Cobalt),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text(primaryLabel)
                }
                OutlinedButton(
                    onClick = onRefresh,
                    border = BorderStroke(1.dp, WattColors.CobaltBorder),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Check Status", color = WattColors.CobaltDark)
                }
            }
        }
    }
}

private data class OnboardingSpec(
    val title: String,
    val body: String,
    val primaryLabel: String,
    val primaryAction: () -> Unit,
)
