package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.local.UserProfileEntity
import com.example.domain.LanguageFilterOption
import com.example.domain.TvCastQualityProfile
import com.example.domain.WatchPlaylistOption
import com.example.ui.icons.AppIcons
import com.example.ui.screens.ProfileAvatarArt
import com.example.ui.theme.CinemaBlack
import com.example.ui.theme.CinemaBorder
import com.example.ui.theme.CinemaCard
import com.example.ui.theme.CinemaSurface
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.NetflixRed
import com.example.ui.theme.NetflixRedMuted
import com.example.ui.theme.SilverMuted
import com.example.ui.theme.StatusOffline
import com.example.ui.theme.StatusOnline
import com.example.ui.theme.TextPrimary

/**
 * Unified User Settings, Playlist Switcher (TV + Filmes + Séries), Profile, Parental Control (+18),
 * Playback/Network Fluidity, and Google Cloud Sync dialog visible to ALL accounts.
 */
@Composable
fun SettingsAndAccountSheet(
    userName: String?,
    userEmail: String?,
    isOwnerAdmin: Boolean,
    cloudSyncStatus: String,
    activeProfile: UserProfileEntity?,
    availablePlaylists: List<WatchPlaylistOption>,
    activePlaylistKey: String?,
    parentalEnabled: Boolean,
    hasParentalPin: Boolean,
    isParentalUnlocked: Boolean,
    preferredQuality: String,
    preferredAudioLang: LanguageFilterOption,
    onlyFunctionalDefault: Boolean,
    autoPlayNext: Boolean,
    lowBandwidthFluidMode: Boolean,
    tvCastQualityProfile: TvCastQualityProfile,
    hasUpdateAvailable: Boolean,
    onSelectPlaylist: (String) -> Unit,
    onOpenProfilePicker: () -> Unit,
    onSyncNow: () -> Unit,
    onSignOut: () -> Unit,
    onSetParentalPin: (String) -> Boolean,
    onToggleParentalControl: (enabled: Boolean, pinAttempt: String) -> Boolean,
    onLockParentalSession: () -> Unit,
    onUpdatePreferredQuality: (String) -> Unit,
    onUpdatePreferredAudioLang: (LanguageFilterOption) -> Unit,
    onUpdateOnlyFunctionalDefault: (Boolean) -> Unit,
    onUpdateAutoPlayNext: (Boolean) -> Unit,
    onUpdateLowBandwidthFluidMode: (Boolean) -> Unit,
    onSetTvCastQualityProfile: (TvCastQualityProfile) -> Unit,
    onOpenTvMirroring: () -> Unit,
    onOpenUpdates: () -> Unit,
    onDismiss: () -> Unit,
) {
    var showPinEditor by remember { mutableStateOf(false) }
    var newPin by remember { mutableStateOf("") }
    var disablePinPrompt by remember { mutableStateOf(false) }
    var disablePinInput by remember { mutableStateOf("") }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            color = CinemaSurface,
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, CinemaBorder),
            modifier =
                Modifier
                    .fillMaxWidth(0.94f)
                    .padding(vertical = 14.dp)
                    .testTag("settings_account_dialog"),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        color = NetflixRed.copy(alpha = 0.16f),
                        shape = CircleShape,
                        modifier = Modifier.size(40.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(AppIcons.Settings, contentDescription = null, tint = NetflixRed, modifier = Modifier.size(22.dp))
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Configurações & Playlists",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                            fontWeight = FontWeight.ExtraBold,
                        )
                        Text(
                            text = "Conta, Perfis, Playlist (TV, Filmes e Séries) e Controle Parental",
                            style = MaterialTheme.typography.labelSmall,
                            color = SilverMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("settings_close_button"),
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = "Fechar configurações", tint = SilverMuted)
                    }
                }

                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    // 1. Google Account & Cloud Sync
                    SettingsSectionTitle("CONTA GOOGLE & NUVEM")
                    Surface(
                        color = CinemaCard,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, CinemaBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Surface(
                                    color = ElectricCyan.copy(alpha = 0.18f),
                                    shape = CircleShape,
                                    modifier = Modifier.size(42.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(AppIcons.Person, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(22.dp))
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = userName?.ifBlank { null } ?: "Conta Google",
                                            color = TextPrimary,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (isOwnerAdmin) {
                                            Surface(color = ElectricCyan.copy(alpha = 0.2f), shape = RoundedCornerShape(4.dp)) {
                                                Text(
                                                    text = "ADM",
                                                    color = ElectricCyan,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = userEmail ?: "Não conectado",
                                        color = SilverMuted,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = cloudSyncStatus,
                                        color = StatusOnline,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    onClick = onSyncNow,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f).height(48.dp).testTag("settings_sync_now_button"),
                                ) {
                                    Icon(AppIcons.Sync, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Salvar na Nuvem", color = ElectricCyan, maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = onSignOut,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, StatusOffline.copy(alpha = 0.6f)),
                                    modifier = Modifier.height(48.dp).testTag("settings_sign_out_button"),
                                ) {
                                    Icon(AppIcons.Logout, contentDescription = null, tint = StatusOffline, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Sair", color = StatusOffline)
                                }
                            }
                        }
                    }

                    // 2. Exclusive Playlist Switcher (TV + Filmes + Séries)
                    SettingsSectionTitle("TROCAR DE PLAYLIST (TV, FILMES E SÉRIES)")
                    Surface(
                        color = CinemaCard,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, CinemaBorder),
                        modifier = Modifier.fillMaxWidth().testTag("settings_playlist_section"),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (availablePlaylists.isEmpty()) {
                                Text(
                                    text = "Nenhuma playlist disponível nesta conta ainda.",
                                    color = SilverMuted,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(4.dp),
                                )
                            } else {
                                availablePlaylists.forEach { opt ->
                                    val isSelected = opt.key == activePlaylistKey
                                    Surface(
                                        color = if (isSelected) NetflixRedMuted.copy(alpha = 0.55f) else CinemaBlack.copy(alpha = 0.55f),
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, if (isSelected) NetflixRed else CinemaBorder),
                                        modifier =
                                            Modifier
                                                .fillMaxWidth()
                                                .clickable { onSelectPlaylist(opt.key) }
                                                .testTag("settings_playlist_${opt.key}"),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            Icon(
                                                imageVector = AppIcons.FeaturedPlayList,
                                                contentDescription = null,
                                                tint = if (isSelected) Color.White else SilverMuted,
                                                modifier = Modifier.size(20.dp),
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = opt.name,
                                                    color = TextPrimary,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Text(
                                                    text = "TV: ${opt.liveCount} • Filmes: ${opt.moviesCount} • Séries: ${opt.seriesCount} (${opt.itemCount} total)",
                                                    color = if (isSelected) Color.White.copy(alpha = 0.85f) else SilverMuted,
                                                    style = MaterialTheme.typography.labelSmall,
                                                )
                                            }
                                            if (isSelected) {
                                                Icon(Icons.Filled.Check, contentDescription = "Ativa", tint = NetflixRed, modifier = Modifier.size(20.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 3. Profiles ("Quem está assistindo?")
                    SettingsSectionTitle("PERFIL ATIVO")
                    Surface(
                        color = CinemaCard,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, CinemaBorder),
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onOpenProfilePicker)
                                .testTag("settings_open_profiles_button"),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            ProfileAvatarArt(
                                avatarKey = activeProfile?.avatarKey ?: "cinema_red",
                                accentColorHex = activeProfile?.accentColorHex ?: "#E50914",
                                name = activeProfile?.name ?: "P",
                                size = 44.dp,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = activeProfile?.name ?: "Gerenciar Perfis",
                                    color = TextPrimary,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = if (activeProfile?.isKids == true) "Perfil Infantil • Toque para trocar ou editar" else "Toque para trocar, criar ou editar perfis",
                                    color = SilverMuted,
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                            Icon(AppIcons.SwitchAccount, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(22.dp))
                        }
                    }

                    // 4. Parental Control (+18 Automatic Filter & PIN)
                    SettingsSectionTitle("CONTROLE PARENTAL (+18)")
                    Surface(
                        color = CinemaCard,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, if (parentalEnabled) NetflixRed.copy(alpha = 0.5f) else CinemaBorder),
                        modifier = Modifier.fillMaxWidth().testTag("settings_parental_card"),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Bloquear conteúdos +18 com senha",
                                        color = TextPrimary,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = "Filtra automaticamente conteúdos adultos e nunca exibe em Últimos Assistidos.",
                                        color = SilverMuted,
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                                Switch(
                                    checked = parentalEnabled,
                                    onCheckedChange = { target ->
                                        if (!target && hasParentalPin) {
                                            disablePinPrompt = true
                                        } else {
                                            onToggleParentalControl(target, "")
                                        }
                                    },
                                    modifier = Modifier.testTag("settings_parental_switch"),
                                )
                            }

                            if (disablePinPrompt) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    OutlinedTextField(
                                        value = disablePinInput,
                                        onValueChange = { disablePinInput = it.filter { c -> c.isDigit() }.take(4) },
                                        label = { Text("PIN atual (4 dígitos)") },
                                        singleLine = true,
                                        visualTransformation = PasswordVisualTransformation(),
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                        modifier = Modifier.weight(1f),
                                    )
                                    Button(
                                        onClick = {
                                            if (onToggleParentalControl(false, disablePinInput)) {
                                                disablePinPrompt = false
                                                disablePinInput = ""
                                            }
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = NetflixRed),
                                        modifier = Modifier.height(48.dp),
                                    ) {
                                        Text("Confirmar")
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    onClick = { showPinEditor = !showPinEditor },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f).height(48.dp).testTag("settings_set_parental_pin_button"),
                                ) {
                                    Icon(AppIcons.Lock, contentDescription = null, tint = NetflixRed, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = if (hasParentalPin) "Alterar senha +18" else "Definir senha +18",
                                        color = TextPrimary,
                                        maxLines = 1,
                                    )
                                }
                                if (isParentalUnlocked) {
                                    OutlinedButton(
                                        onClick = onLockParentalSession,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.height(48.dp).testTag("settings_relock_parental_button"),
                                    ) {
                                        Text("Bloquear agora", color = NetflixRed)
                                    }
                                }
                            }

                            if (showPinEditor) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    OutlinedTextField(
                                        value = newPin,
                                        onValueChange = { newPin = it.filter { c -> c.isDigit() }.take(4) },
                                        label = { Text("Nova senha (4 dígitos)") },
                                        singleLine = true,
                                        visualTransformation = PasswordVisualTransformation(),
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                        colors =
                                            OutlinedTextFieldDefaults.colors(
                                                focusedBorderColor = NetflixRed,
                                                unfocusedBorderColor = CinemaBorder,
                                                focusedTextColor = TextPrimary,
                                                unfocusedTextColor = TextPrimary,
                                            ),
                                        modifier = Modifier.weight(1f).testTag("settings_new_pin_input"),
                                    )
                                    Button(
                                        onClick = {
                                            if (onSetParentalPin(newPin)) {
                                                newPin = ""
                                                showPinEditor = false
                                            }
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = NetflixRed, contentColor = Color.White),
                                        modifier = Modifier.height(48.dp).testTag("settings_save_pin_button"),
                                    ) {
                                        Text("Salvar")
                                    }
                                }
                            }
                        }
                    }

                    // 5. Playback, Anti-Freeze & Fluid Low-Bandwidth TV Streaming
                    SettingsSectionTitle("QUALIDADE, DESEMPENHO & TRANSMISSÃO FLUIDA")
                    Surface(
                        color = CinemaCard,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, CinemaBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text("Qualidade preferida", color = TextPrimary, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                listOf("AUTO" to "Automática", "4K" to "4K UHD", "1080P" to "Full HD", "720P" to "HD 720p").forEach { (code, label) ->
                                    val sel = preferredQuality.equals(code, ignoreCase = true)
                                    FilterChip(
                                        selected = sel,
                                        onClick = { onUpdatePreferredQuality(code) },
                                        label = { Text(label) },
                                        colors =
                                            FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = ElectricCyan.copy(alpha = 0.22f),
                                                selectedLabelColor = ElectricCyan,
                                                containerColor = CinemaSurface,
                                                labelColor = SilverMuted,
                                            ),
                                    )
                                }
                            }

                            Text("Idioma padrão de áudio/legendas", color = TextPrimary, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                listOf(
                                    LanguageFilterOption.PT_AND_SUBTITLED,
                                    LanguageFilterOption.PORTUGUESE_ONLY,
                                    LanguageFilterOption.SUBTITLED_ONLY,
                                    LanguageFilterOption.ALL,
                                ).forEach { opt ->
                                    val sel = preferredAudioLang == opt
                                    FilterChip(
                                        selected = sel,
                                        onClick = { onUpdatePreferredAudioLang(opt) },
                                        label = { Text(opt.shortLabel) },
                                        colors =
                                            FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = ElectricCyan.copy(alpha = 0.22f),
                                                selectedLabelColor = ElectricCyan,
                                                containerColor = CinemaSurface,
                                                labelColor = SilverMuted,
                                            ),
                                    )
                                }
                            }

                            HorizontalDivider(color = CinemaBorder)

                            SettingsToggleRow(
                                title = "Modo Internet Lenta (Anti-Travamento)",
                                subtitle = "Otimiza bitrate adaptativo e buffer no player e na TV para rodar liso sem travar.",
                                checked = lowBandwidthFluidMode,
                                onCheckedChange = onUpdateLowBandwidthFluidMode,
                                testTag = "settings_low_bandwidth_switch",
                            )

                            Text("Perfil de transmissão para TV", color = TextPrimary, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                TvCastQualityProfile.entries.forEach { prof ->
                                    val sel = tvCastQualityProfile == prof
                                    Surface(
                                        color = if (sel) ElectricCyan.copy(alpha = 0.16f) else CinemaBlack.copy(alpha = 0.4f),
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, if (sel) ElectricCyan else CinemaBorder),
                                        modifier =
                                            Modifier
                                                .fillMaxWidth()
                                                .clickable { onSetTvCastQualityProfile(prof) }
                                                .testTag("settings_tv_profile_${prof.name.lowercase()}"),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(prof.label, color = TextPrimary, style = MaterialTheme.typography.labelLarge, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium)
                                                Text("Buffer alvo: ${prof.targetBufferSec}s • Até ${prof.maxBitrateKbps / 1000} Mbps", color = SilverMuted, style = MaterialTheme.typography.labelSmall)
                                            }
                                            if (sel) Icon(Icons.Filled.Check, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }

                            HorizontalDivider(color = CinemaBorder)

                            SettingsToggleRow(
                                title = "Mostrar somente canais/links funcionais",
                                subtitle = "Filtra automaticamente canais offline no catálogo.",
                                checked = onlyFunctionalDefault,
                                onCheckedChange = onUpdateOnlyFunctionalDefault,
                                testTag = "settings_only_functional_switch",
                            )
                            SettingsToggleRow(
                                title = "Reproduzir próximo episódio automaticamente",
                                subtitle = "Avança direto para o próximo episódio em séries.",
                                checked = autoPlayNext,
                                onCheckedChange = onUpdateAutoPlayNext,
                                testTag = "settings_autoplay_next_switch",
                            )
                        }
                    }

                    // 6. TV Mirroring & App Updates
                    SettingsSectionTitle("TV / PROJETOR & ATUALIZAÇÕES")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                onDismiss()
                                onOpenTvMirroring()
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("settings_open_cast_button"),
                        ) {
                            Icon(AppIcons.Cast, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Transmitir TV", color = TextPrimary, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                onDismiss()
                                onOpenUpdates()
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("settings_open_updates_button"),
                        ) {
                            Icon(AppIcons.SystemUpdate, contentDescription = null, tint = if (hasUpdateAvailable) ElectricCyan else SilverMuted, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (hasUpdateAvailable) "Atualizar!" else "Atualizações", color = TextPrimary, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelSmall,
        color = SilverMuted,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = 1.sp,
        modifier = Modifier.padding(start = 4.dp),
    )
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, color = TextPrimary, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = SilverMuted, style = MaterialTheme.typography.labelSmall)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag),
        )
    }
}
