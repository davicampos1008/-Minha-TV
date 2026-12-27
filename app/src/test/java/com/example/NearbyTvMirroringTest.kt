package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.example.domain.NearbyTvDevice
import com.example.domain.NearbyTvDiscoveryManager
import com.example.domain.TvDiscoveryProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NearbyTvMirroringTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `parses SSDP M-SEARCH response and filters Smart TV media renderers`() {
        val rawTvPacket =
            """
            HTTP/1.1 200 OK
            CACHE-CONTROL: max-age=1800
            LOCATION: http://192.168.1.42:9197/dmr
            SERVER: Linux/4.9 UPnP/1.0 Samsung-Tizen/6.5
            ST: urn:schemas-upnp-org:device:MediaRenderer:1
            USN: uuid:1234-5678::urn:schemas-upnp-org:device:MediaRenderer:1
            """.trimIndent()

        val parsed = NearbyTvDiscoveryManager.parseSsdpResponse(rawTvPacket, "192.168.1.42")
        assertNotNull(parsed)
        assertEquals("http://192.168.1.42:9197/dmr", parsed!!.location)
        assertEquals("192.168.1.42", parsed.sourceIp)
        assertTrue(NearbyTvDiscoveryManager.isTvOrMediaRendererAnnouncement(parsed))

        val routerPacket =
            """
            HTTP/1.1 200 OK
            LOCATION: http://192.168.1.1:5000/rootDesc.xml
            SERVER: OpenWRT/23.05 UPnP/1.1
            ST: urn:schemas-upnp-org:device:InternetGatewayDevice:1
            USN: uuid:router-1::urn:schemas-upnp-org:device:InternetGatewayDevice:1
            """.trimIndent()
        val parsedRouter = NearbyTvDiscoveryManager.parseSsdpResponse(routerPacket, "192.168.1.1")
        assertNotNull(parsedRouter)
        assertFalse(NearbyTvDiscoveryManager.isTvOrMediaRendererAnnouncement(parsedRouter!!))

        assertNull(NearbyTvDiscoveryManager.parseSsdpResponse("INVALID PACKET", "192.168.1.99"))
    }

    @Test
    fun `parses UPnP XML device description and resolves AVTransport controlURL`() {
        val xml =
            """
            <?xml version="1.0"?>
            <root xmlns="urn:schemas-upnp-org:device-1-0">
              <device>
                <friendlyName>Sala LG OLED &amp; TV</friendlyName>
                <manufacturer>LG Electronics</manufacturer>
                <modelName>OLED55C3PSA</modelName>
                <serviceList>
                  <service>
                    <serviceType>urn:schemas-upnp-org:service:RenderingControl:1</serviceType>
                    <controlURL>/upnp/control/RenderingControl1</controlURL>
                  </service>
                  <service>
                    <serviceType>urn:schemas-upnp-org:service:AVTransport:1</serviceType>
                    <controlURL>/upnp/control/AVTransport1</controlURL>
                  </service>
                </serviceList>
              </device>
            </root>
            """.trimIndent()

        val info =
            NearbyTvDiscoveryManager.parseUpnpDeviceDescription(
                xml = xml,
                baseUrl = "http://192.168.1.55:1998/desc/device.xml",
            )
        assertNotNull(info)
        assertEquals("Sala LG OLED & TV", info!!.friendlyName)
        assertEquals("LG Electronics", info.manufacturer)
        assertEquals("OLED55C3PSA", info.modelName)
        assertEquals("http://192.168.1.55:1998/upnp/control/AVTransport1", info.avTransportControlUrl)
    }

    @Test
    fun `merges duplicate TV announcements and prioritizes connected and Miracast devices`() {
        val dial =
            NearbyTvDevice(
                id = "tv_192_168_1_55_tv_sala",
                name = "TV Sala",
                ipAddress = "192.168.1.55",
                protocol = TvDiscoveryProtocol.DIAL_SMART_TV,
            )
        val dlna =
            NearbyTvDevice(
                id = "tv_192_168_1_55_tv_sala_lg",
                name = "TV Sala LG OLED",
                manufacturer = "LG",
                model = "C3",
                ipAddress = "192.168.1.55",
                protocol = TvDiscoveryProtocol.DLNA_UPNP,
                avTransportControlUrl = "http://192.168.1.55:1998/AVTransport",
            )
        val merged = NearbyTvDiscoveryManager.mergeDevices(dial, dlna)
        assertEquals("TV Sala LG OLED", merged.name)
        assertEquals(TvDiscoveryProtocol.DLNA_UPNP, merged.protocol)
        assertTrue(merged.supportsDirectDlnaCast)

        val miracast =
            NearbyTvDevice(
                id = "route_projetor",
                name = "Projetor Quarto",
                protocol = TvDiscoveryProtocol.MIRACAST_ROUTE,
                mediaRouteId = "route_projetor",
                isConnected = true,
            )
        val sorted = NearbyTvDiscoveryManager.sortDevices(listOf(merged, miracast))
        assertEquals("route_projetor", sorted.first().id)
    }

    @Test
    fun `builds valid XML-escaped DLNA SetAVTransportURI and Play SOAP envelopes`() {
        val setUri =
            NearbyTvDiscoveryManager.buildDlnaSetUriSoap(
                streamUrl = "https://cdn.example.com/live/stream.m3u8?token=abc&hd=1",
                title = "ESPN <HD> & Sports",
            )
        assertTrue(setUri.contains("SetAVTransportURI"))
        assertTrue(setUri.contains("https://cdn.example.com/live/stream.m3u8?token=abc&amp;hd=1"))
        assertTrue(setUri.contains("ESPN &amp;lt;HD&amp;gt; &amp;amp; Sports"))

        val play = NearbyTvDiscoveryManager.buildDlnaPlaySoap()
        assertTrue(play.contains("u:Play"))
        assertTrue(play.contains("<Speed>1</Speed>"))
    }

    @Test
    fun `watch screen cast button opens nearby TV mirroring dialog cleanly`() {
        // Select default Principal profile to enter Watch Mode
        composeRule.waitUntil(timeoutMillis = 6000L) {
            composeRule.onAllNodesWithTag("profile_card_Principal").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("profile_card_Principal").performClick()

        // Cast / Mirror button is visible in Netflix Watch header
        composeRule.waitUntil(timeoutMillis = 6000L) {
            composeRule.onAllNodesWithTag("watch_cast_button").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("watch_cast_button").assertIsDisplayed().performClick()

        // Dialog opens with rescan button, empty-state (no fake TVs), and system Cast CTA
        composeRule.waitUntil(timeoutMillis = 6000L) {
            composeRule.onAllNodesWithTag("tv_mirroring_dialog").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("tv_mirroring_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("tv_mirror_rescan_button").assertIsDisplayed()
        composeRule.onNodeWithTag("open_system_cast_settings_button").assertIsDisplayed()

        // Close dialog cleanly
        composeRule.onNodeWithTag("tv_mirror_close_button").performClick()
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithTag("tv_mirroring_dialog").fetchSemanticsNodes().isEmpty())
    }
}
