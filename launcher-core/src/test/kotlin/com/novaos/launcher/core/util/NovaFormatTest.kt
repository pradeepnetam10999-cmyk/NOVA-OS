package com.novaos.launcher.core.util

import org.junit.Assert.assertEquals
import org.junit.Test

class NovaFormatTest {
    @Test
    fun formatBytes_scalesCorrectly() {
        assertEquals("512 B", NovaFormat.formatBytes(512L))
        assertEquals("2 KB", NovaFormat.formatBytes(2048L))
        assertEquals("1.5 MB", NovaFormat.formatBytes((1.5 * 1024 * 1024).toLong()))
        assertEquals("4.00 GB", NovaFormat.formatBytes(4L * 1024 * 1024 * 1024))
    }

    @Test
    fun formatPercent_clampsRange() {
        assertEquals("0%", NovaFormat.formatPercent(-0.2f))
        assertEquals("50%", NovaFormat.formatPercent(0.5f))
        assertEquals("100%", NovaFormat.formatPercent(1.5f))
    }

    @Test
    fun formatGhz_switchesUnits() {
        assertEquals("850 MHz", NovaFormat.formatGhz(850_000L))
        assertEquals("2.40 GHz", NovaFormat.formatGhz(2_400_000L))
    }
}
