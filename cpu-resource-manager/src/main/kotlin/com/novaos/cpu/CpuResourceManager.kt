package com.novaos.cpu

import android.app.job.JobScheduler
import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import com.novaos.launcher.core.model.CapabilityDescriptor
import com.novaos.launcher.core.model.CapabilityTier
import java.io.File

data class CpuSnapshot(
    val coreCount: Int,
    val socModel: String,
    val hardwareName: String,
    val supportedAbis: List<String>,
    val processCpuPercent: Float,
    val processElapsedCpuMs: Long,
    val coreFrequenciesKhz: List<Long>,
    val freqReadable: Boolean,
    val thermalStatusLabel: String,
    val thermalStatusCode: Int,
    val powerSaveMode: Boolean,
    val scheduledJobsCount: Int
)

/**
 * Monitors real CPU topology, process CPU utilization, thermal status, and Android-supported job scheduling.
 * Explicitly avoids persistent background polling services.
 */
class CpuResourceManager(context: Context) {
    private val appContext = context.applicationContext
    private val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as PowerManager
    private val jobScheduler = appContext.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler

    private var prevCpuTimeMs = Process.getElapsedCpuTime()
    private var prevWallTimeMs = SystemClock.elapsedRealtime()
    private val coreCount = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)

    fun readSnapshot(): CpuSnapshot {
        val nowCpu = Process.getElapsedCpuTime()
        val nowWall = SystemClock.elapsedRealtime()
        val deltaCpu = (nowCpu - prevCpuTimeMs).coerceAtLeast(0L)
        val deltaWall = (nowWall - prevWallTimeMs).coerceAtLeast(1L)
        // Normalized across all cores (0f..100f).
        val cpuPct = if (deltaWall >= 250L) {
            prevCpuTimeMs = nowCpu
            prevWallTimeMs = nowWall
            ((deltaCpu.toFloat() / (deltaWall.toFloat() * coreCount)) * 100f).coerceIn(0f, 100f)
        } else {
            0f
        }

        val freqs = readCoreFrequencies()
        val thermal = readThermalStatus()
        val jobsCount = runCatching { jobScheduler.allPendingJobs.size }.getOrDefault(0)

        val socModel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Build.SOC_MODEL.takeIf { it.isNotBlank() && it != "unknown" } ?: Build.HARDWARE
        } else {
            Build.HARDWARE
        }

        return CpuSnapshot(
            coreCount = coreCount,
            socModel = socModel,
            hardwareName = Build.HARDWARE,
            supportedAbis = Build.SUPPORTED_ABIS.toList(),
            processCpuPercent = cpuPct,
            processElapsedCpuMs = nowCpu,
            coreFrequenciesKhz = freqs,
            freqReadable = freqs.any { it > 0L },
            thermalStatusLabel = thermal.second,
            thermalStatusCode = thermal.first,
            powerSaveMode = powerManager.isPowerSaveMode,
            scheduledJobsCount = jobsCount
        )
    }

    fun recommendedWorkerParallelism(backgroundOptimizationEnabled: Boolean): Int {
        return if (backgroundOptimizationEnabled || powerManager.isPowerSaveMode) {
            (coreCount / 2).coerceIn(1, 2)
        } else {
            (coreCount - 1).coerceIn(2, 4)
        }
    }

    fun capabilities(): List<CapabilityDescriptor> = listOf(
        CapabilityDescriptor(
            name = "CPU Topology, Process CPU% & Thermal Status",
            tier = CapabilityTier.TIER_A_APP_SPACE,
            implemented = true,
            detail = "Uses Process.getElapsedCpuTime(), PowerManager thermal status, and Build APIs."
        ),
        CapabilityDescriptor(
            name = "Adaptive Background Work Throttling",
            tier = CapabilityTier.TIER_A_APP_SPACE,
            implemented = true,
            detail = "Caps coroutine parallelism and pauses telemetry when launcher is backgrounded."
        ),
        CapabilityDescriptor(
            name = "System-Wide Per-App CPU Profiling",
            tier = CapabilityTier.TIER_B_PRIVILEGED,
            implemented = false,
            detail = "Android restricts /proc/stat and other processes' CPU stats on Android 8+."
        ),
        CapabilityDescriptor(
            name = "Custom CPU Governor / EAS Scheduler Tuning",
            tier = CapabilityTier.TIER_C_AOSP_KERNEL,
            implemented = false,
            detail = "Requires Linux kernel cpufreq/schedutil/cpuset control in custom AOSP."
        )
    )

    private fun readCoreFrequencies(): List<Long> {
        val result = ArrayList<Long>(coreCount)
        for (i in 0 until coreCount) {
            val freq = runCatching {
                val f = File("/sys/devices/system/cpu/cpu$i/cpufreq/scaling_cur_freq")
                if (f.canRead()) f.readText().trim().toLongOrNull() ?: 0L else 0L
            }.getOrDefault(0L)
            result.add(freq)
        }
        return result
    }

    private fun readThermalStatus(): Pair<Int, String> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return 0 to "Normal (API < 29)"
        return runCatching {
            val code = powerManager.currentThermalStatus
            val label = when (code) {
                PowerManager.THERMAL_STATUS_NONE -> "Cool"
                PowerManager.THERMAL_STATUS_LIGHT -> "Warm"
                PowerManager.THERMAL_STATUS_MODERATE -> "Moderate"
                PowerManager.THERMAL_STATUS_SEVERE -> "Severe"
                PowerManager.THERMAL_STATUS_CRITICAL -> "Critical"
                PowerManager.THERMAL_STATUS_EMERGENCY -> "Emergency"
                PowerManager.THERMAL_STATUS_SHUTDOWN -> "Shutdown"
                else -> "Unknown"
            }
            code to label
        }.getOrDefault(0 to "Unavailable")
    }
}
