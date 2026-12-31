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

    @Test
    fun restart_restoresSegmentKeysAndTracksHitMissStats() {
        val tempDir = Files.createTempDirectory("nova_swap_restart").toFile()
        try {
            val payload = "NOVA_ICON_BYTES_123456".toByteArray()
            val store1 = VirtualSwapStore(tempDir)
            store1.writeSegment("icon_com.example.app", payload, compress = true, maxCapBytes = 1024 * 1024L)

            val store2 = VirtualSwapStore(tempDir)
            assertEquals(1, store2.segmentCount())
            val restored = store2.readSegment("icon_com.example.app")
            assertNotNull("Restarted store must restore segment by original key", restored)
            assertArrayEquals(payload, restored)
            assertNull(store2.readSegment("missing_key"))

            val stats = store2.stats()
            assertEquals(1L, stats.hits)
            assertEquals(1L, stats.misses)
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
