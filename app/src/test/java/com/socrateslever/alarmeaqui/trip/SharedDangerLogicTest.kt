package com.socrateslever.alarmeaqui.trip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SharedDangerLogicTest {

    private val hour = 60L * 60 * 1000
    private val day = 24 * hour

    @Test
    fun acidenteExpiraEmHorasTrechoRuimEm30Dias() {
        val marked = 1_000_000L
        assertTrue(
            SharedDangerLogic.isExpired(
                DangerCategory.ACIDENTE, marked, marked + 13 * hour,
            ),
        )
        assertFalse(
            SharedDangerLogic.isExpired(
                DangerCategory.ACIDENTE, marked, marked + 11 * hour,
            ),
        )
        assertFalse(
            SharedDangerLogic.isExpired(
                DangerCategory.TRECHO_RUIM, marked, marked + 29 * day,
            ),
        )
        assertTrue(
            SharedDangerLogic.isExpired(
                DangerCategory.TRECHO_RUIM, marked, marked + 31 * day,
            ),
        )
        assertTrue(
            SharedDangerLogic.isExpired(
                DangerCategory.ALAGAMENTO, marked, marked + 4 * day,
            ),
        )
    }

    @Test
    fun confirmacaoRenovaAExpiracao() {
        val marked = 1_000_000L
        val confirmedLater = marked + 20 * day
        assertFalse(
            SharedDangerLogic.isExpired(
                DangerCategory.TRECHO_RUIM, confirmedLater, marked + 40 * day,
            ),
        )
    }

    @Test
    fun reportesDerrubamPerigoErrado() {
        assertTrue(SharedDangerLogic.isRemovedByReports(confirmations = 1, reports = 3))
        assertFalse(SharedDangerLogic.isRemovedByReports(confirmations = 5, reports = 3))
        assertFalse(SharedDangerLogic.isRemovedByReports(confirmations = 0, reports = 2))
    }

    @Test
    fun filtroDeNotaTiraPalavraoEDadoPessoal() {
        assertEquals("Buraco grande na curva", SharedDangerLogic.cleanNote("Buraco grande na curva"))
        assertNull(SharedDangerLogic.cleanNote("que merda de buraco"))
        assertNull(SharedDangerLogic.cleanNote("liga pra mim 92 99999-8888"))
        assertNull(SharedDangerLogic.cleanNote("meu email a@b.com"))
        assertNull(SharedDangerLogic.cleanNote("cpf 123.456.789-00"))
        assertNull(SharedDangerLogic.cleanNote("   "))
    }

    @Test
    fun limiteDiarioPorAparelho() {
        assertTrue(SharedDangerLogic.canShareToday(0))
        assertTrue(SharedDangerLogic.canShareToday(9))
        assertFalse(SharedDangerLogic.canShareToday(10))
    }

    @Test
    fun idadeEmPortugues() {
        val now = 10 * day
        assertEquals("agora", SharedDangerLogic.ageLabelPt(now, now))
        assertEquals("há 5 min", SharedDangerLogic.ageLabelPt(now - 5 * 60_000, now))
        assertEquals("há 3 h", SharedDangerLogic.ageLabelPt(now - 3 * hour, now))
        assertEquals("há 1 dia", SharedDangerLogic.ageLabelPt(now - day, now))
        assertEquals("há 2 dias", SharedDangerLogic.ageLabelPt(now - 2 * day, now))
    }

    private data class Fake(
        val id: String,
        val remoteId: String?,
        val lat: Double,
        val lng: Double,
        val category: String,
    )

    @Test
    fun mesclaNaoDuplicaMesmoPontoNemMesmoRemoteId() {
        val mine = listOf(
            Fake("meu1", "r1", -3.1190, -60.0217, "BURACO"),
            Fake("meu2", null, -3.2000, -60.1000, "TRECHO_RUIM"),
        )
        val shared = listOf(
            // Mesmo remoteId do meu: é o meu perigo voltando da base.
            Fake("cache1", "r1", -3.1190, -60.0217, "BURACO"),
            // Mesmo ponto e categoria do meu2, marcado por outra pessoa.
            Fake("cache2", "r2", -3.2001, -60.1001, "TRECHO_RUIM"),
            // Perigo novo de outra pessoa, longe dos meus.
            Fake("cache3", "r3", -3.1431, -58.4444, "ALAGAMENTO"),
        )
        val merged = SharedDangerLogic.mergeDangers(
            mine, shared,
            remoteIdOf = { it.remoteId },
            latitudeOf = { it.lat },
            longitudeOf = { it.lng },
            categoryOf = { it.category },
        )
        assertEquals(listOf("meu1", "meu2", "cache3"), merged.map { it.id })
    }

    @Test
    fun caixaDeBuscaLimitadaAoRedor() {
        val box = SharedDangerLogic.boundingBox(-3.1190, -60.0217, radiusKm = 50.0)
        assertTrue(box.maxLat - box.minLat < 1.0)
        assertTrue(box.maxLng - box.minLng < 1.0)
        assertTrue(-3.1190 in box.minLat..box.maxLat)
        assertTrue(-60.0217 in box.minLng..box.maxLng)
    }
}
