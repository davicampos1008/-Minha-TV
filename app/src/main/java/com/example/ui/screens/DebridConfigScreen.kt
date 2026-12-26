package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.curation.DebridManager
import com.example.data.local.DebridConfigEntity
import com.example.data.local.ServerEntity
import com.example.data.model.DebridProvider
import com.example.data.model.DebridValidationResult
import com.example.security.SecureCredentialStore
import com.example.ui.theme.CardElevated
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.MonoTextStyle
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.StatusOffline
import com.example.ui.theme.StatusOnline
import com.example.ui.theme.StatusUnverifiable
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.delay

data class DebridAddonSubmission(
    val serverLabel: String,
    val addonTemplateUrl: String,
    val provider: DebridProvider,
    val apiKey: String,
    val qualityFilters: List<String>,
    val languageFilters: List<String>,
)

@Composable
fun DebridConfigSection(
    debridConfigs: List<DebridConfigEntity>,
    debridServers: List<ServerEntity>,
    initialTemplateServer: ServerEntity?,
    validationState: DebridValidationResult,
    onValidateDebridKey: (DebridProvider, String) -> Unit,
    onSaveDebridAddon: (DebridAddonSubmission) -> Unit,
    onRotateDebridKey: (Long, String) -> Unit,
) {
    var provider by remember { mutableStateOf(DebridProvider.REAL_DEBRID) }
    var serverLabel by remember(initialTemplateServer?.id) {
        mutableStateOf(initialTemplateServer?.label ?: "Addon + Debrid")
    }
    var addonTemplateUrl by remember(initialTemplateServer?.id) {
        mutableStateOf(initialTemplateServer?.baseUrlTemplate?.ifBlank { initialTemplateServer.baseUrl } ?: "")
    }
    var apiKey by remember { mutableStateOf("") }
    var selectedQualities by remember { mutableStateOf(setOf("4k", "1080p", "720p")) }
    var selectedLanguages by remember { mutableStateOf(setOf("portuguese", "english")) }
    var rotatingConfig by remember { mutableStateOf<DebridConfigEntity?>(null) }
    var rotationNewKey by remember { mutableStateOf("") }

    val availableQualities = listOf("4k", "1080p", "720p", "480p", "cam", "scr")
    val availableLanguages = listOf("portuguese", "english", "spanish", "dual")
    val dateFmt = remember { SimpleDateFormat("dd/MM/yyyy", Locale("pt", "BR")) }

    // Debounced validation to avoid hammering provider rate-limit
    LaunchedEffect(provider, apiKey) {
        if (apiKey.trim().length >= 8) {
            delay(650L)
            onValidateDebridKey(provider, apiKey.trim())
        }
    }

    rotatingConfig?.let { cfg ->
        AlertDialog(
            onDismissRequest = { rotatingConfig = null },
            containerColor = SlateSurface,
            title = { Text("Rotacionar chave ${cfg.provider.label}", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Todas as URLs de addons derivadas desta conta serão remontadas de uma vez após validar a nova chave.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                    OutlinedTextField(
                        value = rotationNewKey,
                        onValueChange = { rotationNewKey = it },
                        label = { Text("Nova chave de API") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("debrid_rotate_key_input"),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRotateDebridKey(cfg.id, rotationNewKey.trim())
                        rotationNewKey = ""
                        rotatingConfig = null
                    },
                    enabled = rotationNewKey.trim().length >= 6,
                    modifier = Modifier.testTag("debrid_rotate_confirm_button"),
                ) {
                    Text("Validar e rotacionar")
                }
            },
            dismissButton = {
                TextButton(onClick = { rotatingConfig = null }) { Text("Cancelar") }
            },
        )
    }

    val maskedPreviewUrl =
        remember(addonTemplateUrl, provider, apiKey, selectedQualities, selectedLanguages) {
            if (addonTemplateUrl.isBlank()) ""
            else {
                val built =
                    DebridManager.buildAddonUrl(
                        templateUrl = DebridManager.normalizeAddonTemplate(addonTemplateUrl),
                        provider = provider,
                        apiKey = apiKey.ifBlank { "SUA_CHAVE" },
                        qualityFilters = selectedQualities.toList(),
                        languageFilters = selectedLanguages.toList(),
                    )
                SecureCredentialStore.redactSecrets(built)
            }
        }

    val canSave =
        serverLabel.isNotBlank() &&
            addonTemplateUrl.isNotBlank() &&
            apiKey.trim().length >= 6 &&
            validationState.isValid &&
            !validationState.isExpired

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp).testTag("debrid_config_list"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Surface(color = CardElevated, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Configurar Addon com Debrid",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Chave validada direto no provedor, criptografada no Keystore e mascarada em logs/exportações.",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        DebridProvider.entries.forEach { p ->
                            FilterChip(
                                selected = provider == p,
                                onClick = { provider = p },
                                label = { Text(p.label) },
                                modifier = Modifier.testTag("debrid_provider_${p.wire}"),
                            )
                        }
                    }

                    OutlinedTextField(
                        value = serverLabel,
                        onValueChange = { serverLabel = it },
                        label = { Text("Nome do Addon") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("debrid_label_input"),
                    )

                    OutlinedTextField(
                        value = addonTemplateUrl,
                        onValueChange = { addonTemplateUrl = it },
                        label = { Text("URL base do manifesto do addon") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("debrid_template_url_input"),
                    )

                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        label = { Text("Chave de API ${provider.label}") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("debrid_api_key_input"),
                    )

                    Text("Filtros de qualidade", style = MaterialTheme.typography.labelMedium, color = ElectricCyan)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        availableQualities.forEach { q ->
                            val selected = q in selectedQualities
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    selectedQualities = if (selected) selectedQualities - q else selectedQualities + q
                                },
                                label = { Text(q.uppercase()) },
                            )
                        }
                    }

                    Text("Filtros de idioma", style = MaterialTheme.typography.labelMedium, color = ElectricCyan)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        availableLanguages.forEach { lang ->
                            val selected = lang in selectedLanguages
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    selectedLanguages = if (selected) selectedLanguages - lang else selectedLanguages + lang
                                },
                                label = { Text(lang) },
                            )
                        }
                    }

                    if (maskedPreviewUrl.isNotBlank()) {
                        Surface(color = SlateSurface, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text("URL montada (chave mascarada):", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                                Text(maskedPreviewUrl, style = MonoTextStyle, color = TextPrimary)
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = { onValidateDebridKey(provider, apiKey.trim()) },
                        enabled = !validationState.isChecking && apiKey.trim().length >= 6,
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("debrid_validate_button"),
                    ) {
                        if (validationState.isChecking) {
                            CircularProgressIndicator(color = ElectricCyan, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Validando em ${provider.label}...")
                        } else {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Validar chave agora")
                        }
                    }

                    if (validationState.message.isNotBlank()) {
                        val color =
                            when {
                                !validationState.isValid || validationState.isExpired -> StatusOffline
                                validationState.isExpiringSoon -> StatusUnverifiable
                                else -> StatusOnline
                            }
                        Surface(
                            color = color.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, color.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth().testTag("debrid_validation_card"),
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(validationState.message, color = color, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                if (validationState.username.isNotBlank()) {
                                    Text(
                                        text = "Conta: ${validationState.username} • Plano: ${validationState.planName} • Expira: ${validationState.expiresAtFormatted}",
                                        color = TextSecondary,
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                            }
                        }
                    }

                    Button(
                        onClick = {
                            onSaveDebridAddon(
                                DebridAddonSubmission(
                                    serverLabel = serverLabel,
                                    addonTemplateUrl = addonTemplateUrl,
                                    provider = provider,
                                    apiKey = apiKey.trim(),
                                    qualityFilters = selectedQualities.toList(),
                                    languageFilters = selectedLanguages.toList(),
                                )
                            )
                            apiKey = ""
                        },
                        enabled = canSave,
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = ObsidianBg),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("debrid_save_button"),
                    ) {
                        Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Salvar Addon Debrid", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        if (debridConfigs.isNotEmpty()) {
            item {
                Text(
                    text = "Contas Debrid salvas (${debridConfigs.size})",
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                )
            }
            items(debridConfigs, key = { it.id }) { cfg ->
                val linkedCount = debridServers.count { it.debridConfigId == cfg.id }
                val daysLeft = cfg.expiresAtMs?.let { ((it - System.currentTimeMillis()) / TimeUnit.DAYS.toMillis(1)).toInt() }
                val expiringSoon = daysLeft != null && daysLeft in 0..7
                val expired = daysLeft != null && daysLeft < 0
                Surface(
                    color = CardElevated,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, if (expired || cfg.lastStatus.startsWith("REVOKED")) StatusOffline else if (expiringSoon) StatusUnverifiable else ElectricCyan.copy(alpha = 0.25f)),
                    modifier = Modifier.fillMaxWidth().testTag("debrid_account_card_${cfg.id}"),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "${cfg.provider.label} • ${cfg.planName} (${cfg.lastStatus})",
                                style = MaterialTheme.typography.labelLarge,
                                color = TextPrimary,
                                fontWeight = FontWeight.Bold,
                            )
                            val expStr = cfg.expiresAtMs?.let { dateFmt.format(Date(it)) } ?: "Sem data"
                            Text(
                                text = "$linkedCount addon(s) derivado(s) • Expira: $expStr",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (expired || expiringSoon) StatusUnverifiable else TextSecondary,
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                rotationNewKey = ""
                                rotatingConfig = cfg
                            },
                            modifier = Modifier.height(48.dp).testTag("rotate_debrid_button_${cfg.id}"),
                        ) {
                            Text("Rotacionar chave")
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(24.dp)) }
    }
}
