package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.ServerEntity
import com.example.data.model.DecryptedServerCredentials
import com.example.data.model.ServerKind
import com.example.data.model.ServerTestResult
import com.example.ui.icons.AppIcons
import com.example.ui.theme.CardElevated
import com.example.ui.theme.ElectricCyan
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

data class ServerFormSubmission(
    val existingId: Long? = null,
    val label: String,
    val kind: ServerKind,
    val baseUrl: String,
    val username: String,
    val password: String,
    val mac: String,
    val headers: Map<String, String>,
    val priority: Int,
    val maxConnections: Int,
    val enabled: Boolean,
    val lastCheckSummary: String,
)

@Composable
fun ServersListSection(
    servers: List<ServerEntity>,
    isTestingConnection: Boolean,
    lastTestResult: ServerTestResult?,
    onTestConnection: (ServerKind, String, String, String, String, Map<String, String>) -> Unit,
    onSaveServer: (ServerFormSubmission) -> Unit,
    onClearTestResult: () -> Unit,
    onToggleEnabled: (Long, Boolean) -> Unit,
    onDeleteServer: (Long) -> Unit,
    onStartIngest: (Long, Boolean) -> Unit,
    onStartProbe: (Long) -> Unit,
    onDecryptForEdit: (ServerEntity) -> DecryptedServerCredentials,
) {
    var showAddDialog by remember { mutableStateOf(false) }
    var editingServer by remember { mutableStateOf<ServerEntity?>(null) }
    var allowTmdbMatch by remember { mutableStateOf(false) }

    if (showAddDialog || editingServer != null) {
        val editing = editingServer
        val initialCreds = remember(editing?.id) {
            if (editing != null) onDecryptForEdit(editing) else DecryptedServerCredentials()
        }
        AddOrEditServerDialog(
            editing = editing,
            initialCreds = initialCreds,
            isTesting = isTestingConnection,
            testResult = lastTestResult,
            onTest = onTestConnection,
            onSave = { submission ->
                onSaveServer(submission)
                showAddDialog = false
                editingServer = null
                onClearTestResult()
            },
            onDismiss = {
                showAddDialog = false
                editingServer = null
                onClearTestResult()
            },
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp).testTag("servers_lazy_list"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Servidores cadastrados (${servers.size})",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Credenciais Xtream/Stalker protegidas no Keystore do sistema.",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                    )
                }
                Button(
                    onClick = {
                        onClearTestResult()
                        showAddDialog = true
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = ObsidianBg),
                    modifier = Modifier.height(48.dp).testTag("add_server_button"),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Adicionar", fontWeight = FontWeight.Bold)
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Usar busca TMDB ao ingerir (se configurada)",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
                Switch(checked = allowTmdbMatch, onCheckedChange = { allowTmdbMatch = it })
            }
        }

        if (servers.isEmpty()) {
            item {
                Surface(
                    color = CardElevated,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(AppIcons.Dns, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(36.dp))
                        Text(
                            text = "Nenhum servidor cadastrado ainda",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "Adicione M3U, Xtream, Stalker, Addon ou JSON para ingerir, testar streams e curar tudo localmente.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                    }
                }
            }
        } else {
            items(servers, key = { it.id }) { srv ->
                ServerCard(
                    server = srv,
                    onToggleEnabled = { enabled -> onToggleEnabled(srv.id, enabled) },
                    onEdit = {
                        onClearTestResult()
                        editingServer = srv
                    },
                    onIngest = { onStartIngest(srv.id, allowTmdbMatch) },
                    onProbe = { onStartProbe(srv.id) },
                    onDelete = { onDeleteServer(srv.id) },
                )
            }
        }

        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun ServerCard(
    server: ServerEntity,
    onToggleEnabled: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onIngest: () -> Unit,
    onProbe: () -> Unit,
    onDelete: () -> Unit,
) {
    val ratePct = (server.successRate * 100).toInt()
    val scoreColor =
        when {
            !server.enabled -> TextSecondary
            server.totalChecked >= 3 && server.successRate < 0.40 -> StatusOffline
            server.globalScore >= 70.0 -> StatusOnline
            server.globalScore >= 40.0 -> StatusUnverifiable
            else -> ElectricCyan
        }
    val dateFmt = remember { SimpleDateFormat("dd/MM HH:mm", Locale("pt", "BR")) }

    Surface(
        color = CardElevated,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, if (server.enabled) ElectricCyan.copy(alpha = 0.22f) else TextSecondary.copy(alpha = 0.15f)),
        modifier = Modifier.fillMaxWidth().testTag("server_card_${server.id}"),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    color = ElectricCyan.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(8.dp),
                ) {
                    Text(
                        text = server.kind.label.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = ElectricCyan,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = server.label,
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "Prioridade ${server.priority} • Max ${server.maxConnections} conexões",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                    )
                }
                Switch(
                    checked = server.enabled,
                    onCheckedChange = onToggleEnabled,
                    modifier = Modifier.testTag("server_enable_switch_${server.id}"),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(color = scoreColor.copy(alpha = 0.14f), shape = RoundedCornerShape(8.dp)) {
                    Text(
                        text = "Score ${server.globalScore.toInt()} • $ratePct% OK",
                        style = MaterialTheme.typography.labelSmall,
                        color = scoreColor,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
                val lastCheckText =
                    server.lastCheckAt?.let { dateFmt.format(Date(it)) } ?: "Sem checagem"
                Text(
                    text = "${server.lastCheckSummary.ifBlank { "Pronto" }} ($lastCheckText)",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = onIngest,
                    enabled = server.enabled,
                    modifier = Modifier.weight(1f).height(48.dp).testTag("ingest_server_button_${server.id}"),
                ) {
                    Icon(AppIcons.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Ingerir", maxLines = 1)
                }
                OutlinedButton(
                    onClick = onProbe,
                    enabled = server.enabled,
                    modifier = Modifier.weight(1f).height(48.dp).testTag("probe_server_button_${server.id}"),
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Testar", maxLines = 1)
                }
                IconButton(onClick = onEdit, modifier = Modifier.testTag("edit_server_button_${server.id}")) {
                    Icon(Icons.Filled.Edit, contentDescription = "Editar servidor", tint = TextPrimary)
                }
                IconButton(onClick = onDelete, modifier = Modifier.testTag("delete_server_button_${server.id}")) {
                    Icon(Icons.Filled.Delete, contentDescription = "Excluir servidor", tint = StatusOffline)
                }
            }
        }
    }
}

@Composable
private fun AddOrEditServerDialog(
    editing: ServerEntity?,
    initialCreds: DecryptedServerCredentials,
    isTesting: Boolean,
    testResult: ServerTestResult?,
    onTest: (ServerKind, String, String, String, String, Map<String, String>) -> Unit,
    onSave: (ServerFormSubmission) -> Unit,
    onDismiss: () -> Unit,
) {
    var kind by remember(editing?.id) { mutableStateOf(editing?.kind ?: ServerKind.M3U) }
    var label by remember(editing?.id) { mutableStateOf(editing?.label.orEmpty()) }
    var baseUrl by remember(editing?.id) { mutableStateOf(editing?.baseUrl.orEmpty()) }
    var username by remember(editing?.id) { mutableStateOf(initialCreds.username) }
    var password by remember(editing?.id) { mutableStateOf(initialCreds.password) }
    var mac by remember(editing?.id) { mutableStateOf(initialCreds.mac) }
    var userAgent by remember(editing?.id) { mutableStateOf(initialCreds.headers["User-Agent"].orEmpty()) }
    var referer by remember(editing?.id) { mutableStateOf(initialCreds.headers["Referer"].orEmpty()) }
    var cookie by remember(editing?.id) { mutableStateOf(initialCreds.headers["Cookie"].orEmpty()) }
    var priorityText by remember(editing?.id) { mutableStateOf((editing?.priority ?: 50).toString()) }
    var maxConnText by remember(editing?.id) { mutableStateOf((editing?.maxConnections ?: 20).toString()) }
    var enabled by remember(editing?.id) { mutableStateOf(editing?.enabled ?: true) }

    val filePicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri != null) {
                baseUrl = uri.toString()
                if (label.isBlank()) label = "M3U Local"
            }
        }

    fun buildHeadersMap(): Map<String, String> =
        buildMap {
            if (userAgent.isNotBlank()) put("User-Agent", userAgent.trim())
            if (referer.isNotBlank()) put("Referer", referer.trim())
            if (cookie.isNotBlank()) put("Cookie", cookie.trim())
        }

    val canSave = label.isNotBlank() && baseUrl.isNotBlank() && (testResult?.success == true)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SlateSurface,
        title = {
            Text(
                text = if (editing != null) "Editar Servidor" else "Adicionar Servidor",
                color = TextPrimary,
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ServerKind.entries.forEach { option ->
                        FilterChip(
                            selected = kind == option,
                            onClick = { kind = option },
                            label = { Text(option.label) },
                            modifier = Modifier.testTag("server_kind_chip_${option.wire}"),
                        )
                    }
                }

                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Nome do servidor") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("server_label_input"),
                )

                val urlLabel =
                    when (kind) {
                        ServerKind.M3U -> "URL da playlist M3U ou arquivo local"
                        ServerKind.XTREAM -> "Host Xtream (ex.: http://servidor.com:8080)"
                        ServerKind.STALKER -> "URL do portal Stalker (ex.: http://portal.com/c/)"
                        ServerKind.ADDON -> "URL do manifest.json do Addon"
                        ServerKind.JSON -> "URL do feed JSON"
                    }
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text(urlLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("server_url_input"),
                )

                if (kind == ServerKind.M3U) {
                    OutlinedButton(
                        onClick = { filePicker.launch(arrayOf("*/*")) },
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("server_pick_m3u_button"),
                    ) {
                        Icon(AppIcons.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Importar arquivo M3U local")
                    }
                }

                if (kind == ServerKind.XTREAM) {
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text("Usuário Xtream") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("server_username_input"),
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Senha Xtream") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth().testTag("server_password_input"),
                    )
                }

                if (kind == ServerKind.STALKER) {
                    OutlinedTextField(
                        value = mac,
                        onValueChange = { mac = it },
                        label = { Text("MAC Address (ex.: 00:1A:79:XX:XX:XX)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("server_mac_input"),
                    )
                }

                Text(
                    text = "Headers HTTP customizados",
                    style = MaterialTheme.typography.labelMedium,
                    color = ElectricCyan,
                    fontWeight = FontWeight.SemiBold,
                )
                OutlinedTextField(
                    value = userAgent,
                    onValueChange = { userAgent = it },
                    label = { Text("User-Agent (opcional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("server_ua_input"),
                )
                OutlinedTextField(
                    value = referer,
                    onValueChange = { referer = it },
                    label = { Text("Referer (opcional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("server_referer_input"),
                )
                OutlinedTextField(
                    value = cookie,
                    onValueChange = { cookie = it },
                    label = { Text("Cookie (opcional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("server_cookie_input"),
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = priorityText,
                        onValueChange = { priorityText = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Prioridade (1-100)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("server_priority_input"),
                    )
                    OutlinedTextField(
                        value = maxConnText,
                        onValueChange = { maxConnText = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Máx conexões") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("server_max_conn_input"),
                    )
                }

                Button(
                    onClick = {
                        onTest(kind, baseUrl, username, password, mac, buildHeadersMap())
                    },
                    enabled = !isTesting && baseUrl.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("server_test_connection_button"),
                ) {
                    if (isTesting) {
                        CircularProgressIndicator(
                            color = ObsidianBg,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Testando conexão...")
                    } else {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Testar conexão (obrigatório)")
                    }
                }

                testResult?.let { res ->
                    Surface(
                        color = (if (res.success) StatusOnline else StatusOffline).copy(alpha = 0.14f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().testTag("server_test_result_card"),
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = res.summary,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (res.success) StatusOnline else StatusOffline,
                                fontWeight = FontWeight.Bold,
                            )
                            if (res.detail.isNotBlank()) {
                                Text(
                                    text = res.detail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        ServerFormSubmission(
                            existingId = editing?.id,
                            label = label,
                            kind = kind,
                            baseUrl = baseUrl,
                            username = username,
                            password = password,
                            mac = mac,
                            headers = buildHeadersMap(),
                            priority = priorityText.toIntOrNull()?.coerceIn(1, 100) ?: 50,
                            maxConnections = maxConnText.toIntOrNull()?.coerceIn(1, 50) ?: 20,
                            enabled = enabled,
                            lastCheckSummary = testResult?.summary.orEmpty(),
                        )
                    )
                },
                enabled = canSave,
                modifier = Modifier.testTag("server_save_button"),
            ) {
                Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Salvar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar", color = TextSecondary)
            }
        },
    )
}
