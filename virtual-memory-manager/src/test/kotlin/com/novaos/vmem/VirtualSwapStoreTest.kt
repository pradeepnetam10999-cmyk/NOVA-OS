package com.novaos.vmem

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class VirtualSwapStoreTest {
    @Test
    fun writeRead_compressedSegment_roundTripsAccurately() {
        val tempDir = Files.createTempDirectory("nova_swap_test").toFile()
        try {
            val store = VirtualSwapStore(tempDir)
            val payload = ByteArray(128 * 1024) { i -> ((i % 64) * 3).toByte() }
            val meta = store.writeSegment("seg_1", payload, compress = true, maxCapBytes = 10L * 1024 * 1024)

            assertTrue("Expected compressed bytes < logical bytes", meta.diskBytes < meta.logicalBytes)
            val restored = store.readSegment("seg_1")
            assertNotNull(restored)
            assertArrayEquals(payload, restored)
            assertEquals(1, store.segmentCount())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun eviction_enforcesStorageCapAndClears() {
        val tempDir = Files.createTempDirectory("nova_swap_evict").toFile()
        try {
            val store = VirtualSwapStore(tempDir)
            val chunk = ByteArray(100 * 1024) { i -> (i xor (i shr 2)).toByte() }
            store.writeSegment("a", chunk, compress = false, maxCapBytes = 250 * 1024L)
            store.writeSegment("b", chunk, compress = false, maxCapBytes = 250 * 1024L)
            store.writeSegment("c", chunk, compress = false, maxCapBytes = 250 * 1024L)

            assertTrue("Total disk usage should stay within cap", store.totalDiskBytes() <= 250 * 1024L)
            assertNull("Oldest LRU segment should have been evicted", store.readSegment("a"))
            assertNotNull(store.readSegment("c"))

            val freed = store.clearAll()
            assertTrue(freed > 0L)
            assertEquals(0, store.segmentCount())
            assertEquals(0L, store.totalDiskBytes())
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
