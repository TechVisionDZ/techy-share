package com.techvisiondz.techyshare.core.util

import java.util.Locale
import kotlin.math.log10
import kotlin.math.pow

object FormatUtils {

    /**
     * Formats bytes into human-readable string (KB, MB, GB).
     */
    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        val digitGroups = (log10(bytes.toDouble()) / log10(1024.0)).toInt()
        val index = digitGroups.coerceAtMost(units.size - 1)
        return String.format(
            Locale.US,
            "%.1f %s",
            bytes / 1024.0.pow(index.toDouble()),
            units[index]
        )
    }

    /**
     * Formats transfer speed in bytes per second to MB/s or KB/s.
     */
    fun formatSpeed(bytesPerSec: Long): String {
        if (bytesPerSec <= 0) return "0 KB/s"
        return if (bytesPerSec >= 1024 * 1024) {
            String.format(Locale.US, "%.1f MB/s", bytesPerSec / (1024.0 * 1024.0))
        } else {
            String.format(Locale.US, "%.0f KB/s", bytesPerSec / 1024.0)
        }
    }

    /**
     * Formats duration in seconds to mm:ss or hh:mm:ss.
     */
    fun formatDuration(seconds: Long): String {
        if (seconds <= 0) return "0s"
        val hrs = seconds / 3600
        val mins = (seconds % 3600) / 60
        val secs = seconds % 60

        return if (hrs > 0) {
            String.format(Locale.US, "%dh %02dm", hrs, mins)
        } else if (mins > 0) {
            String.format(Locale.US, "%dm %02ds", mins, secs)
        } else {
            String.format(Locale.US, "%ds", secs)
        }
    }
}
