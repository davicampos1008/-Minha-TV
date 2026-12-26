package com.example.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.AppUpdateUiState
import com.example.ui.icons.AppIcons
import com.example.ui.theme.CardElevated
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.SlateSurfaceVariant
import com.example.ui.theme.StatusOffline
import com.example.ui.theme.StatusOnline
import com.example.ui.theme.StatusUnverifiable
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun UpdateNotificationBanner(
    state: AppUpdateUiState,
    onOpenDialog: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val update = state.availableUpdate
    AnimatedVisibility(visible = state.shouldShowBanner && update != null, modifier = modifier) {
        if (update != null) {
            Surface(
                color = CardElevated,
                shape = RoundedCornerShape(14.dp),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .border(1.dp, ElectricCyan.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                        .testTag("update_notification_banner"),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier =
                            Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(ElectricCyan.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = AppIcons.SystemUpdate,
                            contentDescription = "Atualização disponível",
                            tint = ElectricCyan,
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Nova versão v${update.versionName} disponível",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text =
                                if (state.isDownloading) {
                                    "Baixando atualização (${(state.downloadProgress * 100).toInt()}%)..."
                                } else {
                                    "Instala por cima sem perder suas playlists"
                                },
                            style = MaterialTheme.typography.labelSmall,
                            color = ElectricCyan,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    FilledTonalButton(
                        onClick = onOpenDialog,
                        modifier = Modifier.tvFocusRing().testTag("update_banner_action_button"),
                    ) {
                        Text(if (state.isDownloading) "Ver" else "Atualizar")
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.tvFocusRing().testTag("update_banner_dismiss_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Dispensar aviso de atualização",
                            tint = TextSecondary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun UpdateCenterDialog(
    state: AppUpdateUiState,
    onScanNow: () -> Unit,
    onSaveRepoAndScan: (String) -> Unit,
    onDownloadAndInstall: () -> Unit,
    onInstallDownloadedApk: () -> Unit,
    onOpenPermissionSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var repoText by remember(state.githubRepo) { mutableStateOf(state.githubRepo) }
    var showRepoEditor by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SlateSurface,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = AppIcons.SystemUpdate,
                    contentDescription = null,
                    tint = ElectricCyan,
                    modifier = Modifier.size(24.dp),
                )
                Column {
                    Text(
                        text = "Atualizações do Minha TV",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Versão instalada: v${state.currentVersionName} (build ${state.currentVersionCode})",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Overwrite guarantee info pill
                Surface(
                    color = StatusOnline.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = AppIcons.Shield,
                            contentDescription = null,
                            tint = StatusOnline,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "Atualização por cima: substitui o app automaticamente sem precisar desinstalar e mantém todas as suas playlists e perfis salvos.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary,
                        )
                    }
                }

                val isTvDevice = remember { com.example.domain.AppUpdateManager.isAndroidTvOrProjector(context) }
                Surface(
                    color = CardElevated,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("update_tv_projector_card"),
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = AppIcons.Tv,
                                contentDescription = null,
                                tint = ElectricCyan,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text =
                                    if (isTvDevice) "Modo detectado: Android TV / Projetor"
                                    else "APK para Android TV & Projetor disponível",
                                style = MaterialTheme.typography.labelLarge,
                                color = ElectricCyan,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Text(
                            text = "Canal TV/Projetor (Leanback + D-Pad): MinhaTV-AndroidTV-Projetor.apk com atualização automática integrada via GitHub Releases.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                        OutlinedButton(
                            onClick = {
                                val tvReleaseUrl = "https://github.com/${state.githubRepo}/releases"
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(tvReleaseUrl))
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("open_tv_apk_releases_button"),
                        ) {
                            Icon(AppIcons.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Baixar APK Android TV / Projetor (GitHub)")
                        }
                    }
                }

                // Current scan / release status card
                when {
                    state.isChecking -> {
                        Surface(
                            color = CardElevated,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                CircularProgressIndicator(
                                    color = ElectricCyan,
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier.size(22.dp),
                                )
                                Text(
                                    text = "Varrendo GitHub Releases em ${state.githubRepo}...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextPrimary,
                                )
                            }
                        }
                    }

                    state.availableUpdate != null -> {
                        val update = state.availableUpdate
                        Surface(
                            color = CardElevated,
                            shape = RoundedCornerShape(14.dp),
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, ElectricCyan.copy(alpha = 0.4f), RoundedCornerShape(14.dp)),
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = update.releaseTitle.ifBlank { "Versão v${update.versionName}" },
                                        style = MaterialTheme.typography.titleSmall,
                                        color = ElectricCyan,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (update.apkSizeBytes > 0L) {
                                        Text(
                                            text = formatFileSizeMb(update.apkSizeBytes),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = TextSecondary,
                                        )
                                    }
                                }

                                if (update.releaseNotes.isNotBlank()) {
                                    Text(
                                        text = update.releaseNotes.take(420),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary,
                                    )
                                }

                                if (state.isDownloading) {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        LinearProgressIndicator(
                                            progress = { state.downloadProgress.coerceIn(0f, 1f) },
                                            color = ElectricCyan,
                                            trackColor = SlateSurfaceVariant,
                                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(999.dp)),
                                        )
                                        Text(
                                            text =
                                                if (state.totalBytes > 0L) {
                                                    "Baixando APK: ${formatFileSizeMb(state.downloadedBytes)} / ${formatFileSizeMb(state.totalBytes)} (${(state.downloadProgress * 100).toInt()}%)"
                                                } else {
                                                    "Baixando APK: ${formatFileSizeMb(state.downloadedBytes)}..."
                                                },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ElectricCyan,
                                        )
                                    }
                                } else if (state.needsInstallPermission) {
                                    Surface(
                                        color = StatusUnverifiable.copy(alpha = 0.14f),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Text(
                                                text = "Permita que o Minha TV instale atualizações deste app nas configurações do Android e toque em Instalar novamente.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = TextPrimary,
                                            )
                                            Button(
                                                onClick = onOpenPermissionSettings,
                                                modifier = Modifier.fillMaxWidth().testTag("update_open_permission_button"),
                                            ) {
                                                Text("Autorizar instalação no Android")
                                            }
                                            if (state.downloadedApkPath != null) {
                                                OutlinedButton(
                                                    onClick = onInstallDownloadedApk,
                                                    modifier = Modifier.fillMaxWidth().testTag("update_install_ready_button"),
                                                ) {
                                                    Text("Já autorizei • Instalar por cima")
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    Button(
                                        onClick = {
                                            if (state.downloadedApkPath != null) onInstallDownloadedApk()
                                            else onDownloadAndInstall()
                                        },
                                        colors =
                                            ButtonDefaults.buttonColors(
                                                containerColor = ElectricCyan,
                                                contentColor = ObsidianBg,
                                            ),
                                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("update_download_install_button"),
                                    ) {
                                        Icon(AppIcons.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text =
                                                if (state.downloadedApkPath != null) "Instalar APK baixado por cima"
                                                else "Baixar e instalar por cima",
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }

                                if (update.htmlUrl.startsWith("https://github.com/")) {
                                    TextButton(
                                        onClick = {
                                            runCatching {
                                                context.startActivity(
                                                    Intent(Intent.ACTION_VIEW, Uri.parse(update.htmlUrl))
                                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                )
                                            }
                                        },
                                        modifier = Modifier.align(Alignment.End),
                                    ) {
                                        Text("Ver release no GitHub", color = TextSecondary)
                                    }
                                }
                            }
                        }
                    }

                    state.upToDateMessage != null -> {
                        Surface(
                            color = CardElevated,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = null,
                                    tint = StatusOnline,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = state.upToDateMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextPrimary,
                                )
                            }
                        }
                    }
                }

                state.errorMessage?.let { err ->
                    Surface(
                        color = StatusOffline.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = StatusOffline,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }

                // Scan now button + optional repository setting
                FilledTonalButton(
                    onClick = onScanNow,
                    enabled = !state.isChecking && !state.isDownloading,
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("update_scan_now_button"),
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Varrer atualizações agora")
                }

                TextButton(
                    onClick = { showRepoEditor = !showRepoEditor },
                    modifier = Modifier.align(Alignment.Start).testTag("update_toggle_repo_editor"),
                ) {
                    Text(
                        text = if (showRepoEditor) "Ocultar repositório GitHub" else "Repositório: ${state.githubRepo} (alterar)",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                    )
                }

                AnimatedVisibility(visible = showRepoEditor) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = repoText,
                            onValueChange = { repoText = it },
                            label = { Text("Repositório GitHub (usuario/repositorio)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("update_repo_input"),
                        )
                        OutlinedButton(
                            onClick = { onSaveRepoAndScan(repoText) },
                            enabled = !state.isChecking && !state.isDownloading,
                            modifier = Modifier.fillMaxWidth().testTag("update_save_repo_button"),
                        ) {
                            Text("Salvar repositório e varrer")
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("update_dialog_close_button"),
            ) {
                Text("Fechar", color = ElectricCyan)
            }
        },
    )
}

private fun formatFileSizeMb(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val mb = bytes.toDouble() / (1024.0 * 1024.0)
    return String.format("%.1f MB", mb)
}
