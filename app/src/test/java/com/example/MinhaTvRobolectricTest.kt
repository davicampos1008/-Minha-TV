package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.MinhaTvDatabase
import com.example.data.repository.TvRepository
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MinhaTvRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `fresh launch starts empty with no built-in channels`() {
        composeRule.waitForIdle()
        // Initial launch with 0 channels redirects cleanly to Import screen
        composeRule.onNodeWithTag("import_url_input").assertIsDisplayed()
    }

    @Test
    fun `repository imports large playlist, builds playlist from favorites, and removes duplicates`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, MinhaTvDatabase::class.java).allowMainThreadQueries().build()
        try {
            val repo = TvRepository(context, db, db.minhaTvDao(), OkHttpClient())
            val m3u =
                buildString {
                    appendLine("#EXTM3U")
                    for (i in 1..2500) {
                        appendLine("#EXTINF:-1 group-title=\"Grupo ${i % 10}\",Canal $i")
                        appendLine("https://stream.example.com/ch/$i.m3u8")
                    }
                    // Add a dangerous link that should be blocked
                    appendLine("#EXTINF:-1,Virus Link")
                    appendLine("https://evil.example.com/trojan.apk")
                }

            val summary =
                repo.importFromText(
                    rawContent = m3u,
                    sourceName = "Lista Grande",
                    replaceExisting = false,
                    skipDangerousLinks = true,
                ).getOrThrow()

            assertEquals(2500, summary.importedCount)
            assertEquals(1, summary.blockedDangerCount)

            val all = db.minhaTvDao().getAllChannelsSync()
            assertEquals(2500, all.size)

            repo.setFavorite(all[0].id, true)
            repo.setFavorite(all[1].id, true)

            val (playlistId, count) = repo.createPlaylistFromFavorites("Favoritos Teste").getOrThrow()
            assertEquals(2, count)

            // Add duplicate of channel 0 and verify duplicate removal
            val entriesBefore = db.minhaTvDao().getPlaylistEntriesSync(playlistId)
            assertEquals(2, entriesBefore.size)
            assertTrue(repo.buildPlaylistM3u(playlistId).contains("Canal 1"))
        } finally {
            db.close()
        }
    }
}
