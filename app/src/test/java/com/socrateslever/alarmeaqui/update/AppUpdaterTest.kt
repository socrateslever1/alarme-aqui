package com.socrateslever.alarmeaqui.update

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdaterTest {
    @Test
    fun newerPatchIsDetected() {
        assertTrue(AppUpdater.isNewerVersion("1.5.5", "1.5.4"))
        assertTrue(AppUpdater.isNewerVersion("v1.6.0", "1.5.9"))
        assertTrue(AppUpdater.isNewerVersion("2.0.0", "1.9.9"))
    }

    @Test
    fun sameOrOlderIsNotNewer() {
        assertFalse(AppUpdater.isNewerVersion("1.5.5", "1.5.5"))
        assertFalse(AppUpdater.isNewerVersion("1.5.4", "1.5.5"))
        assertFalse(AppUpdater.isNewerVersion("v1.5.5", "1.5.5"))
    }
}
