package com.novaos.launcher.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novaos.appmanager.InstalledApp
import com.novaos.appmanager.NovaAppManager
import com.novaos.launcher.core.model.AppCategory
import com.novaos.launcher.core.model.ClockStyle
import com.novaos.launcher.core.model.DrawerSortMode
import com.novaos.launcher.core.model.GestureAction
import com.novaos.launcher.core.model.IconShapeStyle
import com.novaos.launcher.core.model.LauncherConfig
import com.novaos.launcher.core.prefs.LauncherPreferences
import com.novaos.launcher.core.util.NovaFormat
import com.novaos.perfmon.PerformanceMonitor
import com.novaos.settings.NovaSettingsScreen
import com.novaos.settings.SettingsPage
import com.novaos.settings.ui.DisclaimerBanner
import com.novaos.settings.ui.GlassCard
import com.novaos.settings.ui.MetricTile
import com.novaos.settings.ui.NovaIcons
import com.novaos.settings.ui.NovaPalette
import com.novaos.settings.ui.PillButton
import com.novaos.settings.ui.ProgressMeter
import com.novaos.settings.ui.SparklineChart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class LauncherOverlay {
    NONE, APP_DRAWER, QUICK_ACTIONS, SETTINGS
}

@Composable
fun NovaLauncherRoot(
    preferences: LauncherPreferences,
    appManager: NovaAppManager,
    perfMonitor: PerformanceMonitor,
    resumePulse: Int = 0,
    onPickWallpaper: () -> Unit,
    onClearWallpaper: () -> Unit,
    onPickApkFile: () -> Unit,
    onRequestDefaultHome: () -> Unit,
    onAppLaunched: () -> Unit = {}
) {
    val context = LocalContext.current
    val config by preferences.config.collectAsState()
    val apps by appManager.apps.collectAsState()
    val accent = Color(config.accentPreset.primaryHex)

    var overlay by remember { mutableStateOf(LauncherOverlay.NONE) }
    var settingsInitialPage by remember { mutableStateOf(SettingsPage.HUB) }
    var drawerFocusSearch by remember { mutableStateOf(false) }
    var selectedAppMenu by remember { mutableStateOf<InstalledApp?>(null) }
    var launchingApp by remember { mutableStateOf<InstalledApp?>(null) }
    var previewDurationMs by remember { mutableStateOf<Int?>(null) }

    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 2 })
    val scope = rememberCoroutineScope()

    // Handle system Back button inside launcher cleanly without extra dependencies.
    val lifecycleBack = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleBack, overlay, selectedAppMenu, previewDurationMs) {
        val dispatcher = lifecycleBack?.onBackPressedDispatcher
        val callback = object : androidx.activity.OnBackPressedCallback(
            overlay != LauncherOverlay.NONE || selectedAppMenu != null || previewDurationMs != null
        ) {
            override fun handleOnBackPressed() {
                when {
                    previewDurationMs != null -> previewDurationMs = null
                    selectedAppMenu != null -> selectedAppMenu = null
                    overlay != LauncherOverlay.NONE -> overlay = LauncherOverlay.NONE
                }
            }
        }
        dispatcher?.addCallback(callback)
        onDispose { callback.remove() }
    }

    // Smooth closing/return animation when coming back to NOVA OS from an app.
    val returnScale = remember { androidx.compose.animation.core.Animatable(1f) }
    val returnAlpha = remember { androidx.compose.animation.core.Animatable(1f) }
    LaunchedEffect(resumePulse) {
        if (resumePulse > 0) {
            val dur = config.appTransitionDurationMs
            if (dur > 0) {
                returnScale.snapTo(1.12f)
                returnAlpha.snapTo(0.32f)
                val spec = androidx.compose.animation.core.tween<Float>(
                    durationMillis = dur,
                    easing = androidx.compose.animation.core.FastOutSlowInEasing
                )
                launch { returnScale.animateTo(1f, spec) }
                launch { returnAlpha.animateTo(1f, spec) }
            }
        }
    }

    fun launchWithAnimation(app: InstalledApp, closeDrawer: Boolean = false) {
        val dur = config.appTransitionDurationMs
        if (dur <= 0) {
            appManager.launchApp(app)
            onAppLaunched()
            if (closeDrawer) overlay = LauncherOverlay.NONE
            return
        }
        if (launchingApp != null) return
        launchingApp = app
        if (closeDrawer) overlay = LauncherOverlay.NONE
    }

    fun openSettings(page: SettingsPage = SettingsPage.HUB) {
        settingsInitialPage = page
        overlay = LauncherOverlay.SETTINGS
    }

    fun executeGesture(action: GestureAction) {
        when (action) {
            GestureAction.OPEN_DRAWER -> {
                drawerFocusSearch = false
                overlay = LauncherOverlay.APP_DRAWER
            }
            GestureAction.OPEN_SEARCH -> {
                drawerFocusSearch = true
                overlay = LauncherOverlay.APP_DRAWER
            }
            GestureAction.OPEN_QUICK_ACTIONS -> overlay = LauncherOverlay.QUICK_ACTIONS
            GestureAction.EXPAND_NOTIFICATIONS -> {
                if (!tryExpandNotificationShade(context)) {
                    overlay = LauncherOverlay.QUICK_ACTIONS
                }
            }
            GestureAction.OPEN_SETTINGS -> openSettings(SettingsPage.HUB)
            GestureAction.OPEN_TELEMETRY -> scope.launch { pagerState.animateScrollToPage(1) }
            GestureAction.NONE -> Unit
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .androidxGraphicsScaleAlpha(returnScale.value, returnAlpha.value)
    ) {
        // 1. Wallpaper background layer
        NovaWallpaperLayer(
            wallpaperUri = config.wallpaperUri,
            presetIndex = config.wallpaperPresetIndex,
            amoledDark = config.amoledDark,
            accent = accent
        )

        // 2. Main horizontal pager (Home Screen <-> Telemetry Hub)
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = overlay == LauncherOverlay.NONE && launchingApp == null && previewDurationMs == null,
            modifier = Modifier.fillMaxSize()
        ) { page ->
            if (page == 0) {
                val visibleApps = remember(apps, config.showOnlyImportedApps, config.importedPackages) {
                    if (config.showOnlyImportedApps) {
                        apps.filter { it.packageName in config.importedPackages }
                    } else {
                        apps
                    }
                }
                NovaHomeScreen(
                    config = config,
                    apps = visibleApps,
                    accent = accent,
                    appManager = appManager,
                    perfMonitor = perfMonitor,
                    onOpenDrawer = { search ->
                        drawerFocusSearch = search
                        overlay = LauncherOverlay.APP_DRAWER
                    },
                    onOpenSettings = { openSettings(it) },
                    onPickApkFile = onPickApkFile,
                    onGesture = ::executeGesture,
                    onLaunchApp = { launchWithAnimation(it) },
                    onAppLongPress = { selectedAppMenu = it }
                )
            } else {
                NovaTelemetryHubPage(
                    config = config,
                    accent = accent,
                    perfMonitor = perfMonitor,
                    onOpenHardwarePage = { openSettings(it) },
                    onBackHome = { scope.launch { pagerState.animateScrollToPage(0) } }
                )
            }
        }

        // Page indicator dots
        if (overlay == LauncherOverlay.NONE) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                repeat(2) { idx ->
                    val selected = pagerState.currentPage == idx
                    Box(
                        modifier = Modifier
                            .size(width = if (selected) 18.dp else 6.dp, height = 5.dp)
                            .clip(CircleShape)
                            .background(if (selected) accent else Color.White.copy(alpha = 0.25f))
                    )
                }
            }
        }

        // 3. App Drawer Overlay
        AnimatedVisibility(
            visible = overlay == LauncherOverlay.APP_DRAWER,
            enter = slideInVertically(
                initialOffsetY = { it / 2 },
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
            ) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it / 2 }) + fadeOut()
        ) {
            val drawerApps = remember(apps, config.showOnlyImportedApps, config.importedPackages) {
                if (config.showOnlyImportedApps) {
                    apps.filter { it.packageName in config.importedPackages }
                } else {
                    apps
                }
            }
            NovaAppDrawerScreen(
                config = config,
                apps = drawerApps,
                accent = accent,
                preferences = preferences,
                appManager = appManager,
                autoFocusHint = drawerFocusSearch,
                onPickApkFile = onPickApkFile,
                onLaunchApp = { app ->
                    launchWithAnimation(app, closeDrawer = config.autoCloseDrawerOnLaunch)
                },
                onAppLongPress = { selectedAppMenu = it },
                onOpenSettings = { openSettings(SettingsPage.APP_DRAWER) },
                onClose = { overlay = LauncherOverlay.NONE }
            )
        }

        // 4. Quick Actions & Notification Shortcuts Sheet
        AnimatedVisibility(
            visible = overlay == LauncherOverlay.QUICK_ACTIONS,
            enter = slideInVertically(initialOffsetY = { -it / 2 }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { -it / 2 }) + fadeOut()
        ) {
            NovaQuickActionsSheet(
                accent = accent,
                onOpenSettings = { openSettings(it) },
                onPickApk = {
                    overlay = LauncherOverlay.NONE
                    onPickApkFile()
                },
                onClose = { overlay = LauncherOverlay.NONE }
            )
        }

        // 5. Full Settings Module Overlay
        AnimatedVisibility(
            visible = overlay == LauncherOverlay.SETTINGS,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            NovaSettingsScreen(
                preferences = preferences,
                appManager = appManager,
                perfMonitor = perfMonitor,
                initialPage = settingsInitialPage,
                onPickWallpaper = onPickWallpaper,
                onClearWallpaper = onClearWallpaper,
                onPickApkFile = onPickApkFile,
                onRequestDefaultHome = onRequestDefaultHome,
                onPreviewAnimation = { dur -> previewDurationMs = dur },
                onClose = { overlay = LauncherOverlay.NONE }
            )
        }

        // 6. App Context Menu Dialog
        selectedAppMenu?.let { app ->
            AppActionDialog(
                app = app,
                config = config,
                accent = accent,
                appManager = appManager,
                onDismiss = { selectedAppMenu = null },
                onLaunch = {
                    selectedAppMenu = null
                    launchWithAnimation(app, closeDrawer = config.autoCloseDrawerOnLaunch)
                },
                onToggleHome = {
                    preferences.toggleHomePin(app.packageName)
                    selectedAppMenu = null
                },
                onToggleDock = {
                    preferences.toggleDockApp(app.packageName)
                    selectedAppMenu = null
                },
                onToggleHide = {
                    preferences.toggleHiddenApp(app.packageName)
                    selectedAppMenu = null
                },
                onAppInfo = {
                    selectedAppMenu = null
                    appManager.openAppInfo(app.packageName)
                },
                onUninstall = {
                    selectedAppMenu = null
                    appManager.uninstallApp(app.packageName)
                }
            )
        }

        // 7. Smooth 1-second (configurable) App Opening Transition Overlay
        launchingApp?.let { app ->
            AppLaunchTransitionOverlay(
                app = app,
                accent = accent,
                durationMs = config.appTransitionDurationMs,
                appManager = appManager,
                onCommitLaunch = {
                    val ok = appManager.launchApp(app)
                    if (ok) onAppLaunched()
                },
                onFinished = {
                    launchingApp = null
                }
            )
        }

        // 8. Live Animation Preview Overlay triggered from Settings -> Appearance
        previewDurationMs?.let { dur ->
            val previewApp = remember {
                InstalledApp(
                    packageName = "com.novaos.launcher",
                    activityName = "Preview",
                    label = "NOVA OS Preview",
                    category = AppCategory.SYSTEM,
                    versionName = "1.3.0",
                    isSystemApp = true,
                    lastLaunchedMs = 0L,
                    installTimeMs = 0L
                )
            }
            AppLaunchTransitionOverlay(
                app = previewApp,
                accent = accent,
                durationMs = dur,
                appManager = appManager,
                onCommitLaunch = {},
                onFinished = { previewDurationMs = null }
            )
        }
    }
}

private fun Modifier.androidxGraphicsScaleAlpha(scale: Float, alpha: Float): Modifier =
    this.graphicsLayer {
        scaleX = scale
        scaleY = scale
        this.alpha = alpha
    }

@Composable
private fun AppLaunchTransitionOverlay(
    app: InstalledApp,
    accent: Color,
    durationMs: Int,
    appManager: NovaAppManager,
    onCommitLaunch: () -> Unit,
    onFinished: () -> Unit
) {
    val progress = remember(app.packageName) { androidx.compose.animation.core.Animatable(0f) }
    val iconBitmap by produceState<Bitmap?>(initialValue = appManager.getCachedIcon(app.packageName), app.packageName) {
        if (value == null) value = appManager.loadIconBitmap(app.packageName, 160)
    }

    LaunchedEffect(app.packageName, durationMs) {
        val safeDur = durationMs.coerceIn(150, 1500)
        try {
            progress.animateTo(
                targetValue = 1f,
                animationSpec = androidx.compose.animation.core.tween(
                    durationMillis = safeDur,
                    easing = androidx.compose.animation.core.FastOutSlowInEasing
                )
            )
            onCommitLaunch()
        } finally {
            onFinished()
        }
    }

    val p = progress.value
    val backdropAlpha = (p * 1.1f).coerceIn(0f, 0.94f)
    val iconScale = 0.85f + (p * 0.72f)
    val ringScale = 0.7f + (p * 2.1f)
    val ringAlpha = ((1f - p) * 0.75f).coerceIn(0f, 1f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NovaPalette.BgAmoled.copy(alpha = backdropAlpha)),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(120.dp)
                .androidxGraphicsScaleAlpha(ringScale, ringAlpha)
                .clip(CircleShape)
                .border(2.5.dp, accent, CircleShape)
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.androidxGraphicsScaleAlpha(iconScale, (0.35f + p * 0.65f).coerceIn(0f, 1f))
        ) {
            Box(
                modifier = Modifier
                    .size(76.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(NovaPalette.SurfaceElevated),
                contentAlignment = Alignment.Center
            ) {
                if (iconBitmap != null) {
                    Image(
                        bitmap = iconBitmap!!.asImageBitmap(),
                        contentDescription = app.label,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(app.label.take(1).uppercase(), fontSize = 28.sp, fontWeight = FontWeight.Black, color = accent)
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(app.label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = NovaPalette.TextPrimary)
            Spacer(Modifier.height(3.dp))
            Text("Launching via Android Runtime…", fontSize = 10.5.sp, color = accent)
        }
    }
}

@Composable
private fun NovaWallpaperLayer(
    wallpaperUri: String?,
    presetIndex: Int,
    amoledDark: Boolean,
    accent: Color
) {
    val context = LocalContext.current
    val customBitmap by produceState<Bitmap?>(initialValue = null, wallpaperUri) {
        value = if (wallpaperUri.isNullOrBlank()) {
            null
        } else {
            withContext(Dispatchers.IO) { decodeSampledWallpaper(context, Uri.parse(wallpaperUri)) }
        }
    }

    if (customBitmap != null) {
        Image(
            bitmap = customBitmap!!.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        // Subtle scrim for crisp widget legibility
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.28f)))
    } else {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val idx = presetIndex.coerceIn(0, 5)
            val baseTop = when (idx) {
                1 -> if (amoledDark) Color(0xFF040508) else Color(0xFF0D1117)
                2 -> Color(0xFF06131E)
                3 -> Color(0xFF0E081B)
                4 -> Color(0xFF041A16)
                5 -> Color(0xFF0A0614)
                else -> if (amoledDark) Color(0xFF05070C) else Color(0xFF0B1120)
            }
            val baseBottom = when (idx) {
                1 -> Color(0xFF0B0F17)
                2 -> Color(0xFF03080F)
                3 -> Color(0xFF05070D)
                4 -> Color(0xFF040A12)
                5 -> Color(0xFF020307)
                else -> Color(0xFF070B14)
            }
            drawRect(Brush.verticalGradient(listOf(baseTop, baseBottom)))

            val glow1 = when (idx) {
                1 -> Color(0xFF334155).copy(alpha = 0.24f)
                2 -> Color(0xFF00E5FF).copy(alpha = 0.20f)
                3 -> Color(0xFF7C4DFF).copy(alpha = 0.24f)
                4 -> Color(0xFF26F5C4).copy(alpha = 0.20f)
                5 -> Color(0xFFFF7043).copy(alpha = 0.16f)
                else -> accent.copy(alpha = 0.20f)
            }
            val glow2 = when (idx) {
                1 -> Color(0xFF475569).copy(alpha = 0.12f)
                2 -> Color(0xFF4FC3F7).copy(alpha = 0.14f)
                3 -> Color(0xFF00E5FF).copy(alpha = 0.14f)
                4 -> Color(0xFF00B8D4).copy(alpha = 0.15f)
                5 -> Color(0xFF7C4DFF).copy(alpha = 0.22f)
                else -> Color(0xFF7C4DFF).copy(alpha = 0.14f)
            }
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(glow1, Color.Transparent),
                    center = Offset(size.width * 0.22f, size.height * 0.18f),
                    radius = size.width * 0.85f
                ),
                radius = size.width * 0.85f,
                center = Offset(size.width * 0.22f, size.height * 0.18f)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(glow2, Color.Transparent),
                    center = Offset(size.width * 0.85f, size.height * 0.72f),
                    radius = size.width * 0.75f
                ),
                radius = size.width * 0.75f,
                center = Offset(size.width * 0.85f, size.height * 0.72f)
            )
        }
    }
}

@Composable
private fun NovaHomeScreen(
    config: LauncherConfig,
    apps: List<InstalledApp>,
    accent: Color,
    appManager: NovaAppManager,
    perfMonitor: PerformanceMonitor,
    onOpenDrawer: (focusSearch: Boolean) -> Unit,
    onOpenSettings: (SettingsPage) -> Unit,
    onPickApkFile: () -> Unit,
    onGesture: (GestureAction) -> Unit,
    onLaunchApp: (InstalledApp) -> Unit,
    onAppLongPress: (InstalledApp) -> Unit
) {
    val perf by perfMonitor.snapshot.collectAsState()
    var dragAccumulator by remember { mutableFloatStateOf(0f) }

    // Clock ticker (updates every 1s if seconds enabled, else every 15s for minimal wakeups)
    var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(config.showSeconds) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(if (config.showSeconds) 1000L else 15000L)
        }
    }

    val homeApps = remember(apps, config.pinnedHomePackages) {
        config.pinnedHomePackages.mapNotNull { pkg -> apps.firstOrNull { it.packageName == pkg } }
    }
    val dockApps = remember(apps, config.dockPackages, config.dockMaxIcons) {
        config.dockPackages.mapNotNull { pkg -> apps.firstOrNull { it.packageName == pkg } }
            .take(config.dockMaxIcons)
    }

    val ramPct = perf.memory?.let { m ->
        if (m.physicalTotalBytes > 0L) {
            ((m.physicalTotalBytes - m.physicalAvailableBytes) * 100 / m.physicalTotalBytes).toInt()
        } else 0
    } ?: 0

    var dragX by remember { mutableFloatStateOf(0f) }
    val minSwipePx = with(androidx.compose.ui.platform.LocalDensity.current) { 72.dp.toPx() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(config.swipeUpAction, config.swipeDownAction, minSwipePx) {
                detectDragGestures(
                    onDragStart = {
                        dragAccumulator = 0f
                        dragX = 0f
                    },
                    onDragCancel = {
                        dragAccumulator = 0f
                        dragX = 0f
                    },
                    onDrag = { _, dragAmount ->
                        dragX += dragAmount.x
                        dragAccumulator += dragAmount.y
                    },
                    onDragEnd = {
                        val absY = kotlin.math.abs(dragAccumulator)
                        val absX = kotlin.math.abs(dragX)
                        // Strictly distinguish vertical swipe from click or horizontal page slide.
                        if (absY >= minSwipePx && absY > absX * 1.75f) {
                            when {
                                dragAccumulator < 0f -> onGesture(config.swipeUpAction)
                                dragAccumulator > 0f -> onGesture(config.swipeDownAction)
                            }
                        }
                        dragAccumulator = 0f
                        dragX = 0f
                    }
                )
            }
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 14.dp)
    ) {
        Spacer(Modifier.height(14.dp))

        // Top Clock + Weather Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            ClockWidget(nowMs = nowMs, style = config.clockStyle, showSeconds = config.showSeconds, accent = accent)
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(NovaPalette.Surface.copy(alpha = config.glassOpacity))
                    .border(1.dp, NovaPalette.Border, CircleShape)
                    .clickable { onOpenSettings(SettingsPage.HUB) },
                contentAlignment = Alignment.Center
            ) {
                Icon(NovaIcons.Settings, contentDescription = "Settings", tint = NovaPalette.TextPrimary, modifier = Modifier.size(19.dp))
            }
        }

        Spacer(Modifier.height(12.dp))

        // Weather Placeholder + Live Telemetry Glance Pill
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (config.showWeatherPlaceholder) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(NovaPalette.Surface.copy(alpha = config.glassOpacity * 0.8f))
                        .border(1.dp, NovaPalette.Border, RoundedCornerShape(16.dp))
                        .clickable { onOpenSettings(SettingsPage.HOME_SCREEN) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("24°", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = NovaPalette.TextPrimary)
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(config.weatherCityLabel, fontSize = 11.sp, fontWeight = FontWeight.Medium, color = NovaPalette.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("Weather placeholder", fontSize = 9.5.sp, color = NovaPalette.TextSecondary)
                    }
                }
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(NovaPalette.Surface.copy(alpha = config.glassOpacity * 0.8f))
                    .border(1.dp, accent.copy(alpha = 0.25f), RoundedCornerShape(16.dp))
                    .clickable { onOpenSettings(SettingsPage.PERFORMANCE_MONITOR) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("RAM $ramPct%", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = accent)
                    Text(
                        "${"%.0f".format(perf.framePacing.effectiveFps)} FPS · ${perf.cpu?.thermalStatusLabel ?: "Cool"}",
                        fontSize = 10.sp,
                        color = NovaPalette.TextSecondary,
                        maxLines = 1
                    )
                }
                Icon(NovaIcons.Bolt, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
            }
        }

        Spacer(Modifier.height(14.dp))

        // Search Bar Pill
        if (config.showSearchBar) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(50))
                    .background(NovaPalette.Surface.copy(alpha = config.glassOpacity))
                    .border(1.dp, NovaPalette.Border, RoundedCornerShape(50))
                    .clickable { onOpenDrawer(true) }
                    .padding(horizontal = 16.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(NovaIcons.Search, contentDescription = "Search", tint = accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text("Search apps, tools, or web…", fontSize = 13.5.sp, color = NovaPalette.TextSecondary, modifier = Modifier.weight(1f))
                Text("NOVA", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = accent, letterSpacing = 1.sp)
            }
        }

        Spacer(Modifier.weight(1f))

        // Customizable Home Shortcuts Grid
        if (homeApps.isNotEmpty()) {
            val cols = config.homeColumns.coerceIn(3, 6)
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                homeApps.chunked(cols).forEach { rowApps ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        rowApps.forEach { app ->
                            AppShortcutTile(
                                app = app,
                                iconSize = config.iconSizeDp.dp,
                                shape = iconShapeFor(config.iconShape),
                                showLabel = config.showHomeLabels,
                                appManager = appManager,
                                modifier = Modifier.weight(1f),
                                onClick = { onLaunchApp(app) },
                                onLongClick = { onAppLongPress(app) }
                            )
                        }
                        repeat(cols - rowApps.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .border(1.dp, NovaPalette.Border, RoundedCornerShape(18.dp))
                    .clickable { onOpenDrawer(false) }
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("Swipe up to open App Drawer & long-press to pin apps", fontSize = 12.sp, color = NovaPalette.TextSecondary)
            }
        }

        Spacer(Modifier.height(18.dp))

        // Swipe up pill hint
        Box(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .clip(RoundedCornerShape(50))
                .clickable { onOpenDrawer(false) }
                .padding(horizontal = 24.dp, vertical = 6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(width = 36.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.28f))
            )
        }

        Spacer(Modifier.height(8.dp))

        // 5-Icon Frosted Bottom Dock
        if (config.showDock) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(NovaPalette.Surface.copy(alpha = (config.glassOpacity + 0.08f).coerceAtMost(0.95f)))
                    .border(1.dp, NovaPalette.Border, RoundedCornerShape(26.dp))
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (dockApps.isEmpty()) {
                    DockFallbackButton(NovaIcons.Grid, "Apps", accent) { onOpenDrawer(false) }
                    DockFallbackButton(NovaIcons.Memory, "VRAM", accent) { onOpenSettings(SettingsPage.VIRTUAL_RAM) }
                    DockFallbackButton(NovaIcons.Gpu, "GPU", accent) { onOpenSettings(SettingsPage.GPU_MANAGER) }
                    DockFallbackButton(NovaIcons.Storage, "Disk", accent) { onOpenSettings(SettingsPage.STORAGE_MANAGER) }
                    DockFallbackButton(NovaIcons.Settings, "Config", accent) { onOpenSettings(SettingsPage.HUB) }
                } else {
                    dockApps.forEach { app ->
                        AppShortcutTile(
                            app = app,
                            iconSize = (config.iconSizeDp - 4).coerceAtLeast(42).dp,
                            shape = iconShapeFor(config.iconShape),
                            showLabel = false,
                            appManager = appManager,
                            modifier = Modifier.weight(1f),
                            onClick = { onLaunchApp(app) },
                            onLongClick = { onAppLongPress(app) }
                        )
                    }
                    // Always keep drawer button handy if dock has room
                    if (dockApps.size < config.dockMaxIcons) {
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            DockFallbackButton(NovaIcons.Grid, "Apps", accent) { onOpenDrawer(false) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DockFallbackButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    accent: Color,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(accent.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = label, tint = accent, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun ClockWidget(nowMs: Long, style: ClockStyle, showSeconds: Boolean, accent: Color) {
    val date = remember(nowMs / 1000) { Date(nowMs) }
    val timePattern = when {
        style == ClockStyle.MINIMAL_12H && showSeconds -> "hh:mm:ss a"
        style == ClockStyle.MINIMAL_12H -> "hh:mm a"
        showSeconds -> "HH:mm:ss"
        else -> "HH:mm"
    }
    val timeText = remember(nowMs / 1000, timePattern) {
        SimpleDateFormat(timePattern, Locale.getDefault()).format(date)
    }
    val dateText = remember(nowMs / 60000) {
        SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(date)
    }

    Column {
        if (style == ClockStyle.BOLD_STACKED) {
            val parts = SimpleDateFormat("HH:mm", Locale.getDefault()).format(date).split(":")
            Text(parts.getOrElse(0) { "00" }, fontSize = 52.sp, fontWeight = FontWeight.Black, color = NovaPalette.TextPrimary, lineHeight = 48.sp)
            Text(parts.getOrElse(1) { "00" }, fontSize = 52.sp, fontWeight = FontWeight.Black, color = accent, lineHeight = 48.sp)
        } else {
            Text(timeText, fontSize = if (showSeconds) 38.sp else 48.sp, fontWeight = FontWeight.Light, color = NovaPalette.TextPrimary, letterSpacing = (-1).sp)
        }
        Text(dateText.uppercase(), fontSize = 12.sp, fontWeight = FontWeight.Medium, color = NovaPalette.TextSecondary, letterSpacing = 1.6.sp)
    }
}

@Composable
private fun NovaTelemetryHubPage(
    config: LauncherConfig,
    accent: Color,
    perfMonitor: PerformanceMonitor,
    onOpenHardwarePage: (SettingsPage) -> Unit,
    onBackHome: () -> Unit
) {
    val perf by perfMonitor.snapshot.collectAsState()
    val mem = perf.memory
    val st = perf.storage

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text("NOVA Hardware Hub", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = NovaPalette.TextPrimary)
                Text("Live telemetry · tap any module to configure", fontSize = 11.5.sp, color = NovaPalette.TextSecondary)
            }
            PillButton("Home", accent = accent, filled = false, onClick = onBackHome)
        }

        GlassCard(surfaceColor = NovaPalette.Surface.copy(alpha = config.glassOpacity)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Virtual RAM Engine", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = NovaPalette.TextPrimary)
                Text("Configure →", fontSize = 11.5.sp, color = accent, modifier = Modifier.clickable { onOpenHardwarePage(SettingsPage.VIRTUAL_RAM) })
            }
            Spacer(Modifier.height(8.dp))
            mem?.let { m ->
                val used = (m.physicalTotalBytes - m.physicalAvailableBytes).coerceAtLeast(0L)
                val frac = if (m.physicalTotalBytes > 0L) used.toFloat() / m.physicalTotalBytes else 0f
                ProgressMeter("Physical RAM", "${NovaFormat.formatBytes(used)} / ${NovaFormat.formatBytes(m.physicalTotalBytes)}", frac, accent)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Swap Pool: ${NovaFormat.formatBytes(m.swapUsedOnDiskBytes)} / ${m.configuredSwapTargetGb} GB cap · ${m.pressureLevelLabel}",
                    fontSize = 11.sp, color = NovaPalette.TextSecondary
                )
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricTile(
                "Frame Pacing",
                "${"%.1f".format(perf.framePacing.effectiveFps)} FPS",
                "${perf.framePacing.jankFrames} jank frames",
                accent,
                Modifier.weight(1f).clickable { onOpenHardwarePage(SettingsPage.GPU_MANAGER) }
            )
            MetricTile(
                "Process CPU",
                "${"%.1f".format(perf.cpu?.processCpuPercent ?: 0f)}%",
                perf.cpu?.thermalStatusLabel ?: "Cool",
                NovaPalette.TierA,
                Modifier.weight(1f).clickable { onOpenHardwarePage(SettingsPage.PERFORMANCE_MONITOR) }
            )
        }

        GlassCard(surfaceColor = NovaPalette.Surface.copy(alpha = config.glassOpacity)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Live RAM Pressure Trace", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = NovaPalette.TextPrimary)
                Text("Benchmarks →", fontSize = 11.5.sp, color = accent, modifier = Modifier.clickable { onOpenHardwarePage(SettingsPage.PERFORMANCE_MONITOR) })
            }
            Spacer(Modifier.height(8.dp))
            SparklineChart(perf.ramHistory, maxValue = 1f, accent = accent)
        }

        GlassCard(surfaceColor = NovaPalette.Surface.copy(alpha = config.glassOpacity)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Virtual Storage", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = NovaPalette.TextPrimary)
                Text("Manage →", fontSize = 11.5.sp, color = accent, modifier = Modifier.clickable { onOpenHardwarePage(SettingsPage.STORAGE_MANAGER) })
            }
            Spacer(Modifier.height(8.dp))
            st?.let { s ->
                val frac = if (s.totalInternalBytes > 0L) s.usedInternalBytes.toFloat() / s.totalInternalBytes else 0f
                ProgressMeter("Internal Storage", "${NovaFormat.formatBytes(s.availableInternalBytes)} free", frac, NovaPalette.TierA)
                Spacer(Modifier.height(6.dp))
                Text("${s.virtualDiskCount} .nvd containers · APK ${NovaFormat.formatBytes(s.appApkBytes)}", fontSize = 11.sp, color = NovaPalette.TextSecondary)
            }
        }
    }
}

@Composable
private fun NovaAppDrawerScreen(
    config: LauncherConfig,
    apps: List<InstalledApp>,
    accent: Color,
    preferences: LauncherPreferences,
    appManager: NovaAppManager,
    autoFocusHint: Boolean,
    onPickApkFile: () -> Unit,
    onLaunchApp: (InstalledApp) -> Unit,
    onAppLongPress: (InstalledApp) -> Unit,
    onOpenSettings: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(AppCategory.ALL) }
    var sortMode by remember(config.drawerSortMode) { mutableStateOf(config.drawerSortMode) }

    val filtered = remember(apps, query, selectedCategory, sortMode, config.hiddenPackages, config.showHiddenApps) {
        val visible = apps.filter { app ->
            (config.showHiddenApps || app.packageName !in config.hiddenPackages) &&
                (selectedCategory == AppCategory.ALL || app.category == selectedCategory) &&
                (query.isBlank() || app.label.contains(query, ignoreCase = true) || app.packageName.contains(query, ignoreCase = true))
        }
        when (sortMode) {
            DrawerSortMode.ALPHABETICAL -> visible.sortedBy { it.label.lowercase() }
            DrawerSortMode.RECENT -> visible.sortedWith(compareByDescending<InstalledApp> { it.lastLaunchedMs }.thenBy { it.label.lowercase() })
            DrawerSortMode.CATEGORY -> visible.sortedWith(compareBy<InstalledApp> { it.category.ordinal }.thenBy { it.label.lowercase() })
        }
    }

    val recentStrip = remember(apps, config.hiddenPackages) {
        apps.filter { it.lastLaunchedMs > 0L && it.packageName !in config.hiddenPackages }
            .sortedByDescending { it.lastLaunchedMs }
            .take(5)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(if (config.amoledDark) NovaPalette.BgAmoled.copy(alpha = 0.96f) else NovaPalette.BgDark.copy(alpha = 0.96f))
            .clickable(
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        // Search + Close row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search ${apps.size} apps…", color = NovaPalette.TextSecondary, fontSize = 14.sp) },
                leadingIcon = { Icon(NovaIcons.Search, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp)) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        Icon(NovaIcons.Close, contentDescription = "Clear", tint = NovaPalette.TextSecondary, modifier = Modifier.size(18.dp).clickable { query = "" })
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = NovaPalette.Surface,
                    unfocusedContainerColor = NovaPalette.Surface,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    focusedTextColor = NovaPalette.TextPrimary,
                    unfocusedTextColor = NovaPalette.TextPrimary
                ),
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier.size(46.dp).clip(RoundedCornerShape(16.dp)).background(NovaPalette.Surface).clickable(onClick = onOpenSettings),
                contentAlignment = Alignment.Center
            ) {
                Icon(NovaIcons.Settings, contentDescription = "Drawer Settings", tint = NovaPalette.TextPrimary, modifier = Modifier.size(19.dp))
            }
            Box(
                modifier = Modifier.size(46.dp).clip(RoundedCornerShape(16.dp)).background(NovaPalette.Surface).clickable(onClick = onClose),
                contentAlignment = Alignment.Center
            ) {
                Icon(NovaIcons.Close, contentDescription = "Close", tint = NovaPalette.TextSecondary, modifier = Modifier.size(19.dp))
            }
        }

        Spacer(Modifier.height(10.dp))

        // Sort chips + Category chips
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DrawerSortMode.entries.forEach { mode ->
                val active = sortMode == mode
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (active) accent.copy(alpha = 0.2f) else NovaPalette.Surface)
                        .border(1.dp, if (active) accent else NovaPalette.Border, RoundedCornerShape(12.dp))
                        .clickable {
                            sortMode = mode
                            preferences.update { it.copy(drawerSortMode = mode) }
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(mode.displayName, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = if (active) accent else NovaPalette.TextSecondary)
                }
            }
            if (config.showDrawerCategories) {
                Box(Modifier.width(1.dp).height(26.dp).background(NovaPalette.Border))
                AppCategory.entries.forEach { cat ->
                    val active = selectedCategory == cat
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (active) Color.White.copy(alpha = 0.14f) else Color.Transparent)
                            .border(1.dp, if (active) Color.White.copy(alpha = 0.4f) else NovaPalette.Border, RoundedCornerShape(12.dp))
                            .clickable { selectedCategory = cat }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(cat.displayName, fontSize = 11.5.sp, color = if (active) NovaPalette.TextPrimary else NovaPalette.TextSecondary)
                    }
                }
            }
        }

        // Recently Used row
        if (query.isBlank() && selectedCategory == AppCategory.ALL && recentStrip.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text("RECENTLY USED", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = NovaPalette.TextSecondary, letterSpacing = 1.2.sp)
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(NovaPalette.Surface.copy(alpha = 0.7f))
                    .border(1.dp, NovaPalette.Border, RoundedCornerShape(18.dp))
                    .padding(vertical = 8.dp, horizontal = 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                recentStrip.forEach { app ->
                    AppShortcutTile(
                        app = app,
                        iconSize = 44.dp,
                        shape = iconShapeFor(config.iconShape),
                        showLabel = true,
                        appManager = appManager,
                        modifier = Modifier.weight(1f),
                        onClick = { onLaunchApp(app) },
                        onLongClick = { onAppLongPress(app) }
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        if (filtered.isEmpty() && query.isNotBlank()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = 40.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("No apps matching \"$query\"", fontSize = 14.sp, color = NovaPalette.TextSecondary)
                Spacer(Modifier.height(12.dp))
                PillButton("Search Web for \"$query\"", accent = accent) {
                    runCatching {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=${Uri.encode(query)}"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(intent)
                    }
                }
            }
        } else if (filtered.isEmpty() && config.showOnlyImportedApps) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = 40.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                GlassCard {
                    Text("No Imported Apps Visible", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = NovaPalette.TextPrimary)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Non-imported Android apps are hidden. Import an .apk file (it installs through Android's Package Installer) and it will appear here.",
                        fontSize = 12.sp,
                        color = NovaPalette.TextSecondary,
                        lineHeight = 17.sp
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PillButton("Import APK", accent = accent, modifier = Modifier.weight(1f), onClick = onPickApkFile)
                        PillButton("Show All Apps", accent = accent, filled = false, modifier = Modifier.weight(1f)) {
                            preferences.update { it.copy(showOnlyImportedApps = false) }
                        }
                    }
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(config.drawerColumns.coerceIn(3, 6)),
                contentPadding = PaddingValues(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(
                    items = filtered,
                    key = { "${it.packageName}/${it.activityName}" },
                    contentType = { "app_tile" }
                ) { app ->
                    AppShortcutTile(
                        app = app,
                        iconSize = config.iconSizeDp.dp,
                        shape = iconShapeFor(config.iconShape),
                        showLabel = true,
                        appManager = appManager,
                        dimmed = app.packageName in config.hiddenPackages,
                        onClick = { onLaunchApp(app) },
                        onLongClick = { onAppLongPress(app) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppShortcutTile(
    app: InstalledApp,
    iconSize: Dp,
    shape: Shape,
    showLabel: Boolean,
    appManager: NovaAppManager,
    modifier: Modifier = Modifier,
    dimmed: Boolean = false,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val iconBitmap by produceState<Bitmap?>(initialValue = appManager.getCachedIcon(app.packageName), app.packageName) {
        if (value == null) value = appManager.loadIconBitmap(app.packageName, 128)
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(vertical = 4.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(iconSize)
                .clip(shape)
                .background(Color.White.copy(alpha = if (dimmed) 0.04f else 0.08f)),
            contentAlignment = Alignment.Center
        ) {
            if (iconBitmap != null) {
                Image(
                    bitmap = iconBitmap!!.asImageBitmap(),
                    contentDescription = app.label,
                    modifier = Modifier.fillMaxSize(),
                    alpha = if (dimmed) 0.45f else 1f
                )
            } else {
                Text(
                    app.label.take(1).uppercase(),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = NovaPalette.TextPrimary
                )
            }
        }
        if (showLabel) {
            Spacer(Modifier.height(5.dp))
            Text(
                app.label,
                fontSize = 11.sp,
                color = if (dimmed) NovaPalette.TextSecondary else NovaPalette.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun NovaQuickActionsSheet(
    accent: Color,
    onOpenSettings: (SettingsPage) -> Unit,
    onPickApk: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    fun openSystemAction(action: String) {
        runCatching {
            context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.65f))
            .clickable(onClick = onClose)
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(16.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(NovaPalette.Surface)
                .border(1.dp, NovaPalette.Border, RoundedCornerShape(24.dp))
                .clickable(enabled = false) {}
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Quick Actions & System Shortcuts", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = NovaPalette.TextPrimary)
                Icon(NovaIcons.Close, contentDescription = "Close", tint = NovaPalette.TextSecondary, modifier = Modifier.size(18.dp).clickable(onClick = onClose))
            }

            DisclaimerBanner("Standard launchers cannot replace Android's system notification shade without OS privileges. These shortcuts use supported Android Settings APIs.")

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton("Wi-Fi", accent = accent, filled = false, modifier = Modifier.weight(1f)) { openSystemAction(Settings.ACTION_WIFI_SETTINGS) }
                PillButton("Bluetooth", accent = accent, filled = false, modifier = Modifier.weight(1f)) { openSystemAction(Settings.ACTION_BLUETOOTH_SETTINGS) }
                PillButton("Display", accent = accent, filled = false, modifier = Modifier.weight(1f)) { openSystemAction(Settings.ACTION_DISPLAY_SETTINGS) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton("Sound", accent = accent, filled = false, modifier = Modifier.weight(1f)) { openSystemAction(Settings.ACTION_SOUND_SETTINGS) }
                PillButton("Battery", accent = accent, filled = false, modifier = Modifier.weight(1f)) { openSystemAction(Intent.ACTION_POWER_USAGE_SUMMARY) }
                PillButton("Shade Try", accent = accent, modifier = Modifier.weight(1f)) {
                    tryExpandNotificationShade(context)
                    onClose()
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton("Import APK", accent = NovaPalette.TierA, filled = false, modifier = Modifier.weight(1f), onClick = onPickApk)
                PillButton("Wallpaper", accent = accent, filled = false, modifier = Modifier.weight(1f)) { onOpenSettings(SettingsPage.APPEARANCE) }
                PillButton("Settings", accent = accent, modifier = Modifier.weight(1f)) { onOpenSettings(SettingsPage.HUB) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppActionDialog(
    app: InstalledApp,
    config: LauncherConfig,
    accent: Color,
    appManager: NovaAppManager,
    onDismiss: () -> Unit,
    onLaunch: () -> Unit,
    onToggleHome: () -> Unit,
    onToggleDock: () -> Unit,
    onToggleHide: () -> Unit,
    onAppInfo: () -> Unit,
    onUninstall: () -> Unit
) {
    val isPinnedHome = app.packageName in config.pinnedHomePackages
    val isPinnedDock = app.packageName in config.dockPackages
    val isHidden = app.packageName in config.hiddenPackages
    val storageInfo by produceState<com.novaos.appmanager.AppStorageInfo?>(initialValue = null, app.packageName) {
        value = appManager.queryPerAppStorage(app.packageName)
    }

    BasicAlertDialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(NovaPalette.Surface)
                .border(1.dp, NovaPalette.Border, RoundedCornerShape(22.dp))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(app.label, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = NovaPalette.TextPrimary)
            Text("${app.packageName} · v${app.versionName}", fontSize = 11.sp, color = NovaPalette.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                storageInfo?.let { st ->
                    "Storage: APK ${NovaFormat.formatBytes(st.appBytes)} · Data ${NovaFormat.formatBytes(st.dataBytes)} · Cache ${NovaFormat.formatBytes(st.cacheBytes)}"
                } ?: "Storage stats: Grant Usage Access in Settings → OS & System",
                fontSize = 10.5.sp,
                color = if (storageInfo != null) NovaPalette.TierA else NovaPalette.TextSecondary
            )
            Spacer(Modifier.height(4.dp))
            PillButton("Launch App", accent = accent, modifier = Modifier.fillMaxWidth(), onClick = onLaunch)
            PillButton(if (isPinnedHome) "Remove from Home" else "Pin to Home", accent = accent, filled = false, modifier = Modifier.fillMaxWidth(), onClick = onToggleHome)
            PillButton(if (isPinnedDock) "Remove from Dock" else "Pin to Dock", accent = accent, filled = false, modifier = Modifier.fillMaxWidth(), onClick = onToggleDock)
            PillButton(if (isHidden) "Unhide in Drawer" else "Hide from Drawer", accent = NovaPalette.TierB, filled = false, modifier = Modifier.fillMaxWidth(), onClick = onToggleHide)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton("App Info", accent = NovaPalette.TextPrimary, filled = false, modifier = Modifier.weight(1f), onClick = onAppInfo)
                if (!app.isSystemApp) {
                    PillButton("Uninstall", accent = NovaPalette.Danger, filled = false, modifier = Modifier.weight(1f), onClick = onUninstall)
                }
            }
        }
    }
}

private fun iconShapeFor(style: IconShapeStyle): Shape = when (style) {
    IconShapeStyle.CIRCLE -> CircleShape
    IconShapeStyle.ROUNDED -> RoundedCornerShape(14.dp)
    IconShapeStyle.SQUIRCLE -> RoundedCornerShape(28)
}

private fun tryExpandNotificationShade(context: Context): Boolean {
    return runCatching {
        @Suppress("WrongConstant")
        val service = context.getSystemService("statusbar") ?: return false
        val statusBarManager = Class.forName("android.app.StatusBarManager")
        val method = statusBarManager.getMethod("expandNotificationsPanel")
        method.invoke(service)
        true
    }.getOrDefault(false)
}

private fun decodeSampledWallpaper(context: Context, uri: Uri): Bitmap? {
    return runCatching {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, boundsOpts) }
        var sample = 1
        while (boundsOpts.outWidth / sample > 1440 || boundsOpts.outHeight / sample > 2880) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    }.getOrNull()
}
