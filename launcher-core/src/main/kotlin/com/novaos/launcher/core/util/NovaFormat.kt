package com.novaos.launcher.core.util

import java.util.Locale
import kotlin.math.abs

object NovaFormat {
    private const val KB = 1024L
    private const val MB = KB * 1024L
    private const val GB = MB * 1024L

    fun formatBytes(bytes: Long): String {
        val b = abs(bytes)
        val prefix = if (bytes < 0) "-" else ""
        return when {
            b >= GB -> String.format(Locale.US, "%s%.2f GB", prefix, b.toDouble() / GB)
            b >= MB -> String.format(Locale.US, "%s%.1f MB", prefix, b.toDouble() / MB)
            b >= KB -> String.format(Locale.US, "%s%.0f KB", prefix, b.toDouble() / KB)
            else -> "$prefix$b B"
        }
    }

    fun formatPercent(fraction: Float): String {
        val clamped = fraction.coerceIn(0f, 1f) * 100f
        return String.format(Locale.US, "%.0f%%", clamped)
    }

    fun formatMs(ms: Double): String {
        return String.format(Locale.US, "%.2f ms", ms)
    }

    fun formatGhz(khz: Long): String {
        return if (khz >= 1_000_000L) {
            String.format(Locale.US, "%.2f GHz", khz / 1_000_000.0)
        } else {
            String.format(Locale.US, "%d MHz", khz / 1_000L)
        }
    }
}
