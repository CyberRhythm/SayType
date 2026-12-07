package com.saytype.ime.ime

import com.saytype.ime.ui.VersionUtils
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionUtilsTest {
    @Test
    fun versionComparisonWorksAcrossFormats() {
        assertTrue(VersionUtils.isNewerVersion("v2.0.0", "1.0.0"))
        assertTrue(VersionUtils.isNewerVersion("v2.0.1", "2.0.0"))
        assertTrue(VersionUtils.isNewerVersion("v2.1", "2.0.9"))
        assertFalse(VersionUtils.isNewerVersion("v2.0.0", "2.0.0"))
        assertFalse(VersionUtils.isNewerVersion("v1.0.0", "2.0.0"))
        assertFalse(VersionUtils.isNewerVersion("", "2.0.0"))
    }
}