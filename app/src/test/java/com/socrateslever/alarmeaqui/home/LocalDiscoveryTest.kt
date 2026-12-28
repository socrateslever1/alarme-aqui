package com.socrateslever.alarmeaqui.home

import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Reconhecer aparelhos por perto: leitura dos anúncios da rede
 * local (JSON puro e quadro cifrado de descoberta), classificação
 * por tipo e fusão das fontes sem repetir aparelho.
 */
class LocalDiscoveryTest {

    @Test
    fun `anuncio json puro entrega ip id e estado ligado`() {
        val payload =
            """{"ip":"192.168.0.42","gwId":"abc123","productKey":"xyz","dps":{"1":true}}"""
                .toByteArray()
        val device = parseDeviceBroadcast(payload, "192.168.0.42")!!
        assertEquals("abc123", device.id)
        assertEquals("192.168.0.42", device.ip)
        assertEquals(true, device.isOn)
    }

    @Test
    fun `anuncio sem estado nao inventa ligado nem desligado`() {
        val payload =
            """{"ip":"192.168.0.57","gwId":"def456","version":"3.3"}""".toByteArray()
        val device = parseDeviceBroadcast(payload, "192.168.0.57")!!
        assertNull(device.isOn)
    }

    @Test
    fun `quadro cifrado de descoberta e lido`() {
        val json =
            """{"ip":"192.168.0.63","gwId":"ghi789","dps":{"switch_1":false}}"""
        val key = MessageDigest.getInstance("MD5")
            .digest("yGAdlopoPVldABfn".toByteArray(Charsets.UTF_8))
        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"))
        val encrypted = cipher.doFinal(json.toByteArray(Charsets.UTF_8))
        // Quadro: cabeçalho de 16 bytes + carga + rodapé de 8.
        val frame = ByteArray(16) + encrypted + ByteArray(8)
        val device = parseDeviceBroadcast(frame, "192.168.0.63")!!
        assertEquals("ghi789", device.id)
        assertEquals(false, device.isOn)
    }

    @Test
    fun `lixo binario nao vira aparelho`() {
        assertNull(parseDeviceBroadcast(byteArrayOf(1, 2, 3, 4, 5), "192.168.0.9"))
        assertNull(
            parseDeviceBroadcast(
                """{"foo":"bar"}""".toByteArray(), "192.168.0.9",
            ),
        )
    }

    @Test
    fun `classificacao por anuncio e nome`() {
        assertEquals(
            NearbyKind.TV_MIDIA,
            classifyNearby("_googlecast._tcp", "Sala"),
        )
        assertEquals(
            NearbyKind.CAIXA_DE_SOM,
            classifyNearby("_raop._tcp", "Cozinha"),
        )
        assertEquals(NearbyKind.LAMPADA, classifyNearby("", "Luz da sala"))
        assertEquals(
            NearbyKind.INTERRUPTOR,
            classifyNearby("", "Interruptor do quarto"),
        )
        assertEquals(NearbyKind.TOMADA, classifyNearby("", "Tomada da cozinha"))
        assertEquals(NearbyKind.OUTRO, classifyNearby("_hap._tcp", "Sensor"))
    }

    @Test
    fun `fusao nao repete mesmo ip e prefere quem anuncia estado`() {
        val semEstado = NearbyHomeDevice(
            id = "mdns:Luz", name = "Luz", kind = NearbyKind.LAMPADA,
            ip = "192.168.0.42", isOn = null,
        )
        val comEstado = NearbyHomeDevice(
            id = "abc123", name = "", kind = NearbyKind.OUTRO,
            ip = "192.168.0.42", isOn = true,
        )
        val outro = NearbyHomeDevice(
            id = "def456", name = "Tomada", kind = NearbyKind.TOMADA,
            ip = "192.168.0.63", isOn = false,
        )
        val merged = mergeNearby(listOf(semEstado, comEstado, outro))
        assertEquals(2, merged.size)
        assertTrue(merged.any { it.ip == "192.168.0.42" && it.isOn == true })
        assertFalse(merged.any { it.id == "mdns:Luz" })
    }

    @Test
    fun `nome mdns limpo sem sufixo tecnico`() {
        assertEquals("Luz da sala", cleanMdnsName("Luz_da_sala"))
        assertEquals("TV Sala", cleanMdnsName("TV Sala._googlecast._tcp."))
    }

    @Test
    fun `exemplos da simulacao sao rotulados`() {
        assertTrue(simulatedNearbyDevices().all { it.example })
        assertEquals(3, simulatedNearbyDevices().size)
    }
}
