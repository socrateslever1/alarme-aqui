package com.socrateslever.alarmeaqui.presence

/**
 * Lógica pura da Presença (1.7.0): histerese chegou/saiu por sinal
 * Bluetooth, transições do Wi-Fi de casa e classificação de aparelhos
 * na rede local. Sem Android aqui dentro: tudo testável em JVM e o
 * estado pode ser guardado no banco entre uma conferência e outra.
 */

enum class PresenceState { UNKNOWN, NEAR, AWAY }

enum class PresenceEvent { ARRIVED, LEFT }

/** Alcance escolhido no cadastro: limiares de entrada e saída em dBm. */
enum class PresenceRange(val enterRssi: Int, val exitRssi: Int) {
    /** Só avisa bem perto (mesmo cômodo). */
    PERTO(-62, -78),

    /** Perto de casa, cômodos vizinhos. */
    NORMAL(-72, -87),

    /** Qualquer sinal detectável conta como perto. */
    LONGE(-82, -94);

    companion object {
        fun fromThresholds(enterRssi: Int, exitRssi: Int): PresenceRange =
            entries.firstOrNull { it.enterRssi == enterRssi && it.exitRssi == exitRssi }
                ?: NORMAL
    }
}

data class HysteresisConfig(
    val enterRssi: Int,
    val exitRssi: Int,
    /** Sinal forte precisa se manter esse tempo para confirmar chegada. */
    val confirmMillis: Long = 20_000L,
    /** Ausência/sinal fraco precisa durar esse tempo para confirmar saída. */
    val absenceMillis: Long = 90_000L,
) {
    init {
        require(enterRssi > exitRssi) { "entrada precisa ser mais forte que saída" }
    }
}

data class HysteresisResult(
    val state: PresenceState,
    /** Início da transição em andamento; 0 = nenhuma. */
    val pendingSinceMillis: Long,
    val event: PresenceEvent?,
)

/**
 * Um passo da histerese. [rssi] nulo = aparelho não apareceu na rajada.
 *
 * - Sinal >= entrada: candidato a perto; confirma após [confirmMillis].
 * - Sinal < saída ou ausente: candidato a longe; confirma após
 *   [absenceMillis].
 * - Faixa do meio (entre saída e entrada): mantém o estado e cancela a
 *   transição em andamento — é a faixa que impede o aviso de piscar
 *   quando o aparelho está bem no limite.
 * - Saindo de UNKNOWN não gera aviso: a primeira leitura só fixa a base,
 *   para não tocar "chegou" na hora em que a pessoa cadastra o aparelho
 *   que já estava do lado.
 */
fun hysteresisStep(
    state: PresenceState,
    pendingSinceMillis: Long,
    rssi: Int?,
    nowMillis: Long,
    config: HysteresisConfig,
): HysteresisResult {
    val strong = rssi != null && rssi >= config.enterRssi
    val weakOrAbsent = rssi == null || rssi < config.exitRssi
    return when {
        strong -> {
            if (state == PresenceState.NEAR) {
                HysteresisResult(state, 0L, null)
            } else {
                val since = if (pendingSinceMillis > 0L) pendingSinceMillis else nowMillis
                if (nowMillis - since >= config.confirmMillis) {
                    HysteresisResult(
                        PresenceState.NEAR,
                        0L,
                        if (state == PresenceState.AWAY) PresenceEvent.ARRIVED else null,
                    )
                } else {
                    HysteresisResult(state, since, null)
                }
            }
        }
        weakOrAbsent -> {
            if (state == PresenceState.AWAY) {
                HysteresisResult(state, 0L, null)
            } else {
                val since = if (pendingSinceMillis > 0L) pendingSinceMillis else nowMillis
                if (nowMillis - since >= config.absenceMillis) {
                    HysteresisResult(
                        PresenceState.AWAY,
                        0L,
                        if (state == PresenceState.NEAR) PresenceEvent.LEFT else null,
                    )
                } else {
                    HysteresisResult(state, since, null)
                }
            }
        }
        else -> HysteresisResult(state, 0L, null)
    }
}

enum class SignalStrength { FORTE, BOM, FRACO }

fun signalStrength(rssi: Int): SignalStrength = when {
    rssi >= -60 -> SignalStrength.FORTE
    rssi >= -75 -> SignalStrength.BOM
    else -> SignalStrength.FRACO
}

/** Nome da rede como o Android entrega: com aspas, ou marcador de oculto. */
fun normalizeSsid(raw: String?): String? {
    val cleaned = raw?.trim()?.removeSurrounding("\"")?.trim().orEmpty()
    if (cleaned.isEmpty() || cleaned == "<unknown ssid>") return null
    return cleaned
}

/**
 * Transição do Wi-Fi de casa. [previousSsid] nulo = ainda sem base
 * (primeira leitura): não avisa, só fixa onde está.
 */
fun homeWifiEvent(
    previousSsid: String?,
    currentSsid: String?,
    homeSsid: String?,
): PresenceEvent? {
    val home = normalizeSsid(homeSsid) ?: return null
    if (previousSsid == null) return null
    val wasHome = normalizeSsid(previousSsid) == home
    val isHome = normalizeSsid(currentSsid) == home
    return when {
        !wasHome && isHome -> PresenceEvent.ARRIVED
        wasHome && !isHome -> PresenceEvent.LEFT
        else -> null
    }
}

enum class NetworkDeviceStatus { CONHECIDO, IGNORADO, ESTRANHO }

/**
 * Chave de identidade na rede local: nome anunciado (mDNS) quando há,
 * senão o IP. Sem ler tabela ARP o Android não entrega o MAC dos
 * outros aparelhos, então IP que muda pode parecer aparelho novo —
 * a tela avisa isso em texto curto.
 */
fun networkDeviceKey(hostname: String?, ip: String): String {
    val host = hostname?.trim()?.lowercase()?.removeSuffix(".local").orEmpty()
    return if (host.isNotEmpty()) "host:$host" else "ip:$ip"
}

data class DiscoveredDevice(
    val key: String,
    val ip: String,
    val hostname: String?,
)

data class NetworkClassification(
    /** Chaves novas que devem gerar aviso de estranho. */
    val strangersToAlert: List<DiscoveredDevice>,
    /** Status final de cada descoberto, para gravar. */
    val statusByKey: Map<String, NetworkDeviceStatus>,
)

/**
 * Classifica o resultado de uma varredura.
 * - Já conhecido/ignorado: mantém o status, nunca avisa.
 * - Estranho já visto antes: continua estranho, sem avisar de novo.
 * - Novo de verdade: estranho com aviso — exceto na primeira varredura
 *   ([baseline]), que vira a base da casa sem disparar aviso para
 *   tudo que já estava lá.
 */
fun classifyNetworkDevices(
    discovered: List<DiscoveredDevice>,
    existingStatusByKey: Map<String, NetworkDeviceStatus>,
    baseline: Boolean,
): NetworkClassification {
    val statusByKey = linkedMapOf<String, NetworkDeviceStatus>()
    val strangers = mutableListOf<DiscoveredDevice>()
    for (device in discovered) {
        val existing = existingStatusByKey[device.key]
        when {
            existing != null -> statusByKey[device.key] = existing
            baseline -> statusByKey[device.key] = NetworkDeviceStatus.CONHECIDO
            else -> {
                statusByKey[device.key] = NetworkDeviceStatus.ESTRANHO
                strangers += device
            }
        }
    }
    return NetworkClassification(strangers, statusByKey)
}

/**
 * Endereços da sub-rede /24 do próprio IP para sondar, sem o próprio
 * aparelho. Rede maior que /24 é sondada só no /24 local: econômico e
 * cobre a casa típica.
 */
fun subnetHosts(ownIpv4: String): List<String> {
    val parts = ownIpv4.trim().split(".")
    if (parts.size != 4) return emptyList()
    val octets = parts.map { it.toIntOrNull() ?: return emptyList() }
    if (octets.any { it !in 0..255 }) return emptyList()
    val prefix = "${octets[0]}.${octets[1]}.${octets[2]}"
    return (1..254)
        .filter { it != octets[3] }
        .map { "$prefix.$it" }
}

fun isPrivateIpv4(ip: String): Boolean {
    val parts = ip.trim().split(".").map { it.toIntOrNull() ?: return false }
    if (parts.size != 4 || parts.any { it !in 0..255 }) return false
    return parts[0] == 10 ||
        (parts[0] == 172 && parts[1] in 16..31) ||
        (parts[0] == 192 && parts[1] == 168)
}
