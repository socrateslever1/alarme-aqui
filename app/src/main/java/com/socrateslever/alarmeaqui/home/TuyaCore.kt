package com.socrateslever.alarmeaqui.home

import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * Núcleo puro do conector Casa/Tuya (1.8.0): regiões, assinatura
 * HMAC-SHA256 da Tuya IoT Platform, leitura das respostas e regras.
 * Sem Android aqui para poder testar tudo com respostas simuladas.
 *
 * Assinatura oficial (documentação Tuya IoT Platform, "Request
 * Structure" / assinatura nova):
 *   stringToSign = método + "\n" + SHA256(corpo) + "\n" + "\n" + caminho?query
 *   token:    sign = HMAC-SHA256(clientId + t + nonce + stringToSign, secret)
 *   negócio:  sign = HMAC-SHA256(clientId + accessToken + t + nonce + stringToSign, secret)
 * Resultado em hexadecimal maiúsculo.
 */

enum class TuyaRegion(val id: String, val baseUrl: String) {
    AMERICA_OESTE("us", "https://openapi.tuyaus.com"),
    AMERICA_LESTE("us-e", "https://openapi-ueaz.tuyaus.com"),
    EUROPA_CENTRAL("eu", "https://openapi.tuyaeu.com"),
    EUROPA_OESTE("eu-w", "https://openapi-weaz.tuyaeu.com"),
    CHINA("cn", "https://openapi.tuyacn.com"),
    INDIA("in", "https://openapi.tuyain.com"),
    SINGAPURA("sg", "https://openapi-sg.iotbing.com");

    companion object {
        fun fromId(id: String?): TuyaRegion =
            entries.firstOrNull { it.id == id } ?: AMERICA_OESTE
    }
}

object TuyaSigner {
    fun sha256HexLower(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(text.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun hmacSha256HexUpper(message: String, secret: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        val raw = mac.doFinal(message.toByteArray(Charsets.UTF_8))
        return raw.joinToString("") { "%02X".format(it) }
    }

    /** caminho já inclui a query ordenada, ex.: /v1.0/token?grant_type=1 */
    fun stringToSign(method: String, body: String, pathWithQuery: String): String =
        method.uppercase() + "\n" + sha256HexLower(body) + "\n\n" + pathWithQuery

    fun signToken(
        clientId: String,
        secret: String,
        timestampMillis: Long,
        nonce: String,
        method: String,
        body: String,
        pathWithQuery: String,
    ): String = hmacSha256HexUpper(
        clientId + timestampMillis + nonce + stringToSign(method, body, pathWithQuery),
        secret,
    )

    fun signBusiness(
        clientId: String,
        secret: String,
        accessToken: String,
        timestampMillis: Long,
        nonce: String,
        method: String,
        body: String,
        pathWithQuery: String,
    ): String = hmacSha256HexUpper(
        clientId + accessToken + timestampMillis + nonce +
            stringToSign(method, body, pathWithQuery),
        secret,
    )
}

/** Erros já traduzidos para a pessoa; o código cru nunca vai para a tela. */
enum class TuyaErrorKind {
    SEM_INTERNET,
    CREDENCIAL,
    REGIAO_OU_PROJETO,
    SEM_PERMISSAO,
    APARELHO_OFFLINE,
    APARELHO_NAO_ENCONTRADO,
    COMANDO_NAO_SUPORTADO,
    GENERICO,
}

class TuyaException(
    val kind: TuyaErrorKind,
    val code: Int? = null,
) : Exception("Tuya: $kind (code=$code)")

/**
 * Códigos de erro documentados da Tuya IoT Platform. Região errada
 * costuma aparecer como credencial/projeto não encontrado no centro
 * de dados escolhido, por isso a mensagem junta as duas hipóteses.
 */
fun tuyaErrorKind(code: Int?, message: String?): TuyaErrorKind {
    val msg = message.orEmpty().lowercase()
    if ("offline" in msg) return TuyaErrorKind.APARELHO_OFFLINE
    return when (code) {
        1001, 1004, 1005 -> TuyaErrorKind.CREDENCIAL
        1010, 1011, 1012 -> TuyaErrorKind.CREDENCIAL
        1106, 28841002, 28841101, 28841105 -> TuyaErrorKind.SEM_PERMISSAO
        2001, 2002 -> TuyaErrorKind.APARELHO_NAO_ENCONTRADO
        2007, 2008 -> TuyaErrorKind.APARELHO_OFFLINE
        2009, 2010, 2011 -> TuyaErrorKind.COMANDO_NAO_SUPORTADO
        1000 -> TuyaErrorKind.REGIAO_OU_PROJETO
        else -> when {
            "sign" in msg || "secret" in msg || "client" in msg ->
                TuyaErrorKind.CREDENCIAL
            "permission" in msg || "unauthorized" in msg || "not subscribed" in msg ->
                TuyaErrorKind.SEM_PERMISSAO
            "not exist" in msg || "not found" in msg ->
                TuyaErrorKind.REGIAO_OU_PROJETO
            else -> TuyaErrorKind.GENERICO
        }
    }
}

data class TuyaToken(
    val accessToken: String,
    val refreshToken: String,
    val expiresInSeconds: Long,
    val uid: String = "",
)

data class TuyaDevice(
    val id: String,
    val name: String,
    val category: String,
    val online: Boolean,
    /** Código liga/desliga (switch_1, switch_led…); null = somente leitura. */
    val switchCode: String? = null,
    val isOn: Boolean? = null,
    val simulated: Boolean = false,
) {
    val controllable: Boolean get() = switchCode != null
}

/** Categorias Tuya de interruptor/tomada/lâmpada mais comuns. */
val TUYA_SWITCH_CATEGORIES = setOf(
    "kg",   // interruptor
    "cz",   // tomada
    "pc",   // régua de tomadas
    "dj",   // lâmpada
    "dd",   // fita de LED
    "xdd",  // luminária
    "dc",   // luz decorativa
    "tgq",  // dimmer
    "tdq",  // interruptor com dimmer
)

/** Códigos liga/desliga conhecidos, em ordem de preferência. */
val TUYA_SWITCH_CODES = listOf(
    "switch_1", "switch_led", "switch", "switch_led_1", "led_switch",
    "switch_2", "switch_3", "switch_4",
)

fun pickSwitchCode(statusCodes: Collection<String>): String? =
    TUYA_SWITCH_CODES.firstOrNull { it in statusCodes }
        ?: statusCodes.firstOrNull { it.startsWith("switch") }

private val tuyaJson = Json { ignoreUnknownKeys = true }

private fun parseRoot(body: String): JsonObject {
    val root = runCatching { tuyaJson.parseToJsonElement(body).jsonObject }
        .getOrElse { throw TuyaException(TuyaErrorKind.GENERICO) }
    val success = root["success"]?.jsonPrimitive?.booleanOrNull
    if (success == false) {
        val code = root["code"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
        val msg = root["msg"]?.jsonPrimitive?.contentOrNull
        throw TuyaException(tuyaErrorKind(code, msg), code)
    }
    return root
}

fun parseTuyaToken(body: String): TuyaToken {
    val result = parseRoot(body)["result"]?.jsonObject
        ?: throw TuyaException(TuyaErrorKind.CREDENCIAL)
    val access = result["access_token"]?.jsonPrimitive?.contentOrNull
    if (access.isNullOrBlank()) throw TuyaException(TuyaErrorKind.CREDENCIAL)
    return TuyaToken(
        accessToken = access,
        refreshToken = result["refresh_token"]?.jsonPrimitive?.contentOrNull.orEmpty(),
        expiresInSeconds = result["expire_time"]?.jsonPrimitive?.longOrNull ?: 7200L,
        uid = result["uid"]?.jsonPrimitive?.contentOrNull.orEmpty(),
    )
}

/**
 * Lista de aparelhos do projeto (GET /v2.0/cloud/thing/device), que
 * inclui os da conta Smart Life/Tuya Smart vinculada. O campo
 * localKey que a API devolve é ignorado de propósito: nunca guardamos.
 */
fun parseTuyaDeviceList(body: String): List<TuyaDevice> {
    val result = parseRoot(body)["result"] ?: return emptyList()
    val items: List<JsonElement> = when (result) {
        is JsonArray -> result
        is JsonObject -> (result["list"] as? JsonArray)?.toList().orEmpty()
        else -> emptyList()
    }
    return items.mapNotNull { element ->
        val obj = element as? JsonObject ?: return@mapNotNull null
        val id = obj["id"]?.jsonPrimitive?.contentOrNull
            ?: obj["device_id"]?.jsonPrimitive?.contentOrNull
            ?: return@mapNotNull null
        val name = obj["customName"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: obj["name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: obj["productName"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: id
        val category = obj["category"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val online = obj["isOnline"]?.jsonPrimitive?.booleanOrNull
            ?: obj["online"]?.jsonPrimitive?.booleanOrNull
            ?: false
        // Status pode vir junto na lista; se não vier, buscamos depois.
        val status = (obj["status"] as? JsonArray)?.let { parseStatusArray(it) }
        val switchCode = status?.let { pickSwitchCode(it.keys) }
            ?: if (category in TUYA_SWITCH_CATEGORIES) {
                if (category in setOf("dj", "dd", "xdd", "dc")) "switch_led" else "switch_1"
            } else {
                null
            }
        TuyaDevice(
            id = id,
            name = name,
            category = category,
            online = online,
            switchCode = switchCode,
            isOn = switchCode?.let { status?.get(it) as? Boolean },
        )
    }
}

private fun parseStatusArray(array: JsonArray): Map<String, Any?> {
    val map = linkedMapOf<String, Any?>()
    for (element in array) {
        val obj = element as? JsonObject ?: continue
        val code = obj["code"]?.jsonPrimitive?.contentOrNull ?: continue
        val value = obj["value"] as? JsonPrimitive
        map[code] = value?.booleanOrNull ?: value?.contentOrNull
    }
    return map
}

/** Estado do aparelho (GET /v1.0/iot-03/devices/{id}/status). */
fun parseTuyaStatus(body: String): Map<String, Any?> {
    val result = parseRoot(body)["result"] ?: return emptyMap()
    return when (result) {
        is JsonArray -> parseStatusArray(result)
        is JsonObject -> {
            val properties = result["properties"]
            when (properties) {
                is JsonArray -> parseStatusArray(properties)
                is JsonObject -> properties.mapValues { (_, v) ->
                    (v as? JsonPrimitive)?.booleanOrNull
                        ?: (v as? JsonPrimitive)?.contentOrNull
                }
                else -> emptyMap()
            }
        }
        else -> emptyMap()
    }
}

/** Corpo do comando liga/desliga (POST .../commands). */
fun tuyaCommandBody(switchCode: String, on: Boolean): String =
    """{"commands":[{"code":"$switchCode","value":$on}]}"""

/** Resposta de comando: success=true basta; false vira erro traduzido. */
fun parseTuyaCommandResult(body: String) {
    parseRoot(body)
}

// ---------------------------------------------------------------------
// Regras da casa (lógica pura, testável)
// ---------------------------------------------------------------------

enum class HomeRuleKind { TEMPO_LIGADO, AO_CHEGAR, AO_SAIR }

enum class HomeAlertMode { NOTIFICACAO_FORTE, ALARME }

/**
 * "Ligado tempo demais": avisa uma vez por período ligado. Se a
 * pessoa desligar e ligar de novo, o relógio recomeça e pode avisar
 * outra vez. onSinceMillis = 0 significa "não sabemos desde quando"
 * (primeira leitura já ligado): aí o relógio começa na primeira
 * conferência, nunca inventa um passado.
 */
fun shouldAlertOnTooLong(
    isOn: Boolean?,
    onSinceMillis: Long,
    nowMillis: Long,
    limitMinutes: Int,
    lastAlertedOnSinceMillis: Long,
): Boolean {
    if (isOn != true || onSinceMillis <= 0L || limitMinutes <= 0) return false
    if (lastAlertedOnSinceMillis == onSinceMillis) return false
    return nowMillis - onSinceMillis >= limitMinutes * 60_000L
}

/** Novo "ligado desde" depois de uma leitura de estado. */
fun nextOnSinceMillis(
    previousIsOn: Boolean?,
    previousOnSinceMillis: Long,
    newIsOn: Boolean?,
    nowMillis: Long,
): Long = when {
    newIsOn != true -> 0L
    previousIsOn == true && previousOnSinceMillis > 0L -> previousOnSinceMillis
    else -> nowMillis
}

/** A cerca disparou: a regra manda ligar ou desligar? */
fun geofenceActionOn(kind: HomeRuleKind, turnOn: Boolean): Boolean? = when (kind) {
    HomeRuleKind.AO_CHEGAR, HomeRuleKind.AO_SAIR -> turnOn
    HomeRuleKind.TEMPO_LIGADO -> null
}

/** Máscara para mostrar credencial sem expor: só os 4 últimos do ID. */
fun maskAccessId(accessId: String): String {
    val trimmed = accessId.trim()
    if (trimmed.length <= 4) return "••••"
    return "••••" + trimmed.takeLast(4)
}

// ---------------------------------------------------------------------
// Simulação (rotulada na tela; nenhum aparelho real)
// ---------------------------------------------------------------------

fun simulatedTuyaDevices(): List<TuyaDevice> = listOf(
    TuyaDevice(
        id = "sim-luz-sala", name = "Luz da sala (exemplo)", category = "dj",
        online = true, switchCode = "switch_led", isOn = true, simulated = true,
    ),
    TuyaDevice(
        id = "sim-tomada-tv", name = "Tomada da TV (exemplo)", category = "cz",
        online = true, switchCode = "switch_1", isOn = false, simulated = true,
    ),
    TuyaDevice(
        id = "sim-interruptor-quarto", name = "Interruptor do quarto (exemplo)",
        category = "kg", online = false, switchCode = "switch_1",
        isOn = false, simulated = true,
    ),
    TuyaDevice(
        id = "sim-sensor-porta", name = "Sensor da porta (exemplo)",
        category = "mcs", online = true, switchCode = null,
        isOn = null, simulated = true,
    ),
)
