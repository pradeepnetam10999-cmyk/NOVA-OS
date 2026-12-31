package com.novaos.perfmon

import com.novaos.cpu.CpuResourceManager
import com.novaos.cpu.CpuSnapshot
import com.novaos.launcher.core.prefs.LauncherPreferences
import com.novaos.launcher.core.util.NovaFormat
import com.novaos.vgpu.FramePacingSnapshot
import com.novaos.vgpu.GpuCapabilities
import com.novaos.vgpu.VirtualGpuManager
import com.novaos.vmem.MemorySnapshot
import com.novaos.vmem.SwapBenchmarkResult
import com.novaos.vmem.VirtualMemoryManager
import com.novaos.vstorage.StorageBenchmarkResult
import com.novaos.vstorage.StorageSnapshot
import com.novaos.vstorage.VirtualStorageManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class PerformanceSnapshot(
    val memory: MemorySnapshot? = null,
    val cpu: CpuSnapshot? = null,
    val storage: StorageSnapshot? = null,
    val gpuCaps: GpuCapabilities? = null,
    val framePacing: FramePacingSnapshot = FramePacingSnapshot(),
    val ramHistory: List<Float> = emptyList(),
    val cpuHistory: List<Float> = emptyList(),
    val fpsHistory: List<Float> = emptyList(),
    val coldStartupMs: Long = 0L
)

data class DiagnosticBenchmarkSuite(
    val swapBenchmark: SwapBenchmarkResult,
    val storageBenchmark: StorageBenchmarkResult,
    val cpuPrimeScoreMs: Double,
    val completedAtMs: Long = System.currentTimeMillis()
)

/**
 * Lifecycle-aware telemetry aggregator that ONLY polls while the user is actively viewing
 * the launcher or telemetry screens — guaranteeing zero idle background battery drain.
 */
class PerformanceMonitor(
    private val preferences: LauncherPreferences,
    val memoryManager: VirtualMemoryManager,
    val gpuManager: VirtualGpuManager,
    val storageManager: VirtualStorageManager,
    val cpuManager: CpuResourceManager
) {
    private val _snapshot = MutableStateFlow(PerformanceSnapshot())
    val snapshot: StateFlow<PerformanceSnapshot> = _snapshot.asStateFlow()

    private val _lastSuite = MutableStateFlow<DiagnosticBenchmarkSuite?>(null)
    val lastSuite: StateFlow<DiagnosticBenchmarkSuite?> = _lastSuite.asStateFlow()

    @Volatile
    private var coldStartupMs: Long = 0L

    private var samplingJob: Job? = null
    private val ramHist = ArrayDeque<Float>(40)
    private val cpuHist = ArrayDeque<Float>(40)
    private val fpsHist = ArrayDeque<Float>(40)

    fun recordColdStartupMs(durationMs: Long) {
        if (coldStartupMs == 0L && durationMs > 0L) {
            coldStartupMs = durationMs
            _snapshot.value = _snapshot.value.copy(coldStartupMs = durationMs)
        }
    }

    fun startForegroundSampling(scope: CoroutineScope, intervalMs: Long = 1500L) {
        if (samplingJob?.isActive == true) return
        samplingJob = scope.launch(Dispatchers.Default) {
            val gpuCaps = gpuManager.probeCapabilities()
            while (isActive) {
                val cfg = preferences.current()
                val mem = memoryManager.readSnapshot(cfg.vramTargetGb, cfg.vramCompressionEnabled)
                val cpu = cpuManager.readSnapshot()
                val storage = storageManager.readSnapshot()
                val pacing = gpuManager.framePacing.value

                val ramUsedFrac = if (mem.physicalTotalBytes > 0L) {
                    ((mem.physicalTotalBytes - mem.physicalAvailableBytes).toFloat() / mem.physicalTotalBytes).coerceIn(0f, 1f)
                } else 0f

                push(ramHist, ramUsedFrac)
                push(cpuHist, (cpu.processCpuPercent / 100f).coerceIn(0f, 1f))
                push(fpsHist, pacing.effectiveFps)

                _snapshot.value = PerformanceSnapshot(
                    memory = mem,
                    cpu = cpu,
                    storage = storage,
                    gpuCaps = gpuCaps,
                    framePacing = pacing,
                    ramHistory = ramHist.toList(),
                    cpuHistory = cpuHist.toList(),
                    fpsHistory = fpsHist.toList(),
                    coldStartupMs = coldStartupMs
                )
                delay(intervalMs.coerceAtLeast(1000L))
            }
        }
    }

    fun stopForegroundSampling() {
        samplingJob?.cancel()
        samplingJob = null
    }

    fun refreshNow() {
        val cfg = preferences.current()
        val mem = memoryManager.readSnapshot(cfg.vramTargetGb, cfg.vramCompressionEnabled)
        val cpu = cpuManager.readSnapshot()
        val storage = storageManager.readSnapshot()
        _snapshot.value = _snapshot.value.copy(
            memory = mem,
            cpu = cpu,
            storage = storage,
            framePacing = gpuManager.framePacing.value,
            coldStartupMs = coldStartupMs
        )
    }

    suspend fun runFullBenchmark(): DiagnosticBenchmarkSuite = withContext(Dispatchers.Default) {
        val cfg = preferences.current()
        val swapBench = memoryManager.runSwapBenchmark(cfg.vramTargetGb, cfg.vramCompressionEnabled)
        val ioBench = storageManager.runIoBenchmark()
        val cpuMs = measureCpuPrimeSieve(limit = 150_000)
        val suite = DiagnosticBenchmarkSuite(
            swapBenchmark = swapBench,
            storageBenchmark = ioBench,
            cpuPrimeScoreMs = cpuMs
        )
        _lastSuite.value = suite
        suite
    }

    fun buildDiagnosticsReport(): String {
        val s = _snapshot.value
        val suite = _lastSuite.value
        return buildString {
            appendLine("NOVA OS Telemetry Report")
            appendLine("========================")
            appendLine("Cold Startup: ${s.coldStartupMs} ms")
            s.memory?.let { m ->
                appendLine("Physical RAM: ${NovaFormat.formatBytes(m.physicalTotalBytes - m.physicalAvailableBytes)} / ${NovaFormat.formatBytes(m.physicalTotalBytes)} (${m.pressureLevelLabel})")
                appendLine("Process PSS: ${m.processTotalPssKb} KB | JVM Heap: ${NovaFormat.formatBytes(m.jvmHeapUsedBytes)} / ${NovaFormat.formatBytes(m.jvmHeapMaxBytes)}")
                appendLine("Storage Swap Pool: ${NovaFormat.formatBytes(m.swapUsedOnDiskBytes)} / ${NovaFormat.formatBytes(m.effectiveSwapCapBytes)} (target ${m.configuredSwapTargetGb} GB, NOT physical RAM)")
            }
            s.gpuCaps?.let { g ->
                appendLine("GPU: ${g.glVendor} / ${g.glRenderer}")
                appendLine("GLES: ${g.glEsVersion} | Vulkan: ${g.vulkanVersionLabel} | Display: ${g.displayResolution} @ ${g.activeRefreshRateHz} Hz")
            }
            appendLine("Frame Pacing: ${"%.1f".format(s.framePacing.effectiveFps)} FPS | avg ${NovaFormat.formatMs(s.framePacing.avgFrameMs)} | p95 ${NovaFormat.formatMs(s.framePacing.p95FrameMs)} | jank ${s.framePacing.jankFrames}/${s.framePacing.totalFrames}")
            s.cpu?.let { c ->
                appendLine("CPU: ${c.socModel} (${c.coreCount} cores, ${c.supportedAbis.joinToString(",")})")
                appendLine("Process CPU: ${"%.1f".format(c.processCpuPercent)}% | Thermal: ${c.thermalStatusLabel} | PowerSave: ${c.powerSaveMode}")
            }
            s.storage?.let { st ->
                appendLine("Storage: ${NovaFormat.formatBytes(st.usedInternalBytes)} / ${NovaFormat.formatBytes(st.totalInternalBytes)} (APK ${NovaFormat.formatBytes(st.appApkBytes)}, cache ${NovaFormat.formatBytes(st.appCacheBytes)})")
            }
            suite?.let { b ->
                appendLine("--- Benchmark ---")
                appendLine("Swap Compress: ${"%.2f".format(b.swapBenchmark.writeCompressMs)} ms | Decompress: ${"%.2f".format(b.swapBenchmark.readDecompressMs)} ms | Ratio: ${"%.2f".format(b.swapBenchmark.compressionRatio)}x | OK=${b.swapBenchmark.integrityVerified}")
                appendLine("Storage I/O: Write ${"%.1f".format(b.storageBenchmark.writeMbPerSec)} MB/s | Read ${"%.1f".format(b.storageBenchmark.readMbPerSec)} MB/s | OK=${b.storageBenchmark.verified}")
                appendLine("CPU Sieve (150k): ${"%.2f".format(b.cpuPrimeScoreMs)} ms")
            }
        }
    }

    private fun push(q: ArrayDeque<Float>, value: Float) {
        q.addLast(value)
        if (q.size > 40) q.removeFirst()
    }

    private fun measureCpuPrimeSieve(limit: Int): Double {
        val t0 = System.nanoTime()
        val isComposite = BooleanArray(limit + 1)
        var p = 2
        while (p * p <= limit) {
            if (!isComposite[p]) {
                var m = p * p
                while (m <= limit) {
                    isComposite[m] = true
                    m += p
                }
            }
            p++
        }
        val t1 = System.nanoTime()
        return (t1 - t0) / 1_000_000.0
    }
}
