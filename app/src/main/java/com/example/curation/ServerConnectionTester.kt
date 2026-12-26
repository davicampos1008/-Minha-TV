package com.example.curation

import android.content.Context
import android.net.Uri
import com.example.data.model.ServerKind
import com.example.data.model.ServerTestResult
import com.example.domain.LinkSecurityAnalyzer
import com.example.data.model.SecurityLevel
import java.io.BufferedReader
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

/**
 * Validates connectivity and capabilities for all supported server kinds before saving:
 * M3U, Xtream (player_api.php), Stalker (portal handshake), Addon (manifest.json), and JSON array.
 */
class ServerConnectionTester(
    private val context: Context,
    baseHttpClient: OkHttpClient,
) {
    private val client =
        baseHttpClient.newBuilder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()

    suspend fun testConnection(
        kind: ServerKind,
        baseUrl: String,
        username: String = "",
        password: String = "",
        mac: String = "",
        headers: Map<String, String> = emptyMap(),
    ): ServerTestResult =
        withContext(Dispatchers.IO) {
            val cleanUrl = baseUrl.trim()
            if (cleanUrl.isBlank()) {
                return@withContext ServerTestResult(false, "Informe o endereço ou arquivo do servidor.")
            }

            if (kind == ServerKind.M3U && cleanUrl.startsWith("content://", ignoreCase = true)) {
                return@withContext testLocalM3uUri(cleanUrl)
            }

            val sec = LinkSecurityAnalyzer.analyzeUrl(cleanUrl)
            if (sec.level == SecurityLevel.DANGEROUS) {
                return@withContext ServerTestResult(false, "URL bloqueada por segurança", sec.summary)
            }

            runCatching {
                when (kind) {
                    ServerKind.M3U -> testM3uUrl(cleanUrl, headers)
                    ServerKind.XTREAM -> testXtream(cleanUrl, username.trim(), password.trim(), headers)
                    ServerKind.STALKER -> testStalker(cleanUrl, mac.trim(), headers)
                    ServerKind.ADDON -> testAddon(cleanUrl, headers)
                    ServerKind.JSON -> testJsonFeed(cleanUrl, headers)
                }
            }.getOrElse { err ->
                ServerTestResult(
                    success = false,
                    summary = "Falha ao conectar",
                    detail = err.localizedMessage ?: "Erro de rede ao testar servidor.",
                )
            }
        }

    private fun testLocalM3uUri(uriString: String): ServerTestResult {
        val uri = Uri.parse(uriString)
        val input = context.contentResolver.openInputStream(uri)
            ?: return ServerTestResult(false, "Não foi possível abrir o arquivo M3U selecionado.")
        input.use { stream ->
            val reader = BufferedReader(InputStreamReader(stream))
            var linesRead = 0
            var foundHeaderOrLink = false
            while (linesRead < 25) {
                val line = reader.readLine()?.trim() ?: break
                linesRead++
                if (line.startsWith("#EXTM3U", ignoreCase = true) ||
                    line.startsWith("#EXTINF", ignoreCase = true) ||
                    line.contains("://")
                ) {
                    foundHeaderOrLink = true
                    break
                }
            }
            return if (foundHeaderOrLink) {
                ServerTestResult(true, "Arquivo M3U local válido e legível")
            } else {
                ServerTestResult(false, "Arquivo não contém cabeçalho #EXTM3U nem URLs válidas.")
            }
        }
    }

    private fun testM3uUrl(url: String, headers: Map<String, String>): ServerTestResult {
        val req = buildRequest(url, headers).build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                return ServerTestResult(false, "Servidor respondeu HTTP ${resp.code}")
            }
            val body = resp.body ?: return ServerTestResult(false, "Resposta vazia do servidor.")
            val reader = BufferedReader(InputStreamReader(body.byteStream()))
            var checked = 0
            var valid = false
            while (checked < 30) {
                val line = reader.readLine()?.trim() ?: break
                checked++
                if (line.startsWith("#EXTM3U", ignoreCase = true) ||
                    line.startsWith("#EXTINF", ignoreCase = true) ||
                    line.contains("://")
                ) {
                    valid = true
                    break
                }
            }
            return if (valid) {
                ServerTestResult(true, "M3U acessível (HTTP ${resp.code})")
            } else {
                ServerTestResult(false, "Resposta HTTP ${resp.code}, mas não parece uma playlist M3U válida.")
            }
        }
    }

    private fun testXtream(
        hostUrl: String,
        username: String,
        password: String,
        headers: Map<String, String>,
    ): ServerTestResult {
        if (username.isBlank() || password.isBlank()) {
            return ServerTestResult(false, "Informe usuário e senha Xtream.")
        }
        val base = hostUrl.trimEnd('/')
        val apiUrl = "$base/player_api.php?username=${Uri.encode(username)}&password=${Uri.encode(password)}"
        val req = buildRequest(apiUrl, headers).build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                return ServerTestResult(false, "Xtream retornou HTTP ${resp.code}")
            }
            val raw = resp.body?.string().orEmpty()
            val json = JSONObject(raw)
            val userInfo = json.optJSONObject("user_info")
                ?: return ServerTestResult(false, "Resposta de player_api.php inválida.")
            val auth = userInfo.optInt("auth", 0)
            val status = userInfo.optString("status", "Unknown")
            if (auth != 1 && !status.equals("Active", ignoreCase = true)) {
                return ServerTestResult(false, "Autenticação recusada (status: $status)")
            }
            val expEpochSec = userInfo.optString("exp_date").toLongOrNull()
            val expText =
                if (expEpochSec == null || expEpochSec <= 0L) {
                    "Sem expiração"
                } else {
                    SimpleDateFormat("dd/MM/yyyy", Locale("pt", "BR")).format(Date(expEpochSec * 1000L))
                }
            val maxConns = userInfo.optString("max_connections").toIntOrNull()
            val activeConns = userInfo.optString("active_cons").toIntOrNull()
            val summary = "Conta $status • Expira: $expText • Conexões: ${activeConns ?: 0}/${maxConns ?: "?"}"
            return ServerTestResult(
                success = true,
                summary = summary,
                accountStatus = status,
                expiresAtText = expText,
                maxConnections = maxConns,
                activeConnections = activeConns,
            )
        }
    }

    private fun testStalker(
        portalUrl: String,
        mac: String,
        headers: Map<String, String>,
    ): ServerTestResult {
        if (mac.isBlank()) {
            return ServerTestResult(false, "Informe o endereço MAC do portal Stalker.")
        }
        val cleanPortal = normalizeStalkerPortalEndpoint(portalUrl)
        val handshakeUrl = "$cleanPortal?type=stb&action=handshake&token=&JsHttpRequest=1-xml"
        val mergedHeaders = LinkedHashMap<String, String>(headers)
        val existingCookie = mergedHeaders.entries.firstOrNull { it.key.equals("Cookie", ignoreCase = true) }?.value.orEmpty()
        val macCookie = "mac=${mac.trim()}; stb_lang=en; timezone=UTC"
        mergedHeaders["Cookie"] = if (existingCookie.isBlank()) macCookie else "$macCookie; $existingCookie"

        val req = buildRequest(handshakeUrl, mergedHeaders).build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                return ServerTestResult(false, "Portal Stalker retornou HTTP ${resp.code}")
            }
            val body = resp.body?.string().orEmpty()
            val js = JSONObject(body).optJSONObject("js")
            val token = js?.optString("token").orEmpty()
            return if (token.isNotBlank()) {
                ServerTestResult(true, "Handshake Stalker aprovado (token ativo)")
            } else {
                ServerTestResult(false, "Portal não retornou token de sessão no handshake.")
            }
        }
    }

    private fun testAddon(manifestUrlInput: String, headers: Map<String, String>): ServerTestResult {
        val manifestUrl =
            if (manifestUrlInput.endsWith("manifest.json", ignoreCase = true)) {
                manifestUrlInput
            } else {
                manifestUrlInput.trimEnd('/') + "/manifest.json"
            }
        val req = buildRequest(manifestUrl, headers).build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                return ServerTestResult(false, "Addon retornou HTTP ${resp.code}")
            }
            val json = JSONObject(resp.body?.string().orEmpty())
            val name = json.optString("name", "Addon")
            val resources = json.optJSONArray("resources") ?: JSONArray()
            val resourceNames = HashSet<String>()
            for (i in 0 until resources.length()) {
                val item = resources.opt(i)
                when (item) {
                    is String -> resourceNames += item.lowercase()
                    is JSONObject -> resourceNames += item.optString("name").lowercase()
                }
            }
            val hasCatalog = "catalog" in resourceNames
            val hasStream = "stream" in resourceNames
            if (!hasCatalog || !hasStream) {
                return ServerTestResult(
                    false,
                    "Manifesto '$name' precisa declarar os resources 'catalog' e 'stream'.",
                )
            }
            val catalogs = json.optJSONArray("catalogs")?.length() ?: 0
            return ServerTestResult(
                success = true,
                summary = "Addon '$name' válido ($catalogs catálogos)",
                catalogCount = catalogs,
            )
        }
    }

    private fun testJsonFeed(jsonUrl: String, headers: Map<String, String>): ServerTestResult {
        val req = buildRequest(jsonUrl, headers).build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                return ServerTestResult(false, "Feed JSON retornou HTTP ${resp.code}")
            }
            val arr = JSONArray(resp.body?.string().orEmpty())
            val first = arr.optJSONObject(0)
            return if (arr.length() > 0 && first != null && first.optString("url").isNotBlank()) {
                ServerTestResult(true, "JSON válido (${arr.length()} entradas)", catalogCount = arr.length())
            } else {
                ServerTestResult(false, "JSON deve ser um array de objetos com {title, year, url, poster}.")
            }
        }
    }

    private fun buildRequest(url: String, headers: Map<String, String>): Request.Builder {
        val b = Request.Builder().url(url).get()
        var hasUa = false
        headers.forEach { (k, v) ->
            if (k.equals("User-Agent", ignoreCase = true)) hasUa = true
            if (k.isNotBlank() && v.isNotBlank()) b.header(k, v)
        }
        if (!hasUa) {
            b.header("User-Agent", "MinhaTV/1.0 (Android)")
        }
        return b
    }

    companion object {
        fun normalizeStalkerPortalEndpoint(raw: String): String {
            val trimmed = raw.trim().trimEnd('/')
            return when {
                trimmed.endsWith("portal.php", ignoreCase = true) ||
                    trimmed.endsWith("load.php", ignoreCase = true) -> trimmed
                else -> "$trimmed/portal.php"
            }
        }
    }
}
