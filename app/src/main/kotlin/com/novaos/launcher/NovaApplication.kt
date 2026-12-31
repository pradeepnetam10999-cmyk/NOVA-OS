package com.novaos.launcher

import android.app.Application
import android.content.ComponentCallbacks2
import android.os.SystemClock
import com.novaos.appmanager.NovaAppManager
import com.novaos.cpu.CpuResourceManager
import com.novaos.launcher.core.prefs.LauncherPreferences
import com.novaos.perfmon.PerformanceMonitor
import com.novaos.vgpu.VirtualGpuManager
import com.novaos.vmem.VirtualMemoryManager
import com.novaos.vstorage.VirtualStorageManager

/**
 * Lightweight manual dependency container. Zero reflection/DI-framework overhead on startup.
 */
class NovaContainer(app: Application) {
    val preferences = LauncherPreferences(app)
    val appManager = NovaAppManager(app, preferences)
    val memoryManager = VirtualMemoryManager(app)
    val gpuManager = VirtualGpuManager(app)
    val storageManager = VirtualStorageManager(app)
    val cpuManager = CpuResourceManager(app)
    val performanceMonitor = PerformanceMonitor(
        preferences = preferences,
        memoryManager = memoryManager,
        gpuManager = gpuManager,
        storageManager = storageManager,
        cpuManager = cpuManager
    )
}

class NovaApplication : Application() {
    val processStartElapsedMs: Long = SystemClock.elapsedRealtime()
    lateinit var container: NovaContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = NovaContainer(this)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (!::container.isInitialized) return
        val cfg = container.preferences.current()
        container.memoryManager.onTrimMemory(level, cfg.vramCompressionEnabled, cfg.vramTargetGb)
        @Suppress("DEPRECATION")
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            container.appManager.trimIconCache(aggressive = level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
        }
    }
}
