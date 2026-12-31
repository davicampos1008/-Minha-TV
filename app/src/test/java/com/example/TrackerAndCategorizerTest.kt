package com.example

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.ChannelEntity
import com.example.data.local.MinhaTvDatabase
import com.example.data.repository.TvRepository
import com.example.domain.ContentCategorizer
import com.example.domain.TrackerAuthCredentials
import com.example.domain.TrackerCatalogResolver
import com.example.domain.VodLinkKind
import com.example.domain.VodMediaType
import com.example.domain.VodRepositoryParser
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TrackerAndCategorizerTest {

    private lateinit var db: MinhaTvDatabase
    private lateinit var repo: TvRepository

    @Before
    fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, MinhaTvDatabase::class.java).allowMainThreadQueries().build()
        repo = TvRepository(ctx, db, db.minhaTvDao(), OkHttpClient())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `batch extractor routes public and private trackers to actionable remote feeds`() {
        val pasted =
            """
            https://1337x.to
            https://torrentgalaxy.to
            https://yts.mx
            https://eztv.re
            https://rutracker.org
            https://thepiratebay.org
            https://torrentleech.org
            https://privatehd.to
            https://filelist.io
            https://beyond-hd.me
            https://real-debrid.com
            """.trimIndent()

        val batch = VodRepositoryParser.extractBatchInput(pasted)
        assertTrue(batch.remoteFeedUrls.contains("https://torrentgalaxy.to"))
        assertTrue(batch.remoteFeedUrls.contains("https://yts.mx"))
        assertTrue(batch.remoteFeedUrls.contains("https://1337x.to"))
        assertTrue(batch.remoteFeedUrls.contains("https://eztv.re"))
        assertTrue(batch.remoteFeedUrls.contains("https://rutracker.org"))
        assertTrue(batch.remoteFeedUrls.contains("https://thepiratebay.org"))
        assertTrue(batch.remoteFeedUrls.contains("https://torrentleech.org"))
        assertTrue(batch.remoteFeedUrls.contains("https://privatehd.to"))
        assertTrue(batch.remoteFeedUrls.contains("https://filelist.io"))
        assertTrue(batch.remoteFeedUrls.contains("https://beyond-hd.me"))
        // Debrid homepage remains a service hint, not a tracker feed
        assertTrue(batch.serviceHintUrls.contains("https://real-debrid.com"))
    }

    @Test
    fun `parses YTS, EZTV, ApiBay, FileList, Beyond-HD and Knaben tracker catalogs`() {
        val ytsJson =
            """
            {
              "data": {
                "movies": [
                  {
                    "title_english": "Dune Part Two",
                    "year": 2024,
                    "imdb_code": "tt15239678",
                    "large_cover_image": "https://img.yts.mx/dune2.jpg",
                    "genres": ["Action", "Sci-Fi"],
                    "summary": "Paul Atreides unites with the Fremen.",
                    "torrents": [
                      { "hash": "0123456789abcdef0123456789abcdef01234567", "quality": "1080p", "size": "2.4 GB" }
                    ]
                  }
                ]
              }
            }
            """.trimIndent()
        val ytsItems = TrackerCatalogResolver.parseYtsMoviesJson(ytsJson)
        assertEquals(1, ytsItems.size)
        assertEquals("Dune Part Two", ytsItems[0].title)
        assertEquals("https://img.yts.mx/dune2.jpg", ytsItems[0].posterUrl)
        assertEquals(VodMediaType.MOVIE, ytsItems[0].mediaType)
        assertEquals(VodLinkKind.DIRECT_STREAM, ytsItems[0].linkKind)
        assertTrue(ytsItems[0].url.startsWith("magnet:?xt=urn:btih:0123456789abcdef0123456789abcdef01234567"))

        val eztvJson =
            """
            {
              "torrents": [
                {
                  "title": "The.Last.of.Us.S02E01.1080p.WEB.h264",
                  "hash": "abcdef0123456789abcdef0123456789abcdef01",
                  "imdb_id": "3581920",
                  "season": "2",
                  "episode": "1",
                  "size_bytes": "1610612736",
                  "large_screenshot": "//ezimg.ch/thumbs/tlou.jpg"
                }
              ]
            }
            """.trimIndent()
        val eztvItems = TrackerCatalogResolver.parseEztvJson(eztvJson)
        assertEquals(1, eztvItems.size)
        assertEquals(VodMediaType.SERIES, eztvItems[0].mediaType)
        assertEquals("S02E01", eztvItems[0].seasonEpisode)
        assertEquals("https://ezimg.ch/thumbs/tlou.jpg", eztvItems[0].posterUrl)

        val apiBayJson =
            """
            [
              {
                "name": "Interstellar.2014.2160p.4K.BluRay",
                "info_hash": "fedcba9876543210fedcba9876543210fedcba98",
                "size": "4294967296",
                "seeders": "412",
                "imdb": "tt0816692"
              }
            ]
            """.trimIndent()
        val tpbItems = TrackerCatalogResolver.parseApiBayJson(apiBayJson, VodMediaType.MOVIE)
        assertEquals(1, tpbItems.size)
        assertTrue(tpbItems[0].url.startsWith("magnet:?xt=urn:btih:fedcba9876543210"))
        assertTrue(tpbItems[0].synopsis.contains("tt0816692"))

        val fileListJson =
            """
            [
              {
                "name": "Oppenheimer.2023.1080p.BluRay",
                "download_link": "https://filelist.io/download.php?id=99&passkey=abc123",
                "category": "Filme HD",
                "imdb": "tt15398776",
                "size": 3221225472
              }
            ]
            """.trimIndent()
        val flItems = TrackerCatalogResolver.parseFileListJson(fileListJson)
        assertEquals(1, flItems.size)
        assertEquals(VodMediaType.MOVIE, flItems[0].mediaType)

        val bhdJson =
            """
            {
              "results": [
                {
                  "name": "Severance.S02E03.1080p.WEB-DL",
                  "info_hash": "111122223333444455556666777788889999aaaa",
                  "category": "TV",
                  "imdb_id": "tt11280740",
                  "size": 2147483648
                }
              ]
            }
            """.trimIndent()
        val bhdItems = TrackerCatalogResolver.parseBeyondHdJson(bhdJson)
        assertEquals(1, bhdItems.size)
        assertEquals(VodMediaType.SERIES, bhdItems[0].mediaType)

        val knabenJson =
            """
            {
              "hits": [
                {
                  "title": "Inception.2010.1080p.BluRay",
                  "hash": "aaaa1111bbbb2222cccc3333dddd4444eeee5555",
                  "bytes": 2684354560,
                  "seeders": 250,
                  "cachedOrigin": "TorrentGalaxy"
                }
              ]
            }
            """.trimIndent()
        val knabenItems = TrackerCatalogResolver.parseKnabenJson(knabenJson, "TorrentGalaxy", onlyMovies = true)
        assertEquals(1, knabenItems.size)
        assertTrue(knabenItems[0].url.startsWith("magnet:?xt=urn:btih:aaaa1111"))
    }

    @Test
    fun `parses Torznab RSS attributes and UNIT3D JSON catalogs`() {
        val torznabXml =
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <rss version="2.0" xmlns:torznab="http://torznab.com/schemas/2015/feed">
              <channel>
                <title>Jackett Private Feed</title>
                <item>
                  <title>The.Matrix.1999.1080p.BluRay</title>
                  <link>https://private.example.org/details/1</link>
                  <torznab:attr name="infohash" value="0123456789abcdef0123456789abcdef01234567"/>
                  <torznab:attr name="coverurl" value="https://img.example.org/matrix.jpg"/>
                  <torznab:attr name="imdb" value="0133093"/>
                  <torznab:attr name="size" value="2147483648"/>
                </item>
              </channel>
            </rss>
            """.trimIndent()

        val parsedXml = VodRepositoryParser.parse(torznabXml)
        assertTrue(parsedXml.isValid)
        assertEquals(1, parsedXml.items.size)
        assertTrue(parsedXml.items[0].url.startsWith("magnet:?xt=urn:btih:0123456789abcdef"))
        assertEquals("https://img.example.org/matrix.jpg", parsedXml.items[0].posterUrl)

        val unit3dJson =
            """
            {
              "data": [
                {
                  "attributes": {
                    "name": "Blade.Runner.2049.2017.2160p.WEB-DL",
                    "info_hash": "9999888877776666555544443333222211110000",
                    "poster": "https://img.example.org/br2049.jpg",
                    "category": "Movies",
                    "size": 5368709120
                  }
                }
              ]
            }
            """.trimIndent()
        val parsedUnit = VodRepositoryParser.parse(unit3dJson)
        assertTrue(parsedUnit.isValid)
        assertEquals(1, parsedUnit.items.size)
        assertTrue(parsedUnit.items[0].url.startsWith("magnet:?xt=urn:btih:9999888877776666"))
        assertEquals("https://img.example.org/br2049.jpg", parsedUnit.items[0].posterUrl)
    }

    @Test
    fun `tracker credentials sanitize CRLF and redact sensitive tokens in URLs`() {
        val creds =
            TrackerAuthCredentials(
                cookie = "uid=42\r\nX-Injected: evil",
                apiKeyOrPasskey = "secret_key_99\n",
                username = "alice\r",
            )
        val encoded = creds.encodeForStorage()
        val decoded = TrackerAuthCredentials.decodeFromStorage(encoded)
        assertFalse(decoded.cookie.contains("\r"))
        assertFalse(decoded.cookie.contains("\n"))
        assertEquals("secret_key_99", decoded.apiKeyOrPasskey)
        assertEquals("alice", decoded.username)

        val redactedTl = TrackerCatalogResolver.redactSensitiveUrl("https://rss.torrentleech.org/abcdef1234567890")
        assertFalse(redactedTl.contains("abcdef1234567890"))
        assertTrue(redactedTl.contains("***"))

        val redactedQuery = TrackerCatalogResolver.redactSensitiveUrl("https://filelist.io/api.php?username=bob&passkey=SUPERSECRET99&action=latest")
        assertFalse(redactedQuery.contains("SUPERSECRET99"))
        assertTrue(redactedQuery.contains("passkey=***"))
    }

    @Test
    fun `ContentCategorizer consolidates messy M3U groups and channel names into clean folders`() {
        assertEquals("TV Aberta", ContentCategorizer.categorize("Globo SP HD", "BR | SP • Abertos"))
        assertEquals("Esportes", ContentCategorizer.categorize("ESPN Brasil 2", "Sports;General"))
        assertEquals("Notícias", ContentCategorizer.categorize("CNN Brasil", "Sem grupo"))
        assertEquals("Infantil", ContentCategorizer.categorize("Cartoon Network HD", "Kids;Animation"))
        assertEquals("Filmes", ContentCategorizer.categorize("Telecine Premium FHD", "Canais Diversos"))
        assertEquals("Séries", ContentCategorizer.categorize("Breaking Bad S01E01 1080p", "Tracker YTS", url = "magnet:?xt=urn:btih:abc"))
        assertEquals("Documentários", ContentCategorizer.categorize("Discovery Channel HD", "General;Undefined"))
        assertEquals("Música", ContentCategorizer.categorize("MTV Live HD", "Misc"))
        assertEquals("Religioso", ContentCategorizer.categorize("TV Aparecida", "Regional SP"))

        // Reuses matching user-created folder name when already present in playlist
        val reused =
            ContentCategorizer.resolveFolderForPlaylist(
                name = "SporTV 2 HD",
                rawGroup = "BR | Esportes FHD",
                existingPlaylistDivisions = listOf("Meus Esportes", "Meus Filmes"),
            )
        assertEquals("Meus Esportes", reused)
    }

    @Test
    fun `autoCategorizePlaylistEntries consolidates scattered saved channels into clean folders`() =
        runBlocking {
            val dao = db.minhaTvDao()
            val sourceId =
                dao.insertSource(
                    com.example.data.local.PlaylistSourceEntity(
                        name = "Fonte Teste",
                        sourceUrl = "https://ex.com/list.m3u",
                    ),
                )
            val playlistId = repo.createCustomPlaylist("Minha Lista")
            fun makeChannel(name: String, url: String, group: String) =
                ChannelEntity(
                    sourceId = sourceId,
                    name = name,
                    url = url,
                    logoUrl = "",
                    groupTitle = group,
                    tvgId = "",
                    userAgent = "",
                    referrer = "",
                    rawExtinf = "",
                )
            val channels =
                listOf(
                    makeChannel("Globo RJ HD", "https://ex.com/globo.m3u8", "BR | RJ 1"),
                    makeChannel("SBT SP FHD", "https://ex.com/sbt.m3u8", "BR | SP 2"),
                    makeChannel("ESPN 4 HD", "https://ex.com/espn.m3u8", "Sports | VIP 1"),
                    makeChannel("Premiere Clubes", "https://ex.com/prem.m3u8", "Futebol | BR 9"),
                    makeChannel("CNN Brasil Live", "https://ex.com/cnn.m3u8", "News;World"),
                    makeChannel("GloboNews HD", "https://ex.com/gn.m3u8", "Sem grupo"),
                    makeChannel("Cartoon Network", "https://ex.com/cn.m3u8", "Kids | 24h"),
                    makeChannel("Dune Part Two 2024", "https://ex.com/movies/dune.mp4", "VOD | 2024"),
                )
            val ids = dao.insertChannelsBatch(channels)
            // Simulate legacy messy playlist entries (8 entries in 8 different folders!)
            ids.forEachIndexed { idx, chId ->
                dao.insertPlaylistEntry(
                    com.example.data.local.CustomPlaylistEntryEntity(
                        playlistId = playlistId,
                        channelId = chId,
                        sortOrder = idx,
                        customName = channels[idx].name,
                        customGroup = channels[idx].groupTitle,
                        customLogoUrl = "",
                    ),
                )
            }

            val (moved, folderCount) = repo.autoCategorizePlaylistEntries(playlistId)
            assertTrue("Expected messy entries to be moved", moved >= 7)
            assertEquals("Expected 8 messy folders consolidated into 5 clean folders", 5, folderCount)

            val organized = repo.observePlaylistEntries(playlistId).first()
            val groupsByName = organized.associate { it.customName to it.customGroup }
            assertEquals("TV Aberta", groupsByName["Globo RJ HD"])
            assertEquals("TV Aberta", groupsByName["SBT SP FHD"])
            assertEquals("Esportes", groupsByName["ESPN 4 HD"])
            assertEquals("Esportes", groupsByName["Premiere Clubes"])
            assertEquals("Notícias", groupsByName["CNN Brasil Live"])
            assertEquals("Notícias", groupsByName["GloboNews HD"])
            assertEquals("Infantil", groupsByName["Cartoon Network"])
            assertEquals("Filmes", groupsByName["Dune Part Two 2024"])
        }
}
