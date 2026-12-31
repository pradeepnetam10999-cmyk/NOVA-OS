package com.novaos.launcher

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.lifecycleScope
import com.novaos.launcher.ui.NovaLauncherRoot
import com.novaos.settings.ui.NovaPalette
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private lateinit var container: NovaContainer
    private val resumePulse = androidx.compose.runtime.mutableIntStateOf(0)
    private var wasPaused = false

    private val wallpaperPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            container.preferences.update { it.copy(wallpaperUri = uri.toString()) }
            Toast.makeText(this, "Custom wallpaper updated", Toast.LENGTH_SHORT).show()
        }
    }

    private val apkPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            lifecycleScope.launch {
                val res = container.appManager.importApkFromUri(uri)
                res.onSuccess { info ->
                    val msg = if (info.isValid) {
                        "Imported ${info.appLabel} (${info.packageName})"
                    } else {
                        "Invalid APK selected"
                    }
                    Toast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show()
                }.onFailure { err ->
                    Toast.makeText(this@MainActivity, "Import failed: ${err.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private val defaultHomeLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val active = container.appManager.isDefaultLauncher()
        val msg = if (active) "NOVA OS is now your default Home Launcher" else "Default Home unchanged"
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as NovaApplication
        container = app.container

        // Live package install/update/uninstall listener
        container.appManager.registerPackageObserver {
            lifecycleScope.launch { container.appManager.loadInstalledApps() }
        }

        // Load installed apps asynchronously so first frame paints immediately
        lifecycleScope.launch {
            container.appManager.loadInstalledApps()
        }

        // Measure approximate cold startup duration after first frame draw
        window.decorView.post {
            val startupMs = (SystemClock.elapsedRealtime() - app.processStartElapsedMs).coerceAtLeast(1L)
            container.performanceMonitor.recordColdStartupMs(startupMs)
        }

        setContent {
            val config by container.preferences.config.collectAsState()
            val accent = Color(config.accentPreset.primaryHex)

            LaunchedEffect(config.renderProfile) {
                applyPreferredRefreshRate()
            }

            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = accent,
                    background = if (config.amoledDark) NovaPalette.BgAmoled else NovaPalette.BgDark,
                    surface = NovaPalette.Surface,
                    onBackground = NovaPalette.TextPrimary,
                    onSurface = NovaPalette.TextPrimary
                )
            ) {
                NovaLauncherRoot(
                    preferences = container.preferences,
                    appManager = container.appManager,
                    perfMonitor = container.performanceMonitor,
                    resumePulse = resumePulse.intValue,
                    onPickWallpaper = { wallpaperPicker.launch(arrayOf("image/*")) },
                    onClearWallpaper = {
                        container.preferences.update { it.copy(wallpaperUri = null) }
                    },
                    onPickApkFile = {
                        apkPicker.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream"))
                    },
                    onRequestDefaultHome = {
                        runCatching {
                            defaultHomeLauncher.launch(container.appManager.createDefaultHomeIntent())
                        }.onFailure {
                            Toast.makeText(this, "Open Android Settings → Default Apps → Home", Toast.LENGTH_LONG).show()
                        }
                    },
                    onAppLaunched = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                            overrideActivityTransition(
                                OVERRIDE_TRANSITION_OPEN,
                                R.anim.nova_app_open_enter,
                                R.anim.nova_app_open_exit
                            )
                        } else {
                            @Suppress("DEPRECATION")
                            overridePendingTransition(R.anim.nova_app_open_enter, R.anim.nova_app_open_exit)
                        }
                    }
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        container.gpuManager.startFrameMonitoring()
        container.performanceMonitor.startForegroundSampling(lifecycleScope, intervalMs = 1500L)
    }

    override fun onPause() {
        wasPaused = true
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        if (wasPaused) {
            wasPaused = false
            resumePulse.intValue += 1
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                overrideActivityTransition(
                    OVERRIDE_TRANSITION_CLOSE,
                    R.anim.nova_app_close_enter,
                    R.anim.nova_app_close_exit
                )
            } else {
                @Suppress("DEPRECATION")
                overridePendingTransition(R.anim.nova_app_close_enter, R.anim.nova_app_close_exit)
            }
        }
    }

    override fun onStop() {
        container.performanceMonitor.stopForegroundSampling()
        container.gpuManager.stopFrameMonitoring()
        super.onStop()
    }

    override fun onDestroy() {
        container.appManager.unregisterPackageObserver()
        super.onDestroy()
    }

    private fun applyPreferredRefreshRate() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                val modes = display?.supportedModes ?: return
                val rates = modes.map { it.refreshRate }.distinct()
                val desired = container.gpuManager.preferredRefreshRateFor(
                    container.preferences.current().renderProfile,
                    rates
                )
                val targetMode = modes.minByOrNull { kotlin.math.abs(it.refreshRate - desired) }
                if (targetMode != null) {
                    val attrs = window.attributes
                    attrs.preferredDisplayModeId = targetMode.modeId
                    window.attributes = attrs
                }
            }
        }
    }
}
