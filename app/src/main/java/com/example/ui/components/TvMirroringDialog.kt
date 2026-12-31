package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.domain.LocalServerStatus
import com.example.domain.NearbyTvDevice
import com.example.domain.TvDiscoveryProtocol
import com.example.domain.TvMirroringUiState
import com.example.ui.icons.AppIcons
import com.example.ui.theme.CinemaBlack
import com.example.ui.theme.CinemaBorder
import com.example.ui.theme.CinemaCard
import com.example.ui.theme.CinemaSurface
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.NetflixRed
import com.example.ui.theme.SilverMuted
import com.example.ui.theme.StatusOffline
import com.example.ui.theme.StatusOnline
import com.example.ui.theme.StatusUnverifiable
import com.example.ui.theme.TextPrimary

@Composable
fun TvMirroringDialog(
    state: TvMirroringUiState,
    activeStreamTitle: String?,
    localServerStatus: LocalServerStatus = LocalServerStatus(),
    tvCastQualityProfile: com.example.domain.TvCastQualityProfile = com.example.domain.TvCastQualityProfile.AUTO_ADAPTIVE,
    onSelectTvCastQualityProfile: (com.example.domain.TvCastQualityProfile) -> Unit = {},
    onStartScan: () -> Unit,
    onStopScan: () -> Unit,
    onMirrorToDevice: (NearbyTvDevice) -> Unit,
    onCastDlnaToDevice: (NearbyTvDevice) -> Unit,
    onOpenSystemCastSettings: () -> Unit,
    onOpenConnectionSettings: () -> Unit = {},
    onOpenWifiSettings: () -> Unit = {},
    onOpenLocationSettings: () -> Unit = {},
    onToggleTvWebReceiver: (Boolean) -> Unit = {},
    onCopyFeedback: (String) -> Unit = {},
    onDisconnect: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        onStartScan()
    }
    DisposableEffect(Unit) {
        onDispose { onStopScan() }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            color = CinemaSurface,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, CinemaBorder),
            modifier =
                Modifier
                    .fillMaxWidth(0.94f)
                    .padding(vertical = 16.dp)
                    .testTag("tv_mirroring_dialog"),
        ) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        color = if (state.isMirroringActive) ElectricCyan.copy(alpha = 0.2f) else NetflixRed.copy(alpha = 0.18f),
                        shape = CircleShape,
                        modifier = Modifier.size(40.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (state.isMirroringActive) AppIcons.CastConnected else AppIcons.Cast,
                                contentDescription = null,
                                tint = if (state.isMirroringActive) ElectricCyan else NetflixRed,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Espelhar tela & TVs próximas",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "Detecta Smart TVs, Chromecast, Android TV, DLNA e Miracast",
                            style = MaterialTheme.typography.labelSmall,
                            color = SilverMuted,
                            maxLines = 2,
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("tv_mirror_close_button"),
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = "Fechar", tint = SilverMuted)
                    }
                }

                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState())
                            .testTag("tv_mirroring_scroll_body"),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                // Active Mirroring Banner
                if (state.isMirroringActive) {
                    val activeName =
                        state.activeMirroredDisplayName
                            ?: state.devices.firstOrNull { it.isConnected }?.name
                            ?: "TV conectada"
                    Surface(
                        color = StatusOnline.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, StatusOnline.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth().testTag("tv_mirror_active_banner"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(StatusOnline))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Espelhamento ativo",
                                    color = StatusOnline,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = activeName,
                                    color = TextPrimary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            TextButton(
                                onClick = onDisconnect,
                                modifier = Modifier.testTag("tv_mirror_disconnect_button"),
                            ) {
                                Text("Desconectar", color = StatusOffline, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                // Prerequisites diagnostic card (Fixes disabled "Display sem fios" toggle on Xiaomi/HyperOS/Android!)
                if (!state.isWifiEnabled || !state.isWifiConnected || !state.isLocationEnabled) {
                    Surface(
                        color = StatusUnverifiable.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, StatusUnverifiable.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth().testTag("tv_mirror_prereq_banner"),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(AppIcons.WifiOff, contentDescription = null, tint = StatusUnverifiable, modifier = Modifier.size(18.dp))
                                Text(
                                    text =
                                        when {
                                            !state.isWifiEnabled && !state.isLocationEnabled ->
                                                "Wi-Fi e Localização (GPS) desligados. O Android/Xiaomi bloqueia o botão \"Display sem fios\" até ambos estarem ligados."
                                            !state.isLocationEnabled ->
                                                "Localização (GPS) desligada. Ative o GPS para desbloquear o botão \"Display sem fios\" no Android/Xiaomi."
                                            !state.isWifiEnabled ->
                                                "Wi-Fi desligado. Ligue o Wi-Fi para espelhar e encontrar TVs próximas."
                                            else ->
                                                "Conecte-se ao mesmo Wi-Fi da TV para identificar Smart TVs e transmitir."
                                        },
                                    color = TextPrimary,
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (!state.isWifiEnabled || !state.isWifiConnected) {
                                    OutlinedButton(
                                        onClick = onOpenWifiSettings,
                                        modifier = Modifier.weight(1f).height(48.dp).testTag("tv_mirror_open_wifi_button"),
                                    ) {
                                        Text("Ativar Wi-Fi", color = ElectricCyan, maxLines = 1)
                                    }
                                }
                                if (!state.isLocationEnabled) {
                                    OutlinedButton(
                                        onClick = onOpenLocationSettings,
                                        modifier = Modifier.weight(1f).height(48.dp).testTag("tv_mirror_open_location_button"),
                                    ) {
                                        Text("Ativar GPS", color = StatusUnverifiable, maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }

                // Scan status bar + Refresh CTA
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text =
                            when {
                                state.isScanning -> "Procurando TVs na rede..."
                                state.devices.isNotEmpty() -> "${state.devices.size} aparelho(s) encontrado(s)"
                                else -> "Nenhuma TV detectada na rede Wi-Fi"
                            },
                        color = if (state.isScanning) ElectricCyan else SilverMuted,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedButton(
                        onClick = onStartScan,
                        enabled = !state.isScanning,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.height(48.dp).testTag("tv_mirror_rescan_button"),
                    ) {
                        if (state.isScanning) {
                            CircularProgressIndicator(color = ElectricCyan, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                        } else {
                            Icon(Icons.Filled.Refresh, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (state.isScanning) "Buscando..." else "Buscar TVs",
                            color = TextPrimary,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }

                if (state.isScanning) {
                    LinearProgressIndicator(
                        color = ElectricCyan,
                        trackColor = CinemaCard,
                        modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)),
                    )
                }

                // Discovered TVs list OR clear empty-state instructions
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (state.devices.isEmpty()) {
                        Surface(
                            color = CinemaCard,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, CinemaBorder),
                            modifier = Modifier.fillMaxWidth().testTag("tv_mirror_empty_state"),
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text =
                                        if (state.isScanning) {
                                            "Escaneando mDNS (Chromecast / Android TV), UPnP/DLNA e Miracast..."
                                        } else {
                                            "Nenhuma TV respondeu automaticamente"
                                        },
                                    color = TextPrimary,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text =
                                        "• Verifique se a TV ou projetor está ligado e no mesmo Wi-Fi.\n" +
                                            "• TVs Samsung (Smart View), LG (Screen Share), TCL e projetores Miracast também podem ser conectados direto pelo botão do Android abaixo.",
                                    color = SilverMuted,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    } else {
                        state.devices.forEach { device ->
                            NearbyTvDeviceCard(
                                device = device,
                                activeStreamTitle = activeStreamTitle,
                                isCastingStream = state.isCastingStream,
                                onMirror = { onMirrorToDevice(device) },
                                onCastDlna = { onCastDlnaToDevice(device) },
                            )
                        }
                    }
                }

                HorizontalDivider(color = CinemaBorder)

                // Direct Wi-Fi TV Web Receiver (works on ANY Smart TV / Projector browser even if Miracast toggle is blocked!)
                val webCastActive = localServerStatus.isRunning && localServerStatus.allowLan
                Surface(
                    color = if (webCastActive) ElectricCyan.copy(alpha = 0.12f) else CinemaCard,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, if (webCastActive) ElectricCyan.copy(alpha = 0.7f) else CinemaBorder),
                    modifier = Modifier.fillMaxWidth().testTag("tv_web_mirror_card"),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Transmitir para navegador da TV (Wi-Fi)",
                                    color = if (webCastActive) ElectricCyan else TextPrimary,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text =
                                        if (webCastActive) "Abra o endereço abaixo no navegador da Smart TV ou projetor:"
                                        else "Alternativa sem Miracast: funciona em qualquer Smart TV ou projetor no mesmo Wi-Fi.",
                                    color = SilverMuted,
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                        }

                        // Adaptive Fluid Streaming Profile for slow or fast internet
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Modo de fluidez e qualidade na TV:",
                                color = TextPrimary,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                listOf(
                                    com.example.domain.TvCastQualityProfile.LOW_BANDWIDTH_FLUID to "Net Lenta",
                                    com.example.domain.TvCastQualityProfile.AUTO_ADAPTIVE to "Fluido Auto",
                                    com.example.domain.TvCastQualityProfile.HIGH_QUALITY to "Máxima",
                                ).forEach { (prof, shortName) ->
                                    val selected = tvCastQualityProfile == prof
                                    OutlinedButton(
                                        onClick = { onSelectTvCastQualityProfile(prof) },
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                                        border = BorderStroke(1.dp, if (selected) ElectricCyan else CinemaBorder),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.weight(1f).height(48.dp).testTag("tv_cast_profile_${prof.name.lowercase()}"),
                                    ) {
                                        Text(
                                            text = shortName,
                                            color = if (selected) ElectricCyan else SilverMuted,
                                            fontSize = 11.sp,
                                            fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }

                        if (webCastActive) {
                            val tvUrl = localServerStatus.tvReceiverUrl()
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Surface(
                                    color = CinemaBlack,
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text(
                                        text = tvUrl,
                                        color = ElectricCyan,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                    )
                                }
                                OutlinedButton(
                                    onClick = {
                                        ClipboardHelper.copyText(context, "TV Wi-Fi", tvUrl)
                                        onCopyFeedback("Endereço $tvUrl copiado!")
                                    },
                                    modifier = Modifier.height(48.dp).testTag("tv_web_mirror_copy_button"),
                                ) {
                                    Icon(AppIcons.ContentCopy, contentDescription = "Copiar endereço", tint = ElectricCyan, modifier = Modifier.size(18.dp))
                                }
                            }
                        }

                        OutlinedButton(
                            onClick = { onToggleTvWebReceiver(!webCastActive) },
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("tv_web_mirror_toggle_button"),
                        ) {
                            Icon(
                                imageVector = if (webCastActive) AppIcons.Stop else AppIcons.Tv,
                                contentDescription = null,
                                tint = if (webCastActive) StatusOffline else ElectricCyan,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (webCastActive) "Desativar transmissão Wi-Fi na TV" else "Ativar transmissão Wi-Fi (Navegador da TV)",
                                color = if (webCastActive) StatusOffline else ElectricCyan,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                OutlinedButton(
                    onClick = onOpenConnectionSettings,
                    shape = RoundedCornerShape(12.dp),
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("open_connection_settings_button"),
                ) {
                    Text(
                        text = "Botão travado? Abrir Conexão e compartilhamento",
                        color = TextPrimary,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Text(
                    text = "Dica: se \"Display sem fios\" não ligar, ative Wi-Fi + GPS, desligue Roteador/VPN ou use a transmissão Wi-Fi pelo navegador da TV acima.",
                    color = SilverMuted,
                    style = MaterialTheme.typography.labelSmall,
                )
                }

                HorizontalDivider(color = CinemaBorder)

                // Always-visible pinned OEM-aware Cast / Mi Cast / Smart View CTA
                Button(
                    onClick = onOpenSystemCastSettings,
                    colors = ButtonDefaults.buttonColors(containerColor = NetflixRed, contentColor = Color.White),
                    shape = RoundedCornerShape(12.dp),
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("open_system_cast_settings_button"),
                ) {
                    Icon(AppIcons.ScreenShare, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text =
                            if (state.isXiaomiDevice) "Abrir Transmitir (Xiaomi / Mi Cast)"
                            else "Abrir Espelhamento do Android (Transmitir)",
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun NearbyTvDeviceCard(
    device: NearbyTvDevice,
    activeStreamTitle: String?,
    isCastingStream: Boolean,
    onMirror: () -> Unit,
    onCastDlna: () -> Unit,
) {
    val accent =
        when (device.protocol) {
            TvDiscoveryProtocol.MIRACAST_ROUTE -> StatusOnline
            TvDiscoveryProtocol.CHROMECAST -> ElectricCyan
            TvDiscoveryProtocol.ANDROID_TV -> Color(0xFF38BDF8)
            TvDiscoveryProtocol.DLNA_UPNP -> Color(0xFFA78BFA)
            TvDiscoveryProtocol.AIRPLAY -> Color(0xFFF472B6)
            TvDiscoveryProtocol.DIAL_SMART_TV -> SilverMuted
        }

    Surface(
        color = if (device.isConnected) StatusOnline.copy(alpha = 0.12f) else CinemaCard,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, if (device.isConnected) StatusOnline else CinemaBorder),
        modifier = Modifier.fillMaxWidth().testTag("nearby_tv_card_${device.id}"),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    color = accent.copy(alpha = 0.18f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.size(38.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (device.isConnected) AppIcons.CastConnected else AppIcons.Tv,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = device.name,
                        color = TextPrimary,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Surface(
                            color = accent.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(5.dp),
                        ) {
                            Text(
                                text = device.protocol.badge,
                                color = accent,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                        if (device.isConnected) {
                            Surface(
                                color = StatusOnline.copy(alpha = 0.2f),
                                shape = RoundedCornerShape(5.dp),
                            ) {
                                Text(
                                    text = "CONECTADA",
                                    color = StatusOnline,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                    if (device.subtitle.isNotBlank()) {
                        Text(
                            text = device.subtitle,
                            color = SilverMuted,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onMirror,
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = ElectricCyan,
                            contentColor = CinemaBlack,
                        ),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier =
                        Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("mirror_tv_button_${device.id}"),
                ) {
                    Icon(AppIcons.ScreenShare, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Espelhar tela", fontWeight = FontWeight.Bold, maxLines = 1)
                }

                if (device.supportsDirectDlnaCast && !activeStreamTitle.isNullOrBlank()) {
                    OutlinedButton(
                        onClick = onCastDlna,
                        enabled = !isCastingStream,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier =
                            Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("cast_dlna_button_${device.id}"),
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = NetflixRed, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (isCastingStream) "Enviando..." else "Enviar vídeo",
                            color = TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}
