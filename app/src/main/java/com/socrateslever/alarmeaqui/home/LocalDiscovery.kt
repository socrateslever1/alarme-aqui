package com.socrateslever.alarmeaqui.home

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/** Tipo provável de um aparelho inteligente visto na rede da casa. */
enum class NearbyKind { LAMPADA, INTERRUPTOR, TOMADA, TV_MIDIA, CAIXA_DE_SOM, OUTRO }

/**
 * Aparelho inteligente reconhecido por perto, na rede local.
 * [isOn] só vem preenchido quando o próprio aparelho anuncia o estado;
 * na maioria das vezes a rede só diz que ele existe — e a tela diz isso.
 */
data class NearbyHomeDevice(
    val id: String,
    val name: String,
    val kind: NearbyKind,
    val ip: String,
    val isOn: Boolean? = null,
    val example: Boolean = false,
)

/** Exemplos rotulados para a simulação (nenhum aparelho real). */
fun simulatedNearbyDevices(): List<NearbyHomeDevice> = listOf(
    NearbyHomeDevice(
        id = "exemplo-luz-sala",
        name = "Luz da sala",
        kind = NearbyKind.LAMPADA,
        ip = "192.168.0.42",
        isOn = true,
        example = true,
    ),
    NearbyHomeDevice(
        id = "exemplo-interruptor-quarto",
        name = "Interruptor do quarto",
        kind = NearbyKind.INTERRUPTOR,
        ip = "192.168.0.57",
        isOn = false,
        example = true,
    ),
    NearbyHomeDevice(
        id = "exemplo-tomada-cozinha",
        name = "Tomada da cozinha",
        kind = NearbyKind.TOMADA,
        ip = "192.168.0.63",
        isOn = null,
        example = true,
    ),
)

/**
 * Reconhecer dispositivos por perto, sem conta e sem internet:
 * escuta os anúncios que os aparelhos da casa fazem na rede local
 * (UDP 6666/6667/7000) e os nomes anunciados via mDNS.
 * Só mostra o que a rede entrega — controlar ligado/desligado
 * continua exigindo a conta conectada.
 */
object LocalDiscovery {

    private val UDP_PORTS = listOf(6666, 6667, 7000)
    private val MDNS_TYPES = listOf(
        "_hap._tcp", "_googlecast._tcp", "_airplay._tcp", "_raop._tcp",
        "_spotify-connect._tcp", "_ewelink._tcp", "_miio._udp",
    )
    private const val LISTEN_MILLIS = 7_000L

    suspend fun search(context: Context): List<NearbyHomeDevice> = coroutineScope {
        val wifiManager = context.applicationContext
            .getSystemService(WifiManager::class.java)
        val multicastLock = wifiManager
            ?.createMulticastLock("alarme-aqui-casa")
            ?.apply { setReferenceCounted(false) }
        runCatching { multicastLock?.acquire() }
        try {
            val udp = async(Dispatchers.IO) { listenUdp() }
            val mdns = async { discoverMdns(context) }
            mergeNearby(udp.await() + mdns.await())
        } finally {
            runCatching { multicastLock?.release() }
        }
    }

    private fun listenUdp(): List<NearbyHomeDevice> {
        val found = linkedMapOf<String, NearbyHomeDevice>()
        val deadline = System.currentTimeMillis() + LISTEN_MILLIS
        val sockets = UDP_PORTS.mapNotNull { port ->
            runCatching {
                DatagramSocket(port).apply {
                    reuseAddress = true
                    broadcast = true
                    soTimeout = 500
                }
            }.getOrNull()
        }
        try {
            val buffer = ByteArray(4096)
            while (System.currentTimeMillis() < deadline && sockets.isNotEmpty()) {
                for (socket in sockets) {
                    val packet = DatagramPacket(buffer, buffer.size)
                    val received = runCatching { socket.receive(packet) }.isSuccess
                    if (!received) continue
                    val payload = buffer.copyOf(packet.length)
                    val senderIp = packet.address?.hostAddress.orEmpty()
                    parseDeviceBroadcast(payload, senderIp)?.let { device ->
                        found.putIfAbsent(device.id, device)
                    }
                }
            }
        } finally {
            sockets.forEach { runCatching { it.close() } }
        }
        return found.values.toList()
    }

    private suspend fun discoverMdns(context: Context): List<NearbyHomeDevice> {
        val nsdManager = context.getSystemService(NsdManager::class.java)
            ?: return emptyList()
        val found = linkedMapOf<String, NsdServiceInfo>()
        val listeners = MDNS_TYPES.map { type ->
            object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(regType: String) = Unit
                override fun onDiscoveryStopped(serviceType: String) = Unit
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
                override fun onServiceLost(serviceInfo: NsdServiceInfo) = Unit
                override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                    synchronized(found) {
                        found["${serviceInfo.serviceName}|${serviceInfo.serviceType}"] =
                            serviceInfo
                    }
                }
            }.also { listener ->
                runCatching {
                    nsdManager.discoverServices(
                        type, NsdManager.PROTOCOL_DNS_SD, listener,
                    )
                }
            }
        }
        delay(LISTEN_MILLIS)
        listeners.forEach { runCatching { nsdManager.stopServiceDiscovery(it) } }

        val services = synchronized(found) { found.values.toList() }
        return services.take(20).mapNotNull { service ->
            val resolved = withTimeoutOrNull(800L) {
                resolveService(nsdManager, service)
            }
            @Suppress("DEPRECATION")
            val ip = resolved?.host?.hostAddress ?: ""
            val name = service.serviceName?.takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            NearbyHomeDevice(
                id = "mdns:$name|${service.serviceType}",
                name = cleanMdnsName(name),
                kind = classifyNearby(service.serviceType.orEmpty(), name),
                ip = ip,
            )
        }
    }

    private suspend fun resolveService(
        nsdManager: NsdManager,
        service: NsdServiceInfo,
    ): NsdServiceInfo? = suspendCancellableCoroutine { continuation ->
        @Suppress("DEPRECATION")
        nsdManager.resolveService(
            service,
            object : NsdManager.ResolveListener {
                override fun onResolveFailed(
                    serviceInfo: NsdServiceInfo,
                    errorCode: Int,
                ) {
                    if (continuation.isActive) continuation.resume(null)
                }

                override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                    if (continuation.isActive) continuation.resume(serviceInfo)
                }
            },
        )
    }
}

/** Junta as fontes sem repetir aparelho (mesmo IP ou mesmo id). */
fun mergeNearby(devices: List<NearbyHomeDevice>): List<NearbyHomeDevice> {
    val byKey = linkedMapOf<String, NearbyHomeDevice>()
    for (device in devices) {
        val key = device.ip.takeIf { it.isNotBlank() } ?: device.id
        val existing = byKey[key]
        byKey[key] = when {
            existing == null -> device
            // Prefere quem anuncia estado e nome de verdade.
            existing.isOn == null && device.isOn != null -> device
            existing.name.isBlank() && device.name.isNotBlank() -> device
            else -> existing
        }
    }
    return byKey.values.sortedWith(
        compareBy<NearbyHomeDevice> { it.kind.ordinal }
            .thenBy { it.name.lowercase() },
    )
}

/** Tipo provável pelo anúncio mDNS e pelo nome do aparelho. */
fun classifyNearby(serviceType: String, name: String): NearbyKind {
    val type = serviceType.lowercase()
    val text = name.lowercase()
    return when {
        type.contains("googlecast") || type.contains("airplay") ||
            text.contains("tv") || text.contains("chromecast") -> NearbyKind.TV_MIDIA
        type.contains("raop") || type.contains("spotify") ||
            text.contains("speaker") || text.contains("caixa de som") ||
            text.contains("echo") || text.contains("homepod") -> NearbyKind.CAIXA_DE_SOM
        text.contains("lamp") || text.contains("luz") ||
            text.contains("bulb") || text.contains("lâmpada") -> NearbyKind.LAMPADA
        text.contains("switch") || text.contains("interruptor") -> NearbyKind.INTERRUPTOR
        text.contains("plug") || text.contains("tomada") ||
            text.contains("socket") -> NearbyKind.TOMADA
        else -> NearbyKind.OUTRO
    }
}

/** Nome mDNS limpo para a tela (sem sufixos técnicos). */
fun cleanMdnsName(raw: String): String =
    raw.replace(Regex("\\._[a-z-]+\\._(tcp|udp)\\.?$"), "")
        .replace('_', ' ')
        .trim()
        .ifBlank { raw }

/**
 * Lê um anúncio UDP de aparelho da casa. Os formatos variam:
 * JSON puro, JSON dentro de quadro binário e quadro cifrado com a
 * chave pública de descoberta. Extrai o que der: IP, id e, quando
 * anunciado, ligado/desligado. Sem JSON reconhecível, devolve null.
 */
fun parseDeviceBroadcast(payload: ByteArray, senderIp: String): NearbyHomeDevice? {
    val json = extractBroadcastJson(payload) ?: return null
    val ip = jsonString(json, "ip")?.takeIf { it.isNotBlank() } ?: senderIp
    val gwId = jsonString(json, "gwId") ?: jsonString(json, "devId")
    if (ip.isBlank() && gwId.isNullOrBlank()) return null
    val name = jsonString(json, "name")?.takeIf { it.isNotBlank() } ?: ""
    return NearbyHomeDevice(
        id = gwId?.takeIf { it.isNotBlank() } ?: "udp:$ip",
        name = name,
        kind = classifyNearby("", name),
        ip = ip,
        isOn = jsonSwitchState(json),
    )
}

internal fun extractBroadcastJson(payload: ByteArray): String? {
    findJson(payload)?.let { return it }
    // Quadro binário: cabeçalho de 16 bytes e rodapé de 8.
    if (payload.size > 24) {
        val inner = payload.copyOfRange(16, payload.size - 8)
        findJson(inner)?.let { return it }
        decryptDiscovery(inner)?.let { plain -> findJson(plain)?.let { return it } }
    }
    decryptDiscovery(payload)?.let { plain -> findJson(plain)?.let { return it } }
    return null
}

private fun findJson(bytes: ByteArray): String? {
    val text = runCatching { String(bytes, Charsets.UTF_8) }.getOrNull() ?: return null
    val start = text.indexOf('{')
    val end = text.lastIndexOf('}')
    if (start < 0 || end <= start) return null
    val json = text.substring(start, end + 1)
    // Só aceita se parecer anúncio de aparelho, não lixo binário.
    val looksLikeDevice = listOf("\"ip\"", "\"gwId\"", "\"devId\"", "\"productKey\"")
        .any { json.contains(it) }
    return if (looksLikeDevice) json else null
}

private fun decryptDiscovery(bytes: ByteArray): ByteArray? {
    if (bytes.isEmpty() || bytes.size % 16 != 0) return null
    return runCatching {
        // Chave pública de descoberta dos aparelhos (não é segredo do usuário).
        val key = MessageDigest.getInstance("MD5")
            .digest("yGAdlopoPVldABfn".toByteArray(Charsets.UTF_8))
        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"))
        cipher.doFinal(bytes)
    }.getOrNull()
}

private fun jsonString(json: String, field: String): String? =
    Regex("\"" + Regex.escape(field) + "\"\\s*:\\s*\"([^\"]*)\"")
        .find(json)?.groupValues?.get(1)

private fun jsonSwitchState(json: String): Boolean? {
    // Estado anunciado em dps: {"1":true} ou switch_1/switch_led.
    val dps = Regex("\"dps\"\\s*:\\s*\\{([^}]*)\\}").find(json)?.groupValues?.get(1)
        ?: return null
    val match = Regex("\"(?:1|switch_1|switch_led|switch)\"\\s*:\\s*(true|false)")
        .find(dps) ?: return null
    return match.groupValues[1] == "true"
}

