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
}
