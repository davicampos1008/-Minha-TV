package com.example

import com.example.domain.VodLinkKind
import com.example.domain.VodMediaType
import com.example.domain.VodRepositoryParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VodRepositoryParserTest {

    @Test
    fun `parses RSS feed with direct enclosure and series metadata`() {
        val rss = """
            <?xml version="1.0" encoding="UTF-8"?>
            <rss version="2.0" xmlns:media="http://search.yahoo.com/mrss/">
              <channel>
                <title>Acervo Pessoal</title>
                <item>
                  <title>Aventura.No.Espaco.2025.1080p.WEB-DL</title>
                  <category>Ficção</category>
                  <description>Sinopse de teste com 2.4 GB</description>
                  <enclosure url="https://cdn.example.com/movies/aventura.mp4" length="2576980377" type="video/mp4"/>
                  <media:thumbnail url="https://cdn.example.com/posters/aventura.jpg"/>
                </item>
                <item>
                  <title>Serie.Legal.S02E05.4K</title>
                  <link>https://tracker.example.org/torrent/12345/serie.torrent</link>
                  <category>Séries</category>
                </item>
              </channel>
            </rss>
        """.trimIndent()

        val result = VodRepositoryParser.parse(rss)
        assertTrue(result.isValid)
        assertEquals(2, result.items.size)

        val movie = result.items[0]
        assertEquals(VodMediaType.MOVIE, movie.mediaType)
        assertEquals(VodLinkKind.DIRECT_STREAM, movie.linkKind)
        assertEquals("2025", movie.year)
        assertTrue(movie.quality.contains("1080P"))
        assertEquals("https://cdn.example.com/posters/aventura.jpg", movie.posterUrl)

        val series = result.items[1]
        assertEquals(VodMediaType.SERIES, series.mediaType)
        assertEquals(VodLinkKind.EXTERNAL_LINK, series.linkKind)
        assertEquals("S02E05", series.seasonEpisode)
    }

    @Test
    fun `parses JSON catalog and classifies direct vs external links`() {
        val json = """
            {
              "items": [
                {
                  "title": "Documentario Natureza 2024 4K",
                  "url": "/streams/natureza.m3u8",
                  "poster": "/img/nat.jpg",
                  "category": "Documentários",
                  "overview": "Vida selvagem em alta definição.",
                  "size": "3.1 GB"
                },
                {
                  "title": "Outro.Titulo.2023.BluRay",
                  "url": "magnet:?xt=urn:btih:1234567890abcdef&dn=Outro+Titulo",
                  "category": "Filmes"
                }
              ]
            }
        """.trimIndent()

        val result = VodRepositoryParser.parse(json, baseUrl = "https://acervo.example.com/api/list.json")
        assertTrue(result.isValid)
        assertEquals(2, result.items.size)
        assertEquals("https://acervo.example.com/streams/natureza.m3u8", result.items[0].url)
        assertEquals(VodLinkKind.DIRECT_STREAM, result.items[0].linkKind)
        assertEquals("3.1 GB", result.items[0].fileSize)
        assertEquals(VodLinkKind.EXTERNAL_LINK, result.items[1].linkKind)
    }

    @Test
    fun `parses HTML directory index and skips navigation noise`() {
        val html = """
            <!doctype html>
            <html>
              <body>
                <a href="/login">Login</a>
                <a href="Filme.Exemplo.2024.1080p.mp4">Filme.Exemplo.2024.1080p.mp4</a>
                <a href="/torrent/9988/Serie.Nova.S01E03.720p">Serie.Nova.S01E03.720p (1.2 GB)</a>
              </body>
            </html>
        """.trimIndent()

        val result = VodRepositoryParser.parse(html, baseUrl = "https://files.example.org/vod/")
        assertTrue(result.isValid)
        assertEquals(2, result.items.size)
        assertEquals("https://files.example.org/vod/Filme.Exemplo.2024.1080p.mp4", result.items[0].url)
        assertEquals(VodLinkKind.DIRECT_STREAM, result.items[0].linkKind)
        assertEquals("https://files.example.org/torrent/9988/Serie.Nova.S01E03.720p", result.items[1].url)
        assertEquals("S01E03", result.items[1].seasonEpisode)
        assertEquals("1.2 GB", result.items[1].fileSize)
    }

    @Test
    fun `detects login form when HTML page requires authentication`() {
        val html = """
            <html><body>
              <form action="/user/login" method="post">
                <input type="text" name="username"/>
                <input type="password" name="password"/>
                <button type="submit">Entrar</button>
              </form>
            </body></html>
        """.trimIndent()

        val result = VodRepositoryParser.parse(html)
        assertFalse(result.isValid)
        assertTrue(result.errorMessage.orEmpty().contains("login", ignoreCase = true))
    }

    @Test
    fun `detects VOD items inside M3U playlists`() {
        assertTrue(VodRepositoryParser.isM3uChannelVod("O Filme 2024", "Filmes", "http://host/play/123.mp4"))
        assertTrue(VodRepositoryParser.isM3uChannelVod("Minha Serie S03E01", "Entretenimento", "http://host/series/999"))
        assertFalse(VodRepositoryParser.isM3uChannelVod("Globo SP HD", "TV Aberta", "http://host/live/globo.m3u8"))
    }

    @Test
    fun `extractBatchInput classifies Stremio addons, M3U VOD, Archive, GitHub, direct media, and portal hints`() {
        val mixedText =
            """
            https://v3-cinemeta.strem.io/manifest.json catálogo IMDb
            https://opensubtitles-v3.strem.io/manifest.json legendas
            https://v3-cinemeta.strem.io
            https://archive.org/details/movies
            https://example.org/catalog/filmes.m3u
            https://cdn.example.org/videos/movie-hd.mp4
            https://real-debrid.com
            https://www.themoviedb.org/settings/api
            """.trimIndent()

        val batch = VodRepositoryParser.extractBatchInput(mixedText)
        assertFalse(batch.isRawDocument)
        assertTrue(batch.stremioAddonUrls.contains("https://v3-cinemeta.strem.io/manifest.json"))
        assertTrue(batch.stremioAddonUrls.contains("https://opensubtitles-v3.strem.io/manifest.json"))
        assertTrue(batch.directMediaUrls.contains("https://cdn.example.org/videos/movie-hd.mp4"))
        assertTrue(batch.remoteFeedUrls.contains("https://archive.org/details/movies"))
        assertTrue(batch.remoteFeedUrls.contains("https://example.org/catalog/filmes.m3u"))
        assertTrue(batch.serviceHintUrls.any { it.contains("real-debrid.com") })
        assertTrue(batch.serviceHintUrls.any { it.contains("themoviedb.org") })
    }

    @Test
    fun `StremioOnlineResolver parses manifest, virtual URLs, HTTP proxyHeaders streams, subtitles, and blocks unsafe URLs`() {
        val manifest =
            org.json.JSONObject(
                """
                {
                  "id": "org.example.addon",
                  "name": "Example VOD",
                  "resources": ["catalog", "stream", "subtitles"],
                  "catalogs": [
                    { "type": "movie", "id": "top", "name": "Popular" },
                    { "type": "series", "id": "top", "name": "Series" }
                  ]
                }
                """.trimIndent()
            )
        val info = com.example.domain.StremioOnlineResolver.parseManifestJson("https://addon.example.org/manifest.json", manifest)
        assertTrue(info.providesCatalog)
        assertTrue(info.providesStream)
        assertTrue(info.providesSubtitles)
        assertEquals(2, info.catalogs.size)

        val vUrl = com.example.domain.StremioOnlineResolver.buildVirtualUrl("series", "tt0944947", 1, 2)
        assertEquals("stremio://series/tt0944947:1:2", vUrl)
        val parsedRef = com.example.domain.StremioOnlineResolver.parseVirtualUrl(vUrl)
        assertEquals("series", parsedRef?.mediaType)
        assertEquals("tt0944947", parsedRef?.imdbId)
        assertEquals(1, parsedRef?.season)
        assertEquals(2, parsedRef?.episode)

        val streamsJson =
            org.json.JSONArray(
                """
                [
                  {
                    "name": "WebStream 1080p",
                    "title": "Dual Audio PT-BR 1080p",
                    "url": "https://stream.example.org/video/1080.mp4",
                    "behaviorHints": {
                      "proxyHeaders": {
                        "request": {
                          "Referer": "https://player.example.org/"
                        }
                      }
                    }
                  },
                  {
                    "name": "P2P 4K",
                    "title": "Movie 2160p",
                    "infoHash": "0123456789abcdef0123456789abcdef01234567",
                    "fileIdx": 1
                  },
                  {
                    "name": "Blocked Local",
                    "url": "http://127.0.0.1:8080/internal.mp4"
                  }
                ]
                """.trimIndent()
            )
        val parsedStreams = com.example.domain.StremioOnlineResolver.parseStreamsArray("addon.example.org", streamsJson)
        assertEquals(2, parsedStreams.size)
        assertTrue(parsedStreams[0].isDirectHttp)
        assertTrue(parsedStreams[0].isPortuguese)
        assertEquals("https://player.example.org/", parsedStreams[0].extraHeaders["Referer"])
        assertFalse(parsedStreams[1].isDirectHttp)
        assertTrue(parsedStreams[1].streamUrl.startsWith("magnet:?xt=urn:btih:"))
        assertEquals(1, parsedStreams[1].fileIdx)

        val subsJson =
            org.json.JSONArray(
                """
                [
                  { "id": "1", "lang": "pob", "url": "https://subs.example.org/ptbr.srt" },
                  { "id": "2", "lang": "eng", "url": "https://subs.example.org/en.srt" }
                ]
                """.trimIndent()
            )
        val parsedSubs = com.example.domain.StremioOnlineResolver.parseSubtitlesArray("opensubtitles", subsJson)
        assertEquals(2, parsedSubs.size)
        assertEquals("pob", parsedSubs[0].languageCode)

        assertFalse(com.example.domain.StremioOnlineResolver.isSafeExternalHttpUrl("http://127.0.0.1/test.mp4"))
        assertFalse(com.example.domain.StremioOnlineResolver.isSafeExternalHttpUrl("file:///etc/passwd"))
        assertTrue(com.example.domain.StremioOnlineResolver.isSafeExternalHttpUrl("https://cdn.example.org/film.mp4"))
    }
}
