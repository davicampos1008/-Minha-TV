package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.icons.AppIcons
import com.example.ui.theme.CinemaBorder
import com.example.ui.theme.CinemaCard
import com.example.ui.theme.CinemaSurface
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.NetflixRed
import com.example.ui.theme.SilverMuted
import com.example.ui.theme.TextPrimary

private val PRESET_DIVISIONS =
    listOf(
        "TV Aberta",
        "Filmes",
        "Séries",
        "Esportes",
        "Notícias",
        "Infantil",
        "Documentários",
    )

@Composable
fun QuickCreatePlaylistDialog(
    title: String = "Nova Playlist",
    subtitle: String = "Dê um nome e escolha divisões opcionais para organizar seus canais aprovados.",
    confirmLabel: String = "Criar Playlist",
    onConfirm: (name: String, divisions: List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    var playlistName by remember { mutableStateOf("") }
    var customDivisionText by remember { mutableStateOf("") }
    val selectedDivisions = remember { mutableStateListOf<String>() }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CinemaSurface,
        title = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                    imageVector = AppIcons.PlaylistAdd,
                    contentDescription = null,
                    tint = NetflixRed,
                    modifier = Modifier.size(24.dp),
                )
                Text(
                    text = title,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = SilverMuted,
                )

                OutlinedTextField(
                    value = playlistName,
                    onValueChange = { playlistName = it },
                    label = { Text("Nome da playlist") },
                    placeholder = { Text("Ex: Minha TV, Filmes Casa, Esportes...") },
                    singleLine = true,
                    colors =
                        OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = NetflixRed,
                            unfocusedBorderColor = CinemaBorder,
                            focusedContainerColor = CinemaCard,
                            unfocusedContainerColor = CinemaCard,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            focusedLabelColor = NetflixRed,
                            unfocusedLabelColor = SilverMuted,
                        ),
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .testTag("quick_create_playlist_name_input"),
                )

                Text(
                    text = "Categorias / divisões rápidas (opcional)",
                    style = MaterialTheme.typography.labelMedium,
                    color = SilverMuted,
                    fontWeight = FontWeight.SemiBold,
                )

                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PRESET_DIVISIONS.forEach { preset ->
                        val isSelected = preset in selectedDivisions
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                if (isSelected) selectedDivisions.remove(preset)
                                else selectedDivisions.add(preset)
                            },
                            label = { Text(preset) },
                            colors =
                                FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = ElectricCyan.copy(alpha = 0.22f),
                                    selectedLabelColor = ElectricCyan,
                                    containerColor = CinemaCard,
                                    labelColor = SilverMuted,
                                ),
                            border =
                                FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = isSelected,
                                    borderColor = CinemaBorder,
                                    selectedBorderColor = ElectricCyan,
                                ),
                            modifier = Modifier.testTag("quick_playlist_div_${preset.lowercase().replace(" ", "_")}"),
                        )
                    }
                }

                OutlinedTextField(
                    value = customDivisionText,
                    onValueChange = { customDivisionText = it },
                    label = { Text("Outras divisões (separadas por vírgula)") },
                    placeholder = { Text("Ex: Animes, Shows, 4K") },
                    singleLine = true,
                    colors =
                        OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ElectricCyan,
                            unfocusedBorderColor = CinemaBorder,
                            focusedContainerColor = CinemaCard,
                            unfocusedContainerColor = CinemaCard,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            focusedLabelColor = ElectricCyan,
                            unfocusedLabelColor = SilverMuted,
                        ),
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .testTag("quick_create_playlist_divisions_input"),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmed = playlistName.trim()
                    if (trimmed.isNotEmpty()) {
                        val extraDivs =
                            customDivisionText
                                .split(',', ';', '|')
                                .map { it.trim() }
                                .filter { it.isNotBlank() }
                        val allDivs = (selectedDivisions.toList() + extraDivs).distinct()
                        onConfirm(trimmed, allDivs)
                    }
                },
                enabled = playlistName.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = NetflixRed, contentColor = Color.White),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.height(48.dp).testTag("quick_create_playlist_confirm_button"),
            ) {
                Icon(AppIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(confirmLabel, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.height(48.dp),
            ) {
                Text("Cancelar", color = SilverMuted)
            }
        },
    )
}
