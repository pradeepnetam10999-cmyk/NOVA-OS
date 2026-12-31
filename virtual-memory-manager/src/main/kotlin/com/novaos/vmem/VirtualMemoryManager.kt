package com.novaos.vmem

import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.os.Debug
import android.os.StatFs
import com.novaos.launcher.core.model.CapabilityDescriptor
import com.novaos.launcher.core.model.CapabilityTier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.Deflater
import java.util.zip.Inflater

/**
 * Snapshot of real physical memory and NOVA OS storage-backed virtual swap pool.
 * Storage-backed swap is ALWAYS kept strictly separate from physical RAM.
 */
data class MemorySnapshot(
    val physicalTotalBytes: Long,
    val physicalAvailableBytes: Long,
    val physicalLowMemory: Boolean,
    val memoryThresholdBytes: Long,
    val jvmHeapUsedBytes: Long,
    val jvmHeapMaxBytes: Long,
    val processTotalPssKb: Long,
    val processNativeHeapKb: Long,
    val processDalvikPssKb: Long,
    val swapKernelTotalKb: Long,
    val swapKernelFreeKb: Long,
    val procMeminfoReadable: Boolean,
    val configuredSwapTargetGb: Int,
    val effectiveSwapCapBytes: Long,
    val swapUsedOnDiskBytes: Long,
    val swapLogicalUncompressedBytes: Long,
    val swapSegmentCount: Int,
    val compressionEnabled: Boolean,
    val lastCompressionRatio: Float,
    val pressureLevelLabel: String,
    val lastTrimLevel: Int,
    val timestampMs: Long = System.currentTimeMillis()
)

data class SwapBenchmarkResult(
    val inputBytes: Int,
    val compressedBytes: Int,
    val compressionRatio: Float,
    val writeCompressMs: Double,
    val readDecompressMs: Double,
    val integrityVerified: Boolean
)

/**
 * Future integration contract for AOSP / Linux kernel zram or swapfile backends.
 * Not active in Tier A standard APK mode.
 */
interface KernelZramBridge {
    val isAvailable: Boolean
    val backendName: String
    fun queryZramStats(): Map<String, Long>
}

/**
 * Read-only Linux kernel zram / /proc/swaps probe used when SELinux permits inspection.
 * Writing/configuring zram still requires Tier C kernel/init privileges.
 */
class LinuxProcZramBridge : KernelZramBridge {
    private val zramDir = File("/sys/block/zram0")

    override val isAvailable: Boolean
        get() = runCatching {
            File("/proc/swaps").canRead() || (zramDir.exists() && zramDir.canRead())
        }.getOrDefault(false)

    override val backendName: String
        get() = if (isAvailable) {
            "Read-Only Linux zram/procfs Probe (Write requires Tier C AOSP/Kernel)"
        } else {
            "Restricted by SELinux (Requires Tier C Kernel / init access)"
        }

    override fun queryZramStats(): Map<String, Long> {
        val map = LinkedHashMap<String, Long>()
        listOf("disksize", "orig_data_size", "compr_data_size", "mem_used_total").forEach { node ->
            runCatching {
                val f = File(zramDir, node)
                if (f.canRead()) {
                    f.readText().trim().toLongOrNull()?.let { map[node] = it }
                }
            }
        }
        return map
    }
}

class UnprivilegedZramBridge : KernelZramBridge {
    override val isAvailable: Boolean = false
    override val backendName: String = "Unavailable (Requires Tier C Kernel / init access)"
    override fun queryZramStats(): Map<String, Long> = emptyMap()
}

/**
 * Manages real app-space storage-backed compressed swap segments for launcher caches/state.
 * Never reports disk space as physical RAM.
 */
class VirtualSwapStore(private val swapDir: File) {
    private val indexLock = Any()
    private val segments = LinkedHashMap<String, SwapSegmentMeta>(16, 0.75f, true)
    private var hitCount: Long = 0L
    private var missCount: Long = 0L
    private var evictionCount: Long = 0L

    data class SwapSegmentMeta(
        val id: String,
        val fileName: String,
        val logicalBytes: Long,
        val diskBytes: Long,
        val compressed: Boolean,
        val updatedAtMs: Long
    )

    data class SwapStoreStats(
        val segmentCount: Int,
        val diskBytes: Long,
        val logicalBytes: Long,
        val hits: Long,
        val misses: Long,
        val evictions: Long
    )

    init {
        if (!swapDir.exists()) swapDir.mkdirs()
        rebuildIndex()
    }

    private fun rebuildIndex() {
        synchronized(indexLock) {
            segments.clear()
            swapDir.listFiles()?.forEach { file ->
                if (file.isFile && file.name.endsWith(".nswap")) {
                    val compressed = file.name.endsWith("_c_.nswap")
                    val key = file.name
                        .removeSuffix("_c_.nswap")
                        .removeSuffix("_u_.nswap")
                        .removeSuffix(".nswap")
                    segments[key] = SwapSegmentMeta(
                        id = key,
                        fileName = file.name,
                        logicalBytes = file.length(), // conservative estimate on restart
                        diskBytes = file.length(),
                        compressed = compressed,
                        updatedAtMs = file.lastModified()
                    )
                }
            }
        }
    }

    fun writeSegment(
        id: String,
        data: ByteArray,
        compress: Boolean,
        maxCapBytes: Long
    ): SwapSegmentMeta {
        val safeId = sanitizeId(id)
        val payload = if (compress) deflate(data) else data
        val fileName = if (compress) "${safeId}_c_.nswap" else "${safeId}_u_.nswap"
        val target = File(swapDir, fileName)

        synchronized(indexLock) {
            evictIfNeededLocked(maxCapBytes - payload.size)
            // Remove older variant if compression mode toggled for this key.
            segments.remove(safeId)?.let { old -> File(swapDir, old.fileName).delete() }
            target.writeBytes(payload)
            val meta = SwapSegmentMeta(
                id = safeId,
                fileName = fileName,
                logicalBytes = data.size.toLong(),
                diskBytes = payload.size.toLong(),
                compressed = compress,
                updatedAtMs = System.currentTimeMillis()
            )
            segments[safeId] = meta
            return meta
        }
    }

    fun readSegment(id: String): ByteArray? {
        val safeId = sanitizeId(id)
        val meta = synchronized(indexLock) {
            val found = segments[safeId]
            if (found == null) missCount++ else hitCount++
            found
        } ?: return null
        val file = File(swapDir, meta.fileName)
        if (!file.exists()) {
            synchronized(indexLock) {
                segments.remove(safeId)
                missCount++
            }
            return null
        }
        val raw = runCatching { file.readBytes() }.getOrNull() ?: return null
        return runCatching { if (meta.compressed) inflate(raw) else raw }.getOrNull()
    }

    fun removeSegment(id: String): Long {
        val safeId = sanitizeId(id)
        synchronized(indexLock) {
            val meta = segments.remove(safeId) ?: return 0L
            val file = File(swapDir, meta.fileName)
            val size = if (file.exists()) file.length() else 0L
            file.delete()
            return size
        }
    }

    fun listSegments(): List<SwapSegmentMeta> = synchronized(indexLock) {
        segments.values.sortedByDescending { it.updatedAtMs }
    }

    fun stats(): SwapStoreStats = synchronized(indexLock) {
        SwapStoreStats(
            segmentCount = segments.size,
            diskBytes = segments.values.sumOf { it.diskBytes },
            logicalBytes = segments.values.sumOf { it.logicalBytes },
            hits = hitCount,
            misses = missCount,
            evictions = evictionCount
        )
    }

    fun trimOlderThan(maxAgeMs: Long): Long {
        val cutoff = System.currentTimeMillis() - maxAgeMs.coerceAtLeast(0L)
        synchronized(indexLock) {
            var reclaimed = 0L
            val iterator = segments.entries.iterator()
            while (iterator.hasNext()) {
                val entry = iterator.next()
                if (entry.value.updatedAtMs < cutoff) {
                    val file = File(swapDir, entry.value.fileName)
                    if (file.exists()) {
                        reclaimed += file.length()
                        file.delete()
                    }
                    evictionCount++
                    iterator.remove()
                }
            }
            return reclaimed
        }
    }

    fun trimToBytes(targetMaxBytes: Long): Long {
        synchronized(indexLock) {
            return evictIfNeededLocked(targetMaxBytes)
        }
    }

    fun clearAll(): Long {
        synchronized(indexLock) {
            var reclaimed = 0L
            swapDir.listFiles()?.forEach { file ->
                if (file.isFile) {
                    reclaimed += file.length()
                    file.delete()
                }
            }
            segments.clear()
            return reclaimed
        }
    }

    fun totalDiskBytes(): Long = synchronized(indexLock) {
        segments.values.sumOf { it.diskBytes }
    }

    fun totalLogicalBytes(): Long = synchronized(indexLock) {
        segments.values.sumOf { it.logicalBytes }
    }

    fun segmentCount(): Int = synchronized(indexLock) { segments.size }

    fun averageCompressionRatio(): Float = synchronized(indexLock) {
        val logical = segments.values.sumOf { it.logicalBytes }
        val disk = segments.values.sumOf { it.diskBytes }
        if (logical <= 0L) 1.0f else (disk.toFloat() / logical.toFloat()).coerceIn(0.05f, 1.5f)
    }

    private fun sanitizeId(id: String): String =
        id.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(56)

    private fun evictIfNeededLocked(targetMaxBytes: Long): Long {
        val safeCap = targetMaxBytes.coerceAtLeast(0L)
        var current = segments.values.sumOf { it.diskBytes }
        var reclaimed = 0L
        val iterator = segments.entries.iterator()
        while (current > safeCap && iterator.hasNext()) {
            val entry = iterator.next()
            val file = File(swapDir, entry.value.fileName)
            val len = entry.value.diskBytes
            if (file.exists()) file.delete()
            reclaimed += len
            current -= len
            evictionCount++
            iterator.remove()
        }
        return reclaimed
    }

    companion object {
        fun deflate(input: ByteArray): ByteArray {
            val deflater = Deflater(Deflater.BEST_SPEED)
            return try {
                deflater.setInput(input)
                deflater.finish()
                val out = ByteArrayOutputStream(input.size / 2 + 64)
                val buffer = ByteArray(8192)
                while (!deflater.finished()) {
                    val count = deflater.deflate(buffer)
                    out.write(buffer, 0, count)
                }
                out.toByteArray()
            } finally {
                deflater.end()
            }
        }

        fun inflate(input: ByteArray): ByteArray {
            val inflater = Inflater()
            return try {
                inflater.setInput(input)
                val out = ByteArrayOutputStream(input.size * 2 + 64)
                val buffer = ByteArray(8192)
                while (!inflater.finished() && !inflater.needsInput()) {
                    val count = inflater.inflate(buffer)
                    if (count == 0) break
                    out.write(buffer, 0, count)
                }
                out.toByteArray()
            } finally {
                inflater.end()
            }
        }
    }
}

/**
 * Primary Virtual RAM Manager facade.
 * Combines real Android memory telemetry, pressure management, and app-space swap store.
 */
class VirtualMemoryManager(
    context: Context,
    private val kernelBridge: KernelZramBridge = LinuxProcZramBridge()
) {
    private val appContext = context.applicationContext
    private val activityManager =
        appContext.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    val swapStore = VirtualSwapStore(File(appContext.filesDir, "nova_vmem_swap"))

    @Volatile
    private var lastTrimLevel: Int = 0

    @Volatile
    private var lastBenchmarkRatio: Float = 1.0f

    fun onTrimMemory(level: Int, compressionEnabled: Boolean, targetGb: Int) {
        lastTrimLevel = level
        val capBytes = computeEffectiveCapBytes(targetGb)
        @Suppress("DEPRECATION")
        when {
            level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE -> {
                swapStore.trimToBytes(0L)
            }
            level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL -> {
                swapStore.trimToBytes(capBytes / 4)
            }
            level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> {
                swapStore.trimToBytes(capBytes / 2)
            }
            !compressionEnabled && level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> {
                swapStore.trimToBytes((capBytes * 3) / 4)
            }
        }
    }

    fun computeEffectiveCapBytes(targetGb: Int): Long {
        val requestedBytes = targetGb.coerceIn(1, 20).toLong() * GIB
        val freeStorageBytes = runCatching {
            val stat = StatFs(appContext.filesDir.absolutePath)
            stat.availableBytes
        }.getOrDefault(0L)
        // Reserve at least 1 GB (or 25% of free space) for OS safety.
        val safeUsable = (freeStorageBytes - GIB).coerceAtLeast((freeStorageBytes * 3L) / 4L)
        return minOf(requestedBytes, safeUsable.coerceAtLeast(0L))
    }

    fun readSnapshot(targetGb: Int, compressionEnabled: Boolean): MemorySnapshot {
        val memInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memInfo)

        val runtime = Runtime.getRuntime()
        val heapUsed = (runtime.totalMemory() - runtime.freeMemory()).coerceAtLeast(0L)
        val heapMax = runtime.maxMemory().coerceAtLeast(1L)

        val debugMem = Debug.MemoryInfo()
        Debug.getMemoryInfo(debugMem)

        val procMem = parseProcMeminfo()
        val effectiveCap = computeEffectiveCapBytes(targetGb)
        val ratio = if (swapStore.segmentCount() > 0) {
            swapStore.averageCompressionRatio()
        } else {
            lastBenchmarkRatio
        }

        return MemorySnapshot(
            physicalTotalBytes = memInfo.totalMem,
            physicalAvailableBytes = memInfo.availMem,
            physicalLowMemory = memInfo.lowMemory,
            memoryThresholdBytes = memInfo.threshold,
            jvmHeapUsedBytes = heapUsed,
            jvmHeapMaxBytes = heapMax,
            processTotalPssKb = debugMem.totalPss.toLong(),
            processNativeHeapKb = (Debug.getNativeHeapAllocatedSize() / 1024L),
            processDalvikPssKb = debugMem.dalvikPss.toLong(),
            swapKernelTotalKb = procMem["SwapTotal"] ?: 0L,
            swapKernelFreeKb = procMem["SwapFree"] ?: 0L,
            procMeminfoReadable = procMem.isNotEmpty(),
            configuredSwapTargetGb = targetGb.coerceIn(1, 20),
            effectiveSwapCapBytes = effectiveCap,
            swapUsedOnDiskBytes = swapStore.totalDiskBytes(),
            swapLogicalUncompressedBytes = swapStore.totalLogicalBytes(),
            swapSegmentCount = swapStore.segmentCount(),
            compressionEnabled = compressionEnabled,
            lastCompressionRatio = ratio,
            pressureLevelLabel = describePressure(memInfo, lastTrimLevel),
            lastTrimLevel = lastTrimLevel
        )
    }

    suspend fun runSwapBenchmark(targetGb: Int, compressionEnabled: Boolean): SwapBenchmarkResult =
        withContext(Dispatchers.IO) {
            // Structured payload mimicking cached launcher metadata/icon index (~1 MB).
            val payloadSize = 1024 * 1024
            val sample = ByteArray(payloadSize) { idx ->
                ((idx * 31) xor (idx shr 3)).toByte()
            }
            val effectiveCap = computeEffectiveCapBytes(targetGb).coerceAtLeast(2L * 1024 * 1024)

            val t0 = System.nanoTime()
            val meta = swapStore.writeSegment(
                id = "bench_probe",
                data = sample,
                compress = compressionEnabled,
                maxCapBytes = effectiveCap
            )
            val t1 = System.nanoTime()
            val restored = swapStore.readSegment("bench_probe")
            val t2 = System.nanoTime()

            val verified = restored != null && restored.contentEquals(sample)
            val ratio = meta.diskBytes.toFloat() / payloadSize.toFloat()
            lastBenchmarkRatio = ratio

            SwapBenchmarkResult(
                inputBytes = payloadSize,
                compressedBytes = meta.diskBytes.toInt(),
                compressionRatio = ratio,
                writeCompressMs = (t1 - t0) / 1_000_000.0,
                readDecompressMs = (t2 - t1) / 1_000_000.0,
                integrityVerified = verified
            )
        }

    fun allocateTestPoolSegment(sizeMb: Int, targetGb: Int, compressionEnabled: Boolean): Boolean {
        val bytes = sizeMb.coerceIn(1, 32) * 1024 * 1024
        val cap = computeEffectiveCapBytes(targetGb)
        if (bytes > cap) return false
        val data = ByteArray(bytes) { i -> ((i % 251) xor 0x5A).toByte() }
        val key = "pool_${System.currentTimeMillis() % 100000}"
        swapStore.writeSegment(key, data, compressionEnabled, cap)
        return true
    }

    fun clearSwapPool(): Long = swapStore.clearAll()

    fun capabilities(): List<CapabilityDescriptor> = listOf(
        CapabilityDescriptor(
            name = "Physical RAM & Own-Process PSS Accounting",
            tier = CapabilityTier.TIER_A_APP_SPACE,
            implemented = true,
            detail = "ActivityManager.MemoryInfo, JVM heap, and Debug.MemoryInfo."
        ),
        CapabilityDescriptor(
            name = "Storage-Backed Compressed Swap Pool (up to 20 GB cap)",
            tier = CapabilityTier.TIER_A_APP_SPACE,
            implemented = true,
            detail = "Real DEFLATE/ZLIB file pool bounded by available disk for launcher caches. Not physical RAM."
        ),
        CapabilityDescriptor(
            name = "Memory Pressure Trimming (onTrimMemory)",
            tier = CapabilityTier.TIER_A_APP_SPACE,
            implemented = true,
            detail = "Reacts to Android trim signals with LRU eviction of swap segments and caches."
        ),
        CapabilityDescriptor(
            name = "Per-App Cross-Process Memory Accounting",
            tier = CapabilityTier.TIER_B_PRIVILEGED,
            implemented = false,
            detail = "Restricted on modern Android; requires DUMP/privileged system API or adb."
        ),
        CapabilityDescriptor(
            name = "System zram / Backing Swapfile & lmkd Tuning",
            tier = CapabilityTier.TIER_C_AOSP_KERNEL,
            implemented = kernelBridge.isAvailable,
            detail = "Requires AOSP init/sepolicy, kernel zram/swapfile, and custom lmkd policy."
        )
    )

    private fun parseProcMeminfo(): Map<String, Long> {
        return runCatching {
            val file = File("/proc/meminfo")
            if (!file.canRead()) return emptyMap()
            val map = HashMap<String, Long>()
            file.forEachLine { line ->
                if (line.startsWith("SwapTotal:") || line.startsWith("SwapFree:") ||
                    line.startsWith("MemTotal:") || line.startsWith("MemAvailable:")
                ) {
                    val parts = line.split(Regex("\\s+"))
                    if (parts.size >= 2) {
                        val key = parts[0].removeSuffix(":")
                        parts[1].toLongOrNull()?.let { map[key] = it }
                    }
                }
            }
            map
        }.getOrDefault(emptyMap())
    }

    private fun describePressure(info: ActivityManager.MemoryInfo, trim: Int): String {
        @Suppress("DEPRECATION")
        return when {
            info.lowMemory || trim >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL -> "Critical"
            trim >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> "High"
            info.availMem < info.threshold * 2 -> "Moderate"
            else -> "Nominal"
        }
    }

    companion object {
        private const val GIB = 1024L * 1024L * 1024L
    }
}
