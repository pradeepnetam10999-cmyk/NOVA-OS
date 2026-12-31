package com.novaos.vstorage

import android.content.Context
import android.os.Environment
import android.os.StatFs
import com.novaos.launcher.core.model.CapabilityDescriptor
import com.novaos.launcher.core.model.CapabilityTier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.util.zip.CRC32

data class StorageSnapshot(
    val totalInternalBytes: Long,
    val availableInternalBytes: Long,
    val usedInternalBytes: Long,
    val appApkBytes: Long,
    val appCacheBytes: Long,
    val appDataFilesBytes: Long,
    val swapPoolBytes: Long,
    val virtualDisksBytes: Long,
    val virtualDiskCount: Int
)

data class VirtualDiskMeta(
    val name: String,
    val fileName: String,
    val logicalCapacityMb: Int,
    val blockSizeKb: Int,
    val actualDiskBytes: Long,
    val headerMagicValid: Boolean,
    val checksumHex: String,
    val createdAtMs: Long
)

data class StorageBenchmarkResult(
    val bytesWritten: Int,
    val writeMbPerSec: Double,
    val readMbPerSec: Double,
    val verified: Boolean
)

data class DiskIntegrityReport(
    val fileName: String,
    val headerValid: Boolean,
    val hasPayloadBlock: Boolean,
    val payloadBytes: Int,
    val payloadCrcValid: Boolean,
    val payloadCrcHex: String
)

/**
 * Manages real device storage stats, app cache cleanup, and NOVA OS sparse virtual disk containers.
 * Virtual disk files are real container images ready for future AOSP loopback/FUSE mounting.
 */
class VirtualStorageManager(context: Context) {
    private val appContext = context.applicationContext
    private val diskDir = File(appContext.filesDir, "nova_vdisk").apply { mkdirs() }
    private val swapDir = File(appContext.filesDir, "nova_vmem_swap")

    fun readSnapshot(): StorageSnapshot {
        val internalStat = StatFs(Environment.getDataDirectory().path)
        val total = internalStat.totalBytes
        val avail = internalStat.availableBytes
        val used = (total - avail).coerceAtLeast(0L)

        val apkSize = runCatching { File(appContext.applicationInfo.sourceDir).length() }.getOrDefault(0L)
        val cacheBytes = dirSize(appContext.cacheDir) + dirSize(appContext.externalCacheDir)
        val swapBytes = dirSize(swapDir)
        val vdiskBytes = dirSize(diskDir)
        val totalFiles = dirSize(appContext.filesDir)
        val otherData = (totalFiles - swapBytes - vdiskBytes).coerceAtLeast(0L)
        val vdiskCount = diskDir.listFiles { f -> f.isFile && f.name.endsWith(".nvd") }?.size ?: 0

        return StorageSnapshot(
            totalInternalBytes = total,
            availableInternalBytes = avail,
            usedInternalBytes = used,
            appApkBytes = apkSize,
            appCacheBytes = cacheBytes,
            appDataFilesBytes = otherData,
            swapPoolBytes = swapBytes,
            virtualDisksBytes = vdiskBytes,
            virtualDiskCount = vdiskCount
        )
    }

    fun clearAppCache(): Long {
        var reclaimed = 0L
        reclaimed += deleteContents(appContext.cacheDir)
        reclaimed += deleteContents(appContext.externalCacheDir)
        return reclaimed
    }

    fun listVirtualDisks(): List<VirtualDiskMeta> {
        val files = diskDir.listFiles { f -> f.isFile && f.name.endsWith(".nvd") } ?: return emptyList()
        return files.mapNotNull { inspectVirtualDisk(it) }.sortedByDescending { it.createdAtMs }
    }

    fun createVirtualDisk(name: String, logicalCapacityMb: Int, blockSizeKb: Int = 64): Result<VirtualDiskMeta> {
        return runCatching {
            val safeName = name.trim().replace(Regex("[^a-zA-Z0-9_-]"), "_").take(32)
                .ifBlank { "nova_disk_${System.currentTimeMillis() % 10000}" }
            val capMb = logicalCapacityMb.coerceIn(16, 20480)
            val file = File(diskDir, "$safeName.nvd")
            if (file.exists()) error("Disk '$safeName' already exists")

            val createdAt = System.currentTimeMillis()
            val header = buildHeader(capMb, blockSizeKb, createdAt)
            RandomAccessFile(file, "rw").use { raf ->
                raf.write(header)
                // Sparse container: reserve minimal metadata region on disk instead of filling gigabytes.
                val initialBytes = HEADER_SIZE + 4096L
                raf.setLength(initialBytes)
            }
            inspectVirtualDisk(file) ?: error("Failed to verify created virtual disk header")
        }
    }

    fun deleteVirtualDisk(fileName: String): Boolean {
        val target = File(diskDir, File(fileName).name)
        return if (target.exists() && target.name.endsWith(".nvd")) target.delete() else false
    }

    suspend fun runIoBenchmark(): StorageBenchmarkResult = withContext(Dispatchers.IO) {
        val temp = File(appContext.cacheDir, "nova_io_bench.tmp")
        val sizeBytes = 4 * 1024 * 1024 // 4 MB
        val data = ByteArray(sizeBytes) { i -> ((i * 17) xor 0x3C).toByte() }
        try {
            val t0 = System.nanoTime()
            temp.outputStream().buffered(64 * 1024).use { it.write(data) }
            val t1 = System.nanoTime()
            val readBack = temp.readBytes()
            val t2 = System.nanoTime()

            val writeSec = ((t1 - t0) / 1_000_000_000.0).coerceAtLeast(0.0001)
            val readSec = ((t2 - t1) / 1_000_000_000.0).coerceAtLeast(0.0001)
            val mb = sizeBytes / (1024.0 * 1024.0)
            StorageBenchmarkResult(
                bytesWritten = sizeBytes,
                writeMbPerSec = mb / writeSec,
                readMbPerSec = mb / readSec,
                verified = readBack.contentEquals(data)
            )
        } finally {
            temp.delete()
        }
    }

    fun capabilities(): List<CapabilityDescriptor> = listOf(
        CapabilityDescriptor(
            name = "Internal Storage & NOVA OS Footprint Telemetry",
            tier = CapabilityTier.TIER_A_APP_SPACE,
            implemented = true,
            detail = "StatFs capacity plus real breakdown of APK, cache, data, swap, and virtual disks."
        ),
        CapabilityDescriptor(
            name = "App Cache Cleanup & I/O Throughput Benchmark",
            tier = CapabilityTier.TIER_A_APP_SPACE,
            implemented = true,
            detail = "Clears app-owned cache directories and measures sequential read/write MB/s."
        ),
        CapabilityDescriptor(
            name = "Sparse Virtual Disk Container Format (.nvd)",
            tier = CapabilityTier.TIER_A_APP_SPACE,
            implemented = true,
            detail = "CRC32-verified binary header container under filesDir/nova_vdisk/."
        ),
        CapabilityDescriptor(
            name = "Cross-App Storage Quota & Cache Clearing",
            tier = CapabilityTier.TIER_B_PRIVILEGED,
            implemented = false,
            detail = "Requires StorageStatsManager + PACKAGE_USAGE_STATS or CLEAR_APP_CACHE."
        ),
        CapabilityDescriptor(
            name = "Loopback / FUSE / ext4 Virtual Disk Mounting",
            tier = CapabilityTier.TIER_C_AOSP_KERNEL,
            implemented = false,
            detail = "Requires AOSP vold/mount namespace integration and kernel loopback support."
        )
    )

    private fun inspectVirtualDisk(file: File): VirtualDiskMeta? {
        return runCatching {
            RandomAccessFile(file, "r").use { raf ->
                if (raf.length() < HEADER_SIZE) return null
                val buf = ByteArray(HEADER_SIZE)
                raf.readFully(buf)
                val bb = ByteBuffer.wrap(buf)
                val magic = ByteArray(8)
                bb.get(magic)
                val magicOk = magic.contentEquals(MAGIC_BYTES)
                val version = bb.int
                val capMb = bb.int
                val blockKb = bb.int
                val createdAt = bb.long
                val storedCrc = bb.long

                val crc = CRC32()
                crc.update(buf, 0, HEADER_SIZE - 8)
                val valid = magicOk && version == FORMAT_VERSION && crc.value == storedCrc

                VirtualDiskMeta(
                    name = file.name.removeSuffix(".nvd"),
                    fileName = file.name,
                    logicalCapacityMb = capMb,
                    blockSizeKb = blockKb,
                    actualDiskBytes = file.length(),
                    headerMagicValid = valid,
                    checksumHex = storedCrc.toString(16).uppercase().padStart(8, '0'),
                    createdAtMs = createdAt
                )
            }
        }.getOrNull()
    }

    fun writeDiskPayload(fileName: String, payload: ByteArray): Result<DiskIntegrityReport> {
        return runCatching {
            val file = File(diskDir, File(fileName).name)
            if (!file.exists()) error("Virtual disk not found: $fileName")
            writePayloadBlock(file, payload)
            verifyDiskIntegrity(file.name) ?: error("Failed to verify written payload block")
        }
    }

    fun readDiskPayload(fileName: String): ByteArray? {
        val file = File(diskDir, File(fileName).name)
        if (!file.exists()) return null
        return readPayloadBlock(file)
    }

    fun verifyDiskIntegrity(fileName: String): DiskIntegrityReport? {
        val file = File(diskDir, File(fileName).name)
        if (!file.exists()) return null
        val meta = inspectVirtualDisk(file) ?: return null
        return verifyPayloadBlock(file, meta.headerMagicValid)
    }

    private fun dirSize(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        var total = 0L
        dir.walkTopDown().forEach { if (it.isFile) total += it.length() }
        return total
    }

    private fun deleteContents(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        var reclaimed = 0L
        dir.listFiles()?.forEach { child ->
            reclaimed += if (child.isDirectory) deleteContents(child) else child.length()
            child.deleteRecursively()
        }
        return reclaimed
    }

    companion object {
        private val MAGIC_BYTES = "NOVAVDSK".toByteArray(Charsets.US_ASCII)
        private val BLOCK_MAGIC = "NBLK".toByteArray(Charsets.US_ASCII)
        private const val FORMAT_VERSION = 1
        private const val HEADER_SIZE = 36
        private const val BLOCK_META_SIZE = 16 // 4 magic + 4 len + 8 crc32

        fun buildHeader(capMb: Int, blockSizeKb: Int, createdAtMs: Long): ByteArray {
            val bb = ByteBuffer.allocate(HEADER_SIZE)
            bb.put(MAGIC_BYTES)
            bb.putInt(FORMAT_VERSION)
            bb.putInt(capMb)
            bb.putInt(blockSizeKb)
            bb.putLong(createdAtMs)
            val crc = CRC32()
            crc.update(bb.array(), 0, HEADER_SIZE - 8)
            bb.putLong(crc.value)
            return bb.array()
        }

        fun writePayloadBlock(file: File, payload: ByteArray) {
            val crc = CRC32().apply { update(payload) }.value
            val meta = ByteBuffer.allocate(BLOCK_META_SIZE).apply {
                put(BLOCK_MAGIC)
                putInt(payload.size)
                putLong(crc)
            }.array()
            RandomAccessFile(file, "rw").use { raf ->
                if (raf.length() < HEADER_SIZE) error("Invalid .nvd header")
                raf.seek(HEADER_SIZE.toLong())
                raf.write(meta)
                raf.write(payload)
            }
        }

        fun readPayloadBlock(file: File): ByteArray? = runCatching {
            RandomAccessFile(file, "r").use { raf ->
                if (raf.length() < HEADER_SIZE + BLOCK_META_SIZE) return null
                raf.seek(HEADER_SIZE.toLong())
                val meta = ByteArray(BLOCK_META_SIZE)
                raf.readFully(meta)
                val bb = ByteBuffer.wrap(meta)
                val magic = ByteArray(4)
                bb.get(magic)
                if (!magic.contentEquals(BLOCK_MAGIC)) return null
                val len = bb.int
                val storedCrc = bb.long
                if (len < 0 || HEADER_SIZE + BLOCK_META_SIZE + len.toLong() > raf.length()) return null
                val data = ByteArray(len)
                raf.readFully(data)
                val actualCrc = CRC32().apply { update(data) }.value
                if (actualCrc == storedCrc) data else null
            }
        }.getOrNull()

        fun verifyPayloadBlock(file: File, headerValid: Boolean): DiskIntegrityReport {
            return runCatching {
                RandomAccessFile(file, "r").use { raf ->
                    if (raf.length() < HEADER_SIZE + BLOCK_META_SIZE) {
                        return DiskIntegrityReport(file.name, headerValid, false, 0, false, "NONE")
                    }
                    raf.seek(HEADER_SIZE.toLong())
                    val meta = ByteArray(BLOCK_META_SIZE)
                    raf.readFully(meta)
                    val bb = ByteBuffer.wrap(meta)
                    val magic = ByteArray(4)
                    bb.get(magic)
                    if (!magic.contentEquals(BLOCK_MAGIC)) {
                        return DiskIntegrityReport(file.name, headerValid, false, 0, false, "NONE")
                    }
                    val len = bb.int
                    val storedCrc = bb.long
                    if (len < 0 || HEADER_SIZE + BLOCK_META_SIZE + len.toLong() > raf.length()) {
                        return DiskIntegrityReport(file.name, headerValid, true, len.coerceAtLeast(0), false, "TRUNC")
                    }
                    val data = ByteArray(len)
                    raf.readFully(data)
                    val actualCrc = CRC32().apply { update(data) }.value
                    DiskIntegrityReport(
                        fileName = file.name,
                        headerValid = headerValid,
                        hasPayloadBlock = true,
                        payloadBytes = len,
                        payloadCrcValid = actualCrc == storedCrc,
                        payloadCrcHex = storedCrc.toString(16).uppercase().padStart(8, '0')
                    )
                }
            }.getOrElse {
                DiskIntegrityReport(file.name, headerValid, false, 0, false, "ERR")
            }
        }
    }
}
