package com.socrateslever.alarmeaqui.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaceHistoryFilterTest {

    private val entries = listOf(
        PlaceHistoryEntry("Casa da mãe", "Rua A, Manaus", -3.1, -60.0, 100L, 5),
        PlaceHistoryEntry("Aeroporto Eduardo Gomes", "Av. Santos Dumont", -3.04, -60.05, 200L, 2),
        PlaceHistoryEntry("Trabalho", "Centro, Manaus", -3.13, -60.02, 300L, 1),
    )

    @Test
    fun `filter is accent and case insensitive`() {
        val result = PlaceHistoryRepository.filter(entries, "MAE")
        assertEquals(1, result.size)
        assertEquals("Casa da mãe", result.first().name)
    }

    @Test
    fun `filter matches address too`() {
        val result = PlaceHistoryRepository.filter(entries, "santos dumont")
        assertEquals(1, result.size)
        assertEquals("Aeroporto Eduardo Gomes", result.first().name)
    }

    @Test
    fun `blank query returns all entries`() {
        assertEquals(entries, PlaceHistoryRepository.filter(entries, "  "))
    }

    @Test
    fun `no match returns empty`() {
        assertTrue(PlaceHistoryRepository.filter(entries, "shopping").isEmpty())
    }
}
