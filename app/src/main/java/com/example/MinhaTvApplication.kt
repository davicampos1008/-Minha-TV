package com.example

import android.app.Application
import com.example.curation.CurationExporter
import com.example.curation.CurationJobManager
import com.example.curation.OpenSubtitlesClient
import com.example.curation.PlaybackFailoverController
import com.example.curation.ServerConnectionTester
import com.example.curation.ServerIngestionEngine
import com.example.curation.StreamVerifier
import com.example.data.local.MinhaTvDatabase
import com.example.data.repository.CurationRepository
import com.example.data.repository.TmdbRepository
import com.example.data.repository.TvRepository
import com.example.domain.AppUpdateManager
import com.example.domain.BatchTester
import com.example.domain.LocalPlaylistServer
import com.example.domain.NearbyTvDiscoveryManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient

class AppContainer(application: Application) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val httpClient: OkHttpClient by lazy { OkHttpClient.Builder().build() }
    val database: MinhaTvDatabase by lazy { MinhaTvDatabase.getInstance(application) }
    val dao by lazy { database.minhaTvDao() }
    val curationDao by lazy { database.curationDao() }
    val profileDao by lazy { database.profileDao() }

    val repository: TvRepository by lazy {
        TvRepository(
            context = application,
            database = database,
            dao = dao,
            httpClient = httpClient,
        )
    }
    val profileRepository: com.example.data.repository.ProfileRepository by lazy {
        com.example.data.repository.ProfileRepository(
            context = application,
            dao = profileDao,
        )
    }
    val tmdbRepository: TmdbRepository by lazy {
        TmdbRepository(baseHttpClient = httpClient)
    }
    val curationRepository: CurationRepository by lazy {
        CurationRepository(
            context = application,
            dao = curationDao,
        )
    }
    val presetCatalogManager: com.example.curation.PresetCatalogManager by lazy {
        com.example.curation.PresetCatalogManager(
            context = application,
            dao = curationDao,
        )
    }
    val debridManager: com.example.curation.DebridManager by lazy {
        com.example.curation.DebridManager(
            baseHttpClient = httpClient,
            dao = curationDao,
            repository = curationRepository,
        )
    }
    val serverConnectionTester: ServerConnectionTester by lazy {
        ServerConnectionTester(
            context = application,
            baseHttpClient = httpClient,
        )
    }
    val serverIngestionEngine: ServerIngestionEngine by lazy {
        ServerIngestionEngine(
            context = application,
            baseHttpClient = httpClient,
            repository = curationRepository,
            tmdbRepository = tmdbRepository,
            onDebridAuthFailure = { serverId, code, detail ->
                debridManager.handleDebridAuthFailure(serverId, code, detail)
            },
        )
    }
    val streamVerifier: StreamVerifier by lazy {
        StreamVerifier(
            baseHttpClient = httpClient,
            repository = curationRepository,
            onDebridAuthFailure = { serverId, code, detail ->
                debridManager.handleDebridAuthFailure(serverId, code, detail)
            },
        )
    }
    val curationJobManager: CurationJobManager by lazy {
        CurationJobManager(
            repository = curationRepository,
            ingestionEngine = serverIngestionEngine,
            streamVerifier = streamVerifier,
            scope = appScope,
        )
    }
    val curationExporter: CurationExporter by lazy {
        CurationExporter(repository = curationRepository)
    }
    val playbackFailoverController: PlaybackFailoverController by lazy {
        PlaybackFailoverController(repository = curationRepository)
    }
    val openSubtitlesClient: OpenSubtitlesClient by lazy {
        OpenSubtitlesClient(
            context = application,
            baseHttpClient = httpClient,
        )
    }
    val batchTester: BatchTester by lazy {
        BatchTester(
            dao = dao,
            baseHttpClient = httpClient,
            scope = appScope,
        )
    }
    val localPlaylistServer: LocalPlaylistServer by lazy {
        LocalPlaylistServer(
            dao = dao,
            scope = appScope,
            curationDao = curationDao,
            curationRepository = curationRepository,
            curationExporter = curationExporter,
            baseHttpClient = httpClient,
        )
    }
    val appUpdateManager: AppUpdateManager by lazy {
        AppUpdateManager(
            context = application,
            baseHttpClient = httpClient,
        )
    }
    val nearbyTvDiscoveryManager: NearbyTvDiscoveryManager by lazy {
        NearbyTvDiscoveryManager(
            context = application,
            baseHttpClient = httpClient,
            scope = appScope,
        )
    }
    val cloudSyncRepository: com.example.data.cloud.CloudSyncRepository by lazy {
        com.example.data.cloud.CloudSyncRepository(context = application)
    }
    val catalogSnapshotCache: com.example.domain.CatalogSnapshotCache by lazy {
        com.example.domain.CatalogSnapshotCache(context = application)
    }
}

class MinhaTvApplication : Application(), coil.ImageLoaderFactory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }

    override fun newImageLoader(): coil.ImageLoader {
        val imageClient =
            OkHttpClient.Builder()
                .connectTimeout(8, java.util.concurrent.TimeUnit.SECONDS)
                .readTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .addInterceptor { chain ->
                    val req =
                        chain.request()
                            .newBuilder()
                            .header(
                                "User-Agent",
                                "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36",
                            )
                            .header("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
                            .build()
                    chain.proceed(req)
                }
                .build()
        return coil.ImageLoader.Builder(this)
            .okHttpClient(imageClient)
            .memoryCache {
                coil.memory.MemoryCache.Builder(this)
                    .maxSizePercent(0.22)
                    .build()
            }
            .diskCache {
                coil.disk.DiskCache.Builder()
                    .directory(cacheDir.resolve("coil_poster_cache"))
                    .maxSizeBytes(64L * 1024L * 1024L)
                    .build()
            }
            .allowRgb565(true)
            .crossfade(160)
            .respectCacheHeaders(false)
            .build()
    }
}
