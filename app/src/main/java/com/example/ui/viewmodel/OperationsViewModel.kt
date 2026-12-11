package com.example.ui.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AiStreamEvent
import com.example.ai.AiTurnMessage
import com.example.ai.CommandSafetyReport
import com.example.data.local.AiLanguage
import com.example.data.local.PortForwardRuleEntity
import com.example.data.local.PortForwardType
import com.example.data.local.TransferHistoryEntity
import com.example.di.AppContainer
import com.example.monitoring.ServerTelemetry
import com.example.monitoring.ServerToolAction
import com.example.ssh.ActivePortForward
import com.example.ssh.RemoteFileEntry
import com.example.ssh.TransferJobItem
import com.example.util.SafDocumentHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

sealed interface SftpUiState {
    data object NoSession : SftpUiState
    data object Loading : SftpUiState
    data class Ready(
        val serverName: String,
        val currentPath: String,
        val entries: List<RemoteFileEntry>
    ) : SftpUiState
    data class Error(val message: String) : SftpUiState
}

sealed interface MonitoringUiState {
    data object NoSession : MonitoringUiState
    data object Loading : MonitoringUiState
    data class Ready(val serverName: String, val telemetry: ServerTelemetry) : MonitoringUiState
    data class Error(val message: String) : MonitoringUiState
}

data class RemoteEditorState(
    val isOpen: Boolean = false,
    val remotePath: String = "",
    val fileName: String = "",
    val content: String = "",
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val errorMessage: String? = null
)

class OperationsViewModel(
    private val container: AppContainer
) : ViewModel() {

    private val repository = container.repository
    private val sessionManager = container.sessionManager
    private val sftpManager = container.sftpManager
    private val portForwardingManager = container.portForwardingManager
    private val monitoringService = container.monitoringService
    private val toolsService = container.toolsService
    private val aiRepository = container.aiRepository

    // SFTP state
    private val _sftpState = MutableStateFlow<SftpUiState>(SftpUiState.NoSession)
    val sftpState: StateFlow<SftpUiState> = _sftpState.asStateFlow()

    private val _selectedRemotePaths = MutableStateFlow<Set<String>>(emptySet())
    val selectedRemotePaths: StateFlow<Set<String>> = _selectedRemotePaths.asStateFlow()

    private val _editorState = MutableStateFlow(RemoteEditorState())
    val editorState: StateFlow<RemoteEditorState> = _editorState.asStateFlow()

    private val _pendingDownloadEntry = MutableStateFlow<RemoteFileEntry?>(null)
    val pendingDownloadEntry: StateFlow<RemoteFileEntry?> = _pendingDownloadEntry.asStateFlow()

    private val _sftpBanner = MutableStateFlow<String?>(null)
    val sftpBanner: StateFlow<String?> = _sftpBanner.asStateFlow()

    val activeTransfers: StateFlow<List<TransferJobItem>> = sftpManager.transferQueue
    val transferHistory: StateFlow<List<TransferHistoryEntity>> = repository.transfers
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Port Forwarding state
    val portForwardRules: StateFlow<List<PortForwardRuleEntity>> = repository.portForwardRules
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val activeForwards: StateFlow<List<ActivePortForward>> = portForwardingManager.activeForwards

    // Monitoring & Server Tools state
    private val _monitoringState = MutableStateFlow<MonitoringUiState>(MonitoringUiState.NoSession)
    val monitoringState: StateFlow<MonitoringUiState> = _monitoringState.asStateFlow()

    private val _toolOutput = MutableStateFlow<String>("")
    val toolOutput: StateFlow<String> = _toolOutput.asStateFlow()

    private val _toolTitle = MutableStateFlow<String>("")
    val toolTitle: StateFlow<String> = _toolTitle.asStateFlow()

    private val _isToolRunning = MutableStateFlow(false)
    val isToolRunning: StateFlow<Boolean> = _isToolRunning.asStateFlow()

    // AI Assistant state
    private val _aiMessages = MutableStateFlow<List<AiTurnMessage>>(emptyList())
    val aiMessages: StateFlow<List<AiTurnMessage>> = _aiMessages.asStateFlow()

    private val _aiStreamingText = MutableStateFlow<String?>(null)
    val aiStreamingText: StateFlow<String?> = _aiStreamingText.asStateFlow()

    private val _isAiLoading = MutableStateFlow(false)
    val isAiLoading: StateFlow<Boolean> = _isAiLoading.asStateFlow()

    // ---- SFTP Operations ----

    fun loadSftpDirectory(path: String = "~") {
        val active = sessionManager.getAnyConnectedClient()
        if (active == null) {
            _sftpState.value = SftpUiState.NoSession
            return
        }
        val (profile, client) = active
        viewModelScope.launch {
            _sftpState.value = SftpUiState.Loading
            _selectedRemotePaths.value = emptySet()
            sftpManager.listDirectory(client, path).fold(
                onSuccess = { (resolvedPath, entries) ->
                    _sftpState.value = SftpUiState.Ready(profile.name, resolvedPath, entries)
                },
                onFailure = { e ->
                    _sftpState.value = SftpUiState.Error(e.message ?: "Failed to list directory.")
                }
            )
        }
    }

    fun toggleRemoteSelection(fullPath: String) {
        val current = _selectedRemotePaths.value
        _selectedRemotePaths.value = if (fullPath in current) current - fullPath else current + fullPath
    }

    fun clearRemoteSelection() {
        _selectedRemotePaths.value = emptySet()
    }

    fun createRemoteFolder(folderName: String) {
        val ready = _sftpState.value as? SftpUiState.Ready ?: return
        val client = sessionManager.getAnyConnectedClient()?.second ?: return
        val target = if (ready.currentPath == "/") "/$folderName" else "${ready.currentPath}/$folderName"
        viewModelScope.launch {
            sftpManager.createDirectory(client, target).onSuccess {
                loadSftpDirectory(ready.currentPath)
            }.onFailure {
                _sftpState.value = SftpUiState.Error(it.message ?: "Failed to create folder")
            }
        }
    }

    fun renameOrMoveRemote(entry: RemoteFileEntry, newFullPath: String) {
        val ready = _sftpState.value as? SftpUiState.Ready ?: return
        val client = sessionManager.getAnyConnectedClient()?.second ?: return
        viewModelScope.launch {
            sftpManager.renameOrMove(client, entry.fullPath, newFullPath).onSuccess {
                loadSftpDirectory(ready.currentPath)
            }.onFailure {
                _sftpState.value = SftpUiState.Error(it.message ?: "Failed to rename/move")
            }
        }
    }

    fun deleteSelectedRemote(entries: List<RemoteFileEntry>) {
        val ready = _sftpState.value as? SftpUiState.Ready ?: return
        val client = sessionManager.getAnyConnectedClient()?.second ?: return
        viewModelScope.launch {
            for (entry in entries) {
                sftpManager.deleteEntry(client, entry)
            }
            _selectedRemotePaths.value = emptySet()
            loadSftpDirectory(ready.currentPath)
        }
    }

    fun clearSftpBanner() {
        _sftpBanner.value = null
    }

    fun reportSftpPickerError(message: String) {
        _sftpBanner.value = message
    }

    fun prepareDownload(entry: RemoteFileEntry) {
        _pendingDownloadEntry.value = entry
    }

    fun clearPendingDownload() {
        _pendingDownloadEntry.value = null
    }

    fun completePendingDownload(targetUri: Uri?) {
        val entry = _pendingDownloadEntry.value
        _pendingDownloadEntry.value = null
        if (targetUri == null || entry == null) return
        downloadEntryToUri(entry, targetUri)
    }

    fun uploadFromUris(context: Context, uris: List<Uri>) {
        if (uris.isEmpty()) return
        val ready = _sftpState.value as? SftpUiState.Ready
        val active = sessionManager.getAnyConnectedClient()
        if (ready == null || active == null) {
            _sftpBanner.value = "Connect to an active SSH session before uploading files."
            return
        }
        val (profile, client) = active
        val appContext = context.applicationContext
        var queuedCount = 0
        for (uri in uris) {
            runCatching {
                SafDocumentHelper.tryTakePersistableReadPermission(appContext, uri)
                val (name, size) = SafDocumentHelper.queryDisplayNameAndSize(
                    context = appContext,
                    uri = uri,
                    fallbackName = "upload.bin"
                )
                sftpManager.enqueueUpload(
                    sshClient = client,
                    serverId = profile.id,
                    serverName = profile.name,
                    localUri = uri,
                    fileName = name,
                    remoteDir = ready.currentPath,
                    totalBytes = size
                )
                queuedCount++
            }.onFailure { err ->
                _sftpBanner.value = err.message ?: "Unable to open selected file for upload."
            }
        }
        if (queuedCount > 0) {
            _sftpBanner.value = "Queued $queuedCount file(s) for SFTP upload"
        }
    }

    fun downloadEntryToUri(entry: RemoteFileEntry, targetUri: Uri) {
        val active = sessionManager.getAnyConnectedClient()
        if (active == null) {
            _sftpBanner.value = "SSH session disconnected before download started."
            return
        }
        val (profile, client) = active
        sftpManager.enqueueDownload(
            sshClient = client,
            serverId = profile.id,
            serverName = profile.name,
            remoteEntry = entry,
            targetUri = targetUri
        )
        _sftpBanner.value = "Downloading ${entry.name}..."
    }

    fun cancelTransfer(id: String) = sftpManager.cancelTransfer(id)

    fun retryTransfer(id: String) {
        val client = sessionManager.getAnyConnectedClient()?.second
        sftpManager.retryTransfer(id, client)
    }

    fun openRemoteEditor(entry: RemoteFileEntry) {
        val client = sessionManager.getAnyConnectedClient()?.second ?: return
        _editorState.value = RemoteEditorState(
            isOpen = true,
            remotePath = entry.fullPath,
            fileName = entry.name,
            isLoading = true
        )
        viewModelScope.launch {
            sftpManager.readRemoteTextFile(client, entry.fullPath).fold(
                onSuccess = { text ->
                    _editorState.value = _editorState.value.copy(
                        content = text,
                        isLoading = false,
                        errorMessage = null
                    )
                },
                onFailure = { e ->
                    _editorState.value = _editorState.value.copy(
                        isLoading = false,
                        errorMessage = e.message ?: "Unable to read remote file"
                    )
                }
            )
        }
    }

    fun updateEditorContent(newContent: String) {
        _editorState.value = _editorState.value.copy(content = newContent)
    }

    fun saveRemoteEditor() {
        val state = _editorState.value
        val client = sessionManager.getAnyConnectedClient()?.second ?: return
        _editorState.value = state.copy(isSaving = true, errorMessage = null)
        viewModelScope.launch {
            sftpManager.writeRemoteTextFile(client, state.remotePath, state.content).fold(
                onSuccess = {
                    _editorState.value = _editorState.value.copy(isSaving = false, isOpen = false)
                    val ready = _sftpState.value as? SftpUiState.Ready
                    if (ready != null) loadSftpDirectory(ready.currentPath)
                },
                onFailure = { e ->
                    _editorState.value = _editorState.value.copy(
                        isSaving = false,
                        errorMessage = e.message ?: "Failed to save file"
                    )
                }
            )
        }
    }

    fun closeRemoteEditor() {
        _editorState.value = RemoteEditorState()
    }

    // ---- Port Forwarding Operations ----

    fun addPortForwardRule(
        serverId: String,
        label: String,
        type: PortForwardType,
        bindHost: String,
        localPort: Int,
        remoteHost: String,
        remotePort: Int,
        autoStart: Boolean
    ) {
        viewModelScope.launch {
            repository.savePortForwardRule(
                PortForwardRuleEntity(
                    id = UUID.randomUUID().toString(),
                    serverId = serverId,
                    label = label.ifBlank { "${type.name} :$localPort" },
                    type = type,
                    bindHost = bindHost.ifBlank { "127.0.0.1" },
                    localPort = localPort,
                    remoteHost = remoteHost.ifBlank { "127.0.0.1" },
                    remotePort = remotePort,
                    autoStart = autoStart
                )
            )
        }
    }

    fun deletePortForwardRule(ruleId: String) {
        portForwardingManager.stopForward(ruleId)
        viewModelScope.launch {
            repository.deletePortForwardRule(ruleId)
        }
    }

    fun togglePortForward(rule: PortForwardRuleEntity) {
        val isActive = activeForwards.value.any { it.rule.id == rule.id && it.isRunning }
        if (isActive) {
            portForwardingManager.stopForward(rule.id)
        } else {
            val activeId = sessionManager.activeSessionId.value ?: return
            val client = sessionManager.getActiveSshClient(activeId) ?: return
            portForwardingManager.startForward(activeId, client, rule)
        }
    }

    // ---- Server Monitoring & Tools ----

    fun refreshMonitoring() {
        val active = sessionManager.getAnyConnectedClient()
        if (active == null) {
            _monitoringState.value = MonitoringUiState.NoSession
            return
        }
        val (profile, client) = active
        viewModelScope.launch {
            _monitoringState.value = MonitoringUiState.Loading
            monitoringService.collectTelemetry(client).fold(
                onSuccess = { telemetry ->
                    _monitoringState.value = MonitoringUiState.Ready(profile.name, telemetry)
                },
                onFailure = { e ->
                    _monitoringState.value = MonitoringUiState.Error(e.message ?: "Monitoring failed")
                }
            )
        }
    }

    fun runServerTool(action: ServerToolAction) {
        val client = sessionManager.getAnyConnectedClient()?.second ?: return
        viewModelScope.launch {
            _isToolRunning.value = true
            _toolTitle.value = action.title
            toolsService.runCommand(client, action.command).fold(
                onSuccess = { _toolOutput.value = it },
                onFailure = { _toolOutput.value = "Error: ${it.message}" }
            )
            _isToolRunning.value = false
        }
    }

    fun fetchDockerLogs(containerId: String) {
        val client = sessionManager.getAnyConnectedClient()?.second ?: return
        viewModelScope.launch {
            _isToolRunning.value = true
            _toolTitle.value = "Docker Logs: $containerId"
            toolsService.fetchDockerLogs(client, containerId).fold(
                onSuccess = { _toolOutput.value = it },
                onFailure = { _toolOutput.value = "Error: ${it.message}" }
            )
            _isToolRunning.value = false
        }
    }

    fun checkGitStatus(path: String) {
        val client = sessionManager.getAnyConnectedClient()?.second ?: return
        viewModelScope.launch {
            _isToolRunning.value = true
            _toolTitle.value = "Git Status: $path"
            toolsService.checkGitStatus(client, path).fold(
                onSuccess = { _toolOutput.value = it },
                onFailure = { _toolOutput.value = "Error: ${it.message}" }
            )
            _isToolRunning.value = false
        }
    }

    fun killRemoteProcess(pid: String) {
        val client = sessionManager.getAnyConnectedClient()?.second ?: return
        viewModelScope.launch {
            _isToolRunning.value = true
            _toolTitle.value = "Terminate PID $pid"
            toolsService.killProcess(client, pid).fold(
                onSuccess = { _toolOutput.value = it; refreshMonitoring() },
                onFailure = { _toolOutput.value = "Error: ${it.message}" }
            )
            _isToolRunning.value = false
        }
    }

    // ---- AI Terminal Assistant ----

    fun sendAiPrompt(prompt: String, language: AiLanguage, includeServerContext: Boolean) {
        if (prompt.isBlank() || _isAiLoading.value) return
        val userTurn = AiTurnMessage(
            id = UUID.randomUUID().toString(),
            role = "user",
            text = prompt.trim()
        )
        val priorHistory = _aiMessages.value
        _aiMessages.value = priorHistory + userTurn

        val contextSummary = if (includeServerContext) {
            when (val mon = _monitoringState.value) {
                is MonitoringUiState.Ready ->
                    "Host: ${mon.telemetry.hostname}, OS: ${mon.telemetry.osInfo}, Load: ${mon.telemetry.load1m}, RAM: ${mon.telemetry.ramUsedMb}/${mon.telemetry.ramTotalMb}MB"
                else -> sessionManager.getAnyConnectedClient()?.first?.let {
                    "Server name: ${it.name}, Host: ${it.hostname}, User: ${it.username}, Port: ${it.port}"
                }
            }
        } else null

        viewModelScope.launch {
            aiRepository.sendPromptStream(
                userPrompt = prompt.trim(),
                history = priorHistory,
                language = language,
                serverContextSummary = contextSummary
            ).collect { event ->
                when (event) {
                    is AiStreamEvent.Loading -> {
                        _isAiLoading.value = true
                        _aiStreamingText.value = ""
                    }
                    is AiStreamEvent.Streaming -> {
                        _isAiLoading.value = true
                        _aiStreamingText.value = event.partialText
                    }
                    is AiStreamEvent.Completed -> {
                        _isAiLoading.value = false
                        _aiStreamingText.value = null
                        _aiMessages.value = _aiMessages.value + AiTurnMessage(
                            id = UUID.randomUUID().toString(),
                            role = "model",
                            text = event.fullText,
                            suggestedCommands = event.commands
                        )
                    }
                    is AiStreamEvent.Error -> {
                        _isAiLoading.value = false
                        _aiStreamingText.value = null
                        _aiMessages.value = _aiMessages.value + AiTurnMessage(
                            id = UUID.randomUUID().toString(),
                            role = "model",
                            text = event.message,
                            isError = true
                        )
                    }
                }
            }
        }
    }

    fun clearAiConversation() {
        _aiMessages.value = emptyList()
        _aiStreamingText.value = null
    }

    fun executeCommandInActiveTerminal(report: CommandSafetyReport): Boolean {
        val sessionId = sessionManager.activeSessionId.value ?: return false
        val client = sessionManager.getActiveSshClient(sessionId) ?: return false
        if (!client.isConnected) return false
        sessionManager.sendInput(sessionId, "${report.command}\n")
        return true
    }
}
