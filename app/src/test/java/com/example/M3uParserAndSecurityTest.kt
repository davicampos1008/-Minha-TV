package com.example

import com.example.data.local.ChannelEntity
import com.example.data.local.CustomPlaylistEntity
import com.example.data.local.CustomPlaylistEntryEntity
import com.example.data.local.PlaylistSourceEntity
import com.example.data.model.ChannelStatus
import com.example.data.model.ExportChannel
import com.example.data.model.SecurityLevel
import com.example.domain.BackupManager
import com.example.domain.BackupPayload
import com.example.domain.LinkSecurityAnalyzer
import com.example.domain.M3uParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class M3uParserAndSecurityTest {

    @Test
    fun `parses valid m3u with metadata and headers`() {
        val raw =
            """
            #EXTM3U
            #EXTINF:-1 tvg-id="espn.br" tvg-logo="https://cdn.example.com/espn.png" group-title="Esportes",ESPN Brasil HD
            #EXTVLCOPT:http-user-agent=CustomPlayer/2.0
            #EXTVLCOPT:http-referrer=https://portal.example.com/
            https://stream.example.com/live/espn.m3u8
            #EXTINF:-1,Canal Pipe
            http://192.168.1.50:8080/live/ch2.ts|User-Agent=PipeUA&Referer=http://ref.local
            """.trimIndent()

        val result = M3uParser.parse(raw)
        assertTrue(result.isValid)
        assertEquals(2, result.channels.size)

        val ch1 = result.channels[0]
        assertEquals("ESPN Brasil HD", ch1.name)
        assertEquals("Esportes", ch1.groupTitle)
        assertEquals("espn.br", ch1.tvgId)
        assertEquals("https://cdn.example.com/espn.png", ch1.logoUrl)
        assertEquals("CustomPlayer/2.0", ch1.userAgent)
        assertEquals("https://portal.example.com/", ch1.referrer)
        assertEquals(SecurityLevel.SAFE, ch1.securityReport.level)

        val ch2 = result.channels[1]
        assertEquals("Canal Pipe", ch2.name)
        assertEquals("Sem grupo", ch2.groupTitle)
        assertEquals("http://192.168.1.50:8080/live/ch2.ts", ch2.url)
        assertEquals("PipeUA", ch2.userAgent)
        assertEquals("http://ref.local", ch2.referrer)
        assertEquals(SecurityLevel.WARNING, ch2.securityReport.level)
    }

    @Test
    fun `rejects html page and empty playlist with clear error`() {
        val html = "<!doctype html><html><body>Login required</body></html>"
        val htmlResult = M3uParser.parse(html)
        assertFalse(htmlResult.isValid)
        assertTrue(htmlResult.errorMessage!!.contains("HTML"))

        val emptyResult = M3uParser.parse("   \n  ")
        assertFalse(emptyResult.isValid)
    }

    @Test
    fun `link security analyzer detects apk exe javascript and html response`() {
        assertEquals(
            SecurityLevel.DANGEROUS,
            LinkSecurityAnalyzer.analyzeUrl("https://evil.example.com/app_update.apk").level,
        )
        assertEquals(
            SecurityLevel.DANGEROUS,
            LinkSecurityAnalyzer.analyzeUrl("javascript:alert(1)").level,
        )
        assertEquals(
            SecurityLevel.DANGEROUS,
            LinkSecurityAnalyzer.analyzeUrl("https://user:pass@fake.example.com/live.m3u8").level,
        )
        assertEquals(
            SecurityLevel.DANGEROUS,
            LinkSecurityAnalyzer.analyzeHttpResponse(
                originalUrl = "https://cdn.example.com/stream.m3u8",
                finalUrl = "https://cdn.example.com/payload.apk",
                contentType = "application/vnd.android.package-archive",
                bodyPreview = null,
            ).level,
        )
        assertEquals(
            SecurityLevel.SAFE,
            LinkSecurityAnalyzer.analyzeUrl("https://cdn.example.com/live/master.m3u8").level,
        )
    }

    @Test
    fun `serializes m3u and roundtrips backup json`() {
        val exported =
            M3uParser.serializePlaylist(
                listOf(
                    ExportChannel(
                        name = "TV Cultura",
                        url = "https://example.com/cultura.m3u8",
                        logoUrl = "https://example.com/logo.png",
                        groupTitle = "Cultura",
                        tvgId = "cultura.br",
                        userAgent = "MinhaTV",
                        referrer = "https://example.com",
                    )
                )
            )
        assertTrue(exported.startsWith("#EXTM3U"))
        assertTrue(exported.contains("#EXTVLCOPT:http-user-agent=MinhaTV"))

        val payload =
            BackupPayload(
                sources = listOf(PlaylistSourceEntity(id = 1, name = "Fonte 1", sourceUrl = "https://example.com/list.m3u")),
                channels =
                    listOf(
                        ChannelEntity(
                            id = 10,
                            sourceId = 1,
                            name = "TV Cultura",
                            url = "https://example.com/cultura.m3u8",
                            logoUrl = "",
                            groupTitle = "Cultura",
                            tvgId = "cultura.br",
                            userAgent = "",
                            referrer = "",
                            rawExtinf = "",
                            status = ChannelStatus.ONLINE,
                            isFavorite = true,
                        )
                    ),
                customPlaylists = listOf(CustomPlaylistEntity(id = 5, name = "Favoritos")),
                customPlaylistEntries =
                    listOf(
                        CustomPlaylistEntryEntity(
                            id = 1,
                            playlistId = 5,
                            channelId = 10,
                            customName = "TV Cultura",
                            customGroup = "Cultura",
                            customLogoUrl = "",
                            sortOrder = 0,
                        )
                    ),
            )
        val json = BackupManager.toJson(payload)
        val restored = BackupManager.fromJson(json).getOrThrow()
        assertEquals(1, restored.channels.size)
        assertEquals("TV Cultura", restored.channels.first().name)
        assertTrue(restored.channels.first().isFavorite)
        assertEquals(1, restored.customPlaylists.size)
        assertEquals(1, restored.customPlaylistEntries.size)
    }
}
