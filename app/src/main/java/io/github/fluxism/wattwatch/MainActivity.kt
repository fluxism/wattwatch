package io.github.fluxism.wattwatch

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.fluxism.wattwatch.shizuku.ShizukuStatus
import io.github.fluxism.wattwatch.ui.AppTab
import io.github.fluxism.wattwatch.ui.WattWatchViewModel
import io.github.fluxism.wattwatch.ui.components.HelpLink
import io.github.fluxism.wattwatch.ui.components.HelpTopic
import io.github.fluxism.wattwatch.ui.components.StatusPill
import io.github.fluxism.wattwatch.ui.screens.AppDeepDiveSheet
import io.github.fluxism.wattwatch.ui.screens.ForensicsScreen
import io.github.fluxism.wattwatch.ui.screens.LivePulseScreen
import io.github.fluxism.wattwatch.ui.screens.ProcessExplorerScreen
import io.github.fluxism.wattwatch.ui.screens.QuarantineScreen
import io.github.fluxism.wattwatch.ui.theme.ThemeMode
import io.github.fluxism.wattwatch.ui.theme.WattColors
import io.github.fluxism.wattwatch.ui.theme.WattDarkPalette
import io.github.fluxism.wattwatch.ui.theme.WattLightPalette
import io.github.fluxism.wattwatch.ui.theme.WattWatchTheme

class MainActivity : ComponentActivity() {

    private val viewModel: WattWatchViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(AndroidColor.WHITE, AndroidColor.WHITE),
        )
        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val systemDark = isSystemInDarkTheme()
            val isDarkTheme = when (state.themeMode) {
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
                ThemeMode.SYSTEM -> systemDark
            }

            LaunchedEffect(isDarkTheme) {
                if (isDarkTheme) {
                    val navScrim = WattDarkPalette.surfaceCard.toArgb()
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
                        navigationBarStyle = SystemBarStyle.dark(navScrim),
                    )
                } else {
                    val navScrim = WattLightPalette.surfaceCard.toArgb()
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
                        navigationBarStyle = SystemBarStyle.light(navScrim, navScrim),
                    )
                }
            }

            WattWatchTheme(darkTheme = isDarkTheme) {
                WattWatchRoot(viewModel = viewModel)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshShizukuState()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WattWatchRoot(viewModel: WattWatchViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearSnackbar()
    }

    val exportReport: () -> Unit = {
        val report = viewModel.buildExportMarkdown()
        if (report != null) {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/markdown"
                putExtra(Intent.EXTRA_SUBJECT, "WattWatch Battery & Process Forensics Report")
                putExtra(Intent.EXTRA_TEXT, report)
            }
            context.startActivity(Intent.createChooser(send, "Share Forensics Report"))
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(WattColors.CanvasBg)) {
        val isExpandedWidth = maxWidth >= 680.dp
        val compactToolbar = maxWidth < 450.dp * LocalDensity.current.fontScale

        Scaffold(
            containerColor = WattColors.CanvasBg,
            snackbarHost = {
                SnackbarHost(snackbarHostState) { data ->
                    Surface(
                        modifier = Modifier
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                            .fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = WattColors.SurfaceCard,
                        border = BorderStroke(1.dp, WattColors.CobaltBorder),
                        shadowElevation = 4.dp,
                    ) {
                        Snackbar(
                            snackbarData = data,
                            containerColor = WattColors.SurfaceCard,
                            contentColor = WattColors.InkPrimary,
                            actionColor = WattColors.Cobalt,
                            shape = RoundedCornerShape(14.dp),
                        )
                    }
                }
            },
            topBar = {
                Column {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = WattColors.SurfaceCard,
                            titleContentColor = WattColors.InkPrimary,
                        ),
                        title = {
                            val connection = state.shizukuStatus
                            val (label, foreground, background) = when (connection) {
                                is ShizukuStatus.Connected -> Triple(connection.privilegeLabel, WattColors.Emerald, WattColors.EmeraldSoft)
                                ShizukuStatus.Binding -> Triple("Connecting…", WattColors.Cobalt, WattColors.CobaltSoft)
                                else -> Triple("Shizuku Off", WattColors.Amber, WattColors.AmberSoft)
                            }
                            HelpLink(HelpTopic.GUIDE) {
                                if (compactToolbar) {
                                    Column(Modifier.weight(1f, fill = false)) {
                                        Text("WattWatch", style = MaterialTheme.typography.titleMedium, maxLines = 1)
                                        Text(label, style = MaterialTheme.typography.labelSmall, color = foreground, maxLines = 1)
                                    }
                                } else {
                                    Text("WattWatch", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                    StatusPill(label, foreground, background)
                                }
                            }
                        },
                        actions = {
                            ThemeSwitcherAction(
                                currentMode = state.themeMode,
                                onSelectMode = viewModel::setThemeMode,
                            )
                            IconButton(onClick = viewModel::toggleLivePause) {
                                Icon(
                                    imageVector = if (state.isLivePollingPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                    contentDescription = if (state.isLivePollingPaused) "Resume live sampling" else "Pause live sampling",
                                    tint = if (state.isLivePollingPaused) WattColors.Amber else WattColors.InkSecondary,
                                )
                            }
                            IconButton(
                                onClick = viewModel::refreshFullForensics,
                                enabled = !state.isRefreshingFull,
                            ) {
                                if (state.isRefreshingFull) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = WattColors.Cobalt,
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = "Refresh forensics",
                                        tint = WattColors.Cobalt,
                                    )
                                }
                            }
                        }
                    )
                    HorizontalDivider(color = WattColors.BorderHairline)
                }
            },
            bottomBar = {
                if (!isExpandedWidth) {
                    Column {
                        HorizontalDivider(color = WattColors.BorderHairline)
                        NavigationBar(
                            containerColor = WattColors.SurfaceCard,
                            tonalElevation = 0.dp,
                        ) {
                            AppTab.entries.forEach { tab ->
                                val selected = state.selectedTab == tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { viewModel.selectTab(tab) },
                                    icon = { Icon(tabIcon(tab), contentDescription = tab.label) },
                                    label = {
                                        Text(
                                            text = tab.label,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = WattColors.Cobalt,
                                        selectedTextColor = WattColors.Cobalt,
                                        indicatorColor = WattColors.CobaltSoft,
                                        unselectedIconColor = WattColors.InkMuted,
                                        unselectedTextColor = WattColors.InkMuted,
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                // Foldable / Tablet adaptive NavigationRail (great on unfolded Pixel 11 Pro Fold!)
                if (isExpandedWidth) {
                    NavigationRail(
                        containerColor = WattColors.SurfaceCard,
                        modifier = Modifier.fillMaxHeight(),
                    ) {
                        Spacer(Modifier.size(12.dp))
                        AppTab.entries.forEach { tab ->
                            val selected = state.selectedTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(tab) },
                                icon = { Icon(tabIcon(tab), contentDescription = tab.label) },
                                label = { Text(tab.label) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = WattColors.Cobalt,
                                    selectedTextColor = WattColors.Cobalt,
                                    indicatorColor = WattColors.CobaltSoft,
                                    unselectedIconColor = WattColors.InkMuted,
                                    unselectedTextColor = WattColors.InkMuted,
                                ),
                            )
                        }
                    }
                    VerticalDivider(color = WattColors.BorderHairline)
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (state.selectedTab) {
                        AppTab.PULSE -> LivePulseScreen(
                            state = state,
                            viewModel = viewModel,
                            isExpandedWidth = isExpandedWidth,
                        )
                        AppTab.PROCESSES -> ProcessExplorerScreen(
                            state = state,
                            viewModel = viewModel,
                        )
                        AppTab.FORENSICS -> ForensicsScreen(
                            state = state,
                            viewModel = viewModel,
                            onExportReport = exportReport,
                        )
                        AppTab.QUARANTINE -> QuarantineScreen(
                            state = state,
                            viewModel = viewModel,
                        )
                    }
                }
            }
        }

        // Global App Deep-Dive & Quarantine Modal Bottom Sheet
        val inspectedPkg = state.inspectedPackage
        if (inspectedPkg != null) {
            val entry = state.forensics?.apps?.firstOrNull { it.packageName == inspectedPkg }
                ?: state.inspectedEntryFallback?.takeIf { it.packageName == inspectedPkg }
            if (entry != null) {
                AppDeepDiveSheet(
                    entry = entry,
                    policyBundle = state.detailPolicy,
                    viewModel = viewModel,
                    onDismiss = viewModel::closeAppInspector,
                )
            }
        }
    }
}

private fun tabIcon(tab: AppTab): ImageVector = when (tab) {
    AppTab.PULSE -> Icons.Rounded.Bolt
    AppTab.PROCESSES -> Icons.Rounded.Memory
    AppTab.FORENSICS -> Icons.Rounded.Analytics
    AppTab.QUARANTINE -> Icons.Rounded.Shield
}

@Composable
private fun ThemeSwitcherAction(
    currentMode: ThemeMode,
    onSelectMode: (ThemeMode) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }

    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(
                imageVector = themeModeIcon(currentMode),
                contentDescription = "Theme: ${currentMode.label}",
                tint = WattColors.InkSecondary,
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = WattColors.SurfaceCard,
            border = BorderStroke(1.dp, WattColors.BorderHairline),
            shape = RoundedCornerShape(14.dp),
        ) {
            ThemeMode.entries.forEach { mode ->
                val selected = mode == currentMode
                DropdownMenuItem(
                    text = {
                        Text(
                            text = mode.label,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                color = if (selected) WattColors.Cobalt else WattColors.InkPrimary,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            ),
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = themeModeIcon(mode),
                            contentDescription = null,
                            tint = if (selected) WattColors.Cobalt else WattColors.InkMuted,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    trailingIcon = if (selected) {
                        {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Selected",
                                tint = WattColors.Cobalt,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    } else null,
                    onClick = {
                        expanded = false
                        onSelectMode(mode)
                    },
                )
            }
        }
    }
}

private fun themeModeIcon(mode: ThemeMode): ImageVector = when (mode) {
    ThemeMode.LIGHT -> Icons.Rounded.LightMode
    ThemeMode.DARK -> Icons.Rounded.DarkMode
    ThemeMode.SYSTEM -> Icons.Rounded.BrightnessAuto
}
