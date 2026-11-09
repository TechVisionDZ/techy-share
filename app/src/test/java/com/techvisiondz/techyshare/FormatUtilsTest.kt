package com.techvisiondz.techyshare

import com.techvisiondz.techyshare.core.util.FormatUtils
import org.junit.Assert.assertEquals
import org.junit.Test

class FormatUtilsTest {

    @Test
    fun formatFileSize_zeroBytes_returnsZeroB() {
        val result = FormatUtils.formatFileSize(0)
        assertEquals("0 B", result)
    }

    @Test
    fun formatFileSize_megabytes_returnsFormattedString() {
        val result = FormatUtils.formatFileSize(15_500_000L)
        assertEquals("14.8 MB", result)
    }

    @Test
    fun formatSpeed_returnsFormattedSpeed() {
        val result = FormatUtils.formatSpeed(15_000_000L)
        assertEquals("14.3 MB/s", result)
    }

    @Test
    fun formatDuration_seconds_returnsFormattedTime() {
        val result = FormatUtils.formatDuration(125L)
        assertEquals("2m 05s", result)
    }
}
