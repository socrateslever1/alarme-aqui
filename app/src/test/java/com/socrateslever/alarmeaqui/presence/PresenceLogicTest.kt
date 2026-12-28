package com.socrateslever.alarmeaqui.presence

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PresenceLogicTest {

    private val t0 = 1_700_000_000_000L

    private val config = HysteresisConfig(
        enterRssi = -72,
        exitRssi = -87,
        confirmMillis = 20_000L,
        absenceMillis = 90_000L,
    )

    // ---- Histerese chegou/saiu ----

    @Test
    fun chegadaConfirmaSoAposTempoDeSinalForte() {
        var result = hysteresisStep(PresenceState.AWAY, 0L, -60, t0, config)
        assertEquals(PresenceState.AWAY, result.state)
        assertNull(result.event)
        assertEquals(t0, result.pendingSinceMillis)

        result = hysteresisStep(result.state, result.pendingSinceMillis, -60, t0 + 10_000L, config)
        assertNull(result.event)

        result = hysteresisStep(result.state, result.pendingSinceMillis, -60, t0 + 20_000L, config)
        assertEquals(PresenceState.NEAR, result.state)
        assertEquals(PresenceEvent.ARRIVED, result.event)
        assertEquals(0L, result.pendingSinceMillis)
    }

    @Test
    fun primeiraLeituraFixaBaseSemAvisar() {
        // Cadastrou com o aparelho do lado: vira NEAR sem tocar "chegou".
        var result = hysteresisStep(PresenceState.UNKNOWN, 0L, -55, t0, config)
        result = hysteresisStep(result.state, result.pendingSinceMillis, -55, t0 + 25_000L, config)
        assertEquals(PresenceState.NEAR, result.state)
        assertNull(result.event)

        // E se começar longe, vira AWAY sem tocar "saiu".
        var away = hysteresisStep(PresenceState.UNKNOWN, 0L, null, t0, config)
        away = hysteresisStep(away.state, away.pendingSinceMillis, null, t0 + 95_000L, config)
        assertEquals(PresenceState.AWAY, away.state)
        assertNull(away.event)
    }

    @Test
    fun saidaConfirmaSoAposAusenciaLonga() {
        var result = hysteresisStep(PresenceState.NEAR, 0L, null, t0, config)
        assertEquals(PresenceState.NEAR, result.state)
        assertNull(result.event)

        // Voltou a aparecer no meio: cancela a saída.
        result = hysteresisStep(result.state, result.pendingSinceMillis, -65, t0 + 40_000L, config)
        assertEquals(PresenceState.NEAR, result.state)
        assertEquals(0L, result.pendingSinceMillis)
        assertNull(result.event)

        // Sumiu de vez: só confirma depois dos 90s.
        result = hysteresisStep(result.state, 0L, null, t0 + 100_000L, config)
        result = hysteresisStep(result.state, result.pendingSinceMillis, -95, t0 + 150_000L, config)
        assertNull(result.event)
        result = hysteresisStep(result.state, result.pendingSinceMillis, null, t0 + 190_000L, config)
        assertEquals(PresenceState.AWAY, result.state)
        assertEquals(PresenceEvent.LEFT, result.event)
    }

    @Test
    fun faixaDoMeioNaoPiscaNemConfirma() {
        // Perto, sinal cai para a faixa do meio: continua perto, sem aviso.
        var result = hysteresisStep(PresenceState.NEAR, 0L, -80, t0, config)
        assertEquals(PresenceState.NEAR, result.state)
        assertNull(result.event)
        result = hysteresisStep(result.state, result.pendingSinceMillis, -80, t0 + 300_000L, config)
        assertEquals(PresenceState.NEAR, result.state)
        assertNull(result.event)

        // Longe, sinal na faixa do meio não confirma chegada nem com tempo.
        var away = hysteresisStep(PresenceState.AWAY, 0L, -80, t0, config)
        away = hysteresisStep(away.state, away.pendingSinceMillis, -80, t0 + 300_000L, config)
        assertEquals(PresenceState.AWAY, away.state)
        assertNull(away.event)
    }

    @Test
    fun sinalOscilandoNoLimiteNaoGeraAvisos() {
        // Forte, meio, forte, meio... nunca confirma sem 20s seguidos.
        var state = PresenceState.AWAY
        var pending = 0L
        var now = t0
        repeat(20) { step ->
            val rssi = if (step % 2 == 0) -70 else -80
            val result = hysteresisStep(state, pending, rssi, now, config)
            assertNull("passo $step não devia avisar", result.event)
            state = result.state
            pending = result.pendingSinceMillis
            now += 10_000L
        }
        assertEquals(PresenceState.AWAY, state)
    }

    @Test
    fun limiaresDosAlcancesSaoCoerentes() {
        for (range in PresenceRange.entries) {
            assertTrue(range.enterRssi > range.exitRssi)
            assertEquals(range, PresenceRange.fromThresholds(range.enterRssi, range.exitRssi))
        }
        assertEquals(PresenceRange.NORMAL, PresenceRange.fromThresholds(-70, -85))
    }

    @Test
    fun forcaDoSinal() {
        assertEquals(SignalStrength.FORTE, signalStrength(-45))
        assertEquals(SignalStrength.FORTE, signalStrength(-60))
        assertEquals(SignalStrength.BOM, signalStrength(-61))
        assertEquals(SignalStrength.BOM, signalStrength(-75))
        assertEquals(SignalStrength.FRACO, signalStrength(-76))
        assertEquals(SignalStrength.FRACO, signalStrength(-97))
    }

    // ---- Wi-Fi de casa ----

    @Test
    fun wifiChegueiESai() {
        assertEquals(
            PresenceEvent.ARRIVED,
            homeWifiEvent("RedeDaRua", "Casa", "Casa"),
        )
        assertEquals(
            PresenceEvent.LEFT,
            homeWifiEvent("Casa", "RedeDaRua", "Casa"),
        )
        assertEquals(
            PresenceEvent.LEFT,
            homeWifiEvent("Casa", null, "Casa"),
        )
        assertNull(homeWifiEvent("Casa", "Casa", "Casa"))
        assertNull(homeWifiEvent("Rua", "Outra", "Casa"))
    }

    @Test
    fun wifiPrimeiraLeituraNaoAvisa() {
        assertNull(homeWifiEvent(null, "Casa", "Casa"))
        assertNull(homeWifiEvent(null, null, "Casa"))
        assertNull(homeWifiEvent("Casa", null, null))
        assertNull(homeWifiEvent("Casa", null, ""))
    }

    @Test
    fun ssidNormalizado() {
        assertEquals("Casa", normalizeSsid("\"Casa\""))
        assertEquals("Casa", normalizeSsid(" Casa "))
        assertNull(normalizeSsid("<unknown ssid>"))
        assertNull(normalizeSsid(""))
        assertNull(normalizeSsid(null))
        // Aspas do Android não podem quebrar a comparação.
        assertEquals(
            PresenceEvent.ARRIVED,
            homeWifiEvent("Rua", "\"Casa\"", "Casa"),
        )
    }

    // ---- Rede local: conhecido/desconhecido ----

    @Test
    fun primeiraVarreduraViraBaseSemAlertar() {
        val discovered = listOf(
            DiscoveredDevice("ip:192.168.0.1", "192.168.0.1", null),
            DiscoveredDevice("host:tv-sala", "192.168.0.20", "TV-Sala"),
        )
        val result = classifyNetworkDevices(discovered, emptyMap(), baseline = true)
        assertTrue(result.strangersToAlert.isEmpty())
        assertEquals(NetworkDeviceStatus.CONHECIDO, result.statusByKey["ip:192.168.0.1"])
        assertEquals(NetworkDeviceStatus.CONHECIDO, result.statusByKey["host:tv-sala"])
    }

    @Test
    fun estranhoNovoAlertaUmaVezSo() {
        val novo = DiscoveredDevice("ip:192.168.0.77", "192.168.0.77", null)
        val first = classifyNetworkDevices(listOf(novo), emptyMap(), baseline = false)
        assertEquals(listOf(novo), first.strangersToAlert)
        assertEquals(NetworkDeviceStatus.ESTRANHO, first.statusByKey[novo.key])

        // Na varredura seguinte ele já consta: sem alerta repetido.
        val second = classifyNetworkDevices(
            listOf(novo),
            mapOf(novo.key to NetworkDeviceStatus.ESTRANHO),
            baseline = false,
        )
        assertTrue(second.strangersToAlert.isEmpty())
        assertEquals(NetworkDeviceStatus.ESTRANHO, second.statusByKey[novo.key])
    }

    @Test
    fun conhecidoEIgnoradoNuncaAlertam() {
        val known = DiscoveredDevice("host:notebook", "192.168.0.30", "Notebook")
        val ignored = DiscoveredDevice("ip:192.168.0.40", "192.168.0.40", null)
        val result = classifyNetworkDevices(
            listOf(known, ignored),
            mapOf(
                known.key to NetworkDeviceStatus.CONHECIDO,
                ignored.key to NetworkDeviceStatus.IGNORADO,
            ),
            baseline = false,
        )
        assertTrue(result.strangersToAlert.isEmpty())
        assertEquals(NetworkDeviceStatus.CONHECIDO, result.statusByKey[known.key])
        assertEquals(NetworkDeviceStatus.IGNORADO, result.statusByKey[ignored.key])
    }

    @Test
    fun chavePrefereNomeAnunciado() {
        assertEquals("host:tv-sala", networkDeviceKey("TV-Sala.local", "192.168.0.20"))
        assertEquals("host:tv-sala", networkDeviceKey(" tv-sala ", "192.168.0.99"))
        assertEquals("ip:192.168.0.20", networkDeviceKey(null, "192.168.0.20"))
        assertEquals("ip:192.168.0.20", networkDeviceKey("", "192.168.0.20"))
    }

    @Test
    fun subRedeParaSondagem() {
        val hosts = subnetHosts("192.168.1.50")
        assertEquals(253, hosts.size)
        assertTrue("192.168.1.1" in hosts)
        assertTrue("192.168.1.254" in hosts)
        assertFalse("192.168.1.50" in hosts)
        assertFalse("192.168.1.0" in hosts)
        assertFalse("192.168.1.255" in hosts)
        assertTrue(subnetHosts("não é ip").isEmpty())
        assertTrue(subnetHosts("192.168.1").isEmpty())
        assertTrue(subnetHosts("192.168.1.999").isEmpty())
    }

    @Test
    fun ipPrivado() {
        assertTrue(isPrivateIpv4("192.168.0.10"))
        assertTrue(isPrivateIpv4("10.0.0.5"))
        assertTrue(isPrivateIpv4("172.16.0.5"))
        assertTrue(isPrivateIpv4("172.31.255.1"))
        assertFalse(isPrivateIpv4("172.32.0.5"))
        assertFalse(isPrivateIpv4("8.8.8.8"))
        assertFalse(isPrivateIpv4("192.168.0"))
    }
}
