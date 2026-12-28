package com.socrateslever.alarmeaqui.route

import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutePlannerTest {
    private val manaus = LatLng(-3.1190, -60.0217)
    private val itacoatiara = LatLng(-3.1431, -58.4444)

    @Test
    fun polylineRoundTrip() {
        val points = listOf(manaus, LatLng(-3.05, -59.5), itacoatiara)
        val decoded = RoutePlanner.decodePolyline(RoutePlanner.encodePolyline(points))
        assertEquals(points.size, decoded.size)
        points.zip(decoded).forEach { (a, b) ->
            assertEquals(a.latitude, b.latitude, 0.00001)
            assertEquals(a.longitude, b.longitude, 0.00001)
        }
    }

    @Test
    fun parseOsrmOkAndError() {
        val geometry = RoutePlanner.encodePolyline(listOf(manaus, itacoatiara))
        val body = """{"code":"Ok","routes":[{"distance":270000.0,""" +
            """"duration":14400.0,"geometry":"$geometry"}]}"""
        val route = RoutePlanner.parseOsrmResponse(body, manaus, itacoatiara)
        assertNotNull(route)
        assertEquals(270000.0, route!!.distanceMeters, 0.1)
        assertEquals(2, route.points.size)
        assertNull(RoutePlanner.parseOsrmResponse("""{"code":"NoRoute"}""", manaus, itacoatiara))
    }

    @Test
    fun recalculateOnlyWhenRelevant() {
        val route = RoadRoute(
            points = listOf(manaus, LatLng(-3.05, -59.5), itacoatiara),
            distanceMeters = 270_000.0,
            durationSeconds = 14_400.0,
            origin = manaus,
            destination = itacoatiara,
            fetchedAtMillis = 0L,
        )
        // Perto da origem e sobre o traçado: mantém o cache.
        assertFalse(
            RoutePlanner.shouldRecalculate(route, LatLng(-3.12, -60.02), itacoatiara)
        )
        // Andou mais de 5 km: recalcula.
        assertTrue(
            RoutePlanner.shouldRecalculate(route, LatLng(-3.05, -59.9), itacoatiara)
        )
        // Destino mudou: recalcula.
        assertTrue(
            RoutePlanner.shouldRecalculate(route, manaus, LatLng(-3.0, -58.0))
        )
        // Desviou muito do traçado: recalcula.
        assertTrue(
            RoutePlanner.shouldRecalculate(route, LatLng(-2.5, -60.02), itacoatiara)
        )
    }
}
