package com.socrateslever.alarmeaqui.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AudioUtilsTest {
    @Test
    fun `raises alarm volume when muted`() {
        assertEquals(7, AudioUtils.targetAlarmVolume(current = 0, max = 10))
    }

    @Test
    fun `raises alarm volume when too low`() {
        assertEquals(11, AudioUtils.targetAlarmVolume(current = 3, max = 15))
    }

    @Test
    fun `keeps alarm volume when already audible`() {
        assertNull(AudioUtils.targetAlarmVolume(current = 7, max = 10))
        assertNull(AudioUtils.targetAlarmVolume(current = 10, max = 10))
    }

    @Test
    fun `ignores invalid max volume`() {
        assertNull(AudioUtils.targetAlarmVolume(current = 0, max = 0))
    }
}
