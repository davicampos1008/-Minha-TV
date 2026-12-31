package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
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
import com.example.data.local.VodSourceEntity
import com.example.data.repository.ProfileRepository
import com.example.data.repository.TvRepository
import com.example.domain.CategorizedPlaylistCatalog
import com.example.domain.LanguageFilterOption
import com.example.domain.LegalVodCatalog
import com.example.domain.LocalPlaylistServer
import com.example.domain.MultiLinkExtractor
import com.example.domain.NetflixCatalogEngine
import com.example.domain.PlaylistLanguageSection
import com.example.domain.StreamLanguageCategory
import com.example.domain.StreamLanguageClassifier
import com.example.domain.VodLinkKind
import com.example.domain.VodMediaType
import com.example.domain.VodRepositoryParser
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
            composeRule.onAllNodesWithTag("owner_adm_menu_toggle").fetchSemanticsNodes().isNotEmpty() ||
                composeRule.onAllNodesWithTag("adm_nav_import").fetchSemanticsNodes().isNotEmpty()
        }
        if (composeRule.onAllNodesWithTag("adm_nav_import").fetchSemanticsNodes().isEmpty()) {
            composeRule.onNodeWithTag("owner_adm_menu_toggle").performScrollTo().performClick()
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithTag("adm_nav_import").performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 6000) {
            composeRule.onAllNodesWithTag("import_mode_multi_links").fetchSemanticsNodes().isNotEmpty()
        }

        // Create a playlist easily right inside ImportScreen
        composeRule.onNodeWithTag("import_quick_create_playlist_button").assertIsDisplayed().performClick()
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithTag("quick_create_playlist_name_input").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("quick_create_playlist_name_input").performTextReplacement("Minha TV Aprovada")
        composeRule.onNodeWithTag("quick_create_playlist_confirm_button").performClick()
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithText("Minha TV Aprovada (0)").fetchSemanticsNodes().isNotEmpty()
        }
        if (composeRule.onAllNodesWithTag("snackbar_dismiss_button").fetchSemanticsNodes().isNotEmpty()) {
            composeRule.onNodeWithTag("snackbar_dismiss_button").performClick()
            composeRule.waitForIdle()
        }

        // Switch to Lote .txt mode and test importing mixed-language inline channels with PT + LEG filter
        composeRule.onNodeWithTag("import_mode_multi_links").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("import_screen_list").performScrollToNode(hasTestTag("import_pick_txt_links_button"))
        composeRule.onNodeWithTag("import_pick_txt_links_button").assertIsDisplayed()
        // Preloaded public pack button must NOT exist
        assertTrue(composeRule.onAllNodesWithTag("import_public_iptv_pack_button").fetchSemanticsNodes().isEmpty())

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
        composeRule.onNodeWithTag("import_lang_filter_pt_and_subtitled").performScrollTo().performClick()
        composeRule.onNodeWithTag("import_screen_list").performScrollToNode(hasTestTag("import_multi_links_button"))
        composeRule.onNodeWithTag("import_multi_links_button").performClick()

        // Imported channels appear right inside ImportScreen (only 2: Fox News US filtered out by PT + LEG!)
        composeRule.waitUntil(timeoutMillis = 10000) {
            composeRule.onAllNodesWithTag("import_triage_section").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("import_screen_list").performScrollToNode(hasText("Canais importados (2)"))
        composeRule.onNodeWithText("Canais importados (2)").assertIsDisplayed()
        composeRule.onNodeWithTag("import_screen_list").performScrollToNode(hasText("Record TV HD"))
        composeRule.onNodeWithText("Record TV HD").assertIsDisplayed()
        composeRule.onNodeWithTag("import_screen_list").performScrollToNode(hasText("Crunchyroll [LEG]"))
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

        // Watch Mode exposes ONLY approved user custom playlists (no unapproved raw sources or Catálogo Geral!)
        assertEquals(1, unified.availablePlaylists.size)
        assertTrue(unified.availablePlaylists.all { it.type == WatchPlaylistType.CUSTOM_PLAYLIST })
        assertEquals("Minha Playlist", unified.availablePlaylists.first().name)
        assertEquals(1, unified.allItems.size)
        assertEquals("Meus Favoritos", unified.allItems.first().effectiveSubdivision)
        assertFalse(unified.allItems.any { it.title.contains("Quebrado") })
        assertFalse(unified.allItems.any { it.title.contains("CNN") })

        // When no approved custom playlists exist, Watch Mode returns a clean empty catalog
        val emptyWatch =
            NetflixCatalogEngine.buildCatalog(
                activeProfile = null,
                selectedPlaylistKey = null,
                customPlaylists = emptyList(),
                allPlaylistEntries = emptyList(),
                importedSources = listOf(srcBr, srcMovies),
                allChannels = channels,
                allVodItems = listOf(vodMovie),
                curatedContents = emptyList(),
                triageStreams = emptyList(),
                myList = emptyList(),
                watchHistory = emptyList(),
            )
        assertTrue(emptyWatch.availablePlaylists.isEmpty())
        assertTrue(emptyWatch.allItems.isEmpty())
    }

    @Test
    fun profileRepository_persistsSessionOnBriefExitAndPromptsAfterInactivityTimeout() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, MinhaTvDatabase::class.java).allowMainThreadQueries().build()
        val repo = ProfileRepository(context, db.profileDao())
        repo.ensureDefaultProfiles()

        // Fresh install without prior auth requires profile picker
        val now = 1_700_000_000_000L
        assertTrue(repo.shouldRequireProfilePicker(nowMs = now))

        // Select profile -> session saved
        repo.setActiveProfileSessionSync(profileId = 1L, nowMs = now)
        assertFalse(repo.shouldRequireProfilePicker(nowMs = now + 10_000L))

        // Brief exit (5 minutes) -> stay logged in without re-asking
        repo.recordAppBackgrounded(nowMs = now + 60_000L)
        assertFalse(repo.onAppForegrounded(nowMs = now + 60_000L + 5L * 60L * 1000L))

        // Long absence (35 minutes > 30-min default timeout) -> ask to pick saved account again
        repo.recordAppBackgrounded(nowMs = now + 10L * 60L * 1000L)
        assertTrue(repo.onAppForegrounded(nowMs = now + 10L * 60L * 1000L + 35L * 60L * 1000L))

        db.close()
    }

    @Test
    fun russianFilter_blocksRussianTvUnlessDubbedInPortuguese_andHandlesHighVolumeWithoutOom() {
        assertTrue(StreamLanguageClassifier.isRussianWithoutPortugueseDub(name = "Первый канал HD", groupTitle = "Russia", tvgId = "Perviy.ru", url = "https://tv.ru/ch1.m3u8"))
        assertTrue(StreamLanguageClassifier.isRussianWithoutPortugueseDub(name = "RT Russian News", groupTitle = "Россия", tvgId = "RT.ru", url = "https://stream.example/rt.m3u8"))
        assertFalse(StreamLanguageClassifier.isRussianWithoutPortugueseDub(name = "Masha e o Urso (Dublado PT-BR)", groupTitle = "Infantil", tvgId = "Masha.ru", url = "https://stream.example/masha.m3u8"))
        assertFalse(StreamLanguageClassifier.isRussianWithoutPortugueseDub(name = "Globo SP HD", groupTitle = "Canais Abertos", tvgId = "Globo.br", url = "https://stream.example/globo.m3u8"))

        // High-volume stress test confirming zero native Regex/MatcherNative OOM
        var ptCount = 0
        for (i in 0 until 20_000) {
            val res =
                StreamLanguageClassifier.classify(
                    name = if (i % 2 == 0) "Canal Brasil HD $i [PT-BR]" else "World Stream $i [LEG]",
                    groupTitle = if (i % 2 == 0) "Brasil;Filmes" else "International",
                    tvgId = if (i % 2 == 0) "Canal$i.br" else "World$i.us",
                    url = "https://stream.example.com/ch_$i.m3u8",
                )
            if (res.isPortuguese) ptCount++
        }
        assertEquals(10_000, ptCount)
    }

    @Test
    fun vodSeparation_multiServerMerging_andUrlCleanup_workTogether() {
        // Live IPTV movie channels (.m3u8) are NOT treated as VODs
        assertFalse(VodRepositoryParser.isM3uChannelVod("Zee Cinema HD (1080p)", "Movies", "https://live.example.com/zeecinema.m3u8"))
        assertTrue(VodRepositoryParser.isM3uChannelVod("Big Buck Bunny (2008)", "Filmes", "https://cdn.example.com/bbb.mp4"))
        assertTrue(LegalVodCatalog.isLiveIptvSourceMistakenlyInVod("https://iptv-org.github.io/iptv/categories/movies.m3u", "iptv-org.github.io", "M3U VOD"))

        // Multi-server merging inside an approved custom playlist merges identical titles across 2 servers
        val approvedPlaylist = CustomPlaylistEntity(id = 77L, name = "Meus Filmes")
        val entries =
            listOf(
                PlaylistEntryWithChannel(
                    entryId = 1L,
                    playlistId = 77L,
                    channelId = 1L,
                    customName = "Sintel (2010) 1080p Dublado PT-BR",
                    customGroup = "Filmes",
                    customLogoUrl = "",
                    sortOrder = 0,
                    url = "https://cdn1.example.com/sintel_pt.mp4",
                    tvgId = "",
                    userAgent = "",
                    referrer = "",
                    status = ChannelStatus.ONLINE,
                    statusReason = "OK",
                    latencyMs = 90L,
                    securityLevel = SecurityLevel.SAFE,
                    securitySummary = "HTTPS",
                    isFavorite = false,
                    curationStatus = CurationStatus.ADDED,
                ),
                PlaylistEntryWithChannel(
                    entryId = 2L,
                    playlistId = 77L,
                    channelId = 2L,
                    customName = "Sintel (2010) 720p Legendado",
                    customGroup = "Filmes",
                    customLogoUrl = "",
                    sortOrder = 1,
                    url = "https://cdn2.example.com/sintel_leg.mp4",
                    tvgId = "",
                    userAgent = "",
                    referrer = "",
                    status = ChannelStatus.ONLINE,
                    statusReason = "OK",
                    latencyMs = 150L,
                    securityLevel = SecurityLevel.SAFE,
                    securitySummary = "HTTPS",
                    isFavorite = false,
                    curationStatus = CurationStatus.ADDED,
                ),
            )
        val catalog =
            NetflixCatalogEngine.buildCatalog(
                activeProfile = null,
                selectedPlaylistKey = NetflixCatalogEngine.customPlaylistKey(77L),
                customPlaylists = listOf(approvedPlaylist),
                allPlaylistEntries = entries,
                importedSources = emptyList(),
                allChannels = emptyList(),
                allVodItems = emptyList(),
                curatedContents = emptyList(),
                triageStreams = emptyList(),
                myList = emptyList(),
                watchHistory = emptyList(),
            )
        assertEquals(1, catalog.movies.size)
        val sintel = catalog.movies.first()
        assertEquals(2, sintel.serverCount)
        assertEquals(2, sintel.alternateServers.size)
        val switched = sintel.withServer(sintel.alternateServers[1])
        assertEquals("https://cdn2.example.com/sintel_leg.mp4", switched.streamUrl)

        // GitHub blob URL normalization & glued text cleanup
        val rawGithub =
            MultiLinkExtractor.normalizeGithubAndCleanUrl(
                "https://github.com/Free-TV/IPTV/blob/master/playlist.m3u8Por categoria:"
            )
        assertEquals("https://raw.githubusercontent.com/Free-TV/IPTV/master/playlist.m3u8", rawGithub)
    }

    @Test
    fun legalVodCatalog_hasRichNetflixMoviesAndSeriesWithValidMetahubPosters_andStrictPtBrFilterRejectsForeignNetworks() {
        val sources = LegalVodCatalog.buildDefaultLegalVodSources()
        val primary = sources.first()
        val movies = primary.items.filter { it.mediaType == VodMediaType.MOVIE }
        val seriesEpisodes = primary.items.filter { it.mediaType == VodMediaType.SERIES }
        val uniqueSeriesTitles = seriesEpisodes.map { it.title.substringBefore(" S0") }.toSet()

        assertTrue("Expected rich movie catalog (>= 45), got ${movies.size}", movies.size >= 45)
        assertTrue("Expected rich series catalog (>= 8), got ${uniqueSeriesTitles.size}", uniqueSeriesTitles.size >= 8)
        // Every single movie & series must have a real vertical poster URL (no Archive temple placeholders!)
        assertTrue(primary.items.all { it.posterUrl.startsWith("https://images.metahub.space/poster/") })
        assertTrue(primary.items.none { it.posterUrl.contains("archive.org/services/img/") })

        // Foreign channels from Free-TV / mixed lists MUST NOT slip into PT-BR even with "PT •" group prefix
        val deluxeGerman =
            StreamLanguageClassifier.classify(
                name = "DELUXE MUSIC",
                groupTitle = "PT • Música",
                sourceHint = "PT • Free-TV Curada (PT / LEG)",
            )
        assertFalse(deluxeGerman.isPortuguese)
        assertFalse(StreamLanguageClassifier.matches(deluxeGerman, LanguageFilterOption.PT_AND_SUBTITLED))

        val adnSpanish =
            StreamLanguageClassifier.classify(
                name = "ADN TV",
                groupTitle = "PT • Notícias",
                sourceHint = "PT • Free-TV Curada (PT / LEG)",
            )
        assertFalse(adnSpanish.isPortuguese)
        assertFalse(StreamLanguageClassifier.matches(adnSpanish, LanguageFilterOption.PT_AND_SUBTITLED))

        // Genuine Brazilian channels still match PT-BR cleanly
        val tvCultura = StreamLanguageClassifier.classify(name = "TV Cultura HD", groupTitle = "Educação", tvgId = "TVCultura.br")
        assertTrue(tvCultura.isPortuguese)
    }

    @Test
    fun vodBatchExtraction_andRepositoryMultiLinkVodImport_workForDirectMp4InlineExtinfAndStremioAddons() = runBlocking {
        // 1. Verify glued/mixed multi-link VOD batch extraction
        val rawLinks =
            """
            #EXTINF:-1 group-title="Ação" tvg-logo="https://img.example.com/hero.jpg",O Grande Resgate (2024) 1080p Dublado
            https://cdn.example.com/movies/resgate_2024.mp4
            https://cdn2.example.com/movies/matrix_1999_1080p.mkvhttps://addon.example.com/manifest.json
            https://feeds.example.com/vod/top_movies.m3u
            """.trimIndent()

        val extracted = com.example.domain.VodRepositoryParser.extractBatchInput(rawLinks)
        assertFalse(extracted.isRawDocument)
        assertTrue(extracted.inlineExtinfText.contains("O Grande Resgate"))
        assertEquals(listOf("https://cdn2.example.com/movies/matrix_1999_1080p.mkv"), extracted.directMediaUrls)
        assertEquals(listOf("https://addon.example.com/manifest.json"), extracted.stremioAddonUrls)
        assertEquals(listOf("https://feeds.example.com/vod/top_movies.m3u"), extracted.remoteFeedUrls)

        // 2. Verify HLS master manifest (.m3u8) is parsed as a direct playable VOD movie
        val hlsManifest =
            """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=3500000,RESOLUTION=1920x1080
            1080p.m3u8
            """.trimIndent()
        val parsedHls = com.example.domain.VodRepositoryParser.parse(hlsManifest, baseUrl = "https://cdn.example.com/movie/Interestelar_2014.m3u8")
        assertTrue(parsedHls.isValid)
        assertEquals(1, parsedHls.items.size)
        assertEquals(com.example.domain.VodLinkKind.DIRECT_STREAM, parsedHls.items.first().linkKind)
        assertEquals(VodMediaType.MOVIE, parsedHls.items.first().mediaType)

        // 3. Verify TvRepository.importMultipleVodLinksFromText persists inline + direct movies & returns Stremio addons
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, MinhaTvDatabase::class.java).allowMainThreadQueries().build()
        val repo = TvRepository(context = context, database = db, dao = db.minhaTvDao(), httpClient = OkHttpClient())

        val offlineFriendlyBatch =
            """
            #EXTINF:-1 group-title="Ação" tvg-logo="https://images.metahub.space/poster/medium/tt1727587/img",Filme Teste Um (2023) HD
            https://cdn.example.com/movies/filme_teste_1.mp4
            https://cdn.example.com/movies/filme_teste_2_1080p.mp4
            https://stremio.example.com/manifest.json
            """.trimIndent()

        val result =
            repo.importMultipleVodLinksFromText(
                rawText = offlineFriendlyBatch,
                sourceName = "Minha Lista VOD",
                skipDangerousLinks = true,
            )
        assertTrue(result.isSuccess)
        val summary = result.getOrThrow()
        assertEquals(2, summary.importedCount)
        assertEquals(2, summary.directStreamCount)
        assertEquals(listOf("https://stremio.example.com/manifest.json"), summary.detectedStremioAddonUrls)
        assertEquals(2, db.minhaTvDao().getAllVodItemsSync().size)
        assertTrue(LegalVodCatalog.ARCHIVE_CATALOG_COLLECTIONS.size >= 6)

        db.close()
    }
}


