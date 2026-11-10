package com.techvisiondz.techyshare

import com.techvisiondz.techyshare.settings.AboutInfo
import org.junit.Assert.assertEquals
import org.junit.Test

/** Tests for the About page version formatting logic. */
class AboutInfoTest {

    @Test
    fun `formats version name and code`() {
        assertEquals("1.2.3 (build 17)", AboutInfo.formatVersion("1.2.3", 17L))
    }

    @Test
    fun `localizes the build word`() {
        assertEquals(
            "2.0.0 (сборка 42)",
            AboutInfo.formatVersion("2.0.0", 42L, buildWord = "сборка")
        )
        assertEquals(
            "1.4.2 (إصدار 100)",
            AboutInfo.formatVersion("1.4.2", 100L, buildWord = "إصدار")
        )
    }

    @Test
    fun `null version name falls back to a dash`() {
        assertEquals("– (build 5)", AboutInfo.formatVersion(null, 5L))
    }

    @Test
    fun `blank version name falls back to a dash`() {
        assertEquals("– (build 9)", AboutInfo.formatVersion("  ", 9L))
    }
}
