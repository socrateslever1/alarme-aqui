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

class RoutePlannerStopsTest {
    private val manaus = LatLng(-3.1190, -60.0217)
    private val rioPreto = LatLng(-2.6989, -59.7003)
    private val itacoatiara = LatLng(-3.1431, -58.4444)

    @Test
    fun osrmUrlHasAllWaypointsInOrder() {
        val url = RoutePlanner.osrmUrl(manaus, listOf(rioPreto, itacoatiara))
        assertTrue(url.contains("${manaus.longitude},${manaus.latitude};"))
        assertTrue(url.contains("${rioPreto.longitude},${rioPreto.latitude};"))
        assertTrue(url.contains("${itacoatiara.longitude},${itacoatiara.latitude}"))
        assertTrue(
            url.indexOf(rioPreto.longitude.toString()) <
                url.indexOf(itacoatiara.longitude.toString())
        )
    }

    @Test
    fun parseLegsPerStop() {
        val geometry = RoutePlanner.encodePolyline(
            listOf(manaus, rioPreto, itacoatiara)
        )
        // Formato do OSRM: pernas primeiro, total depois.
        val body = """{"code":"Ok","routes":[{"geometry":"$geometry",""" +
            """"legs":[{"duration":3600.0,"distance":80000.0},""" +
            """{"duration":7200.0,"distance":190000.0}],""" +
            """"duration":10800.0,"distance":270000.0}]}"""
        val route = RoutePlanner.parseOsrmResponse(
            body, manaus, listOf(rioPreto, itacoatiara),
        )!!
        assertEquals(listOf(80000.0, 190000.0), route.legDistancesMeters)
        assertEquals(listOf(3600.0, 7200.0), route.legDurationsSeconds)
        assertEquals(270000.0, route.distanceMeters, 0.1)
        assertEquals(itacoatiara, route.destination)
        // Faltam 80 km até a 1ª parada; andando 30 km, faltam 50 km.
        assertEquals(80000.0, route.remainingToStopMeters(0, 0.0)!!, 0.1)
        assertEquals(50000.0, route.remainingToStopMeters(0, 30_000.0)!!, 0.1)
        assertEquals(240000.0, route.remainingToStopMeters(1, 30_000.0)!!, 0.1)
    }

    @Test
    fun recalculateWhenItineraryChanges() {
        val route = RoadRoute(
            points = listOf(manaus, rioPreto, itacoatiara),
            distanceMeters = 270_000.0,
            durationSeconds = 10_800.0,
            origin = manaus,
            destination = itacoatiara,
            fetchedAtMillis = 0L,
            waypoints = listOf(rioPreto, itacoatiara),
        )
        // Mesmo roteiro, perto da origem: mantém cache.
        assertFalse(
            RoutePlanner.shouldRecalculate(
                route, LatLng(-3.12, -60.02), listOf(rioPreto, itacoatiara),
            )
        )
        // Trocou o roteiro (pulou a parada): recalcula.
        assertTrue(
            RoutePlanner.shouldRecalculate(
                route, manaus, listOf(itacoatiara),
            )
        )
        // Reordenou as paradas: recalcula.
        assertTrue(
            RoutePlanner.shouldRecalculate(
                route, manaus, listOf(itacoatiara, rioPreto),
            )
        )
    }
}
