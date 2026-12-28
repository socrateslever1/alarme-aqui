package com.socrateslever.alarmeaqui.home

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Cliente da API Tuya IoT Platform (nuvem). Fala direto do aparelho
 * com a Tuya usando as credenciais do próprio usuário; nada passa
 * por servidor nosso e nada é registrado em log.
 */

data class TuyaCredentials(
    val accessId: String,
    val accessSecret: String,
    val region: TuyaRegion,
)

data class TuyaHttpResponse(val statusCode: Int, val body: String)

/** Transporte trocável para testar o cliente com respostas simuladas. */
fun interface TuyaTransport {
    suspend fun request(
        method: String,
        url: String,
        headers: Map<String, String>,
        body: String?,
    ): TuyaHttpResponse
}

class HttpUrlConnectionTransport : TuyaTransport {
    override suspend fun request(
        method: String,
        url: String,
        headers: Map<String, String>,
        body: String?,
    ): TuyaHttpResponse = withContext(Dispatchers.IO) {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = method
            connection.connectTimeout = 15_000
            connection.readTimeout = 20_000
            headers.forEach { (key, value) -> connection.setRequestProperty(key, value) }
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            TuyaHttpResponse(code, text)
        } catch (e: IOException) {
            throw TuyaException(TuyaErrorKind.SEM_INTERNET)
        } finally {
            connection.disconnect()
        }
    }
}

class TuyaClient(
    private val credentials: TuyaCredentials,
    private val transport: TuyaTransport = HttpUrlConnectionTransport(),
    private val nowMillis: () -> Long = { System.currentTimeMillis() },
    private val nonce: () -> String = { UUID.randomUUID().toString() },
) {
    private var token: TuyaToken? = null
    private var tokenExpiresAtMillis: Long = 0L

    /** Autentica (GET /v1.0/token?grant_type=1). Lança TuyaException traduzida. */
    suspend fun authenticate(): TuyaToken {
        val path = "/v1.0/token?grant_type=1"
        val t = nowMillis()
        val n = nonce()
        val sign = TuyaSigner.signToken(
            clientId = credentials.accessId,
            secret = credentials.accessSecret,
            timestampMillis = t,
            nonce = n,
            method = "GET",
            body = "",
            pathWithQuery = path,
        )
        val response = transport.request(
            method = "GET",
            url = credentials.region.baseUrl + path,
            headers = baseHeaders(t, n, sign),
            body = null,
        )
        val parsed = parseTuyaToken(response.body)
        token = parsed
        // Margem de 5 min antes do vencimento real (2h).
        tokenExpiresAtMillis = t + (parsed.expiresInSeconds - 300).coerceAtLeast(60) * 1000
        return parsed
    }

    private suspend fun validToken(): TuyaToken {
        val current = token
        if (current != null && nowMillis() < tokenExpiresAtMillis) return current
        return authenticate()
    }

    private fun baseHeaders(t: Long, nonce: String, sign: String): Map<String, String> =
        mapOf(
            "client_id" to credentials.accessId,
            "sign" to sign,
            "sign_method" to "HMAC-SHA256",
            "t" to t.toString(),
            "nonce" to nonce,
            "lang" to "en",
        )

    private suspend fun businessRequest(
        method: String,
        pathWithQuery: String,
        body: String?,
        retryOnTokenError: Boolean = true,
    ): String {
        val accessToken = validToken().accessToken
        val t = nowMillis()
        val n = nonce()
        val sign = TuyaSigner.signBusiness(
            clientId = credentials.accessId,
            secret = credentials.accessSecret,
            accessToken = accessToken,
            timestampMillis = t,
            nonce = n,
            method = method,
            body = body.orEmpty(),
            pathWithQuery = pathWithQuery,
        )
        val headers = baseHeaders(t, n, sign) + ("access_token" to accessToken)
        val response = transport.request(
            method = method,
            url = credentials.region.baseUrl + pathWithQuery,
            headers = headers,
            body = body,
        )
        return try {
            // Valida success/código; quem chama relê o corpo já aprovado.
            parseTuyaCommandResult(response.body)
            response.body
        } catch (e: TuyaException) {
            val tokenProblem = e.code in setOf(1010, 1011, 1012)
            if (tokenProblem && retryOnTokenError) {
                token = null
                tokenExpiresAtMillis = 0L
                businessRequest(method, pathWithQuery, body, retryOnTokenError = false)
            } else {
                throw e
            }
        }
    }

    /**
     * Aparelhos do projeto, incluindo os da conta Smart Life/Tuya
     * Smart vinculada (GET /v2.0/cloud/thing/device, páginas de 20).
     */
    suspend fun listDevices(): List<TuyaDevice> {
        val all = mutableListOf<TuyaDevice>()
        var lastId: String? = null
        repeat(10) {
            val query = buildString {
                append("page_size=20")
                if (lastId != null) {
                    append("&last_id=")
                    append(URLEncoder.encode(lastId, "UTF-8"))
                }
            }
            val body = businessRequest("GET", "/v2.0/cloud/thing/device?$query", null)
            val page = parseTuyaDeviceList(body)
            if (page.isEmpty()) return all
            all += page
            lastId = page.last().id
            if (page.size < 20) return all
        }
        return all
    }

    /** Estado atual; devolve o aparelho com ligado/desligado atualizado. */
    suspend fun refreshDeviceState(device: TuyaDevice): TuyaDevice {
        val body = businessRequest(
            "GET",
            "/v1.0/iot-03/devices/${device.id}/status",
            null,
        )
        val status = parseTuyaStatus(body)
        val switchCode = pickSwitchCode(status.keys) ?: device.switchCode
        return device.copy(
            switchCode = switchCode,
            isOn = switchCode?.let { status[it] as? Boolean } ?: device.isOn,
        )
    }

    /** Liga/desliga (POST /v1.0/iot-03/devices/{id}/commands). */
    suspend fun setDeviceOn(device: TuyaDevice, on: Boolean) {
        val code = device.switchCode
            ?: throw TuyaException(TuyaErrorKind.COMANDO_NAO_SUPORTADO)
        if (!device.online) throw TuyaException(TuyaErrorKind.APARELHO_OFFLINE)
        val body = businessRequest(
            "POST",
            "/v1.0/iot-03/devices/${device.id}/commands",
            tuyaCommandBody(code, on),
        )
        parseTuyaCommandResult(body)
    }
}
