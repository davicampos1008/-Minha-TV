package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.curation.OpenSubtitlesClient
import com.example.data.local.ChannelEntity
import com.example.data.local.CustomPlaylistEntity
import com.example.data.local.MinhaTvDatabase
import com.example.data.local.PlaylistEntryWithChannel
import com.example.data.local.PlaylistSourceEntity
import com.example.data.local.VodItemEntity
import com.example.data.model.ChannelStatus
import com.example.data.model.CurationStatus
import com.example.data.model.SecurityLevel
import com.example.data.repository.TvRepository
import com.example.domain.CategorizedPlaylistCatalog
import com.example.domain.LanguageFilterOption
import com.example.domain.LocalPlaylistServer
import com.example.domain.MultiLinkExtractor
import com.example.domain.NetflixCatalogEngine
import com.example.domain.PlaylistLanguageSection
import com.example.domain.StreamLanguageCategory
import com.example.domain.StreamLanguageClassifier
import com.example.domain.VodLinkKind
import com.example.domain.VodMediaType
import com.example.domain.WatchMediaCategory
import com.example.domain.WatchPlaylistType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SubtitlesAndMultiLinkLanguageTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun openSubtitlesStremioFreeParser_prioritizesPortugueseAndHandlesMissingKey() {
        val sampleJson =
            """
            {
              "subtitles": [
                {"id": "1", "lang": "eng", "url": "https://subs.example/en.srt"},
                {"id": "2", "lang": "pob", "url": "https://subs.example/ptbr.srt"},
                {"id": "3", "lang": "por", "url": "https://subs.example/pt.srt"},
                {"id": "4", "lang": "spa", "url": "https://subs.example/es.srt"}
              ]
            }
            """.trimIndent()

        val parsedPt =
            OpenSubtitlesClient.parseStremioSubtitlesJson(
                jsonText = sampleJson,
                preferredLangs = OpenSubtitlesClient.parsePreferredLanguages("pt-br,pt"),
                titleHint = "Crunchyroll Anime",
            )
        assertEquals(2, parsedPt.size)
        assertEquals("pt-br", parsedPt[0].language)
        assertEquals("https://subs.example/ptbr.srt", parsedPt[0].directUrl)
        assertEquals("pt", parsedPt[1].language)

        val cleaned = OpenSubtitlesClient.cleanSearchQuery("Crunchyroll (1080p) [PT-BR] FHD")
        assertEquals("Crunchyroll", cleaned)
    }

    @Test
    fun streamLanguageClassifier_separatesPortugueseSubtitledAndOtherLanguages() {
        val ptGlobo = StreamLanguageClassifier.classify(name = "Globo SP HD", groupTitle = "Canais Brasil", tvgId = "Globo.br")
        assertTrue(ptGlobo.isPortuguese)
        assertEquals(StreamLanguageCategory.PORTUGUESE, ptGlobo.primary)

        val legAnime = StreamLanguageClassifier.classify(name = "Crunchyroll [LEG] HD", groupTitle = "Anime Legendado")
        assertTrue(legAnime.isSubtitled)
        assertTrue(StreamLanguageClassifier.matches(legAnime, LanguageFilterOption.SUBTITLED_ONLY))
        assertTrue(StreamLanguageClassifier.matches(legAnime, LanguageFilterOption.PT_AND_SUBTITLED))

        val foreignNews = StreamLanguageClassifier.classify(name = "CNN International", groupTitle = "World News", tvgId = "CNN.us")
        assertFalse(foreignNews.isPortuguese)
        assertFalse(foreignNews.isSubtitled)
        assertEquals(StreamLanguageCategory.OTHER, foreignNews.primary)
        assertTrue(StreamLanguageClassifier.matches(foreignNews, LanguageFilterOption.OTHER_ONLY))
        assertFalse(StreamLanguageClassifier.matches(foreignNews, LanguageFilterOption.PT_AND_SUBTITLED))
    }

    @Test
    fun multiLinkExtractor_splitsGluedUrlsAndExtractsInlineExtinfAndAddons() {
        val messyText =
            """
            Playlists de canaishttps://iptv-org.github.io/iptv/countries/br.m3uPor categoria:https://iptv-org.github.io/iptv/categories/movies.m3uhttps://raw.githubusercontent.com/Free-TV/IPTV/master/playlist.m3u8
            Addons:
            https://v3-cinemeta.strem.io/manifest.json
            https://opensubtitles-v3.strem.io/manifest.json
            Site ignorado: https://www.themoviedb.org/settings/api
            #EXTINF:-1 group-title="Brasil",Band News HD
            https://stream.example.com/bandnews.m3u8
            """.trimIndent()

        val extracted = MultiLinkExtractor.extract(messyText)
        assertTrue(extracted.playlistOrStreamUrls.contains("https://iptv-org.github.io/iptv/countries/br.m3u"))
        assertTrue(extracted.playlistOrStreamUrls.contains("https://iptv-org.github.io/iptv/categories/movies.m3u"))
        assertTrue(extracted.playlistOrStreamUrls.contains("https://raw.githubusercontent.com/Free-TV/IPTV/master/playlist.m3u8"))
        assertEquals(2, extracted.addonManifestUrls.size)
        assertTrue(extracted.inlineExtinfText.contains("Band News HD"))
        assertTrue(extracted.ignoredNonPlaylistUrls.any { it.contains("themoviedb.org") })
    }

    @Test
    fun categorizedCatalog_hasSeparatedPortugueseSubcategoriesAndOtherLanguages() {
        assertTrue(CategorizedPlaylistCatalog.PORTUGUESE_ENTRIES.size >= 12)
        assertTrue(CategorizedPlaylistCatalog.OTHER_LANGUAGE_ENTRIES.size >= 10)
        // Ensure every PT subcategory is marked PORTUGUESE and every Other Language is OTHER_LANGUAGES
        assertTrue(CategorizedPlaylistCatalog.PORTUGUESE_ENTRIES.all { it.section == PlaylistLanguageSection.PORTUGUESE })
        assertTrue(CategorizedPlaylistCatalog.OTHER_LANGUAGE_ENTRIES.all { it.section == PlaylistLanguageSection.OTHER_LANGUAGES })
    }

    @Test
    fun tvRepository_batchMultiLinkImportFiltersByLanguageAndSeedsCategorizedPlaylists() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, MinhaTvDatabase::class.java).allowMainThreadQueries().build()
        val repo = TvRepository(context = context, database = db, dao = db.minhaTvDao(), httpClient = OkHttpClient())

        val seeded = repo.seedCategorizedPublicPlaylistsIfNeeded(force = true)
        assertEquals(CategorizedPlaylistCatalog.ALL_ENTRIES.size, seeded)

        val inlineBatch =
            """
            #EXTINF:-1 group-title="Brasil",SBT Ao Vivo HD
            https://stream.example.com/sbt.m3u8
            #EXTINF:-1 group-title="Anime",Anime One [LEG] 1080p
            https://stream.example.com/anime_leg.m3u8
            #EXTINF:-1 group-title="News",BBC World News EN
            https://stream.example.com/bbc_world.m3u8
            """.trimIndent()

        val result =
            repo.importMultipleLinksFromText(
                rawText = inlineBatch,
                sourceNamePrefix = "Meu Lote",
                replaceExisting = false,
                skipDangerousLinks = true,
                languageFilter = LanguageFilterOption.PT_AND_SUBTITLED,
            )
        assertTrue(result.isSuccess)
        val summary = result.getOrThrow()
        assertEquals(2, summary.importedCount)
        assertEquals(1, summary.filteredOutByLanguageCount)

        db.close()
    }

    @Test
    fun localPlaylistServer_storesActiveTvReceiverStreamInfo() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, MinhaTvDatabase::class.java).allowMainThreadQueries().build()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val server = LocalPlaylistServer(dao = db.minhaTvDao(), scope = scope)

        server.setNowPlayingForTv("Globo HD", "https://stream.example.com/globo.m3u8", "PT • Brasil")
        val info = server.getNowPlayingForTv()
        assertEquals("Globo HD", info.title)
        assertEquals("https://stream.example.com/globo.m3u8", info.streamUrl)
        assertEquals("PT • Brasil", info.groupTitle)
        assertTrue(server.status.value.tvReceiverUrl().endsWith("/tv"))

        db.close()
    }

    @Test
    fun uiJourney_multiLinkBatchImport_languageFilters_andTvMirroringWebReceiver() {
        // Select default Principal profile
        composeRule.waitUntil(timeoutMillis = 8000) {
            composeRule.onAllNodesWithTag("profile_card_Principal").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("profile_card_Principal").performClick()
        composeRule.waitUntil(timeoutMillis = 8000) {
            composeRule.onAllNodesWithTag("watch_cast_button").fetchSemanticsNodes().isNotEmpty()
        }

        // 1. Open TV Mirroring Dialog and verify Wi-Fi Web TV Receiver & Connection fallback buttons exist
        composeRule.onNodeWithTag("watch_cast_button").performClick()
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithTag("tv_mirroring_dialog").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("open_system_cast_settings_button").assertIsDisplayed()
        composeRule.onNodeWithTag("tv_web_mirror_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("tv_web_mirror_toggle_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("open_connection_settings_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("tv_mirror_close_button").performClick()
        composeRule.waitForIdle()

        // 2. Open ADM -> Importar -> verify Categorized Portuguese & Outras Línguas sections AND Lote .txt mode!
        composeRule.onNodeWithTag("adm_menu_button").performClick()
        composeRule.waitUntil(timeoutMillis = 6000) {
            composeRule.onAllNodesWithTag("adm_nav_import").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("adm_nav_import").performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 6000) {
            composeRule.onAllNodesWithTag("import_mode_multi_links").fetchSemanticsNodes().isNotEmpty()
        }

        // Switch to Lote .txt mode and test importing mixed-language inline channels with PT + LEG filter
        composeRule.onNodeWithTag("import_mode_multi_links").performClick()
        composeRule.waitUntil(timeoutMillis = 6000) {
            composeRule.onAllNodesWithTag("import_pick_txt_links_button").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("import_pick_txt_links_button").assertIsDisplayed()
        composeRule.onNodeWithTag("import_screen_list").performScrollToNode(hasTestTag("import_public_iptv_pack_button"))
        composeRule.onNodeWithTag("import_public_iptv_pack_button").assertIsDisplayed()

        val mixedBatch =
            """
            #EXTINF:-1 group-title="Brasil",Record TV HD
            https://stream.example.com/record.m3u8
            #EXTINF:-1 group-title="Anime",Crunchyroll [LEG]
            https://stream.example.com/cr_leg.m3u8
            #EXTINF:-1 group-title="USA",Fox News US
            https://stream.example.com/fox_us.m3u8
            """.trimIndent()
        composeRule.onNodeWithTag("import_screen_list").performScrollToNode(hasTestTag("import_multi_links_input"))
        composeRule.onNodeWithTag("import_multi_links_input").performTextReplacement(mixedBatch)
        composeRule.onNodeWithTag("import_screen_list").performScrollToNode(hasTestTag("import_lang_filter_pt_and_subtitled"))
        composeRule.onNodeWithTag("import_lang_filter_pt_and_subtitled").performClick()
        composeRule.onNodeWithTag("import_screen_list").performScrollToNode(hasTestTag("import_multi_links_button"))
        composeRule.onNodeWithTag("import_multi_links_button").performClick()

        // Should land on ChannelsScreen with Record TV HD & Crunchyroll [LEG] (Fox News US filtered out!)
        composeRule.waitUntil(timeoutMillis = 10000) {
            composeRule.onAllNodesWithText("Record TV HD").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Record TV HD").assertIsDisplayed()
        composeRule.onNodeWithTag("channel_lang_filter_subtitled_only").performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 6000) {
            composeRule.onAllNodesWithText("Crunchyroll [LEG]").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Crunchyroll [LEG]").assertIsDisplayed()
    }

    @Test
    fun netflixCatalogEngine_unifiesCatalogSeparateFromMinhaPlaylist_includesMovies_andNormalizesSubdivisions() {
        val myPlaylist = CustomPlaylistEntity(id = 10L, name = "Minha Playlist", divisionsRaw = "Meus Favoritos|Cinema Casa")
        val srcBr = PlaylistSourceEntity(id = 1L, name = "PT • Brasil", sourceUrl = "https://example.com/br.m3u")
        val srcMovies = PlaylistSourceEntity(id = 2L, name = "PT • Filmes", sourceUrl = "https://example.com/movies.m3u")

        val channels =
            listOf(
                ChannelEntity(
                    id = 101L,
                    sourceId = 1L,
                    name = "Globo SP HD",
                    url = "https://stream.example.com/globo.m3u8",
                    logoUrl = "",
                    groupTitle = "PT • Brasil;News",
                    tvgId = "Globo.br",
                    userAgent = "",
                    referrer = "",
                    rawExtinf = "",
                    status = ChannelStatus.ONLINE,
                ),
                ChannelEntity(
                    id = 102L,
                    sourceId = 2L,
                    name = "CineBrasil Clássicos",
                    url = "https://stream.example.com/cinebrasil.m3u8",
                    logoUrl = "",
                    groupTitle = "PT • Movies;Drama",
                    tvgId = "CineBrasil.br",
                    userAgent = "",
                    referrer = "",
                    rawExtinf = "",
                    status = ChannelStatus.ONLINE,
                ),
                ChannelEntity(
                    id = 103L,
                    sourceId = 1L,
                    name = "Canal Quebrado Offline",
                    url = "https://stream.example.com/offline.m3u8",
                    logoUrl = "",
                    groupTitle = "Brasil",
                    tvgId = "Broken.br",
                    userAgent = "",
                    referrer = "",
                    rawExtinf = "",
                    status = ChannelStatus.OFFLINE,
                ),
                ChannelEntity(
                    id = 104L,
                    sourceId = 1L,
                    name = "CNN International EN",
                    url = "https://stream.example.com/cnn.m3u8",
                    logoUrl = "",
                    groupTitle = "Outras Línguas • News",
                    tvgId = "CNN.us",
                    userAgent = "",
                    referrer = "",
                    rawExtinf = "",
                    status = ChannelStatus.ONLINE,
                ),
            )

        val vodMovie =
            VodItemEntity(
                id = 501L,
                sourceId = 99L,
                title = "Cidade de Deus (2002) Dublado",
                rawTitle = "Cidade de Deus (2002) Dublado 1080p",
                url = "https://vod.example.com/cidade_de_deus.mp4",
                posterUrl = "",
                category = "Filmes Nacionais",
                synopsis = "",
                mediaType = VodMediaType.MOVIE,
                linkKind = VodLinkKind.DIRECT_STREAM,
                year = "2002",
                quality = "1080p",
                seasonEpisode = "",
                fileSize = "",
            )

        val customEntries =
            listOf(
                PlaylistEntryWithChannel(
                    entryId = 1L,
                    playlistId = 10L,
                    channelId = 101L,
                    customName = "Globo SP HD",
                    customGroup = "Meus Favoritos",
                    customLogoUrl = "",
                    sortOrder = 0,
                    url = "https://stream.example.com/globo.m3u8",
                    tvgId = "Globo.br",
                    userAgent = "",
                    referrer = "",
                    status = ChannelStatus.ONLINE,
                    statusReason = "OK",
                    latencyMs = 120L,
                    securityLevel = SecurityLevel.SAFE,
                    securitySummary = "HTTPS",
                    isFavorite = true,
                    curationStatus = CurationStatus.ADDED,
                )
            )

        val unified =
            NetflixCatalogEngine.buildCatalog(
                activeProfile = null,
                selectedPlaylistKey = NetflixCatalogEngine.KEY_UNIFIED_CATALOG,
                customPlaylists = listOf(myPlaylist),
                allPlaylistEntries = customEntries,
                importedSources = listOf(srcBr, srcMovies),
                allChannels = channels,
                allVodItems = listOf(vodMovie),
                curatedContents = emptyList(),
                triageStreams = emptyList(),
                myList = emptyList(),
                watchHistory = emptyList(),
            )

        // Only 2 playlists exposed: "Minha Playlist" + single unified "Catálogo Geral"
        assertEquals(2, unified.availablePlaylists.size)
        assertTrue(unified.availablePlaylists.any { it.type == WatchPlaylistType.CUSTOM_PLAYLIST && it.name == "Minha Playlist" })
        assertTrue(unified.availablePlaylists.any { it.type == WatchPlaylistType.UNIFIED_CATALOG && it.key == NetflixCatalogEngine.KEY_UNIFIED_CATALOG })

        // Offline channel excluded, VOD movie + CineBrasil included as MOVIE
        assertFalse(unified.allItems.any { it.title.contains("Quebrado") })
        assertTrue(unified.movies.any { it.title.contains("Cidade de Deus") })
        assertTrue(unified.movies.any { it.title.contains("CineBrasil") && it.category == WatchMediaCategory.MOVIE })
        assertEquals(4, unified.verifiedFunctionalCount)

        // Normalized subdivisions (semicolon-split & mapped to Portuguese)
        val cine = unified.movies.first { it.title.contains("CineBrasil") }
        assertEquals("Filmes", cine.effectiveSubdivision)
        val cnn = unified.allItems.first { it.title.contains("CNN") }
        assertEquals("Notícias", cnn.effectiveSubdivision)
        assertFalse(cnn.isPortuguese)

        // Custom playlist keeps its exact custom subdivision verbatim
        val personal =
            NetflixCatalogEngine.buildCatalog(
                activeProfile = null,
                selectedPlaylistKey = NetflixCatalogEngine.customPlaylistKey(10L),
                customPlaylists = listOf(myPlaylist),
                allPlaylistEntries = customEntries,
                importedSources = listOf(srcBr, srcMovies),
                allChannels = channels,
                allVodItems = listOf(vodMovie),
                curatedContents = emptyList(),
                triageStreams = emptyList(),
                myList = emptyList(),
                watchHistory = emptyList(),
            )
        assertEquals(1, personal.allItems.size)
        assertEquals("Meus Favoritos", personal.allItems.first().effectiveSubdivision)
    }
}
