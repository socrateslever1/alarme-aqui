package com.socrateslever.alarmeaqui.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SamsungNowBarGuideTest {
    @Test
    fun `supports Samsung devices on Android 16`() {
        assertTrue(SamsungNowBarGuide.isSupportedDevice("samsung", 36))
        assertTrue(SamsungNowBarGuide.isSupportedDevice("Samsung", 36))
    }

    @Test
    fun `supports later Android versions on Samsung devices`() {
        assertTrue(SamsungNowBarGuide.isSupportedDevice("SAMSUNG", 37))
    }

    @Test
    fun `does not support Samsung devices before Android 16`() {
        assertFalse(SamsungNowBarGuide.isSupportedDevice("samsung", 35))
    }

    @Test
    fun `does not support other manufacturers`() {
        assertFalse(SamsungNowBarGuide.isSupportedDevice("Google", 36))
    }

    @Test
    fun `uses own Portuguese page for Chinese locales`() {
        assertEquals(
            "https://socrateslever1.github.io/alarme-aqui/samsung-now-bar.html",
            SamsungNowBarGuide.urlForLanguageTag("zh-TW"),
        )
        assertEquals(
            "https://socrateslever1.github.io/alarme-aqui/samsung-now-bar.html",
            SamsungNowBarGuide.urlForLanguageTag("zh-Hant-TW"),
        )
    }

    @Test
    fun `uses own Portuguese page for non-Chinese locales`() {
        assertEquals(
            "https://socrateslever1.github.io/alarme-aqui/samsung-now-bar.html",
            SamsungNowBarGuide.urlForLanguageTag("en-US"),
        )
    }
}
