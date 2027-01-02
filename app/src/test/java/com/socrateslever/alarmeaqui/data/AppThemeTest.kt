package com.socrateslever.alarmeaqui.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppThemeTest {

    @Test
    fun `automatic is light by day and dark by night`() {
        assertEquals(AppTheme.NOITE, AppTheme.AUTOMATICO.resolvedAt(2))
        assertEquals(AppTheme.NOITE, AppTheme.AUTOMATICO.resolvedAt(5))
        assertEquals(AppTheme.AMANHECER, AppTheme.AUTOMATICO.resolvedAt(6))
        assertEquals(AppTheme.AMANHECER, AppTheme.AUTOMATICO.resolvedAt(12))
        assertEquals(AppTheme.AMANHECER, AppTheme.AUTOMATICO.resolvedAt(17))
        assertEquals(AppTheme.NOITE, AppTheme.AUTOMATICO.resolvedAt(18))
        assertEquals(AppTheme.NOITE, AppTheme.AUTOMATICO.resolvedAt(23))
        assertTrue(AppTheme.AUTOMATICO.isDarkAt(2))
        assertFalse(AppTheme.AUTOMATICO.isDarkAt(10))
    }

    @Test
    fun `manual choice is respected at any hour`() {
        assertEquals(AppTheme.AMANHECER, AppTheme.AMANHECER.resolvedAt(2))
        assertEquals(AppTheme.NOITE, AppTheme.NOITE.resolvedAt(12))
        assertEquals(AppTheme.MAPA_TOTAL, AppTheme.MAPA_TOTAL.resolvedAt(2))
        assertFalse(AppTheme.AMANHECER.isDarkAt(2))
        assertTrue(AppTheme.NOITE.isDarkAt(12))
    }

    @Test
    fun `full map darkens at night only`() {
        assertTrue(AppTheme.MAPA_TOTAL.isDarkAt(2))
        assertTrue(AppTheme.MAPA_TOTAL.isDarkAt(20))
        assertFalse(AppTheme.MAPA_TOTAL.isDarkAt(10))
    }

    @Test
    fun `never chosen or unknown id falls back to automatic`() {
        assertEquals(AppTheme.AUTOMATICO, AppTheme.fromId(null))
        assertEquals(AppTheme.AUTOMATICO, AppTheme.fromId("desconhecido"))
        assertEquals(AppTheme.NOITE, AppTheme.fromId("noite"))
        assertEquals(AppTheme.AUTOMATICO, AppTheme.fromId("automatico"))
    }
}
