package com.example.ui.screens

import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.ContentEntity
import com.example.data.local.CurationJobEntity
import com.example.data.local.DebridConfigEntity
import com.example.data.local.ExportSnapshotEntity
import com.example.data.local.SchemaVersionEntity
import com.example.data.local.ServerEntity
import com.example.data.local.ServerLogEntity
import com.example.data.local.TriageStreamRow
import com.example.data.model.AudioPreference
import com.example.data.model.DebridProvider
import com.example.data.model.DebridValidationResult
import com.example.data.model.DecisionUndoEntry
import com.example.data.model.DecryptedServerCredentials
import com.example.data.model.ServerKind
import com.example.data.model.ServerTestResult
import com.example.data.model.StreamDecision
import com.example.data.model.TriageFilterState
import com.example.domain.LocalServerStatus
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.TextSecondary

enum class CurationStudioTab(val label: String) {
    SERVERS("Servidores"),
    RECOMMENDED("Recomendadas"),
    DEBRID("Debrid"),
    TRIAGE("Triagem"),
    EXPORT("Saída"),
    DIAGNOSTICS("Diagnóstico"),
}

@Composable
fun CurationStudioScreen(
    servers: List<ServerEntity>,
    presetServers: List<ServerEntity>,
    debridConfigs: List<DebridConfigEntity>,
    debridValidationState: DebridValidationResult,
    schemaVersions: List<SchemaVersionEntity>,
    lastMigrationReport: String,
    isTestingServer: Boolean,
    lastServerTestResult: ServerTestResult?,
    triageStreams: List<TriageStreamRow>,
    contents: List<ContentEntity>,
    possibleDuplicates: List<ContentEntity>,
    streamGroups: List<String>,
    triageFilter: TriageFilterState,
    undoStack: List<DecisionUndoEntry>,
    jobs: List<CurationJobEntity>,
    logs: List<ServerLogEntity>,
    snapshots: List<ExportSnapshotEntity>,
    localServerStatus: LocalServerStatus,
    minScoreFloor: Double,
    audioPreference: AudioPreference,
    maxStorageMb: Int,
    openSubtitlesKey: String,
    onTestServerConnection: (ServerKind, String, String, String, String, Map<String, String>) -> Unit,
    onSaveServer: (ServerFormSubmission) -> Unit,
    onClearServerTestResult: () -> Unit,
    onToggleServerEnabled: (Long, Boolean) -> Unit,
    onDeleteServer: (Long) -> Unit,
    onStartIngest: (Long, Boolean) -> Unit,
    onStartProbe: (Long?) -> Unit,
    onDecryptServerForEdit: (ServerEntity) -> DecryptedServerCredentials,
    onAdoptPreset: (Long) -> Unit,
    onAdoptAllPresetsByTag: (String) -> Unit,
    onUnlinkPreset: (Long) -> Unit,
    onValidateDebridKey: (DebridProvider, String) -> Unit,
    onSaveDebridAddon: (DebridAddonSubmission) -> Unit,
    onRotateDebridKey: (Long, String) -> Unit,
    onUpdateTriageFilter: (TriageFilterState) -> Unit,
    onSetStreamDecision: (Long, StreamDecision, String) -> Unit,
    onUndoDecision: () -> Unit,
    onBulkKeepAlive: (Long?) -> Unit,
    onBulkKillDead: (Long?) -> Unit,
    onBulkKillSlowAbove: (Long?, Long) -> Unit,
    onMergeDuplicate: (Long, Long) -> Unit,
    onConfirmDistinct: (Long) -> Unit,
    onSetPreferredServer: (Long, Long?) -> Unit,
    onPlayContent: (Long) -> Unit,
    onToggleLocalServer: (Boolean) -> Unit,
    onToggleLan: (Boolean) -> Unit,
    onExportM3uToUri: (Uri, Boolean) -> Unit,
    onExportJsonToUri: (Uri, Boolean) -> Unit,
    onPauseJob: (Long) -> Unit,
    onResumeJob: (Long) -> Unit,
    onCancelJob: (Long) -> Unit,
    onSaveScoreFloor: (Double) -> Unit,
    onSaveAudioPreference: (AudioPreference) -> Unit,
    onSaveMaxStorageMb: (Int) -> Unit,
    onSaveOpenSubtitlesKey: (String) -> Unit,
    onPruneDeadStreams: (Int) -> Unit,
    onRunMigrationDryRun: () -> Unit,
    onClearLogs: () -> Unit,
    onToast: (String) -> Unit,
) {
    var activeSubTab by remember { mutableStateOf(CurationStudioTab.SERVERS) }
    var selectedDebridTemplate by remember { mutableStateOf<ServerEntity?>(null) }

    Column(modifier = Modifier.fillMaxSize().testTag("curation_studio_screen")) {
        ScrollableTabRow(
            selectedTabIndex = CurationStudioTab.entries.indexOf(activeSubTab),
            containerColor = SlateSurface,
            contentColor = ElectricCyan,
            edgePadding = 8.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            CurationStudioTab.entries.forEach { tab ->
                Tab(
                    selected = activeSubTab == tab,
                    onClick = { activeSubTab = tab },
                    text = {
                        Text(
                            text = tab.label,
                            color = if (activeSubTab == tab) ElectricCyan else TextSecondary,
                        )
                    },
                    modifier = Modifier.testTag("curation_subtab_${tab.name.lowercase()}"),
                )
            }
        }

        when (activeSubTab) {
            CurationStudioTab.SERVERS ->
                ServersListSection(
                    servers = servers,
                    isTestingConnection = isTestingServer,
                    lastTestResult = lastServerTestResult,
                    onTestConnection = onTestServerConnection,
                    onSaveServer = onSaveServer,
                    onClearTestResult = onClearServerTestResult,
                    onToggleEnabled = onToggleServerEnabled,
                    onDeleteServer = onDeleteServer,
                    onStartIngest = onStartIngest,
                    onStartProbe = { srvId -> onStartProbe(srvId) },
                    onDecryptForEdit = onDecryptServerForEdit,
                )

            CurationStudioTab.RECOMMENDED ->
                RecommendedSourcesSection(
                    presets = presetServers,
                    onAdoptPreset = onAdoptPreset,
                    onAdoptAllByTag = onAdoptAllPresetsByTag,
                    onConfigureDebridForPreset = { presetSrv ->
                        selectedDebridTemplate = presetSrv
                        activeSubTab = CurationStudioTab.DEBRID
                    },
                    onUnlinkPreset = onUnlinkPreset,
                )

            CurationStudioTab.DEBRID ->
                DebridConfigSection(
                    debridConfigs = debridConfigs,
                    debridServers = servers.filter { it.debridConfigId != null },
                    initialTemplateServer = selectedDebridTemplate,
                    validationState = debridValidationState,
                    onValidateDebridKey = onValidateDebridKey,
                    onSaveDebridAddon = { submission ->
                        onSaveDebridAddon(submission)
                        selectedDebridTemplate = null
                    },
                    onRotateDebridKey = onRotateDebridKey,
                )

            CurationStudioTab.TRIAGE ->
                TriageSection(
                    streams = triageStreams,
                    contents = contents,
                    possibleDuplicates = possibleDuplicates,
                    servers = servers,
                    groups = streamGroups,
                    filterState = triageFilter,
                    undoStack = undoStack,
                    onUpdateFilter = onUpdateTriageFilter,
                    onSetDecision = onSetStreamDecision,
                    onUndo = onUndoDecision,
                    onBulkKeepAlive = onBulkKeepAlive,
                    onBulkKillDead = onBulkKillDead,
                    onBulkKillSlowAbove = onBulkKillSlowAbove,
                    onMergeDuplicate = onMergeDuplicate,
                    onConfirmDistinct = onConfirmDistinct,
                    onSetPreferredServer = onSetPreferredServer,
                    onPlayContent = onPlayContent,
                )

            CurationStudioTab.EXPORT ->
                ExportSection(
                    localServerStatus = localServerStatus,
                    snapshots = snapshots,
                    onToggleLocalServer = onToggleLocalServer,
                    onToggleLan = onToggleLan,
                    onExportM3uToUri = onExportM3uToUri,
                    onExportJsonToUri = onExportJsonToUri,
                    onToast = onToast,
                )

            CurationStudioTab.DIAGNOSTICS ->
                DiagnosticsSection(
                    jobs = jobs,
                    logs = logs,
                    schemaVersions = schemaVersions,
                    lastMigrationReport = lastMigrationReport,
                    minScoreFloor = minScoreFloor,
                    audioPreference = audioPreference,
                    maxStorageMb = maxStorageMb,
                    openSubtitlesKey = openSubtitlesKey,
                    onProbeAllServers = { onStartProbe(null) },
                    onPauseJob = onPauseJob,
                    onResumeJob = onResumeJob,
                    onCancelJob = onCancelJob,
                    onSaveScoreFloor = onSaveScoreFloor,
                    onSaveAudioPreference = onSaveAudioPreference,
                    onSaveMaxStorageMb = onSaveMaxStorageMb,
                    onSaveOpenSubtitlesKey = onSaveOpenSubtitlesKey,
                    onPruneDeadStreams = onPruneDeadStreams,
                    onRunMigrationDryRun = onRunMigrationDryRun,
                    onClearLogs = onClearLogs,
                )
        }
    }
}
