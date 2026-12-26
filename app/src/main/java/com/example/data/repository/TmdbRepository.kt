package com.example.data.repository

import com.example.BuildConfig
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

enum class TmdbMediaType(val label: String) {
    MOVIE("Filme"),
    TV("Série"),
}

data class TmdbItem(
    val id: Int,
    val title: String,
    val overview: String,
    val posterUrl: String?,
    val backdropUrl: String?,
    val releaseDate: String,
    val voteAverage: Double,
    val mediaType: TmdbMediaType,
)

data class WatchProviderInfo(
    val name: String,
    val logoUrl: String?,
    val category: String,
)

data class WatchProvidersResult(
    val link: String?,
    val providers: List<WatchProviderInfo>,
)

class TmdbRepository(
    baseHttpClient: OkHttpClient,
) {
    private val client =
        baseHttpClient.newBuilder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()

    fun isConfigured(): Boolean {
        val key = BuildConfig.TMDB_API_KEY.trim()
        return key.isNotEmpty() && key != "MY_TMDB_API_KEY"
    }

    suspend fun getTrendingMovies(): Result<List<TmdbItem>> =
        fetchList(
            endpoint = "https://api.themoviedb.org/3/trending/movie/week?language=pt-BR",
            forcedType = TmdbMediaType.MOVIE,
        )

    suspend fun getPopularSeries(): Result<List<TmdbItem>> =
        fetchList(
            endpoint = "https://api.themoviedb.org/3/tv/popular?language=pt-BR",
            forcedType = TmdbMediaType.TV,
        )

    suspend fun searchMulti(query: String): Result<List<TmdbItem>> {
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        return fetchList(
            endpoint = "https://api.themoviedb.org/3/search/multi?language=pt-BR&include_adult=false&query=$encoded",
            forcedType = null,
        )
    }

    suspend fun getWatchProvidersBrazil(
        id: Int,
        mediaType: TmdbMediaType,
    ): Result<WatchProvidersResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val typePath = if (mediaType == TmdbMediaType.MOVIE) "movie" else "tv"
                val url = "https://api.themoviedb.org/3/$typePath/$id/watch/providers"
                val json = executeTmdbGet(url)
                val br = json.optJSONObject("results")?.optJSONObject("BR")
                if (br == null) {
                    return@runCatching WatchProvidersResult(link = null, providers = emptyList())
                }
                val list = mutableListOf<WatchProviderInfo>()
                fun parseGroup(key: String, label: String) {
                    val arr = br.optJSONArray(key) ?: return
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        val name = obj.optString("provider_name")
                        val logo = obj.optString("logo_path").takeIf { it.isNotBlank() && it != "null" }
                        if (name.isNotBlank()) {
                            list +=
                                WatchProviderInfo(
                                    name = name,
                                    logoUrl = logo?.let { "https://image.tmdb.org/t/p/w154$it" },
                                    category = label,
                                )
                        }
                    }
                }
                parseGroup("flatrate", "Assinatura")
                parseGroup("free", "Grátis")
                parseGroup("ads", "Com anúncios")
                parseGroup("rent", "Aluguel")
                parseGroup("buy", "Compra")
                WatchProvidersResult(
                    link = br.optString("link").takeIf { it.isNotBlank() },
                    providers = list,
                )
            }
        }

    private suspend fun fetchList(
        endpoint: String,
        forcedType: TmdbMediaType?,
    ): Result<List<TmdbItem>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val json = executeTmdbGet(endpoint)
                val results = json.optJSONArray("results") ?: return@runCatching emptyList()
                val items = mutableListOf<TmdbItem>()
                for (i in 0 until results.length()) {
                    val obj = results.getJSONObject(i)
                    val rawMediaType = obj.optString("media_type")
                    val type =
                        forcedType
                            ?: when (rawMediaType) {
                                "movie" -> TmdbMediaType.MOVIE
                                "tv" -> TmdbMediaType.TV
                                else -> continue // skip person results in multi search
                            }
                    val title =
                        if (type == TmdbMediaType.MOVIE) {
                            obj.optString("title").ifBlank { obj.optString("original_title") }
                        } else {
                            obj.optString("name").ifBlank { obj.optString("original_name") }
                        }
                    if (title.isBlank()) continue
                    val posterPath = obj.optString("poster_path").takeIf { it.isNotBlank() && it != "null" }
                    val backdropPath = obj.optString("backdrop_path").takeIf { it.isNotBlank() && it != "null" }
                    val date =
                        if (type == TmdbMediaType.MOVIE) obj.optString("release_date")
                        else obj.optString("first_air_date")
                    items +=
                        TmdbItem(
                            id = obj.getInt("id"),
                            title = title,
                            overview = obj.optString("overview").ifBlank { "Sinopse em português não disponível." },
                            posterUrl = posterPath?.let { "https://image.tmdb.org/t/p/w500$it" },
                            backdropUrl = backdropPath?.let { "https://image.tmdb.org/t/p/w780$it" },
                            releaseDate = date,
                            voteAverage = obj.optDouble("vote_average", 0.0),
                            mediaType = type,
                        )
                }
                items
            }
        }

    private fun executeTmdbGet(baseUrl: String): JSONObject {
        if (!isConfigured()) {
            error("Chave TMDB_API_KEY não configurada no painel Secrets do AI Studio.")
        }
        val key = BuildConfig.TMDB_API_KEY.trim()
        val requestBuilder = Request.Builder().header("Accept", "application/json")
        // Supports both TMDB v3 API Key and v4 Read Access Token (JWT)
        val finalUrl =
            if (key.startsWith("eyJ")) {
                requestBuilder.header("Authorization", "Bearer $key")
                baseUrl
            } else {
                val sep = if (baseUrl.contains('?')) '&' else '?'
                "$baseUrl${sep}api_key=$key"
            }
        val request = requestBuilder.url(finalUrl).get().build()
        client.newCall(request).execute().use { response ->
            val bodyStr = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val apiMsg = runCatching { JSONObject(bodyStr).optString("status_message") }.getOrNull()
                error(apiMsg?.takeIf { it.isNotBlank() } ?: "Erro HTTP ${response.code} ao consultar TMDB.")
            }
            return JSONObject(bodyStr)
        }
    }
}
