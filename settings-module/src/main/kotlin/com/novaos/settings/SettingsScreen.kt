package com.novaos.settings

import android.content.Intent
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novaos.appmanager.NovaAppManager
import com.novaos.launcher.core.model.AccentPreset
import com.novaos.launcher.core.model.ClockStyle
import com.novaos.launcher.core.model.DrawerSortMode
import com.novaos.launcher.core.model.GestureAction
import com.novaos.launcher.core.model.IconShapeStyle
import com.novaos.launcher.core.model.LauncherConfig
import com.novaos.launcher.core.prefs.LauncherPreferences
import com.novaos.perfmon.PerformanceMonitor
import com.novaos.settings.ui.ChipSelectorRow
import com.novaos.settings.ui.GlassCard
import com.novaos.settings.ui.NovaIcons
import com.novaos.settings.ui.NovaPalette
import com.novaos.settings.ui.PillButton
import com.novaos.settings.ui.SectionHeader
import com.novaos.settings.ui.SettingNavRow
import com.novaos.settings.ui.SettingSliderRow
import com.novaos.settings.ui.SettingToggleRow

enum class SettingsPage(val title: String) {
    HUB("NOVA OS Settings"),
    APPEARANCE("Appearance"),
    HOME_SCREEN("Home Screen"),
    APP_DRAWER("App Drawer"),
    VIRTUAL_RAM("Virtual RAM Manager"),
    GPU_MANAGER("GPU Manager"),
    STORAGE_MANAGER("Storage Manager"),
    PERFORMANCE_MONITOR("Performance Monitor"),
    APP_MANAGER("Application Manager"),
    ABOUT("About NOVA OS")
}

@Composable
fun NovaSettingsScreen(
    preferences: LauncherPreferences,
    appManager: NovaAppManager,
    perfMonitor: PerformanceMonitor,
    initialPage: SettingsPage = SettingsPage.HUB,
    onPickWallpaper: () -> Unit,
    onClearWallpaper: () -> Unit,
    onPickApkFile: () -> Unit,
    onRequestDefaultHome: () -> Unit,
    onPreviewAnimation: (Int) -> Unit = {},
    onClose: () -> Unit
) {
    val config by preferences.config.collectAsState()
    val accent = Color(config.accentPreset.primaryHex)
    var currentPage by remember(initialPage) { mutableStateOf(initialPage) }

    // Consume all background taps/drags so gestures NEVER leak through to the Home Screen pager below.
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(if (config.amoledDark) NovaPalette.BgAmoled else NovaPalette.BgDark)
            .clickable(
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
            .statusBarsPadding()
    ) {
        // Top header bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(NovaPalette.Surface)
                    .border(1.dp, NovaPalette.Border, CircleShape)
                    .clickable {
                        if (currentPage == SettingsPage.HUB) onClose() else currentPage = SettingsPage.HUB
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(NovaIcons.Back, contentDescription = "Back", tint = NovaPalette.TextPrimary, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    currentPage.title,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = NovaPalette.TextPrimary
                )
                Text(
                    if (currentPage == SettingsPage.HUB) "Modular Launcher & Virtual Hardware Engine"
                    else "NOVA OS Configuration",
                    fontSize = 11.sp,
                    color = NovaPalette.TextSecondary
                )
            }
            if (currentPage != SettingsPage.HUB) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(NovaPalette.Surface)
                        .clickable(onClick = onClose),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(NovaIcons.Close, contentDescription = "Close", tint = NovaPalette.TextSecondary, modifier = Modifier.size(16.dp))
                }
            }
        }

        AnimatedContent(
            targetState = currentPage,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "settings_page_transition",
            modifier = Modifier.weight(1f)
        ) { page ->
            when (page) {
                SettingsPage.HUB -> SettingsHubPage(
                    config = config,
                    accent = accent,
                    isDefaultHome = appManager.isDefaultLauncher(),
                    onNavigate = { currentPage = it },
                    onRequestDefaultHome = onRequestDefaultHome
                )
                SettingsPage.APPEARANCE -> AppearancePage(
                    config = config,
                    accent = accent,
                    preferences = preferences,
                    onPickWallpaper = onPickWallpaper,
                    onClearWallpaper = onClearWallpaper,
                    onPreviewAnimation = onPreviewAnimation
                )
                SettingsPage.HOME_SCREEN -> HomeScreenPage(config, accent, preferences)
                SettingsPage.APP_DRAWER -> AppDrawerPage(config, accent, preferences)
                SettingsPage.VIRTUAL_RAM -> VirtualRamPage(config, accent, preferences, perfMonitor)
                SettingsPage.GPU_MANAGER -> GpuManagerPage(config, accent, preferences, perfMonitor)
                SettingsPage.STORAGE_MANAGER -> StorageManagerPage(accent, perfMonitor)
                SettingsPage.PERFORMANCE_MONITOR -> PerformanceMonitorPage(accent, perfMonitor)
                SettingsPage.APP_MANAGER -> ApplicationManagerPage(
                    config = config,
                    accent = accent,
                    preferences = preferences,
                    appManager = appManager,
                    onPickApkFile = onPickApkFile,
                    onRequestDefaultHome = onRequestDefaultHome
                )
                SettingsPage.ABOUT -> AboutNovaPage(accent)
            }
        }
    }
}

@Composable
private fun SettingsHubPage(
    config: LauncherConfig,
    accent: Color,
    isDefaultHome: Boolean,
    onNavigate: (SettingsPage) -> Unit,
    onRequestDefaultHome: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (!isDefaultHome) {
            GlassCard(
                surfaceColor = accent.copy(alpha = 0.12f),
                borderColor = accent.copy(alpha = 0.45f)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f).padding(end = 10.dp)) {
                        Text("Set NOVA OS as Default Home", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = NovaPalette.TextPrimary)
                        Text("Pressing Home will launch NOVA OS directly.", fontSize = 12.sp, color = NovaPalette.TextSecondary)
                    }
                    PillButton("Set Default", accent = accent, onClick = onRequestDefaultHome)
                }
            }
        }

        SectionHeader("Launcher Settings")
        SettingNavRow(NovaIcons.Palette, "Appearance", "1s animations, 6 wallpapers, AMOLED & icon style", accent) {
            onNavigate(SettingsPage.APPEARANCE)
        }
        SettingNavRow(NovaIcons.Home, "Home Screen", "Grid, clock, weather placeholder, dock & gestures", accent) {
            onNavigate(SettingsPage.HOME_SCREEN)
        }
        SettingNavRow(NovaIcons.Grid, "App Drawer", "Columns, sorting, categories & hidden apps", accent) {
            onNavigate(SettingsPage.APP_DRAWER)
        }

        SectionHeader("OS & Virtual Hardware Settings")
        SettingNavRow(
            NovaIcons.Memory, "Virtual RAM Manager",
            "Target ${config.vramTargetGb} GB storage-backed swap · real RAM telemetry",
            accent, badge = "SWAP"
        ) { onNavigate(SettingsPage.VIRTUAL_RAM) }
        SettingNavRow(
            NovaIcons.Gpu, "GPU Manager",
            "Vulkan, OpenGL ES, refresh rate & frame pacing",
            accent, badge = "GFX"
        ) { onNavigate(SettingsPage.GPU_MANAGER) }
        SettingNavRow(
            NovaIcons.Storage, "Virtual Storage (ROM)",
            "Disk telemetry, cache cleanup & .nvd block engine",
            accent, badge = "VFS"
        ) { onNavigate(SettingsPage.STORAGE_MANAGER) }
        SettingNavRow(
            NovaIcons.Speed, "Performance Monitor",
            "Live CPU/RAM/FPS telemetry, thermals & benchmarks",
            accent, badge = "LIVE"
        ) { onNavigate(SettingsPage.PERFORMANCE_MONITOR) }

        Spacer(Modifier.height(6.dp))
        SectionHeader("OS System & Security")
        SettingNavRow(NovaIcons.Apps, "App & Root Manager", "Imported APKs, PackageInstaller & real root check", accent) {
            onNavigate(SettingsPage.APP_MANAGER)
        }
        SettingNavRow(NovaIcons.Info, "About NOVA OS", "Architecture, Tier A/B/C roadmap & AOSP guide", accent) {
            onNavigate(SettingsPage.ABOUT)
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun AppearancePage(
    config: LauncherConfig,
    accent: Color,
    preferences: LauncherPreferences,
    onPickWallpaper: () -> Unit,
    onClearWallpaper: () -> Unit,
    onPreviewAnimation: (Int) -> Unit
) {
    val context = LocalContext.current
    val wallpaperPresets = listOf(
        Triple("Nebula", Color(0xFF05070C), accent),
        Triple("Obsidian", Color(0xFF040508), Color(0xFF475569)),
        Triple("Horizon", Color(0xFF06131E), Color(0xFF00E5FF)),
        Triple("Cyber", Color(0xFF0E081B), Color(0xFF7C4DFF)),
        Triple("Aurora", Color(0xFF041A16), Color(0xFF26F5C4)),
        Triple("Deep Space", Color(0xFF0A0614), Color(0xFFFF7043))
    )

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        GlassCard {
            SettingToggleRow(
                title = "AMOLED True Black",
                subtitle = "Pure #05070B background for OLED power savings",
                checked = config.amoledDark,
                accent = accent
            ) { enabled -> preferences.update { it.copy(amoledDark = enabled) } }

            SettingToggleRow(
                title = "Show Home Icon Labels",
                subtitle = "Display app titles under pinned shortcuts",
                checked = config.showHomeLabels,
                accent = accent
            ) { enabled -> preferences.update { it.copy(showHomeLabels = enabled) } }

            SettingSliderRow(
                title = "Icon Size",
                valueLabel = "${config.iconSizeDp} dp",
                value = config.iconSizeDp.toFloat(),
                range = 40f..68f,
                accent = accent
            ) { v -> preferences.update { it.copy(iconSizeDp = v.toInt()) } }

            SettingSliderRow(
                title = "Glass Surface Opacity",
                valueLabel = "${(config.glassOpacity * 100).toInt()}%",
                value = config.glassOpacity,
                range = 0.25f..0.95f,
                accent = accent
            ) { v -> preferences.update { it.copy(glassOpacity = v) } }
        }

        GlassCard {
            Text("App Opening & Closing Animation", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = NovaPalette.TextPrimary)
            Spacer(Modifier.height(4.dp))
            Text(
                "Selected: ${if (config.appTransitionDurationMs == 0) "Off" else "${"%.1f".format(config.appTransitionDurationMs / 1000f)} sec"} smooth launch & return transition",
                fontSize = 12.sp,
                color = accent,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.height(10.dp))
            val durations = listOf(0, 300, 600, 1000)
            ChipSelectorRow(
                items = listOf("Off", "0.3s", "0.6s", "1.0s"),
                selectedIndex = durations.indexOf(config.appTransitionDurationMs).let { if (it >= 0) it else 3 },
                accent = accent
            ) { idx -> preferences.update { it.copy(appTransitionDurationMs = durations[idx]) } }
            Spacer(Modifier.height(10.dp))
            PillButton(
                text = if (config.appTransitionDurationMs == 0) "Animation is Off" else "Preview ${"%.1f".format(config.appTransitionDurationMs / 1000f)}s Animation",
                accent = accent,
                filled = false,
                enabled = config.appTransitionDurationMs > 0,
                modifier = Modifier.fillMaxWidth()
            ) { onPreviewAnimation(config.appTransitionDurationMs) }
        }

        GlassCard {
            Text("Accent Palette", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = NovaPalette.TextPrimary)
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                AccentPreset.entries.forEach { preset ->
                    val swatch = Color(preset.primaryHex)
                    val selected = config.accentPreset == preset
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.clickable { preferences.update { it.copy(accentPreset = preset) } }
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Brush.linearGradient(listOf(swatch, Color(preset.secondaryHex))))
                                .border(if (selected) 2.5.dp else 1.dp, if (selected) Color.White else Color.Transparent, CircleShape)
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(preset.displayName.substringBefore(" "), fontSize = 10.sp, color = NovaPalette.TextSecondary)
                    }
                }
            }
        }

        GlassCard {
            Text("Icon Shape", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = NovaPalette.TextPrimary)
            Spacer(Modifier.height(10.dp))
            ChipSelectorRow(
                items = IconShapeStyle.entries.map { it.displayName },
                selectedIndex = IconShapeStyle.entries.indexOf(config.iconShape),
                accent = accent
            ) { idx -> preferences.update { it.copy(iconShape = IconShapeStyle.entries[idx]) } }
        }

        GlassCard {
            Text("Wallpaper Studio", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = NovaPalette.TextPrimary)
            Spacer(Modifier.height(4.dp))
            Text(
                if (config.wallpaperUri != null) "Custom gallery image active"
                else "Preset active: ${wallpaperPresets.getOrElse(config.wallpaperPresetIndex) { wallpaperPresets[0] }.first}",
                fontSize = 12.sp,
                color = NovaPalette.TextSecondary
            )
            Spacer(Modifier.height(10.dp))
            // 2 rows x 3 live gradient preview cards
            wallpaperPresets.chunked(3).forEachIndexed { rowIdx, rowItems ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    rowItems.forEachIndexed { colIdx, (name, base, glow) ->
                        val presetIdx = rowIdx * 3 + colIdx
                        val selected = config.wallpaperUri == null && config.wallpaperPresetIndex == presetIdx
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(68.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Brush.linearGradient(listOf(glow.copy(alpha = 0.55f), base)))
                                .border(if (selected) 2.dp else 1.dp, if (selected) accent else NovaPalette.Border, RoundedCornerShape(14.dp))
                                .clickable { preferences.update { it.copy(wallpaperPresetIndex = presetIdx, wallpaperUri = null) } }
                                .padding(8.dp),
                            contentAlignment = Alignment.BottomStart
                        ) {
                            Text(name, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton("Gallery Image", accent = accent, modifier = Modifier.weight(1f), onClick = onPickWallpaper)
                PillButton("System Picker", accent = accent, filled = false, modifier = Modifier.weight(1f)) {
                    runCatching {
                        val intent = Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), "Set System Wallpaper")
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(intent)
                    }
                }
            }
            if (config.wallpaperUri != null) {
                Spacer(Modifier.height(8.dp))
                PillButton("Revert to Preset", accent = NovaPalette.TextPrimary, filled = false, modifier = Modifier.fillMaxWidth(), onClick = onClearWallpaper)
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun HomeScreenPage(
    config: LauncherConfig,
    accent: Color,
    preferences: LauncherPreferences
) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        GlassCard {
            Text("Clock Style", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = NovaPalette.TextPrimary)
            Spacer(Modifier.height(8.dp))
            ChipSelectorRow(
                items = ClockStyle.entries.map { it.displayName.replace(" Minimal", "") },
                selectedIndex = ClockStyle.entries.indexOf(config.clockStyle),
                accent = accent
            ) { idx -> preferences.update { it.copy(clockStyle = ClockStyle.entries[idx]) } }
            Spacer(Modifier.height(8.dp))
            SettingToggleRow("Show Seconds", "Lightweight 1 Hz tick when home is visible", config.showSeconds, accent) { v ->
                preferences.update { it.copy(showSeconds = v) }
            }
            SettingToggleRow("Weather Widget Placeholder", "Displays static placeholder until weather API is connected", config.showWeatherPlaceholder, accent) { v ->
                preferences.update { it.copy(showWeatherPlaceholder = v) }
            }
            if (config.showWeatherPlaceholder) {
                OutlinedTextField(
                    value = config.weatherCityLabel,
                    onValueChange = { city -> preferences.update { it.copy(weatherCityLabel = city.take(40)) } },
                    label = { Text("Location Label") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = accent,
                        unfocusedBorderColor = NovaPalette.Border,
                        focusedTextColor = NovaPalette.TextPrimary,
                        unfocusedTextColor = NovaPalette.TextPrimary
                    )
                )
            }
        }

        GlassCard {
            SettingToggleRow("Show Search Bar", "Quick app and web search pill on home", config.showSearchBar, accent) { v ->
                preferences.update { it.copy(showSearchBar = v) }
            }
            SettingToggleRow("Show Bottom Dock", "Frosted floating dock at bottom edge", config.showDock, accent) { v ->
                preferences.update { it.copy(showDock = v) }
            }
            SettingSliderRow("Dock Capacity", "${config.dockMaxIcons} icons", config.dockMaxIcons.toFloat(), 3f..5f, steps = 1, accent = accent) { v ->
                preferences.update { it.copy(dockMaxIcons = v.toInt()) }
            }
            SettingSliderRow("Home Grid Columns", "${config.homeColumns} cols", config.homeColumns.toFloat(), 3f..6f, steps = 2, accent = accent) { v ->
                preferences.update { it.copy(homeColumns = v.toInt()) }
            }
        }

        GlassCard {
            Text("Swipe Up Gesture", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = NovaPalette.TextPrimary)
            Spacer(Modifier.height(8.dp))
            val upOptions = listOf(GestureAction.OPEN_DRAWER, GestureAction.OPEN_SEARCH, GestureAction.OPEN_TELEMETRY)
            ChipSelectorRow(
                items = upOptions.map { it.displayName.replace("Open ", "") },
                selectedIndex = upOptions.indexOf(config.swipeUpAction).coerceAtLeast(0),
                accent = accent
            ) { idx -> preferences.update { it.copy(swipeUpAction = upOptions[idx]) } }

            Spacer(Modifier.height(14.dp))
            Text("Swipe Down Gesture", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = NovaPalette.TextPrimary)
            Spacer(Modifier.height(8.dp))
            val downOptions = listOf(GestureAction.OPEN_QUICK_ACTIONS, GestureAction.EXPAND_NOTIFICATIONS, GestureAction.OPEN_SETTINGS)
            ChipSelectorRow(
                items = downOptions.map {
                    when (it) {
                        GestureAction.OPEN_QUICK_ACTIONS -> "Quick Sheet"
                        GestureAction.EXPAND_NOTIFICATIONS -> "Shade Try"
                        else -> "Settings"
                    }
                },
                selectedIndex = downOptions.indexOf(config.swipeDownAction).coerceAtLeast(0),
                accent = accent
            ) { idx -> preferences.update { it.copy(swipeDownAction = downOptions[idx]) } }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun AppDrawerPage(
    config: LauncherConfig,
    accent: Color,
    preferences: LauncherPreferences
) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        GlassCard {
            SettingSliderRow("Drawer Grid Columns", "${config.drawerColumns} cols", config.drawerColumns.toFloat(), 3f..6f, steps = 2, accent = accent) { v ->
                preferences.update { it.copy(drawerColumns = v.toInt()) }
            }
            Spacer(Modifier.height(8.dp))
            Text("Default Sort Order", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = NovaPalette.TextPrimary)
            Spacer(Modifier.height(8.dp))
            ChipSelectorRow(
                items = DrawerSortMode.entries.map { it.displayName },
                selectedIndex = DrawerSortMode.entries.indexOf(config.drawerSortMode),
                accent = accent
            ) { idx -> preferences.update { it.copy(drawerSortMode = DrawerSortMode.entries[idx]) } }
        }

        GlassCard {
            SettingToggleRow(
                "Show Only Imported Apps",
                "Hide device apps; show only APKs imported via NOVA OS (${config.importedPackages.size} registered)",
                config.showOnlyImportedApps,
                accent
            ) { v ->
                preferences.update { it.copy(showOnlyImportedApps = v) }
            }
            SettingToggleRow("Show Category Filter Bar", "Quick filter chips at top of App Drawer", config.showDrawerCategories, accent) { v ->
                preferences.update { it.copy(showDrawerCategories = v) }
            }
            SettingToggleRow("Show Hidden Apps", "Reveal ${config.hiddenPackages.size} hidden apps inside the drawer", config.showHiddenApps, accent) { v ->
                preferences.update { it.copy(showHiddenApps = v) }
            }
            SettingToggleRow("Auto-Close on App Launch", "Return to clean Home Screen after launching", config.autoCloseDrawerOnLaunch, accent) { v ->
                preferences.update { it.copy(autoCloseDrawerOnLaunch = v) }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun AboutNovaPage(accent: Color) {
    val context = LocalContext.current
    val versionName = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0.0" }
            .getOrDefault("1.0.0")
    }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        GlassCard {
            Text("NOVA OS", fontSize = 26.sp, fontWeight = FontWeight.Black, color = accent, letterSpacing = 2.sp)
            Text("Version $versionName · Modular Launcher Architecture", fontSize = 13.sp, color = NovaPalette.TextSecondary)
            Spacer(Modifier.height(10.dp))
            Text(
                "Built with Kotlin, Jetpack Compose, and a strictly separated 9-module architecture designed to evolve from an ultra-lightweight Android Launcher into a custom AOSP-based operating system.",
                fontSize = 13.sp,
                color = NovaPalette.TextPrimary,
                lineHeight = 19.sp
            )
            Spacer(Modifier.height(10.dp))
            Text(
                "Device: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE}, API ${Build.VERSION.SDK_INT})",
                fontSize = 12.sp,
                color = NovaPalette.TextSecondary
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "App Compatibility: Android 8.0 (API 26) – Android 15 (API 35). Runs Android 9+ apps via your device's own Android runtime — not an isolated VM or standalone OS.",
                fontSize = 11.5.sp,
                color = accent
            )
        }

        GlassCard {
            Text("Module Architecture", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = NovaPalette.TextPrimary)
            Spacer(Modifier.height(8.dp))
            val modules = listOf(
                ":launcher-core" to "Shared models, capability tiers & prefs",
                ":launcher-ui" to "Home screen, gestures, dock & app drawer",
                ":app-manager" to "Package discovery, LruCache icons & APK installer",
                ":virtual-memory-manager" to "RAM telemetry & DEFLATE swap pool",
                ":virtual-gpu-manager" to "EGL/Vulkan probe & Choreographer pacing",
                ":virtual-storage-manager" to "StatFs telemetry & .nvd sparse disks",
                ":cpu-resource-manager" to "CPU topology, process % & thermals",
                ":performance-monitor" to "Lifecycle-aware aggregator & benchmarks",
                ":settings-module" to "9 dedicated settings pages & components"
            )
            modules.forEach { (mod, desc) ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 3.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(mod, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = accent)
                    Text(desc, fontSize = 11.sp, color = NovaPalette.TextSecondary)
                }
            }
        }

        GlassCard {
            Text("Hardware Honesty Pledge", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = NovaPalette.TextPrimary)
            Spacer(Modifier.height(6.dp))
            Text(
                "NOVA OS never inflates reported RAM, fabricates GPU compute multipliers, or pretends to bypass Android's ART runtime. Every metric is read from real Android APIs, and every privileged or kernel-level feature is explicitly classified as Tier B or Tier C.",
                fontSize = 12.sp,
                color = NovaPalette.TextSecondary,
                lineHeight = 18.sp
            )
            Spacer(Modifier.height(10.dp))
            PillButton("Share System Info", accent = accent, filled = false) {
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, "NOVA OS v$versionName running on ${Build.MANUFACTURER} ${Build.MODEL} (API ${Build.VERSION.SDK_INT})")
                }
                context.startActivity(Intent.createChooser(share, "Share NOVA OS Info"))
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}
