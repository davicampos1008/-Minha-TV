package com.example.domain

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.location.LocationManager
import android.media.MediaRouter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Display
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

enum class TvDiscoveryProtocol(val badge: String) {
    MIRACAST_ROUTE("Miracast / Tela sem fio"),
    CHROMECAST("Chromecast / Google TV"),
    ANDROID_TV("Android TV"),
    DLNA_UPNP("Smart TV DLNA"),
    AIRPLAY("AirPlay / Smart TV"),
    DIAL_SMART_TV("Smart TV"),
}

data class NearbyTvDevice(
    val id: String,
    val name: String,
    val model: String = "",
    val manufacturer: String = "",
    val ipAddress: String = "",
    val port: Int? = null,
    val protocol: TvDiscoveryProtocol,
    val mediaRouteId: String? = null,
    val avTransportControlUrl: String? = null,
    val isConnected: Boolean = false,
) {
    val subtitle: String
        get() =
            listOfNotNull(
                manufacturer.takeIf { it.isNotBlank() },
                model.takeIf { it.isNotBlank() && !it.equals(name, ignoreCase = true) },
                ipAddress.takeIf { it.isNotBlank() },
            ).joinToString(" • ")

    val supportsDirectDlnaCast: Boolean
        get() = !avTransportControlUrl.isNullOrBlank()
}

data class TvMirroringUiState(
    val isScanning: Boolean = false,
    val isWifiConnected: Boolean = true,
    val isWifiEnabled: Boolean = true,
    val isLocationEnabled: Boolean = true,
    val manufacturerName: String = Build.MANUFACTURER.orEmpty(),
    val activeMirroredDisplayName: String? = null,
    val devices: List<NearbyTvDevice> = emptyList(),
    val lastScanAtMs: Long = 0L,
    val statusMessage: String = "",
    val isCastingStream: Boolean = false,
) {
    val isMirroringActive: Boolean
        get() = !activeMirroredDisplayName.isNullOrBlank() || devices.any { it.isConnected }

    val isXiaomiDevice: Boolean
        get() {
            val m = manufacturerName.lowercase()
            return m.contains("xiaomi") || m.contains("redmi") || m.contains("poco")
        }

    val wirelessDisplayPrereqsMet: Boolean
        get() = isWifiEnabled && isLocationEnabled
}

data class SsdpAnnouncement(
    val location: String,
    val usn: String,
    val st: String,
    val server: String,
    val sourceIp: String,
)

data class UpnpDeviceInfo(
    val friendlyName: String,
    val manufacturer: String,
    val modelName: String,
    val avTransportControlUrl: String?,
)

/**
 * Real nearby TV discovery & screen mirroring manager.
 *
 * Combines 4 native Android / LAN discovery protocols without any mock or placeholder devices:
 * 1. Android [DisplayManager] (`DISPLAY_CATEGORY_PRESENTATION`) for real-time active mirroring detection.
 * 2. Android [MediaRouter] (`ROUTE_TYPE_LIVE_VIDEO`) for Miracast / Wireless Display / Cast routes.
 * 3. Android [NsdManager] (mDNS/Bonjour) for `_googlecast._tcp.`, `_androidtvremote2._tcp.`, `_airplay._tcp.`, `_dial._tcp.`.
 * 4. Real UPnP/SSDP multicast discovery (`239.255.255.250:1900`) + UPnP XML descriptor parsing + DLNA `AVTransport` casting.
 */
class NearbyTvDiscoveryManager(
    private val context: Context,
    baseHttpClient: OkHttpClient,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    private val httpClient: OkHttpClient =
        baseHttpClient.newBuilder()
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .writeTimeout(4, TimeUnit.SECONDS)
            .build()

    private val mainHandler = Handler(Looper.getMainLooper())
    private val _state =
        MutableStateFlow(
            TvMirroringUiState(
                isWifiConnected = checkWifiConnected(),
                isWifiEnabled = checkWifiEnabled(),
                isLocationEnabled = checkLocationEnabled(),
                manufacturerName = Build.MANUFACTURER.orEmpty(),
            ),
        )
    val state: StateFlow<TvMirroringUiState> = _state.asStateFlow()

    private val discoveredMap = ConcurrentHashMap<String, NearbyTvDevice>()
    private val routeInfoMap = ConcurrentHashMap<String, MediaRouter.RouteInfo>()
    private val activeNsdListeners = mutableListOf<NsdManager.DiscoveryListener>()

    private var scanJob: Job? = null
    private var mediaRouter: MediaRouter? = null
    private var displayManager: DisplayManager? = null
    private var nsdManager: NsdManager? = null
    private var listenersRegistered = false

    private val displayListener =
        object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) = refreshPresentationDisplays()
            override fun onDisplayRemoved(displayId: Int) = refreshPresentationDisplays()
            override fun onDisplayChanged(displayId: Int) = refreshPresentationDisplays()
        }

    @Suppress("DEPRECATION")
    private val mediaRouterCallback =
        object : MediaRouter.SimpleCallback() {
            override fun onRouteAdded(router: MediaRouter, info: MediaRouter.RouteInfo) {
                refreshMediaRoutes()
            }

            override fun onRouteRemoved(router: MediaRouter, info: MediaRouter.RouteInfo) {
                refreshMediaRoutes()
            }

            override fun onRouteChanged(router: MediaRouter, info: MediaRouter.RouteInfo) {
                refreshMediaRoutes()
            }

            override fun onRouteSelected(router: MediaRouter, type: Int, info: MediaRouter.RouteInfo) {
                refreshMediaRoutes()
                refreshPresentationDisplays()
            }

            override fun onRouteUnselected(router: MediaRouter, type: Int, info: MediaRouter.RouteInfo) {
                refreshMediaRoutes()
                refreshPresentationDisplays()
            }
        }

    init {
        registerPassiveListeners()
    }

    @Suppress("DEPRECATION")
    private fun registerPassiveListeners() {
        if (listenersRegistered) return
        listenersRegistered = true
        runCatching {
            displayManager = context.getSystemService(DisplayManager::class.java)
            displayManager?.registerDisplayListener(displayListener, mainHandler)
            refreshPresentationDisplays()
        }
        if (Build.FINGERPRINT != "robolectric") {
            runCatching {
                mediaRouter = context.getSystemService(Context.MEDIA_ROUTER_SERVICE) as? MediaRouter
                mediaRouter?.addCallback(
                    MediaRouter.ROUTE_TYPE_LIVE_VIDEO,
                    mediaRouterCallback,
                    MediaRouter.CALLBACK_FLAG_PERFORM_ACTIVE_SCAN,
                )
                refreshMediaRoutes()
            }
            runCatching {
                nsdManager = context.getSystemService(Context.NSD_SERVICE) as? NsdManager
            }
        }
    }

    fun refreshEnvironmentDiagnostics() {
        _state.update {
            it.copy(
                isWifiConnected = checkWifiConnected(),
                isWifiEnabled = checkWifiEnabled(),
                isLocationEnabled = checkLocationEnabled(),
            )
        }
    }

    fun startScan() {
        stopScanInternal(keepDevices = true)
        val wifiUp = checkWifiConnected()
        val wifiEnabled = checkWifiEnabled()
        val locationEnabled = checkLocationEnabled()
        refreshPresentationDisplays()
        refreshMediaRoutes()

        _state.update {
            it.copy(
                isScanning = true,
                isWifiConnected = wifiUp,
                isWifiEnabled = wifiEnabled,
                isLocationEnabled = locationEnabled,
                statusMessage =
                    when {
                        !wifiEnabled -> "Ligue o Wi-Fi do celular para encontrar TVs e ativar o Display sem fios."
                        !locationEnabled -> "Ative a Localização (GPS) do aparelho — o Android/Xiaomi exige GPS ligado para ativar 'Display sem fios'."
                        wifiUp -> "Procurando TVs, Chromecast, Android TV e telas Miracast na rede..."
                        else -> "Conecte-se ao mesmo Wi-Fi da TV ou use o espelhamento sem fio / navegador da TV."
                    },
            )
        }

        if (Build.FINGERPRINT == "robolectric") {
            // In JVM Robolectric environment, finish scan cleanly without opening blocking multicast sockets.
            scanJob =
                scope.launch {
                    delay(120L)
                    finishScanState()
                }
            return
        }

        startNsdDiscovery()

        scanJob =
            scope.launch {
                try {
                    if (wifiUp) {
                        runSsdpDiscovery()
                    } else {
                        delay(1500L)
                    }
                    // Give NSD listeners a short additional window to resolve TXT attributes
                    delay(1200L)
                } catch (_: CancellationException) {
                    // Normal cancellation
                } finally {
                    stopNsdDiscovery()
                    refreshMediaRoutes()
                    refreshPresentationDisplays()
                    finishScanState()
                }
            }
    }

    fun stopScan() {
        stopScanInternal(keepDevices = true)
    }

    private fun stopScanInternal(keepDevices: Boolean) {
        scanJob?.cancel()
        scanJob = null
        stopNsdDiscovery()
        if (!keepDevices) {
            discoveredMap.clear()
        }
        _state.update {
            it.copy(
                isScanning = false,
                devices = sortDevices(discoveredMap.values),
            )
        }
    }

    private fun finishScanState() {
        val list = sortDevices(discoveredMap.values)
        _state.update { current ->
            current.copy(
                isScanning = false,
                isWifiConnected = checkWifiConnected(),
                devices = list,
                lastScanAtMs = System.currentTimeMillis(),
                statusMessage =
                    when {
                        !current.activeMirroredDisplayName.isNullOrBlank() ->
                            "Espelhando agora em ${current.activeMirroredDisplayName}."
                        list.isNotEmpty() ->
                            "${list.size} aparelho(s) de TV encontrado(s) na rede."
                        !checkWifiConnected() ->
                            "Conecte-se ao Wi-Fi da TV ou toque em Abrir Espelhamento do Android (Miracast)."
                        else ->
                            "Nenhuma TV respondeu na rede Wi-Fi. Use o botão de Espelhamento do Android (Miracast / Smart View)."
                    },
            )
        }
    }

    @Suppress("DEPRECATION")
    fun refreshPresentationDisplays() {
        val dm = displayManager ?: return
        val activeName =
            runCatching {
                val presentationDisplays = dm.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)
                val external =
                    presentationDisplays.firstOrNull { it.displayId != Display.DEFAULT_DISPLAY }
                        ?: dm.displays.firstOrNull { it.displayId != Display.DEFAULT_DISPLAY }
                external?.name?.takeIf { it.isNotBlank() }
            }.getOrNull()

        _state.update { it.copy(activeMirroredDisplayName = activeName) }
    }

    @Suppress("DEPRECATION")
    private fun refreshMediaRoutes() {
        val router = mediaRouter ?: return
        runCatching {
            val defaultRoute = router.defaultRoute
            val selectedRoute = router.getSelectedRoute(MediaRouter.ROUTE_TYPE_LIVE_VIDEO)
            val seenRouteKeys = mutableSetOf<String>()

            for (i in 0 until router.routeCount) {
                val route = router.getRouteAt(i) ?: continue
                if (route == defaultRoute) continue
                val supported = route.supportedTypes
                if ((supported and MediaRouter.ROUTE_TYPE_LIVE_VIDEO) == 0) continue

                val routeName = route.getName(context)?.toString()?.trim().orEmpty()
                if (routeName.isBlank()) continue

                val routeKey = "route_${routeName.lowercase()}"
                seenRouteKeys += routeKey
                routeInfoMap[routeKey] = route

                val isSelected = selectedRoute != null && selectedRoute == route
                val desc = route.description?.toString()?.trim().orEmpty()
                upsertDevice(
                    NearbyTvDevice(
                        id = routeKey,
                        name = routeName,
                        model = desc,
                        manufacturer = "Tela sem fio",
                        ipAddress = "",
                        port = null,
                        protocol = TvDiscoveryProtocol.MIRACAST_ROUTE,
                        mediaRouteId = routeKey,
                        isConnected = isSelected,
                    ),
                )
            }

            // Remove stale Miracast routes that disappeared
            val staleKeys =
                discoveredMap.keys.filter { key ->
                    key.startsWith("route_") && key !in seenRouteKeys
                }
            staleKeys.forEach {
                discoveredMap.remove(it)
                routeInfoMap.remove(it)
            }
            publishDevices()
        }
    }

    /**
     * Connects to a discovered MediaRouter live-video route directly if supported,
     * or returns false so the caller can open Android's native Cast / Wireless Display sheet.
     */
    @Suppress("DEPRECATION")
    fun connectMediaRoute(device: NearbyTvDevice): Boolean {
        val routeKey = device.mediaRouteId ?: return false
        val route = routeInfoMap[routeKey] ?: return false
        val router = mediaRouter ?: return false
        return runCatching {
            router.selectRoute(MediaRouter.ROUTE_TYPE_LIVE_VIDEO, route)
            refreshMediaRoutes()
            refreshPresentationDisplays()
            true
        }.getOrDefault(false)
    }

    @Suppress("DEPRECATION")
    fun disconnectMirrorRoute(): Boolean {
        val router = mediaRouter ?: return false
        return runCatching {
            router.selectRoute(MediaRouter.ROUTE_TYPE_LIVE_VIDEO, router.defaultRoute)
            refreshMediaRoutes()
            refreshPresentationDisplays()
            true
        }.getOrDefault(false)
    }

    /**
     * Opens the manufacturer's real Cast / Transmitir / Smart View / Wireless Display screen.
     * On Xiaomi/Redmi/POCO (HyperOS/MIUI), AOSP `ACTION_CAST_SETTINGS` often opens a disabled
     * "Display sem fios" toggle, so we prioritize Xiaomi's native Mi Cast / Connection & Sharing
     * activities first before falling back to standard Android Cast settings.
     */
    fun openSystemCastSettings(): Result<String> {
        refreshEnvironmentDiagnostics()
        val manufacturer = "${Build.MANUFACTURER} ${Build.BRAND}".lowercase()
        val candidateIntents = buildList {
            if (manufacturer.contains("xiaomi") || manufacturer.contains("redmi") || manufacturer.contains("poco")) {
                add(Intent("com.milink.service.action.CAST") to "Transmitir (Xiaomi Mi Cast) aberto.")
                add(
                    Intent().setComponent(
                        ComponentName("com.milink.service", "com.xiaomi.miplay.phone.ui.MiPlayActivity"),
                    ) to "Xiaomi MiPlay / Transmitir aberto.",
                )
                add(
                    Intent().setComponent(
                        ComponentName("com.android.settings", "com.android.settings.Settings\$MiuiCastSettingsActivity"),
                    ) to "Configurações Transmitir (HyperOS/MIUI) abertas.",
                )
                add(Intent("miui.intent.action.CAST_SETTINGS") to "Configurações Transmitir (MIUI) abertas.")
                add(Intent("com.xiaomi.mirror.action.SETTINGS") to "Xiaomi Espelhamento aberto.")
                add(
                    Intent().setComponent(
                        ComponentName("com.android.settings", "com.android.settings.Settings\$ConnectionAndSharingSettingsActivity"),
                    ) to "Conexão e compartilhamento aberto — toque em 'Transmitir'.",
                )
            } else if (manufacturer.contains("samsung")) {
                add(Intent("com.samsung.wfd.LAUNCH_WFD_PICKER_DLG") to "Samsung Smart View aberto.")
                add(
                    Intent().setComponent(
                        ComponentName("com.samsung.android.smartmirroring", "com.samsung.android.smartmirroring.CastingDialog"),
                    ) to "Samsung Smart View aberto.",
                )
            }
            add(Intent("android.settings.WIFI_DISPLAY_SETTINGS") to "Configurações de Tela sem Fio abertas.")
            add(Intent(Settings.ACTION_CAST_SETTINGS) to "Tela de Espelhamento (Transmitir / Cast) aberta.")
            add(Intent(Settings.ACTION_WIRELESS_SETTINGS) to "Conexões sem fio abertas (procure Transmitir / Espelhar).")
            add(Intent(Settings.ACTION_DISPLAY_SETTINGS) to "Configurações de Tela abertas (procure Transmitir / Espelhar).")
        }

        return launchFirstResolvableIntent(
            candidates = candidateIntents,
            fallbackError = "Não foi possível abrir as configurações de espelhamento neste dispositivo.",
        )
    }

    /**
     * Opens OEM "Conexão e compartilhamento" / Wireless settings directly so users whose
     * AOSP "Display sem fios" toggle is disabled can activate the manufacturer's native Cast menu.
     */
    fun openConnectionAndSharingSettings(): Result<String> {
        val candidates =
            listOf(
                Intent().setComponent(
                    ComponentName("com.android.settings", "com.android.settings.Settings\$ConnectionAndSharingSettingsActivity"),
                ) to "Conexão e compartilhamento aberto — toque em 'Transmitir'.",
                Intent("com.samsung.wfd.LAUNCH_WFD_PICKER_DLG") to "Smart View aberto.",
                Intent(Settings.ACTION_WIRELESS_SETTINGS) to "Conexões sem fio abertas — procure 'Transmitir' ou 'Espelhar'.",
                Intent(Settings.ACTION_DISPLAY_SETTINGS) to "Configurações de Tela abertas — procure 'Transmitir'.",
            )
        return launchFirstResolvableIntent(
            candidates = candidates,
            fallbackError = "Abra Configurações > Conexão e compartilhamento > Transmitir no aparelho.",
        )
    }

    fun openWifiSettings(): Result<String> =
        launchFirstResolvableIntent(
            candidates =
                listOf(
                    Intent(Settings.ACTION_WIFI_SETTINGS) to "Configurações de Wi-Fi abertas.",
                    Intent(Settings.ACTION_WIRELESS_SETTINGS) to "Configurações de rede abertas.",
                ),
            fallbackError = "Não foi possível abrir as configurações de Wi-Fi.",
        )

    fun openLocationSettings(): Result<String> =
        launchFirstResolvableIntent(
            candidates =
                listOf(
                    Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS) to "Configurações de Localização (GPS) abertas — ative para liberar 'Display sem fios'.",
                    Intent(Settings.ACTION_SETTINGS) to "Configurações do aparelho abertas.",
                ),
            fallbackError = "Não foi possível abrir as configurações de Localização.",
        )

    private fun launchFirstResolvableIntent(
        candidates: List<Pair<Intent, String>>,
        fallbackError: String,
    ): Result<String> {
        for ((intent, successMsg) in candidates) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val resolved =
                runCatching {
                    intent.resolveActivity(context.packageManager) != null
                }.getOrDefault(false)
            if (resolved) {
                val launched = runCatching { context.startActivity(intent) }.isSuccess
                if (launched) {
                    return Result.success(successMsg)
                }
            }
        }
        return Result.failure(IllegalStateException(fallbackError))
    }

    /**
     * Directly sends the active IPTV/VOD stream URL to a discovered DLNA / UPnP Smart TV
     * using standard UPnP `AVTransport:1` SOAP actions (`SetAVTransportURI` + `Play`).
     */
    suspend fun castStreamViaDlna(
        device: NearbyTvDevice,
        streamUrl: String,
        title: String,
    ): Result<String> =
        withContext(Dispatchers.IO) {
            val controlUrl =
                device.avTransportControlUrl?.takeIf { it.isNotBlank() }
                    ?: return@withContext Result.failure(
                        IllegalStateException("Esta TV não anunciou controle DLNA direto. Use Espelhar Tela."),
                    )
            if (streamUrl.isBlank()) {
                return@withContext Result.failure(IllegalStateException("Nenhum vídeo ou canal ativo para enviar."))
            }

            _state.update { it.copy(isCastingStream = true) }
            try {
                val xmlMediaType = "text/xml; charset=utf-8".toMediaType()
                val setUriBody = buildDlnaSetUriSoap(streamUrl, title)
                val setUriReq =
                    Request.Builder()
                        .url(controlUrl)
                        .header("SOAPACTION", "\"urn:schemas-upnp-org:service:AVTransport:1#SetAVTransportURI\"")
                        .post(setUriBody.toRequestBody(xmlMediaType))
                        .build()

                httpClient.newCall(setUriReq).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        return@withContext Result.failure(
                            IllegalStateException("A TV ${device.name} recusou a URL (HTTP ${resp.code})."),
                        )
                    }
                }

                val playBody = buildDlnaPlaySoap()
                val playReq =
                    Request.Builder()
                        .url(controlUrl)
                        .header("SOAPACTION", "\"urn:schemas-upnp-org:service:AVTransport:1#Play\"")
                        .post(playBody.toRequestBody(xmlMediaType))
                        .build()

                httpClient.newCall(playReq).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        return@withContext Result.failure(
                            IllegalStateException("A TV ${device.name} não iniciou a reprodução (HTTP ${resp.code})."),
                        )
                    }
                }

                Result.success("Reproduzindo \"$title\" na TV ${device.name} via DLNA!")
            } catch (e: Exception) {
                Result.failure(IllegalStateException("Erro ao enviar para ${device.name}: ${e.message ?: "sem resposta"}"))
            } finally {
                _state.update { it.copy(isCastingStream = false) }
            }
        }

    // ---------------- NSD (mDNS / Bonjour) Discovery ----------------

    private fun startNsdDiscovery() {
        val manager = nsdManager ?: return
        val serviceTypes =
            listOf(
                "_googlecast._tcp." to TvDiscoveryProtocol.CHROMECAST,
                "_androidtvremote2._tcp." to TvDiscoveryProtocol.ANDROID_TV,
                "_airplay._tcp." to TvDiscoveryProtocol.AIRPLAY,
                "_dial._tcp." to TvDiscoveryProtocol.DIAL_SMART_TV,
            )

        serviceTypes.forEach { (serviceType, protocol) ->
            val listener =
                object : NsdManager.DiscoveryListener {
                    override fun onDiscoveryStarted(regType: String) = Unit
                    override fun onDiscoveryStopped(serviceType: String) = Unit
                    override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
                    override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit

                    override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                        resolveNsdService(manager, serviceInfo, protocol)
                    }

                    override fun onServiceLost(serviceInfo: NsdServiceInfo) = Unit
                }
            runCatching {
                manager.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, listener)
                synchronized(activeNsdListeners) {
                    activeNsdListeners.add(listener)
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun resolveNsdService(
        manager: NsdManager,
        serviceInfo: NsdServiceInfo,
        protocol: TvDiscoveryProtocol,
    ) {
        runCatching {
            manager.resolveService(
                serviceInfo,
                object : NsdManager.ResolveListener {
                    override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) = Unit

                    override fun onServiceResolved(resolved: NsdServiceInfo) {
                        val ip = resolved.host?.hostAddress.orEmpty()
                        val attrs =
                            resolved.attributes?.mapValues { (_, bytes) ->
                                bytes?.let { String(it, Charsets.UTF_8) }.orEmpty()
                            }.orEmpty()
                        val friendlyName =
                            attrs["fn"]?.takeIf { it.isNotBlank() }
                                ?: resolved.serviceName.orEmpty().trim()
                        if (friendlyName.isBlank()) return

                        val model = attrs["md"]?.takeIf { it.isNotBlank() } ?: attrs["model"].orEmpty()
                        val id = buildDeviceKey(ip, friendlyName, protocol)
                        upsertDevice(
                            NearbyTvDevice(
                                id = id,
                                name = friendlyName,
                                model = model,
                                manufacturer =
                                    when (protocol) {
                                        TvDiscoveryProtocol.CHROMECAST -> "Google Cast"
                                        TvDiscoveryProtocol.ANDROID_TV -> "Android TV"
                                        TvDiscoveryProtocol.AIRPLAY -> "AirPlay"
                                        else -> "Smart TV"
                                    },
                                ipAddress = ip,
                                port = resolved.port.takeIf { it > 0 },
                                protocol = protocol,
                            ),
                        )
                    }
                },
            )
        }
    }

    private fun stopNsdDiscovery() {
        val manager = nsdManager ?: return
        val listenersCopy =
            synchronized(activeNsdListeners) {
                val copy = activeNsdListeners.toList()
                activeNsdListeners.clear()
                copy
            }
        listenersCopy.forEach { listener ->
            runCatching { manager.stopServiceDiscovery(listener) }
        }
    }

    // ---------------- SSDP / UPnP Multicast Discovery ----------------

    private suspend fun runSsdpDiscovery() =
        withContext(Dispatchers.IO) {
            val wifiManager =
                context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            val multicastLock =
                runCatching {
                    wifiManager?.createMulticastLock("minhatv_ssdp_tv_scan")?.apply {
                        setReferenceCounted(false)
                        acquire()
                    }
                }.getOrNull()

            var socket: DatagramSocket? = null
            val seenLocations = HashSet<String>()
            try {
                socket =
                    DatagramSocket().apply {
                        soTimeout = 700
                        broadcast = true
                    }
                val multicastAddr = InetAddress.getByName("239.255.255.250")
                val targets =
                    listOf(
                        "urn:schemas-upnp-org:device:MediaRenderer:1",
                        "urn:dial-multiscreen-org:service:dial:1",
                        "ssdp:all",
                    )

                targets.forEach { st ->
                    val payload =
                        buildString {
                            append("M-SEARCH * HTTP/1.1\r\n")
                            append("HOST: 239.255.255.250:1900\r\n")
                            append("MAN: \"ssdp:discover\"\r\n")
                            append("MX: 2\r\n")
                            append("ST: $st\r\n")
                            append("\r\n")
                        }.toByteArray(Charsets.UTF_8)
                    val packet = DatagramPacket(payload, payload.size, multicastAddr, 1900)
                    runCatching { socket.send(packet) }
                }

                val deadlineMs = System.currentTimeMillis() + 3600L
                val buffer = ByteArray(4096)
                while (isActive && System.currentTimeMillis() < deadlineMs) {
                    val recv = DatagramPacket(buffer, buffer.size)
                    try {
                        socket.receive(recv)
                        val raw = String(recv.data, 0, recv.length, Charsets.UTF_8)
                        val srcIp = recv.address?.hostAddress.orEmpty()
                        val announcement = parseSsdpResponse(raw, srcIp) ?: continue
                        if (!isTvOrMediaRendererAnnouncement(announcement)) continue
                        if (!seenLocations.add(announcement.location)) continue

                        // Fetch UPnP XML descriptor in parallel so we don't miss UDP replies
                        scope.launch {
                            fetchAndRegisterUpnpDevice(announcement)
                        }
                    } catch (_: SocketTimeoutException) {
                        // Continue loop until deadline
                    }
                }
            } catch (_: Exception) {
                // Network may restrict UDP multicast; NSD & MediaRouter remain active
            } finally {
                runCatching { socket?.close() }
                runCatching {
                    if (multicastLock?.isHeld == true) {
                        multicastLock.release()
                    }
                }
            }
        }

    private fun fetchAndRegisterUpnpDevice(announcement: SsdpAnnouncement) {
        val location = announcement.location
        val info =
            runCatching {
                val req = Request.Builder().url(location).get().build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@runCatching null
                    val body = resp.body?.string().orEmpty()
                    if (body.isBlank()) return@runCatching null
                    parseUpnpDeviceDescription(body, location)
                }
            }.getOrNull()

        val protocol =
            if (!info?.avTransportControlUrl.isNullOrBlank() ||
                announcement.st.contains("MediaRenderer", ignoreCase = true) ||
                announcement.usn.contains("MediaRenderer", ignoreCase = true)
            ) {
                TvDiscoveryProtocol.DLNA_UPNP
            } else {
                TvDiscoveryProtocol.DIAL_SMART_TV
            }

        val name =
            info?.friendlyName?.takeIf { it.isNotBlank() }
                ?: announcement.server.substringBefore("/").takeIf { it.isNotBlank() }
                ?: "Smart TV (${announcement.sourceIp})"

        val id = buildDeviceKey(announcement.sourceIp, name, protocol)
        upsertDevice(
            NearbyTvDevice(
                id = id,
                name = name,
                model = info?.modelName.orEmpty(),
                manufacturer = info?.manufacturer.orEmpty(),
                ipAddress = announcement.sourceIp,
                port = runCatching { URI(location).port.takeIf { it > 0 } }.getOrNull(),
                protocol = protocol,
                avTransportControlUrl = info?.avTransportControlUrl,
            ),
        )
    }

    private fun upsertDevice(incoming: NearbyTvDevice) {
        // Merge with existing device on the same IP if one already exists (e.g., DIAL + DLNA or Cast + DLNA)
        val existingSameIp =
            if (incoming.ipAddress.isNotBlank()) {
                discoveredMap.entries.firstOrNull { (_, dev) ->
                    dev.ipAddress == incoming.ipAddress &&
                        (dev.name.equals(incoming.name, ignoreCase = true) ||
                            dev.protocol == TvDiscoveryProtocol.DIAL_SMART_TV ||
                            incoming.protocol == TvDiscoveryProtocol.DLNA_UPNP)
                }
            } else {
                null
            }

        if (existingSameIp != null) {
            val merged = mergeDevices(existingSameIp.value, incoming)
            discoveredMap.remove(existingSameIp.key)
            discoveredMap[merged.id] = merged
        } else {
            val prev = discoveredMap[incoming.id]
            discoveredMap[incoming.id] = if (prev != null) mergeDevices(prev, incoming) else incoming
        }
        publishDevices()
    }

    private fun publishDevices() {
        val sorted = sortDevices(discoveredMap.values)
        _state.update { it.copy(devices = sorted) }
    }

    private fun checkWifiConnected(): Boolean =
        runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val active = cm?.activeNetwork ?: return@runCatching false
            val caps = cm.getNetworkCapabilities(active) ?: return@runCatching false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        }.getOrDefault(true)

    private fun checkWifiEnabled(): Boolean =
        runCatching {
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            wm?.isWifiEnabled ?: true
        }.getOrDefault(true)

    @Suppress("DEPRECATION")
    private fun checkLocationEnabled(): Boolean =
        runCatching {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                lm?.isLocationEnabled ?: true
            } else {
                val mode = Settings.Secure.getInt(context.contentResolver, Settings.Secure.LOCATION_MODE, Settings.Secure.LOCATION_MODE_OFF)
                mode != Settings.Secure.LOCATION_MODE_OFF
            }
        }.getOrDefault(true)

    @Suppress("DEPRECATION")
    fun release() {
        stopScan()
        runCatching { displayManager?.unregisterDisplayListener(displayListener) }
        runCatching { mediaRouter?.removeCallback(mediaRouterCallback) }
        listenersRegistered = false
    }

    companion object {
        fun buildDeviceKey(ip: String, name: String, protocol: TvDiscoveryProtocol): String {
            val cleanName = name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').take(24)
            return if (ip.isNotBlank()) "tv_${ip.replace('.', '_')}_${cleanName}" else "${protocol.name.lowercase()}_$cleanName"
        }

        fun mergeDevices(existing: NearbyTvDevice, incoming: NearbyTvDevice): NearbyTvDevice {
            // Prefer Chromecast/Miracast/DLNA over generic DIAL
            val preferredProtocol =
                when {
                    existing.protocol == TvDiscoveryProtocol.MIRACAST_ROUTE || incoming.protocol == TvDiscoveryProtocol.MIRACAST_ROUTE ->
                        TvDiscoveryProtocol.MIRACAST_ROUTE
                    existing.protocol == TvDiscoveryProtocol.CHROMECAST || incoming.protocol == TvDiscoveryProtocol.CHROMECAST ->
                        TvDiscoveryProtocol.CHROMECAST
                    existing.protocol == TvDiscoveryProtocol.DLNA_UPNP || incoming.protocol == TvDiscoveryProtocol.DLNA_UPNP ->
                        TvDiscoveryProtocol.DLNA_UPNP
                    existing.protocol == TvDiscoveryProtocol.ANDROID_TV || incoming.protocol == TvDiscoveryProtocol.ANDROID_TV ->
                        TvDiscoveryProtocol.ANDROID_TV
                    else -> incoming.protocol
                }
            return existing.copy(
                name = if (incoming.name.length > existing.name.length && !incoming.name.startsWith("Smart TV (")) incoming.name else existing.name,
                model = existing.model.ifBlank { incoming.model },
                manufacturer = existing.manufacturer.ifBlank { incoming.manufacturer },
                ipAddress = existing.ipAddress.ifBlank { incoming.ipAddress },
                port = existing.port ?: incoming.port,
                protocol = preferredProtocol,
                mediaRouteId = existing.mediaRouteId ?: incoming.mediaRouteId,
                avTransportControlUrl = existing.avTransportControlUrl ?: incoming.avTransportControlUrl,
                isConnected = existing.isConnected || incoming.isConnected,
            )
        }

        fun sortDevices(devices: Collection<NearbyTvDevice>): List<NearbyTvDevice> =
            devices.sortedWith(
                compareByDescending<NearbyTvDevice> { it.isConnected }
                    .thenByDescending { it.mediaRouteId != null }
                    .thenByDescending { it.supportsDirectDlnaCast }
                    .thenBy { it.name.lowercase() },
            )

        fun parseSsdpResponse(rawPacket: String, sourceIp: String): SsdpAnnouncement? {
            if (rawPacket.isBlank()) return null
            val headers = mutableMapOf<String, String>()
            rawPacket.lineSequence().drop(1).forEach { line ->
                val idx = line.indexOf(':')
                if (idx > 0) {
                    val key = line.substring(0, idx).trim().lowercase()
                    val value = line.substring(idx + 1).trim()
                    if (key.isNotBlank() && value.isNotBlank()) {
                        headers[key] = value
                    }
                }
            }
            val location = headers["location"] ?: return null
            if (!location.startsWith("http://", ignoreCase = true) &&
                !location.startsWith("https://", ignoreCase = true)
            ) {
                return null
            }
            return SsdpAnnouncement(
                location = location,
                usn = headers["usn"].orEmpty(),
                st = headers["st"].orEmpty(),
                server = headers["server"].orEmpty(),
                sourceIp = sourceIp,
            )
        }

        fun isTvOrMediaRendererAnnouncement(announcement: SsdpAnnouncement): Boolean {
            val combined = "${announcement.st} ${announcement.usn} ${announcement.server}".lowercase()
            return combined.contains("mediarenderer") ||
                combined.contains("avtransport") ||
                combined.contains("dial-multiscreen") ||
                combined.contains("samsung") ||
                combined.contains("webos") ||
                combined.contains("roku") ||
                combined.contains("tizen") ||
                combined.contains("bravia") ||
                combined.contains("androidtv") ||
                combined.contains("chromecast") ||
                combined.contains("smarttv")
        }

        fun parseUpnpDeviceDescription(xml: String, baseUrl: String): UpnpDeviceInfo? {
            if (xml.isBlank()) return null
            val friendlyName = extractXmlTag(xml, "friendlyName").orEmpty()
            val manufacturer = extractXmlTag(xml, "manufacturer").orEmpty()
            val modelName = extractXmlTag(xml, "modelName").orEmpty()
            if (friendlyName.isBlank() && modelName.isBlank()) return null

            // Find <service> block containing AVTransport
            val serviceRegex = Regex("<service[^>]*>(.*?)</service>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            var resolvedControlUrl: String? = null
            for (match in serviceRegex.findAll(xml)) {
                val block = match.groupValues[1]
                val serviceType = extractXmlTag(block, "serviceType").orEmpty()
                if (serviceType.contains("AVTransport", ignoreCase = true)) {
                    val rawControl = extractXmlTag(block, "controlURL").orEmpty()
                    if (rawControl.isNotBlank()) {
                        resolvedControlUrl = resolveUrl(baseUrl, rawControl)
                        break
                    }
                }
            }

            return UpnpDeviceInfo(
                friendlyName = friendlyName.ifBlank { modelName },
                manufacturer = manufacturer,
                modelName = modelName,
                avTransportControlUrl = resolvedControlUrl,
            )
        }

        fun resolveUrl(baseUrl: String, relativeOrAbsolute: String): String =
            runCatching {
                URI(baseUrl).resolve(relativeOrAbsolute.trim()).toString()
            }.getOrDefault(relativeOrAbsolute.trim())

        private fun extractXmlTag(xml: String, tag: String): String? {
            val regex = Regex("<$tag[^>]*>(.*?)</$tag>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            val value = regex.find(xml)?.groupValues?.getOrNull(1)?.trim() ?: return null
            return value
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&apos;", "'")
                .takeIf { it.isNotBlank() }
        }

        fun escapeXml(input: String): String =
            input
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&apos;")

        fun buildDlnaSetUriSoap(streamUrl: String, title: String): String {
            val escapedUrl = escapeXml(streamUrl)
            val escapedTitle = escapeXml(title.ifBlank { "Minha TV" })
            val didl =
                escapeXml(
                    """<DIDL-Lite xmlns="urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/"><item id="0" parentID="-1" restricted="1"><dc:title>$escapedTitle</dc:title><upnp:class>object.item.videoItem</upnp:class><res protocolInfo="http-get:*:video/*:*">$escapedUrl</res></item></DIDL-Lite>""",
                )
            return """<?xml version="1.0" encoding="utf-8"?>
<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
  <s:Body>
    <u:SetAVTransportURI xmlns:u="urn:schemas-upnp-org:service:AVTransport:1">
      <InstanceID>0</InstanceID>
      <CurrentURI>$escapedUrl</CurrentURI>
      <CurrentURIMetaData>$didl</CurrentURIMetaData>
    </u:SetAVTransportURI>
  </s:Body>
</s:Envelope>"""
        }

        fun buildDlnaPlaySoap(): String =
            """<?xml version="1.0" encoding="utf-8"?>
<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
  <s:Body>
    <u:Play xmlns:u="urn:schemas-upnp-org:service:AVTransport:1">
      <InstanceID>0</InstanceID>
      <Speed>1</Speed>
    </u:Play>
  </s:Body>
</s:Envelope>"""
    }
}
