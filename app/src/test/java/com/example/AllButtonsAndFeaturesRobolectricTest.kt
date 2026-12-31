package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.MinhaTvDatabase
import com.example.data.model.ChannelStatus
import com.example.data.model.CurationStatus
import com.example.data.repository.TvRepository
import com.example.domain.M3uDoctorAnalyzer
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
@Config(sdk = [36])
class AllButtonsAndFeaturesRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `all navigation tabs, nova playlist with divisions, import, channels, vod, catalog, and player buttons work end-to-end`() {
        composeRule.waitUntil(timeoutMillis = 10000) {
            composeRule.onAllNodesWithTag("profile_card_Principal").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("profile_card_Principal").performClick()
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithTag("adm_menu_button").fetchSemanticsNodes().isNotEmpty()
        }

        fun dismissActiveSnackbarIfAny() {
            repeat(5) {
                if (composeRule.onAllNodesWithTag("snackbar_dismiss_button").fetchSemanticsNodes().isEmpty()) {
                    return
                }
                composeRule.onNodeWithTag("snackbar_dismiss_button").performClick()
                composeRule.mainClock.advanceTimeBy(250)
                composeRule.waitForIdle()
            }
        }

        fun openAdmTab(admNavTag: String) {
            composeRule.onNodeWithTag("adm_menu_button").performClick()
            composeRule.mainClock.advanceTimeBy(300)
            composeRule.waitForIdle()
            if (composeRule.onAllNodesWithTag(admNavTag).fetchSemanticsNodes().isEmpty()) {
                composeRule.onNodeWithTag("owner_adm_menu_toggle").performScrollTo().performClick()
                composeRule.mainClock.advanceTimeBy(250)
                composeRule.waitForIdle()
            }
            composeRule.onNodeWithTag(admNavTag).performScrollTo().performClick()
            composeRule.mainClock.advanceTimeBy(350)
            composeRule.waitForIdle()
        }

        // 1. Navigate to Playlists via Lateral ADM Drawer
        openAdmTab("adm_nav_playlists")
        composeRule.onNodeWithTag("new_playlist_button").assertIsDisplayed()

        // 2. Test "Nova lista" button + pre-creating divisions directly on creation!
        composeRule.onNodeWithTag("new_playlist_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("playlist_name_dialog_input").performTextInput("Minha TV Dividida")
        composeRule.onNodeWithTag("division_preset_Filmes").performClick()
        composeRule.onNodeWithTag("division_preset_Esportes").performClick()
        composeRule.onNodeWithTag("playlist_custom_divisions_input").performTextInput("Animes, Documentários")
        composeRule.onNodeWithTag("playlist_name_dialog_confirm").performClick()

        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithText("Minha TV Dividida (0)").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Minha TV Dividida (0)").assertIsDisplayed()
        composeRule.onNodeWithTag("playlists_screen_list").performScrollToNode(hasTestTag("new_division_button"))
        composeRule.onNodeWithText("Filmes (0)").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Esportes (0)").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Animes (0)").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Documentários (0)").performScrollTo().assertIsDisplayed()

        // 3. Test "+ Divisão" button inside existing playlist
        composeRule.onNodeWithTag("new_division_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("playlist_name_dialog_input").performTextInput("Infantil")
        composeRule.onNodeWithTag("playlist_name_dialog_confirm").performClick()
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithText("Infantil (0)").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Infantil (0)").performScrollTo().assertIsDisplayed()

        // 4. Test Rename Playlist button
        composeRule.onNodeWithTag("playlists_screen_list").performScrollToNode(hasTestTag("rename_playlist_button"))
        composeRule.onNodeWithTag("rename_playlist_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("playlist_name_dialog_input").performTextClearance()
        composeRule.onNodeWithTag("playlist_name_dialog_input").performTextInput("Lista Principal")
        composeRule.onNodeWithTag("playlist_name_dialog_confirm").performClick()
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithText("Lista Principal (0)").fetchSemanticsNodes().isNotEmpty()
        }

        // 5. Test Import Tab (Mode switcher + Paste M3U + Import button)
        openAdmTab("adm_nav_import")
        dismissActiveSnackbarIfAny()
        composeRule.onNodeWithTag("import_mode_text").performClick()
        composeRule.waitForIdle()
        val m3uSample =
            """
            #EXTM3U
            #EXTINF:-1 group-title="Esportes",Canal Esporte HD
            https://stream.example.com/esporte.m3u8
            #EXTINF:-1 group-title="Filmes",Cinema Brasil 4K
            https://stream.example.com/cinema.mp4
            #EXTINF:-1 group-title="Notícias",Canal Jornal
            https://stream.example.com/jornal.m3u8
            """.trimIndent()
        composeRule.onNodeWithTag("import_name_input").performTextReplacement("Fonte Teste")
        composeRule.onNodeWithTag("import_text_input").performTextReplacement(m3uSample)
        composeRule.onNodeWithTag("import_screen_list").performScrollToNode(hasTestTag("import_text_button"))
        dismissActiveSnackbarIfAny()
        composeRule.onNodeWithTag("import_text_button").assertIsEnabled().assertIsDisplayed().performClick()

        // Imported channels appear immediately on ImportScreen for testing/approval; then open Channels tab
        composeRule.waitUntil(timeoutMillis = 10000) {
            composeRule.onAllNodesWithTag("import_triage_section").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("import_screen_list").performScrollToNode(hasText("Canal Esporte HD"))
        composeRule.onNodeWithText("Canal Esporte HD").assertIsDisplayed()
        openAdmTab("adm_nav_channels")
        composeRule.waitUntil(timeoutMillis = 10000) {
            composeRule.onAllNodesWithTag("channels_lazy_list").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("channels_lazy_list").performScrollToNode(hasText("Cinema Brasil 4K"))
        composeRule.onNodeWithText("Cinema Brasil 4K").assertIsDisplayed()
        composeRule.onNodeWithTag("channels_lazy_list").performScrollToNode(hasText("Canal Jornal"))
        composeRule.onNodeWithText("Canal Jornal").assertIsDisplayed()
        composeRule.onNodeWithTag("channels_lazy_list").performScrollToNode(hasText("Canal Esporte HD"))

        // 6. Test Channels Tab buttons: Search, Source & Group Filter dialogs, Batch config dialog, Favorite, Add to Playlist, 3-state curation
        composeRule.onNodeWithTag("source_filter_chip").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Fechar").performClick()

        composeRule.onNodeWithTag("group_filter_chip").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Fechar").performClick()

        composeRule.onNodeWithTag("batch_test_open_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("start_batch_test_confirm_button").assertIsDisplayed()
        composeRule.onNodeWithText("Cancelar").performClick()

        composeRule.onNodeWithTag("channel_search_input").performTextInput("Esporte")
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithText("1 de 3 canais").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithContentDescription("Limpar busca").performClick()
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithText("3 de 3 canais").fetchSemanticsNodes().isNotEmpty()
        }

        dismissActiveSnackbarIfAny()

        // Favorite first channel & filter favorites
        composeRule.onAllNodesWithContentDescription("Favoritar").onFirst().performClick()
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithContentDescription("Remover favorito").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("favorites_filter_chip").performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithText("1 de 3 canais").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("favorites_filter_chip").performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithText("3 de 3 canais").fetchSemanticsNodes().isNotEmpty()
        }

        dismissActiveSnackbarIfAny()

        // Add channel to "Lista Principal" via picker dialog -> auto-marks channel as CurationStatus.ADDED
        composeRule.onAllNodesWithContentDescription("Adicionar à playlist").onFirst().performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("Lista Principal").onLast().performClick()
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithText("Adicionados (1)").fetchSemanticsNodes().isNotEmpty()
        }

        // Test 3-state separation filters (Adicionados / Pendentes / Não funciona / Todos)
        composeRule.onNodeWithTag("curation_filter_added").performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithText("1 de 3 canais").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("curation_filter_pending").performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithText("2 de 3 canais").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("curation_filter_all").performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithText("3 de 3 canais").fetchSemanticsNodes().isNotEmpty()
        }

        // 7. Test VOD Tab: Import HTML/RSS VOD catalog, filter Movies/Series/Direct, multi-select, and add to playlist
        openAdmTab("adm_nav_vod")
        composeRule.onNodeWithTag("vod_filter_movie").assertIsDisplayed()

        // Open VOD importer (since Cinema Brasil 4K MP4 came from M3U, totalVodCount may already be 1)
        if (composeRule.onAllNodesWithTag("vod_input_tab_paste").fetchSemanticsNodes().isEmpty()) {
            composeRule.onNodeWithTag("toggle_vod_importer_button").performClick()
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithTag("vod_input_tab_paste").performClick()
        composeRule.waitForIdle()
        val htmlCatalog =
            """
            <html><body>
              <a href="https://vod.example.com/Matrix.1999.1080p.mp4">Matrix (1999) 1080p</a>
              <a href="https://vod.example.com/Serie.S01E02.WEB-DL.mkv">Serie S01E02 1080p</a>
              <a href="https://tracker.example.com/details/123">Filme Externo 2024</a>
            </body></html>
            """.trimIndent()
        composeRule.onNodeWithTag("vod_paste_input").performTextReplacement(htmlCatalog)
        composeRule.onNodeWithTag("vod_screen_list").performScrollToNode(hasTestTag("vod_import_submit_button"))
        dismissActiveSnackbarIfAny()
        composeRule.onNodeWithTag("vod_import_submit_button").performClick()

        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithText("itens lidos", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("vod_screen_list").performScrollToNode(hasTestTag("vod_filter_series"))
        composeRule.onNodeWithTag("vod_filter_series").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("vod_filter_direct").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("vod_filter_direct").performScrollTo().performClick()
        composeRule.onNodeWithTag("vod_filter_all").performScrollTo().performClick()
        composeRule.waitForIdle()

        // Open VOD detail dialog and close
        dismissActiveSnackbarIfAny()
        composeRule.onNodeWithTag("vod_screen_list").performScrollToNode(hasText("Matrix (1999) 1080p"))
        composeRule.onNodeWithText("Matrix (1999) 1080p").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Fechar").performClick()

        // 8. Test Catalog Tab (TMDB UI tabs + search input)
        openAdmTab("adm_nav_catalog")
        composeRule.onNodeWithTag("catalog_tab_search").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tmdb_search_input").assertIsDisplayed()

        // 9. Return to Channels -> Play Channel -> Test PlayerPanel curation buttons!
        openAdmTab("adm_nav_channels")
        dismissActiveSnackbarIfAny()
        composeRule.onNodeWithTag("channels_lazy_list").performScrollToNode(hasText("Canal Jornal"))
        composeRule.onNodeWithText("Canal Jornal").performClick()
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithTag("curation_approve_button").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("player_play_pause_button").performClick()
        composeRule.onNodeWithTag("player_mute_button").performClick()
        composeRule.onNodeWithTag("curation_not_working_button").performClick()
        composeRule.onNodeWithTag("curation_skip_button").performClick()
        composeRule.onNodeWithTag("curation_next_button").performClick()
        composeRule.onNodeWithTag("curation_approve_button").performClick()

        // Close phone player if expanded so Playlists tab shows full management UI
        if (composeRule.onAllNodesWithTag("player_close_button").fetchSemanticsNodes().isNotEmpty()) {
            composeRule.onNodeWithTag("player_close_button").performClick()
        }

        // 10. Return to Playlists Tab -> verify entries, "Organizar ordem por divisões", "Montar melhores", "Montar com favoritos", and Delete Playlist
        openAdmTab("adm_nav_playlists")
        composeRule.onNodeWithTag("build_clean_playlist_button").assertIsDisplayed()
        composeRule.onNodeWithTag("playlists_screen_list").performScrollToNode(hasTestTag("export_m3u_button"))
        composeRule.onNodeWithTag("export_m3u_button").assertIsEnabled()
        composeRule.onNodeWithTag("share_m3u_button").assertIsEnabled()

        if (composeRule.onAllNodesWithTag("group_by_division_button").fetchSemanticsNodes().isNotEmpty()) {
            composeRule.onNodeWithTag("group_by_division_button").performClick()
        }

        // Scroll back to top actions and create playlist from favorites
        composeRule.onNodeWithTag("playlists_screen_list").performScrollToNode(hasTestTag("build_from_favorites_button"))
        composeRule.onNodeWithTag("build_from_favorites_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("playlist_name_dialog_confirm").performClick()
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithText("Meus Favoritos (1)").fetchSemanticsNodes().isNotEmpty()
        }

        // Delete "Meus Favoritos" playlist
        composeRule.onNodeWithTag("playlists_screen_list").performScrollToNode(hasTestTag("delete_playlist_button"))
        composeRule.onNodeWithTag("delete_playlist_button").performClick()
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithText("Meus Favoritos (1)").fetchSemanticsNodes().isEmpty()
        }
    }

    @Test
    fun `divisions export grouped group-title, reorder, and survive backup JSON roundtrip`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, MinhaTvDatabase::class.java).allowMainThreadQueries().build()
        try {
            val repo = TvRepository(context, db, db.minhaTvDao(), OkHttpClient())
            val m3u =
                """
                #EXTM3U
                #EXTINF:-1 group-title="Geral",Canal A
                https://stream.example.com/a.m3u8
                #EXTINF:-1 group-title="Geral",Canal B
                https://stream.example.com/b.m3u8
                """.trimIndent()
            repo.importFromText(m3u, "Lista", replaceExisting = false, skipDangerousLinks = true).getOrThrow()
            val channels = db.minhaTvDao().getAllChannelsSync()

            // Create playlist with pre-configured divisions
            val plId = repo.createCustomPlaylist("Minha Grade", listOf("Filmes", "Esportes"))
            assertTrue(repo.addDivisionToPlaylist(plId, "Infantil"))
            assertFalse(repo.addDivisionToPlaylist(plId, "filmes")) // case-insensitive duplicate ignored

            // Add channel A to Esportes, channel B to Filmes
            assertTrue(repo.addChannelToPlaylist(plId, channels[0], targetDivision = "Esportes"))
            assertTrue(repo.addChannelToPlaylist(plId, channels[1], targetDivision = "Filmes"))

            // Group by division order ("Filmes" came before "Esportes" in playlist divisions)
            repo.groupPlaylistEntriesByDivision(plId)
            val ordered = db.minhaTvDao().getPlaylistEntriesSync(plId)
            assertEquals("Filmes", ordered[0].customGroup)
            assertEquals("Esportes", ordered[1].customGroup)

            val exportedM3u = repo.buildPlaylistM3u(plId)
            assertTrue(exportedM3u.contains("group-title=\"Filmes\""))
            assertTrue(exportedM3u.contains("group-title=\"Esportes\""))

            // Export JSON backup and restore into clean state
            val backupJson = repo.exportBackupJson()
            repo.deleteCustomPlaylist(plId)
            assertEquals(0, db.minhaTvDao().getAllCustomPlaylists().size)

            repo.restoreBackupJson(backupJson).getOrThrow()
            val restoredPlaylists = db.minhaTvDao().getAllCustomPlaylists()
            assertEquals(1, restoredPlaylists.size)
            assertEquals(listOf("Filmes", "Esportes", "Infantil"), restoredPlaylists.first().divisionsList())
            assertEquals(2, db.minhaTvDao().getPlaylistEntriesSync(restoredPlaylists.first().id).size)
        } finally {
            db.close()
        }
    }

    @Test
    fun `room migrations 1 to 5 preserve existing data and add quality and curation columns`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration_test_${System.currentTimeMillis()}.db"
        val factory = FrameworkSQLiteOpenHelperFactory()
        val helper =
            factory.create(
                SupportSQLiteOpenHelper.Configuration.builder(context)
                    .name(dbName)
                    .callback(
                        object : SupportSQLiteOpenHelper.Callback(1) {
                            override fun onCreate(db: SupportSQLiteDatabase) {
                                db.execSQL(
                                    "CREATE TABLE IF NOT EXISTS `channels` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `sourceId` INTEGER NOT NULL, `name` TEXT NOT NULL, `url` TEXT NOT NULL, `logoUrl` TEXT NOT NULL, `groupTitle` TEXT NOT NULL, `tvgId` TEXT NOT NULL, `userAgent` TEXT NOT NULL, `referrer` TEXT NOT NULL, `rawExtinf` TEXT NOT NULL, `status` TEXT NOT NULL, `statusReason` TEXT NOT NULL, `latencyMs` INTEGER, `securityLevel` TEXT NOT NULL, `securitySummary` TEXT NOT NULL, `isFavorite` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)"
                                )
                                db.execSQL(
                                    "INSERT INTO `channels` (`id`, `sourceId`, `name`, `url`, `logoUrl`, `groupTitle`, `tvgId`, `userAgent`, `referrer`, `rawExtinf`, `status`, `statusReason`, `latencyMs`, `securityLevel`, `securitySummary`, `isFavorite`, `createdAt`, `updatedAt`) VALUES (1, 1, 'Canal Antigo', 'https://a.com/1.m3u8', '', 'TV', '', '', '', '', 'UNCHECKED', '', NULL, 'SAFE', '', 0, 1000, 1000)"
                                )
                                db.execSQL(
                                    "CREATE TABLE IF NOT EXISTS `custom_playlists` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `autoSyncUri` TEXT, `lastSyncedAt` INTEGER, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)"
                                )
                                db.execSQL(
                                    "INSERT INTO `custom_playlists` (`id`, `name`, `createdAt`, `updatedAt`) VALUES (1, 'Antiga', 1000, 1000)"
                                )
                            }

                            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
                        }
                    )
                    .build()
            )
        val rawDb = helper.writableDatabase
        MinhaTvDatabase.MIGRATION_1_2.migrate(rawDb)
        MinhaTvDatabase.MIGRATION_2_3.migrate(rawDb)
        MinhaTvDatabase.MIGRATION_3_4.migrate(rawDb)
        MinhaTvDatabase.MIGRATION_4_5.migrate(rawDb)
        val cursor = rawDb.query("SELECT name, divisionsRaw, epgUrl FROM custom_playlists WHERE id = 1")
        assertTrue(cursor.moveToFirst())
        assertEquals("Antiga", cursor.getString(0))
        assertEquals("", cursor.getString(1))
        assertEquals("", cursor.getString(2))
        cursor.close()
        val chCursor = rawDb.query("SELECT normKey, resolution, bestUrl, score, curationStatus FROM channels WHERE id = 1")
        assertTrue(chCursor.moveToFirst())
        assertEquals(5, chCursor.columnCount)
        assertEquals("PENDING", chCursor.getString(4))
        chCursor.close()
        rawDb.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun `curation status transitions, offline sync, and backup persistence work reliably`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, MinhaTvDatabase::class.java).allowMainThreadQueries().build()
        try {
            val repo = TvRepository(context, db, db.minhaTvDao(), OkHttpClient())
            val m3u =
                """
                #EXTM3U
                #EXTINF:-1 group-title="TV",Canal Um
                https://stream.example.com/1.m3u8
                #EXTINF:-1 group-title="TV",Canal Dois
                https://stream.example.com/2.m3u8
                #EXTINF:-1 group-title="TV",Canal Tres
                https://stream.example.com/3.m3u8
                """.trimIndent()
            repo.importFromText(m3u, "Minha Fonte", replaceExisting = false, skipDangerousLinks = true).getOrThrow()
            var channels = db.minhaTvDao().getAllChannelsSync()
            assertTrue(channels.all { it.curationStatus == CurationStatus.PENDING })

            val plId = repo.createCustomPlaylist("Minha Lista Salva")
            repo.addChannelToPlaylist(plId, channels[0])
            channels = db.minhaTvDao().getAllChannelsSync()
            assertEquals(CurationStatus.ADDED, channels[0].curationStatus)

            repo.setChannelCurationStatus(channels[1].id, CurationStatus.NOT_WORKING)
            channels = db.minhaTvDao().getAllChannelsSync()
            assertEquals(CurationStatus.NOT_WORKING, channels[1].curationStatus)
            assertEquals(ChannelStatus.OFFLINE, channels[1].status)
            assertEquals("Catalogado: Não funciona", channels[1].statusReason)

            repo.setChannelCurationStatus(channels[1].id, CurationStatus.PENDING)
            channels = db.minhaTvDao().getAllChannelsSync()
            assertEquals(CurationStatus.PENDING, channels[1].curationStatus)
            assertEquals(ChannelStatus.UNCHECKED, channels[1].status)

            repo.setChannelCurationStatus(channels[2].id, CurationStatus.NOT_WORKING)
            val backupJson = repo.exportBackupJson()
            db.clearAllTables()
            repo.restoreBackupJson(backupJson).getOrThrow()

            val restored = db.minhaTvDao().getAllChannelsSync().associateBy { it.name }
            assertEquals(CurationStatus.ADDED, restored["Canal Um"]?.curationStatus)
            assertEquals(CurationStatus.PENDING, restored["Canal Dois"]?.curationStatus)
            assertEquals(CurationStatus.NOT_WORKING, restored["Canal Tres"]?.curationStatus)
        } finally {
            db.close()
        }
    }

    @Test
    fun `m3u doctor inspects 4KB HLS master and TS streams, normalizes keys, scores, deduplicates, and exports EPG`() = runBlocking {
        // 1. Channel name normalization across quality & backup tags
        assertEquals("globo sp", M3uDoctorAnalyzer.normalizeChannelKey("Glóbo SP FHD"))
        assertEquals("globo sp", M3uDoctorAnalyzer.normalizeChannelKey("Globo SP HD Backup OP1"))
        assertEquals("sbt brasil", M3uDoctorAnalyzer.normalizeChannelKey("SBT Brasil 4K HEVC"))

        // 2. Master HLS variant resolution + score
        val masterM3u8 =
            """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=1200000,RESOLUTION=854x480
            low/playlist.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=5500000,RESOLUTION=1920x1080
            high/master_1080p.m3u8
            """.trimIndent().toByteArray()
        val hlsInspection =
            M3uDoctorAnalyzer.inspectStreamContent(
                bytes = masterM3u8,
                readCount = masterM3u8.size,
                contentType = "application/vnd.apple.mpegurl",
                finalUrl = "https://cdn.example.com/live/main.m3u8",
            )
        assertTrue(hlsInspection.isConfirmedStream)
        assertEquals("1920x1080", hlsInspection.resolution)
        assertEquals(5_500_000L, hlsInspection.bandwidth)
        assertEquals("https://cdn.example.com/live/high/master_1080p.m3u8", hlsInspection.bestUrl)
        assertEquals("1080p", M3uDoctorAnalyzer.formatResolutionBadge(hlsInspection.resolution))
        val hlsScore = M3uDoctorAnalyzer.computeQualityScore(120L, hlsInspection.resolution, hlsInspection.bandwidth)
        assertTrue(hlsScore > 90.0)

        // 3. MPEG-TS 0x47 sync byte check + HTML rejection
        val tsBytes = ByteArray(200)
        tsBytes[0] = 0x47
        tsBytes[188] = 0x47
        val tsInspection = M3uDoctorAnalyzer.inspectStreamContent(tsBytes, tsBytes.size, "application/octet-stream", "http://x/1")
        assertTrue(tsInspection.isConfirmedStream)
        assertEquals("MPEG-TS", tsInspection.streamKindLabel)

        val htmlBytes = "<!DOCTYPE html><html><body>Login</body></html>".toByteArray()
        val htmlInspection = M3uDoctorAnalyzer.inspectStreamContent(htmlBytes, htmlBytes.size, "text/html", "http://x/2")
        assertFalse(htmlInspection.isConfirmedStream)
        assertTrue(htmlInspection.isHtmlPage)

        // 4. Smart clean playlist builder + smart deduplication + EPG url-tvg export
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, MinhaTvDatabase::class.java).allowMainThreadQueries().build()
        try {
            val repo = TvRepository(context, db, db.minhaTvDao(), OkHttpClient())
            val m3u =
                """
                #EXTM3U
                #EXTINF:-1 group-title="Abertos",Globo SP HD
                https://cdn.example.com/globo_sd.m3u8
                #EXTINF:-1 group-title="Abertos",Globo SP FHD
                https://cdn.example.com/globo_fhd.m3u8
                #EXTINF:-1 group-title="Esportes",Sportv HD
                https://cdn.example.com/sportv_off.m3u8
                """.trimIndent()
            repo.importFromText(m3u, "Fonte M3U", replaceExisting = false, skipDangerousLinks = true).getOrThrow()
            val all = db.minhaTvDao().getAllChannelsSync()
            // Mark first Online low score, second Online high score + bestUrl, third Offline
            db.minhaTvDao().updateChannelCheckResult(
                channelId = all[0].id,
                status = ChannelStatus.ONLINE,
                reason = "OK",
                latencyMs = 450L,
                securityLevel = all[0].securityLevel,
                securitySummary = all[0].securitySummary,
                resolution = "854x480",
                bandwidth = 1_200_000L,
                bestUrl = "",
                score = 62.6,
            )
            db.minhaTvDao().updateChannelCheckResult(
                channelId = all[1].id,
                status = ChannelStatus.ONLINE,
                reason = "OK",
                latencyMs = 95L,
                securityLevel = all[1].securityLevel,
                securitySummary = all[1].securitySummary,
                resolution = "1920x1080",
                bandwidth = 5_500_000L,
                bestUrl = "https://cdn.example.com/globo_1080p_variant.m3u8",
                score = 98.5,
            )
            db.minhaTvDao().updateChannelCheckResult(
                channelId = all[2].id,
                status = ChannelStatus.OFFLINE,
                reason = "Timeout",
                latencyMs = null,
                securityLevel = all[2].securityLevel,
                securitySummary = all[2].securitySummary,
            )

            // Build clean playlist -> keeps only highest-score "Globo SP FHD" (1 channel, not offline, not inferior duplicate)
            val (cleanId, cleanCount) = repo.createCleanPlaylistFromBestChannels("Lista Limpa", minScore = 50.0).getOrThrow()
            assertEquals(1, cleanCount)
            repo.setPlaylistEpgUrl(cleanId, "https://epg.example.com/guia.xml")

            val exportedM3u = repo.buildPlaylistM3u(cleanId)
            assertTrue(exportedM3u.startsWith("#EXTM3U url-tvg=\"https://epg.example.com/guia.xml\""))
            assertTrue(exportedM3u.contains("https://cdn.example.com/globo_1080p_variant.m3u8"))
            assertFalse(exportedM3u.contains("globo_sd"))
            assertFalse(exportedM3u.contains("sportv_off"))

            // Smart removeDuplicatesFromPlaylist on a manual list containing both HD and FHD variants
            val manualId = repo.createCustomPlaylist("Manual")
            repo.addChannelToPlaylist(manualId, db.minhaTvDao().getAllChannelsSync()[0])
            repo.addChannelToPlaylist(manualId, db.minhaTvDao().getAllChannelsSync()[1])
            val removed = repo.removeDuplicatesFromPlaylist(manualId)
            assertEquals(1, removed)
            val remaining = db.minhaTvDao().getPlaylistEntriesSync(manualId)
            assertEquals(1, remaining.size)
            assertEquals("Globo SP FHD", remaining.first().customName)
        } finally {
            db.close()
        }
    }
}
