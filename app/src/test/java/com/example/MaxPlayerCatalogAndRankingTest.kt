package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.ChannelEntity
import com.example.data.local.MinhaTvDatabase
import com.example.data.local.PlaylistSourceEntity
import com.example.data.local.TriageStreamRow
import com.example.data.local.VodItemEntity
import com.example.data.local.VodSourceEntity
import com.example.data.model.ChannelStatus
import com.example.data.model.ContentKind
import com.example.data.model.SecurityLevel
import com.example.data.model.ServerKind
import com.example.data.model.StreamDecision
import com.example.data.model.StreamStatus
import com.example.data.repository.TvRepository
import com.example.domain.EnrichedVodMetadata
import com.example.domain.ServerRankingEngine
import com.example.domain.VodLinkKind
import com.example.domain.VodMediaType
import com.example.domain.VodMetadataEnricher
import com.example.domain.WatchMediaCategory
import com.example.domain.WatchMediaItem
import com.example.domain.WatchServerOption
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MaxPlayerCatalogAndRankingTest {

    private lateinit var db: MinhaTvDatabase
    private lateinit var repo: TvRepository

    @Before
    fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, MinhaTvDatabase::class.java).allowMainThreadQueries().build()
        repo = TvRepository(ctx, db, db.minhaTvDao(), OkHttpClient())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `VodMetadataEnricher cleans release tags and parses Cinemeta metadata with PT-BR genres`() {
        assertEquals(
            "Interstellar",
            VodMetadataEnricher.cleanSearchTitle("[PT-BR] Interstellar.2014.2160p.4K.BluRay.x265.DUAL (Dublado)"),
        )
        assertEquals(
            "The Last of Us",
            VodMetadataEnricher.cleanSearchTitle("The.Last.of.Us.S02E01.1080p.WEB-DL.H264"),
        )

        val metaJson =
            """
            {
              "meta": {
                "imdb_id": "tt0816692",
                "name": "Interstellar",
                "releaseInfo": "2014",
                "poster": "https://images.metahub.space/poster/medium/tt0816692/img",
                "background": "https://images.metahub.space/background/medium/tt0816692/img",
                "description": "A team of explorers travel through a wormhole in space.",
                "imdbRating": "8.7",
                "genres": ["Sci-Fi", "Adventure", "Drama"]
              }
            }
            """.trimIndent()

        val parsed = VodMetadataEnricher.parseCinemetaMetaJson(metaJson, isSeries = false)
        assertNotNull(parsed)
        assertEquals("tt0816692", parsed!!.imdbId)
        assertEquals("Interstellar", parsed.title)
        assertEquals("2014", parsed.year)
        assertEquals("8.7", parsed.rating)
        assertEquals("https://images.metahub.space/poster/medium/tt0816692/img", parsed.posterUrl)
        assertEquals("https://images.metahub.space/background/medium/tt0816692/img", parsed.backdropUrl)
        assertTrue(parsed.synopsis.contains("wormhole"))
        assertEquals(listOf("Ficção Científica", "Aventura", "Drama"), parsed.genres)
        assertEquals("Ficção Científica", parsed.primaryCategory)

        val searchJson =
            """
            {
              "metas": [
                {
                  "id": "tt0000001",
                  "name": "Interstellar Documentary",
                  "releaseInfo": "2010",
                  "poster": ""
                },
                {
                  "id": "tt0816692",
                  "name": "Interstellar",
                  "releaseInfo": "2014",
                  "poster": "https://images.metahub.space/poster/medium/tt0816692/img",
                  "description": "Space odyssey"
                }
              ]
            }
            """.trimIndent()

        val hit =
            VodMetadataEnricher.parseCinemetaSearchJson(
                rawJson = searchJson,
                queryTitle = "Interstellar",
                targetYear = 2014,
                isSeries = false,
            )
        assertNotNull(hit)
        assertEquals("tt0816692", hit!!.imdbId)
        assertEquals("2014", hit.year)
    }

    @Test
    fun `ServerRankingEngine ranks direct HTTP 4K PT-BR #1, respects Debrid boost, and deduplicates`() {
        val magnetSlow =
            WatchServerOption(
                id = "srv_magnet",
                label = "Tracker YTS",
                streamUrl = "magnet:?xt=urn:btih:0123456789abcdef0123456789abcdef01234567",
                qualityBadge = "1080p",
                languageLabel = "EN",
                score = 70.0,
            )
        val http720 =
            WatchServerOption(
                id = "srv_http_720",
                label = "Servidor HD",
                streamUrl = "https://cdn.example.com/movie-720.mp4",
                qualityBadge = "720p",
                languageLabel = "LEG PT",
                score = 75.0,
            )
        val http4kPt =
            WatchServerOption(
                id = "srv_http_4k",
                label = "Servidor VIP 4K",
                streamUrl = "https://cdn.example.com/movie-4k.mp4",
                qualityBadge = "4K",
                languageLabel = "PT-BR",
                score = 92.0,
            )
        val http4kDuplicateLower =
            WatchServerOption(
                id = "srv_http_4k_dup",
                label = "Espelho 4K",
                streamUrl = "  https://CDN.EXAMPLE.COM/movie-4k.mp4  ",
                qualityBadge = "SD",
                languageLabel = "",
                score = 30.0,
            )

        val rankedNoDebrid =
            ServerRankingEngine.rankServersBestFirst(
                listOf(magnetSlow, http720, http4kDuplicateLower, http4kPt),
                hasActiveDebrid = false,
            )
        assertEquals("Duplicate URL must be collapsed", 3, rankedNoDebrid.size)
        assertEquals("Direct 4K PT-BR server must rank #1", "srv_http_4k", rankedNoDebrid[0].id)
        assertEquals("Direct 720p HTTP must outrank non-Debrid magnet", "srv_http_720", rankedNoDebrid[1].id)
        assertEquals("srv_magnet", rankedNoDebrid[2].id)

        val scoreWithoutDebrid = ServerRankingEngine.scoreServer(magnetSlow, hasActiveDebrid = false)
        val scoreWithDebrid = ServerRankingEngine.scoreServer(magnetSlow, hasActiveDebrid = true)
        assertTrue("Debrid should substantially boost magnet server score", scoreWithDebrid > scoreWithoutDebrid + 20.0)
    }

    @Test
    fun `ServerRankingEngine collects and ranks cross-source servers skipping offline and dangerous entries`() {
        val baseItem =
            WatchMediaItem(
                itemKey = "vod_1",
                category = WatchMediaCategory.MOVIE,
                title = "Dune Part Two",
                groupTitle = "Ficção Científica",
                posterUrl = "",
                streamUrl = "magnet:?xt=urn:btih:aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
                qualityBadge = "1080p",
                activeServerLabel = "Tracker 1",
                score = 70.0,
            )

        val vodSourcesById =
            mapOf(
                10L to VodSourceEntity(id = 10L, name = "Servidor WebStreamr", sourceUrl = "https://webstreamr.example.org"),
                11L to VodSourceEntity(id = 11L, name = "Fonte Bloqueada", sourceUrl = "https://bad.example.org"),
            )
        val allVodItems =
            listOf(
                VodItemEntity(
                    id = 100L,
                    sourceId = 10L,
                    title = "Dune Part Two",
                    rawTitle = "Dune Part Two 2024 4K DUBLADO PT-BR",
                    url = "https://fast.example.org/dune2-4k.mp4",
                    quality = "4K",
                    mediaType = VodMediaType.MOVIE,
                    linkKind = VodLinkKind.DIRECT_STREAM,
                    securityLevel = SecurityLevel.SAFE,
                ),
                VodItemEntity(
                    id = 101L,
                    sourceId = 11L,
                    title = "Dune Part Two",
                    rawTitle = "Dune Part Two malware.apk",
                    url = "https://bad.example.org/dune2.apk",
                    quality = "4K",
                    mediaType = VodMediaType.MOVIE,
                    linkKind = VodLinkKind.DIRECT_STREAM,
                    securityLevel = SecurityLevel.DANGEROUS,
                ),
            )

        val sourcesById = mapOf(20L to PlaylistSourceEntity(id = 20L, name = "Lista IPTV BR", sourceUrl = "https://iptv.example.org/br.m3u"))
        val allChannels =
            listOf(
                ChannelEntity(
                    id = 200L,
                    sourceId = 20L,
                    name = "Dune Part Two",
                    url = "https://iptv.example.org/dune2.m3u8",
                    logoUrl = "",
                    groupTitle = "Filmes",
                    tvgId = "",
                    userAgent = "",
                    referrer = "",
                    rawExtinf = "",
                    resolution = "FHD",
                    status = ChannelStatus.ONLINE,
                    score = 80.0,
                ),
                ChannelEntity(
                    id = 201L,
                    sourceId = 20L,
                    name = "Dune Part Two",
                    url = "https://offline.example.org/dune2.m3u8",
                    logoUrl = "",
                    groupTitle = "Filmes",
                    tvgId = "",
                    userAgent = "",
                    referrer = "",
                    rawExtinf = "",
                    resolution = "4K",
                    status = ChannelStatus.OFFLINE,
                    score = 99.0,
                ),
            )

        val curatedStreams =
            listOf(
                TriageStreamRow(
                    streamId = 300L,
                    contentId = 1L,
                    serverId = 1L,
                    serverLabel = "Curado 1080p",
                    serverKind = ServerKind.M3U,
                    contentTitle = "Dune Part Two",
                    contentKind = ContentKind.MOVIE,
                    year = 2024,
                    season = null,
                    episode = null,
                    poster = "",
                    canonicalKey = "movie:dune part two",
                    possibleDuplicateOf = null,
                    preferredServerId = null,
                    rawUrl = "https://curated.example.org/dune2.mp4",
                    resolvedUrl = "https://curated.example.org/dune2.mp4",
                    container = "mp4",
                    height = 1080,
                    bitrateKbps = 6000,
                    audioLang = "pt",
                    subsLang = "pt",
                    status = StreamStatus.OK,
                    latencyMs = 180L,
                    score = 85.0,
                    scoreReason = "ok",
                    decision = StreamDecision.KEEP,
                    note = "",
                    groupTitle = "Filmes",
                    rawTitle = "Dune Part Two",
                    tvgId = "",
                    tvgLogo = "",
                    checkedAt = 1L,
                ),
                TriageStreamRow(
                    streamId = 301L,
                    contentId = 1L,
                    serverId = 2L,
                    serverLabel = "Morto",
                    serverKind = ServerKind.M3U,
                    contentTitle = "Dune Part Two",
                    contentKind = ContentKind.MOVIE,
                    year = 2024,
                    season = null,
                    episode = null,
                    poster = "",
                    canonicalKey = "movie:dune part two",
                    possibleDuplicateOf = null,
                    preferredServerId = null,
                    rawUrl = "https://dead.example.org/dune2.mp4",
                    resolvedUrl = "https://dead.example.org/dune2.mp4",
                    container = "mp4",
                    height = 2160,
                    bitrateKbps = 0,
                    audioLang = "",
                    subsLang = "",
                    status = StreamStatus.DEAD,
                    latencyMs = null,
                    score = 0.0,
                    scoreReason = "404",
                    decision = StreamDecision.KILL,
                    note = "",
                    groupTitle = "Filmes",
                    rawTitle = "Dune Part Two",
                    tvgId = "",
                    tvgLogo = "",
                    checkedAt = 1L,
                ),
            )

        val servers =
            ServerRankingEngine.collectCrossSourceServers(
                item = baseItem,
                allVodItems = allVodItems,
                vodSourcesById = vodSourcesById,
                allChannels = allChannels,
                sourcesById = sourcesById,
                curatedStreams = curatedStreams,
                hasActiveDebrid = false,
            )

        // Should have 4 valid servers (base magnet + safe VOD 4K + online IPTV + OK curated), skipping dangerous/offline/dead
        assertEquals(4, servers.size)
        assertTrue(servers.none { it.streamUrl.contains("bad.example.org") })
        assertTrue(servers.none { it.streamUrl.contains("offline.example.org") })
        assertTrue(servers.none { it.streamUrl.contains("dead.example.org") })
        assertEquals(
            "Best direct 4K PT-BR server must be first",
            "https://fast.example.org/dune2-4k.mp4",
            servers.first().streamUrl,
        )
    }

    @Test
    fun `addAllVodItemsToPlaylist imports full VOD catalog with clean categories and persists enriched covers`() =
        runBlocking {
            val dao = db.minhaTvDao()
            val vodSourceId = dao.insertVodSource(VodSourceEntity(name = "Tracker YTS", sourceUrl = "https://yts.mx"))
            dao.insertVodItemsChunked(
                listOf(
                    VodItemEntity(
                        sourceId = vodSourceId,
                        title = "Inception",
                        rawTitle = "Inception 2010 1080p",
                        url = "https://vod.example.org/inception.mp4",
                        quality = "1080p",
                        year = "2010",
                        mediaType = VodMediaType.MOVIE,
                        linkKind = VodLinkKind.DIRECT_STREAM,
                    ),
                    VodItemEntity(
                        sourceId = vodSourceId,
                        title = "Severance S01E01",
                        rawTitle = "Severance S01E01 1080p",
                        url = "https://vod.example.org/severance-s01e01.mp4",
                        quality = "1080p",
                        seasonEpisode = "S01E01",
                        mediaType = VodMediaType.SERIES,
                        linkKind = VodLinkKind.DIRECT_STREAM,
                    ),
                ),
            )
            val savedInceptionVod = dao.getAllVodItemsSync().first { it.title == "Inception" }

            val playlistId = repo.createCustomPlaylist("Catálogo Max")
            val added = repo.addAllVodItemsToPlaylist(playlistId)
            assertEquals(2, added)

            val entries = repo.observePlaylistEntries(playlistId).first()
            assertEquals(2, entries.size)
            val inceptionEntry = entries.first { it.customName == "Inception" }
            assertEquals("Filmes", inceptionEntry.customGroup)

            // Persist enriched metadata and verify Room updates both VodItem and PlaylistEntry logo
            repo.persistEnrichedMetadataForWatchItem(
                item =
                    WatchMediaItem(
                        itemKey = "pl_${inceptionEntry.entryId}",
                        category = WatchMediaCategory.MOVIE,
                        title = "Inception",
                        groupTitle = "Filmes",
                        posterUrl = "",
                        streamUrl = inceptionEntry.url,
                        channelId = inceptionEntry.channelId,
                        vodId = savedInceptionVod.id,
                    ),
                meta =
                    EnrichedVodMetadata(
                        imdbId = "tt1375666",
                        title = "Inception",
                        year = "2010",
                        posterUrl = "https://images.metahub.space/poster/medium/tt1375666/img",
                        synopsis = "A thief who steals corporate secrets through dream-sharing.",
                        rating = "8.8",
                        primaryCategory = "Ficção Científica",
                    ),
            )

            val updatedVod = dao.getAllVodItemsSync().first { it.id == savedInceptionVod.id }
            assertEquals("https://images.metahub.space/poster/medium/tt1375666/img", updatedVod.posterUrl)
            assertTrue(updatedVod.synopsis.contains("dream-sharing"))

            val updatedEntries = repo.observePlaylistEntries(playlistId).first()
            val updatedInception = updatedEntries.first { it.customName == "Inception" }
            assertEquals("https://images.metahub.space/poster/medium/tt1375666/img", updatedInception.customLogoUrl)
        }
}
