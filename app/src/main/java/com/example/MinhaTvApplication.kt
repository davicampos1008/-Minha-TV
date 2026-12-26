package com.example

import android.app.Application
import com.example.data.local.MinhaTvDatabase
import com.example.data.repository.TmdbRepository
import com.example.data.repository.TvRepository
import com.example.domain.BatchTester
import com.example.domain.LocalPlaylistServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient

class AppContainer(application: Application) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val httpClient: OkHttpClient by lazy { OkHttpClient.Builder().build() }
    val database: MinhaTvDatabase by lazy { MinhaTvDatabase.getInstance(application) }
    val dao by lazy { database.minhaTvDao() }
    val repository: TvRepository by lazy {
        TvRepository(
            context = application,
            database = database,
            dao = dao,
            httpClient = httpClient,
        )
    }
    val tmdbRepository: TmdbRepository by lazy {
        TmdbRepository(baseHttpClient = httpClient)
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
        )
    }
}

class MinhaTvApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
