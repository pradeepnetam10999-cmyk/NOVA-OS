package com.novaos.vstorage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.util.zip.CRC32

class VirtualStorageHeaderTest {
    @Test
    fun buildHeader_containsValidMagicAndCrc32() {
        val ts = 1_700_000_000_000L
        val header = VirtualStorageManager.buildHeader(capMb = 256, blockSizeKb = 64, createdAtMs = ts)
        assertEquals(36, header.size)

        val bb = ByteBuffer.wrap(header)
        val magic = ByteArray(8)
        bb.get(magic)
        assertEquals("NOVAVDSK", String(magic, Charsets.US_ASCII))
        assertEquals(1, bb.int)
        assertEquals(256, bb.int)
        assertEquals(64, bb.int)
        assertEquals(ts, bb.long)
        val storedCrc = bb.long

        val crc = CRC32()
        crc.update(header, 0, header.size - 8)
        assertEquals(crc.value, storedCrc)
        assertTrue(storedCrc != 0L)
    }

    @Test
    fun payloadBlock_roundTripsAndDetectsCorruption() {
        val temp = java.io.File.createTempFile("nova_vdisk_test", ".nvd")
        try {
            val header = VirtualStorageManager.buildHeader(capMb = 64, blockSizeKb = 64, createdAtMs = 1234L)
            temp.writeBytes(header)
            val payload = "NOVA_ROM_BLOCK_PAYLOAD_DATA_987654".toByteArray()
            VirtualStorageManager.writePayloadBlock(temp, payload)

            val readBack = VirtualStorageManager.readPayloadBlock(temp)
            assertEquals(String(payload), readBack?.let { String(it) })

            val okReport = VirtualStorageManager.verifyPayloadBlock(temp, headerValid = true)
            assertTrue(okReport.hasPayloadBlock)
            assertTrue(okReport.payloadCrcValid)

            // Flip 1 byte in the payload region to verify CRC32 corruption detection.
            val all = temp.readBytes()
            all[all.lastIndex] = (all[all.lastIndex].toInt() xor 0xFF).toByte()
            temp.writeBytes(all)

            assertEquals(null, VirtualStorageManager.readPayloadBlock(temp))
            val badReport = VirtualStorageManager.verifyPayloadBlock(temp, headerValid = true)
            assertTrue(badReport.hasPayloadBlock)
            assertTrue(!badReport.payloadCrcValid)
        } finally {
            temp.delete()
        }
    }
}
