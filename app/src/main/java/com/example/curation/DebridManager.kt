package com.example.curation

import com.example.data.local.CurationDao
import com.example.data.local.DebridConfigEntity
import com.example.data.local.ServerEntity
import com.example.data.model.DebridProvider
import com.example.data.model.DebridValidationResult
import com.example.data.model.ServerKind
import com.example.data.model.ServerOrigin
import com.example.data.repository.CurationRepository
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/**
 * Handles Debrid provider API key validation (Real-Debrid, AllDebrid, Premiumize, Debrid-Link,
 * EasyDebrid, Offcloud, Put.io), runtime URL construction, atomic key rotation across all derived
 * addon servers, expiration warnings, and 401/403 revocation handling.
 */
class DebridManager(
    baseHttpClient: OkHttpClient,
    private val dao: CurationDao,
    private val repository: CurationRepository,
) {
    private val client =
        baseHttpClient.newBuilder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .build()

    suspend fun validateApiKey(
        provider: DebridProvider,
        apiKeyRaw: String,
        endpointOverride: String? = null,
    ): DebridValidationResult =
        withContext(Dispatchers.IO) {
            val apiKey = apiKeyRaw.trim()
            if (apiKey.length < 6) {
                return@withContext DebridValidationResult(
                    isValid = false,
                    message = "Informe uma chave de API válida.",
                )
            }

            runCatching {
                val baseEndpoint = endpointOverride ?: provider.profileUrl
                val url =
                    when (provider) {
                        DebridProvider.PREMIUMIZE ->
                            appendQueryParam(baseEndpoint, "apikey", apiKey)
                        DebridProvider.OFFCLOUD ->
                            appendQueryParam(baseEndpoint, "key", apiKey)
                        else -> baseEndpoint
                    }
                val reqBuilder =
                    Request.Builder()
                        .url(url)
                        .header("User-Agent", "MinhaTV/1.0")
                        .header("Accept", "application/json")
                if (provider != DebridProvider.PREMIUMIZE && provider != DebridProvider.OFFCLOUD) {
                    reqBuilder.header("Authorization", "Bearer $apiKey")
                }

                client.newCall(reqBuilder.get().build()).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (resp.code == 401 || resp.code == 403) {
                        return@runCatching DebridValidationResult(
                            isValid = false,
                            message = "Chave recusada por ${provider.label} (HTTP ${resp.code}).",
                        )
                    }
                    if (!resp.isSuccessful) {
                        return@runCatching DebridValidationResult(
                            isValid = false,
                            message = "Erro ao validar no ${provider.label}: HTTP ${resp.code}",
                        )
                    }
                    parseProfileResponse(provider, JSONObject(body))
                }
            }.getOrElse { err ->
                DebridValidationResult(
                    isValid = false,
                    message = err.localizedMessage ?: "Falha de rede ao validar no ${provider.label}.",
                )
            }
        }

    fun parseProfileResponse(provider: DebridProvider, json: JSONObject): DebridValidationResult {
        val now = System.currentTimeMillis()
        var username = ""
        var planName = "Ativo"
        var expiresAtMs: Long? = null
        var isPremiumOrValid = true

        when (provider) {
            DebridProvider.REAL_DEBRID -> {
                username = json.optString("username", "")
                val type = json.optString("type", "free")
                planName = type.replaceFirstChar { it.uppercase() }
                isPremiumOrValid = type.equals("premium", ignoreCase = true) || json.optLong("premium", 0L) > 0L
                val expIso = json.optString("expiration", "")
                expiresAtMs = parseIsoTimestampMs(expIso)
                    ?: json.optLong("premium", 0L).takeIf { it > 0L }?.let { now + it * 1000L }
            }
            DebridProvider.ALL_DEBRID -> {
                val status = json.optString("status", "")
                if (!status.equals("success", ignoreCase = true)) {
                    val errMsg = json.optJSONObject("error")?.optString("message").orEmpty()
                    return DebridValidationResult(isValid = false, message = errMsg.ifBlank { "Chave AllDebrid inválida." })
                }
                val user = json.optJSONObject("data")?.optJSONObject("user") ?: JSONObject()
                username = user.optString("username", "")
                val isPrem = user.optBoolean("isPremium", false)
                planName = if (isPrem) "Premium" else if (user.optBoolean("isTrial", false)) "Trial" else "Free"
                isPremiumOrValid = isPrem || user.optBoolean("isSubscribed", false)
                val untilSec = user.optLong("premiumUntil", 0L)
                if (untilSec > 0L) expiresAtMs = untilSec * 1000L
            }
            DebridProvider.PREMIUMIZE -> {
                val status = json.optString("status", "")
                if (!status.equals("success", ignoreCase = true)) {
                    return DebridValidationResult(
                        isValid = false,
                        message = json.optString("message", "Chave Premiumize inválida."),
                    )
                }
                username = json.optString("customer_id", "")
                val untilSec = json.optLong("premium_until", 0L)
                isPremiumOrValid = untilSec > now / 1000L
                planName = if (isPremiumOrValid) "Premium" else "Expirado"
                if (untilSec > 0L) expiresAtMs = untilSec * 1000L
            }
            DebridProvider.DEBRID_LINK -> {
                val success = json.optBoolean("success", false)
                if (!success) return DebridValidationResult(isValid = false, message = "Chave Debrid-Link inválida.")
                val value = json.optJSONObject("value") ?: JSONObject()
                username = value.optString("username", "")
                val type = value.optInt("accountType", 0)
                planName = if (type >= 1) "Premium" else "Free"
                isPremiumOrValid = type >= 1
                val leftSec = value.optLong("premiumLeft", 0L)
                if (leftSec > 0L) expiresAtMs = now + leftSec * 1000L
            }
            DebridProvider.EASY_DEBRID, DebridProvider.OFFCLOUD, DebridProvider.PUT_IO -> {
                val infoObj = json.optJSONObject("info") ?: json
                username = infoObj.optString("username", infoObj.optString("email", ""))
                val untilSec = infoObj.optLong("paid_until", infoObj.optLong("expiration", 0L))
                if (untilSec > 0L) expiresAtMs = untilSec * 1000L
                planName = infoObj.optString("plan", "Premium")
                isPremiumOrValid = expiresAtMs == null || expiresAtMs > now
            }
        }

        val expired = (expiresAtMs != null && expiresAtMs <= now) || !isPremiumOrValid
        val daysLeft =
            expiresAtMs?.let {
                ((it - now) / TimeUnit.DAYS.toMillis(1)).toInt()
            }
        val expiringSoon = !expired && daysLeft != null && daysLeft <= 7
        val formattedExp =
            expiresAtMs?.let {
                SimpleDateFormat("dd/MM/yyyy", Locale("pt", "BR")).format(Date(it))
            } ?: "Ativa"

        val msg =
            when {
                expired -> "Conta $planName expirada ou gratuita (expirou em $formattedExp). Renovação necessária."
                expiringSoon -> "Atenção: plano $planName expira em $daysLeft dia(s) ($formattedExp)!"
                else -> "Validado: $planName • Expira: $formattedExp"
            }

        return DebridValidationResult(
            isValid = !expired,
            isExpired = expired,
            isExpiringSoon = expiringSoon,
            username = username,
            planName = planName,
            expiresAtMs = expiresAtMs,
            expiresAtFormatted = formattedExp,
            daysRemaining = daysLeft,
            message = msg,
        )
    }

    suspend fun saveValidatedDebridAddon(
        existingConfigId: Long? = null,
        existingServerId: Long? = null,
        serverLabel: String,
        addonTemplateUrl: String,
        provider: DebridProvider,
        apiKey: String,
        qualityFilters: List<String>,
        languageFilters: List<String>,
        validation: DebridValidationResult,
    ): Result<Pair<Long, Long>> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(validation.isValid && !validation.isExpired) {
                    "Valide uma chave debrid ativa e não expirada antes de salvar."
                }
                val cleanTemplate = normalizeAddonTemplate(addonTemplateUrl)
                val assembledUrl =
                    buildAddonUrl(
                        templateUrl = cleanTemplate,
                        provider = provider,
                        apiKey = apiKey.trim(),
                        qualityFilters = qualityFilters,
                        languageFilters = languageFilters,
                    )
                val encryptedKey = repository.credentialStore.encrypt(apiKey.trim())
                val qRaw = qualityFilters.joinToString(",")
                val lRaw = languageFilters.joinToString(",")

                val configId =
                    if (existingConfigId != null && existingConfigId > 0L) {
                        val prev = dao.getDebridConfigById(existingConfigId)
                        dao.updateDebridConfig(
                            (prev ?: DebridConfigEntity(provider = provider, apiKeyEnc = encryptedKey)).copy(
                                id = existingConfigId,
                                provider = provider,
                                apiKeyEnc = encryptedKey,
                                qualityFilters = qRaw,
                                languageFilters = lRaw,
                                username = validation.username,
                                planName = validation.planName,
                                expiresAtMs = validation.expiresAtMs,
                                lastStatus = if (validation.isExpiringSoon) "EXPIRING_SOON" else "VALID",
                                lastValidatedAt = System.currentTimeMillis(),
                            )
                        )
                        existingConfigId
                    } else {
                        dao.insertDebridConfig(
                            DebridConfigEntity(
                                provider = provider,
                                apiKeyEnc = encryptedKey,
                                qualityFilters = qRaw,
                                languageFilters = lRaw,
                                username = validation.username,
                                planName = validation.planName,
                                expiresAtMs = validation.expiresAtMs,
                                lastStatus = if (validation.isExpiringSoon) "EXPIRING_SOON" else "VALID",
                            )
                        )
                    }

                val summary = "${provider.label} (${validation.planName}) • Expira: ${validation.expiresAtFormatted}"
                val serverId =
                    if (existingServerId != null && existingServerId > 0L) {
                        val prevSrv = dao.getServerById(existingServerId)
                        dao.updateServer(
                            (prevSrv ?: ServerEntity(label = serverLabel, kind = ServerKind.ADDON, baseUrl = assembledUrl)).copy(
                                id = existingServerId,
                                label = serverLabel.trim(),
                                kind = ServerKind.ADDON,
                                baseUrl = assembledUrl,
                                baseUrlTemplate = cleanTemplate,
                                enabled = true,
                                origin = ServerOrigin.DEBRID_ADDON,
                                needsDebrid = true,
                                userAdopted = true,
                                debridConfigId = configId,
                                lastCheckSummary = summary,
                                lastCheckAt = System.currentTimeMillis(),
                            )
                        )
                        existingServerId
                    } else {
                        dao.insertServer(
                            ServerEntity(
                                label = serverLabel.trim(),
                                kind = ServerKind.ADDON,
                                baseUrl = assembledUrl,
                                baseUrlTemplate = cleanTemplate,
                                enabled = true,
                                origin = ServerOrigin.DEBRID_ADDON,
                                needsDebrid = true,
                                userAdopted = true,
                                debridConfigId = configId,
                                lastCheckSummary = summary,
                                lastCheckAt = System.currentTimeMillis(),
                            )
                        )
                    }
                configId to serverId
            }
        }

    /**
     * Rotates the Debrid API key for a DebridConfigEntity after validating it,
     * and atomically reconstructs ALL derived addon server URLs sharing that config.
     */
    suspend fun rotateDebridKey(
        debridConfigId: Long,
        newApiKey: String,
        endpointOverride: String? = null,
    ): Result<Int> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cfg = dao.getDebridConfigById(debridConfigId)
                    ?: error("Configuração Debrid #$debridConfigId não encontrada.")
                val validation = validateApiKey(cfg.provider, newApiKey, endpointOverride)
                require(validation.isValid && !validation.isExpired) {
                    validation.message
                }
                val encNewKey = repository.credentialStore.encrypt(newApiKey.trim())
                dao.updateDebridConfig(
                    cfg.copy(
                        apiKeyEnc = encNewKey,
                        username = validation.username,
                        planName = validation.planName,
                        expiresAtMs = validation.expiresAtMs,
                        lastStatus = if (validation.isExpiringSoon) "EXPIRING_SOON" else "VALID",
                        lastValidatedAt = System.currentTimeMillis(),
                    )
                )
                val qList = cfg.qualityFilters.split(',').filter { it.isNotBlank() }
                val lList = cfg.languageFilters.split(',').filter { it.isNotBlank() }
                val derivedServers = dao.getServersByDebridConfigId(debridConfigId)
                derivedServers.forEach { srv ->
                    val template = srv.baseUrlTemplate.ifBlank { stripConfigFromManifestUrl(srv.baseUrl) }
                    val rebuilt = buildAddonUrl(template, cfg.provider, newApiKey.trim(), qList, lList)
                    dao.updateServerBaseUrl(srv.id, rebuilt)
                }
                repository.appendServerLog(
                    serverId = derivedServers.firstOrNull()?.id,
                    level = "INFO",
                    message = "Chave ${cfg.provider.label} rotacionada",
                    detail = "${derivedServers.size} addon(s) derivados remontados automaticamente.",
                )
                derivedServers.size
            }
        }

    /**
     * When a Debrid-backed addon fails with 401/403 (revoked/expired key),
     * marks all streams from that server as DEAD and logs/notifies without deleting the server.
     */
    suspend fun handleDebridAuthFailure(
        serverId: Long,
        httpCode: Int,
        detail: String = "",
    ): Int =
        withContext(Dispatchers.IO) {
            val srv = dao.getServerById(serverId) ?: return@withContext 0
            val count = dao.markAllStreamsDeadForServer(
                serverId = serverId,
                note = "Debrid falhou (HTTP $httpCode) - chave revogada ou expirada",
            )
            srv.debridConfigId?.let { cfgId ->
                dao.updateDebridConfigStatus(cfgId, "REVOKED ($httpCode)")
            }
            dao.updateServer(
                srv.copy(
                    lastCheckSummary = "Falha Debrid HTTP $httpCode ($count streams marcados DEAD)",
                    lastCheckAt = System.currentTimeMillis(),
                )
            )
            repository.appendServerLog(
                serverId = serverId,
                level = "ERROR",
                message = "Chave Debrid recusada (HTTP $httpCode): $count streams marcados DEAD",
                detail = detail,
            )
            count
        }

    private fun parseIsoTimestampMs(raw: String): Long? {
        if (raw.isBlank()) return null
        val patterns =
            listOf(
                "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
                "yyyy-MM-dd'T'HH:mm:ss'Z'",
                "yyyy-MM-dd HH:mm:ss",
            )
        for (p in patterns) {
            val parsed = runCatching { SimpleDateFormat(p, Locale.US).parse(raw)?.time }.getOrNull()
            if (parsed != null) return parsed
        }
        return null
    }

    private fun appendQueryParam(base: String, key: String, value: String): String {
        val sep = if ('?' in base) "&" else "?"
        return "$base$sep$key=${URLEncoder.encode(value, "UTF-8")}"
    }

    companion object {
        fun normalizeAddonTemplate(rawUrl: String): String {
            val trimmed = rawUrl.trim()
            return if (trimmed.endsWith("/manifest.json", ignoreCase = true)) {
                trimmed
            } else {
                "${trimmed.trimEnd('/')}/manifest.json"
            }
        }

        fun stripConfigFromManifestUrl(assembledUrl: String): String {
            val clean = assembledUrl.trim()
            val idx = clean.indexOf("://")
            val schemeEnd = if (idx >= 0) idx + 3 else 0
            val hostSlash = clean.indexOf('/', schemeEnd)
            if (hostSlash < 0) return clean
            val origin = clean.substring(0, hostSlash)
            return "$origin/manifest.json"
        }

        fun buildAddonUrl(
            templateUrl: String,
            provider: DebridProvider,
            apiKey: String,
            qualityFilters: List<String>,
            languageFilters: List<String>,
        ): String {
            val cleanBase = templateUrl.trim().removeSuffix("/manifest.json").trimEnd('/')
            val segments =
                buildList {
                    if (qualityFilters.isNotEmpty()) {
                        add("qualityfilter=${qualityFilters.joinToString(",")}")
                    }
                    if (languageFilters.isNotEmpty()) {
                        add("language=${languageFilters.joinToString(",")}")
                    }
                    add("${provider.wire}=${apiKey.trim()}")
                }.joinToString("|")
            return "$cleanBase/$segments/manifest.json"
        }
    }
}
