package com.socrateslever.alarmeaqui.trip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TripLogicTest {
    private val manaus = TripStop("1", "Manaus", -3.1190, -60.0217, 500.0)
    private val rioPreto = TripStop("2", "Rio Preto da Eva", -2.6989, -59.7003, 1_000.0)
    private val itacoatiara = TripStop("3", "Itacoatiara", -3.1431, -58.4444, 2_000.0)
    private val stops = listOf(manaus, rioPreto, itacoatiara)

    @Test
    fun advanceAtIntermediateStop() {
        val outcome = ItineraryLogic.onPosition(
            stops, 0, manaus.latitude, manaus.longitude,
        )
        assertEquals(ItineraryLogic.ArrivalOutcome.AdvanceTo(1), outcome)
    }

    @Test
    fun finalArrivalAtLastStop() {
        val outcome = ItineraryLogic.onPosition(
            stops, 2, itacoatiara.latitude, itacoatiara.longitude,
        )
        assertEquals(ItineraryLogic.ArrivalOutcome.FinalArrival, outcome)
    }

    @Test
    fun notYetOutsideRadius() {
        // ~11 km ao norte de Manaus, fora do raio de 500 m.
        val outcome = ItineraryLogic.onPosition(stops, 0, -3.02, -60.0217)
        assertEquals(ItineraryLogic.ArrivalOutcome.NotYet, outcome)
    }

    @Test
    fun radiusIsPerStop() {
        // 800 m da parada: dentro do raio de 1 km, fora do de 500 m.
        val lat800m = rioPreto.latitude + 0.0072
        assertEquals(
            ItineraryLogic.ArrivalOutcome.AdvanceTo(2),
            ItineraryLogic.onPosition(stops, 1, lat800m, rioPreto.longitude),
        )
        val lat800mManaus = manaus.latitude + 0.0072
        assertEquals(
            ItineraryLogic.ArrivalOutcome.NotYet,
            ItineraryLogic.onPosition(stops, 0, lat800mManaus, manaus.longitude),
        )
    }

    @Test
    fun skipOnlyBeforeLastStop() {
        assertEquals(1, ItineraryLogic.skipTarget(stops, 0))
        assertEquals(2, ItineraryLogic.skipTarget(stops, 1))
        assertNull(ItineraryLogic.skipTarget(stops, 2))
    }

    @Test
    fun upcomingAndReorder() {
        assertEquals(listOf(rioPreto, itacoatiara), ItineraryLogic.upcomingStops(stops, 0))
        assertEquals(emptyList<TripStop>(), ItineraryLogic.upcomingStops(stops, 2))
        assertEquals(
            listOf(rioPreto, manaus, itacoatiara),
            ItineraryLogic.move(stops, 0, 1),
        )
        assertEquals(stops, ItineraryLogic.move(stops, 0, 0))
        assertEquals(stops, ItineraryLogic.move(stops, -1, 2))
    }

    @Test
    fun remainingStraightSumsStops() {
        val total = ItineraryLogic.remainingStraightMeters(
            stops, 1, manaus.latitude, manaus.longitude,
        )
        val expected = haversineMeters(
            manaus.latitude, manaus.longitude,
            rioPreto.latitude, rioPreto.longitude,
        ) + haversineMeters(
            rioPreto.latitude, rioPreto.longitude,
            itacoatiara.latitude, itacoatiara.longitude,
        )
        assertEquals(expected, total, 1.0)
        assertTrue(total > 150_000)
    }

    @Test
    fun codecRoundTripWithAccentsAndSeparators() {
        val tricky = listOf(
            TripStop("a", "Parada; com\ttab e acento çã", -3.1, -60.0, 500.0),
            TripStop("b", "Destino", -3.2, -58.4, 2_000.0),
        )
        assertEquals(tricky, TripIntentCodec.decode(TripIntentCodec.encode(tricky)))
        assertEquals(emptyList<TripStop>(), TripIntentCodec.decode(null))
        assertEquals(emptyList<TripStop>(), TripIntentCodec.decode("lixo"))
    }
}

class DangerMonitorTest {
    private val danger = DangerZone(
        id = "d1",
        name = "Curva perigosa",
        latitude = -3.1190,
        longitude = -60.0217,
        radiusMeters = 1_000.0,
    )

    private fun latAt(metersNorth: Double): Double =
        danger.latitude + metersNorth / 111_320.0

    @Test
    fun alertsOnceWhenEnteringRadius() {
        val monitor = DangerMonitor()
        assertTrue(
            monitor.evaluate(listOf(danger), latAt(3_000.0), danger.longitude)
                .isEmpty()
        )
        val alerts = monitor.evaluate(
            listOf(danger), latAt(900.0), danger.longitude,
        )
        assertEquals(1, alerts.size)
        assertEquals("Curva perigosa", alerts[0].zone.name)
        // Continua dentro: não repete.
        assertTrue(
            monitor.evaluate(listOf(danger), latAt(500.0), danger.longitude)
                .isEmpty()
        )
        assertTrue(monitor.isAlerting("d1"))
    }

    @Test
    fun hysteresisPreventsBorderFlapping() {
        val monitor = DangerMonitor()
        monitor.evaluate(listOf(danger), latAt(900.0), danger.longitude)
        // Sai um pouco do raio (1,2 km < rearme 2 km): não rearma.
        monitor.evaluate(listOf(danger), latAt(1_200.0), danger.longitude)
        assertTrue(
            monitor.evaluate(listOf(danger), latAt(900.0), danger.longitude)
                .isEmpty()
        )
        // Sai de verdade (3 km): rearma e avisa de novo ao voltar.
        monitor.evaluate(listOf(danger), latAt(3_000.0), danger.longitude)
        assertEquals(
            1,
            monitor.evaluate(listOf(danger), latAt(900.0), danger.longitude).size,
        )
    }

    @Test
    fun silenceOnlyForThisApproach() {
        val monitor = DangerMonitor()
        monitor.evaluate(listOf(danger), latAt(900.0), danger.longitude)
        monitor.silence("d1")
        assertEquals(DangerMonitor.ZoneState.SILENCED, monitor.stateOf("d1"))
        // Ainda dentro: continua calado.
        assertTrue(
            monitor.evaluate(listOf(danger), latAt(400.0), danger.longitude)
                .isEmpty()
        )
        // Saiu e voltou noutra viagem: avisa de novo, ponto não foi apagado.
        monitor.evaluate(listOf(danger), latAt(4_000.0), danger.longitude)
        assertEquals(
            1,
            monitor.evaluate(listOf(danger), latAt(900.0), danger.longitude).size,
        )
    }

    @Test
    fun inactiveDangerNeverAlerts() {
        val monitor = DangerMonitor()
        val inactive = danger.copy(isActive = false)
        assertTrue(
            monitor.evaluate(
                listOf(inactive), danger.latitude, danger.longitude,
            ).isEmpty()
        )
    }
}
