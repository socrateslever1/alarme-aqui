package com.socrateslever.alarmeaqui.home

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Conector Casa/Tuya com respostas simuladas: assinatura HMAC
 * conferida contra vetor calculado fora do app, leitura das
 * respostas, erros traduzidos, regras e cliente com transporte falso.
 * Nenhuma credencial real aqui — só valores de exemplo.
 */
class TuyaCoreTest {

    // ---- Assinatura ----

    @Test
    fun `sha256 do corpo vazio e o conhecido`() {
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            TuyaSigner.sha256HexLower(""),
        )
    }

    @Test
    fun `stringToSign segue o formato oficial`() {
        val body = """{"commands":[{"code":"switch_1","value":true}]}"""
        assertEquals(
            "POST\n00c2368c059275b6f529e038fc079d641a933173858053bf72070d768d072f0e" +
                "\n\n/v1.0/iot-03/devices/dev1/commands",
            TuyaSigner.stringToSign(
                "POST", body, "/v1.0/iot-03/devices/dev1/commands",
            ),
        )
    }

    @Test
    fun `assinatura do token bate com vetor independente`() {
        val sign = TuyaSigner.signToken(
            clientId = "test-access-id",
            secret = "test-secret",
            timestampMillis = 1_700_000_000_000L,
            nonce = "nonce-1",
            method = "GET",
            body = "",
            pathWithQuery = "/v1.0/token?grant_type=1",
        )
        assertEquals(
            "80C08D0CAF36DBE363E2E87D48227E9B19D9FFBECD8E1CCED972B8373CD9D5B8",
            sign,
        )
    }

    @Test
    fun `assinatura de negocio inclui o access token`() {
        val body = """{"commands":[{"code":"switch_1","value":true}]}"""
        val sign = TuyaSigner.signBusiness(
            clientId = "test-access-id",
            secret = "test-secret",
            accessToken = "token123",
            timestampMillis = 1_700_000_000_000L,
            nonce = "nonce-2",
            method = "POST",
            body = body,
            pathWithQuery = "/v1.0/iot-03/devices/dev1/commands",
        )
        assertEquals(
            "6E087F206E10C8268405BABA2D7D4BA634554E6616DDE9BC8A57399A54F8B1D4",
            sign,
        )
    }

    // ---- Leitura de respostas simuladas ----

    @Test
    fun `token simulado e lido`() {
        val token = parseTuyaToken(
            """{"result":{"access_token":"abc","refresh_token":"def",""" +
                """"expire_time":7200,"uid":"u1"},"success":true,"t":1}""",
        )
        assertEquals("abc", token.accessToken)
        assertEquals(7200L, token.expiresInSeconds)
    }

    @Test
    fun `lista simulada separa controlavel de somente leitura`() {
        val devices = parseTuyaDeviceList(
            """{"result":[
              {"id":"d1","customName":"Luz da sala","category":"dj","isOnline":true,"localKey":"nunca-guardar"},
              {"id":"d2","name":"Tomada","category":"cz","isOnline":false},
              {"id":"d3","customName":"Sensor porta","category":"mcs","isOnline":true}
            ],"success":true}""",
        )
        assertEquals(3, devices.size)
        assertEquals("switch_led", devices[0].switchCode)
        assertTrue(devices[0].controllable)
        assertEquals("switch_1", devices[1].switchCode)
        assertFalse(devices[1].online)
        assertNull(devices[2].switchCode)
        assertFalse(devices[2].controllable)
    }

    @Test
    fun `status simulado le ligado e escolhe o codigo`() {
        val status = parseTuyaStatus(
            """{"result":[{"code":"switch_1","value":true},""" +
                """{"code":"countdown_1","value":0}],"success":true}""",
        )
        assertEquals("switch_1", pickSwitchCode(status.keys))
        assertEquals(true, status["switch_1"])
    }

    @Test
    fun `corpo do comando liga e desliga`() {
        assertEquals(
            """{"commands":[{"code":"switch_led","value":false}]}""",
            tuyaCommandBody("switch_led", false),
        )
    }

    // ---- Erros traduzidos ----

    @Test
    fun `erros da Tuya viram categorias claras`() {
        assertEquals(TuyaErrorKind.CREDENCIAL, tuyaErrorKind(1004, "sign invalid"))
        assertEquals(TuyaErrorKind.CREDENCIAL, tuyaErrorKind(1005, "clientId invalid"))
        assertEquals(TuyaErrorKind.SEM_PERMISSAO, tuyaErrorKind(1106, "permission deny"))
        assertEquals(TuyaErrorKind.APARELHO_OFFLINE, tuyaErrorKind(2007, "device offline"))
        assertEquals(
            TuyaErrorKind.APARELHO_OFFLINE,
            tuyaErrorKind(9999, "the device is offline"),
        )
        assertEquals(TuyaErrorKind.REGIAO_OU_PROJETO, tuyaErrorKind(1000, "data not exist"))
    }

    @Test
    fun `resposta de erro lanca excecao traduzida`() {
        try {
            parseTuyaToken(
                """{"code":1004,"msg":"sign invalid","success":false}""",
            )
            fail("devia lancar")
        } catch (e: TuyaException) {
            assertEquals(TuyaErrorKind.CREDENCIAL, e.kind)
        }
    }

    // ---- Regras ----

    @Test
    fun `ligado tempo demais avisa uma vez por periodo`() {
        val onSince = 1_000_000L
        val after61min = onSince + 61 * 60_000L
        assertTrue(
            shouldAlertOnTooLong(true, onSince, after61min, 60, 0L),
        )
        // Já avisou neste período: não repete.
        assertFalse(
            shouldAlertOnTooLong(true, onSince, after61min, 60, onSince),
        )
        // Antes do limite, desligado ou sem saber desde quando: não avisa.
        assertFalse(
            shouldAlertOnTooLong(true, onSince, onSince + 30 * 60_000L, 60, 0L),
        )
        assertFalse(shouldAlertOnTooLong(false, onSince, after61min, 60, 0L))
        assertFalse(shouldAlertOnTooLong(true, 0L, after61min, 60, 0L))
    }

    @Test
    fun `ligado desde preserva periodo e recomeca ao religar`() {
        val now = 5_000_000L
        assertEquals(now, nextOnSinceMillis(null, 0L, true, now))
        assertEquals(1_000L, nextOnSinceMillis(true, 1_000L, true, now))
        assertEquals(0L, nextOnSinceMillis(true, 1_000L, false, now))
        assertEquals(now, nextOnSinceMillis(false, 0L, true, now))
    }

    @Test
    fun `cerca de chegar e sair manda a acao da regra`() {
        assertEquals(true, geofenceActionOn(HomeRuleKind.AO_CHEGAR, true))
        assertEquals(false, geofenceActionOn(HomeRuleKind.AO_SAIR, false))
        assertNull(geofenceActionOn(HomeRuleKind.TEMPO_LIGADO, true))
    }

    @Test
    fun `mascara do access id mostra so o fim`() {
        assertEquals("••••wxyz", maskAccessId("abcdefghwxyz"))
        assertEquals("••••", maskAccessId("abc"))
    }

    @Test
    fun `simulacao vem rotulada e com somente leitura`() {
        val devices = simulatedTuyaDevices()
        assertTrue(devices.all { it.simulated })
        assertTrue(devices.any { it.controllable })
        assertTrue(devices.any { !it.controllable })
    }

    @Test
    fun `regiao padrao e america oeste e ids voltam`() {
        assertEquals(TuyaRegion.AMERICA_OESTE, TuyaRegion.fromId(null))
        assertEquals(TuyaRegion.EUROPA_CENTRAL, TuyaRegion.fromId("eu"))
        assertEquals(
            "https://openapi.tuyaus.com", TuyaRegion.AMERICA_OESTE.baseUrl,
        )
    }

    // ---- Cliente com transporte simulado ----

    private class FakeTransport(
        val responses: ArrayDeque<TuyaHttpResponse>,
    ) : TuyaTransport {
        val requests = mutableListOf<Triple<String, String, Map<String, String>>>()
        val bodies = mutableListOf<String?>()

        override suspend fun request(
            method: String,
            url: String,
            headers: Map<String, String>,
            body: String?,
        ): TuyaHttpResponse {
            requests += Triple(method, url, headers)
            bodies += body
            return responses.removeFirst()
        }
    }

    private fun clientWith(transport: TuyaTransport) = TuyaClient(
        credentials = TuyaCredentials(
            accessId = "test-access-id",
            accessSecret = "test-secret",
            region = TuyaRegion.AMERICA_OESTE,
        ),
        transport = transport,
        nowMillis = { 1_700_000_000_000L },
        nonce = { "nonce-1" },
    )

    @Test
    fun `cliente autentica lista e comanda com cabecalhos assinados`() = runTest {
        val transport = FakeTransport(
            ArrayDeque(
                listOf(
                    TuyaHttpResponse(
                        200,
                        """{"result":{"access_token":"tok","refresh_token":"r",""" +
                            """"expire_time":7200},"success":true}""",
                    ),
                    TuyaHttpResponse(
                        200,
                        """{"result":[{"id":"d1","customName":"Luz",""" +
                            """"category":"dj","isOnline":true}],"success":true}""",
                    ),
                    TuyaHttpResponse(200, """{"result":true,"success":true}"""),
                ),
            ),
        )
        val client = clientWith(transport)
        val devices = client.listDevices()
        assertEquals(1, devices.size)
        client.setDeviceOn(devices[0], true)

        // Token: URL da região, assinatura presente, sem access_token.
        val (tokenMethod, tokenUrl, tokenHeaders) = transport.requests[0]
        assertEquals("GET", tokenMethod)
        assertEquals(
            "https://openapi.tuyaus.com/v1.0/token?grant_type=1", tokenUrl,
        )
        assertEquals("HMAC-SHA256", tokenHeaders["sign_method"])
        assertFalse(tokenHeaders.containsKey("access_token"))

        // Negócio: access_token presente e comando no corpo.
        val (_, _, listHeaders) = transport.requests[1]
        assertEquals("tok", listHeaders["access_token"])
        assertEquals(
            """{"commands":[{"code":"switch_led","value":true}]}""",
            transport.bodies[2],
        )
    }

    @Test
    fun `cliente nao comanda aparelho offline nem somente leitura`() = runTest {
        val client = clientWith(FakeTransport(ArrayDeque()))
        try {
            client.setDeviceOn(
                TuyaDevice("d1", "Luz", "dj", online = false, switchCode = "switch_led"),
                true,
            )
            fail("devia lancar offline")
        } catch (e: TuyaException) {
            assertEquals(TuyaErrorKind.APARELHO_OFFLINE, e.kind)
        }
        try {
            client.setDeviceOn(
                TuyaDevice("d2", "Sensor", "mcs", online = true, switchCode = null),
                true,
            )
            fail("devia lancar nao suportado")
        } catch (e: TuyaException) {
            assertEquals(TuyaErrorKind.COMANDO_NAO_SUPORTADO, e.kind)
        }
    }

    @Test
    fun `cliente traduz credencial errada na autenticacao`() = runTest {
        val transport = FakeTransport(
            ArrayDeque(
                listOf(
                    TuyaHttpResponse(
                        200,
                        """{"code":1005,"msg":"clientId invalid","success":false}""",
                    ),
                ),
            ),
        )
        try {
            clientWith(transport).authenticate()
            fail("devia lancar")
        } catch (e: TuyaException) {
            assertEquals(TuyaErrorKind.CREDENCIAL, e.kind)
        }
    }
}
