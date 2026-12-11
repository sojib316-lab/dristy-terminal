package com.example.ssh

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import com.example.data.local.ConnectionHistoryEntity
import com.example.data.local.ConnectionStatus
import com.example.data.local.DristyRepository
import com.example.data.local.ServerProfileEntity
import com.example.ssh.service.SshSessionForegroundService
import com.example.terminal.AnsiEscapeParser
import com.example.terminal.TerminalBuffer
import com.example.terminal.TerminalSnapshot
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import net.schmizz.sshj.SSHClient
import net.schmizz.sshj.connection.channel.direct.PTYMode
import net.schmizz.sshj.connection.channel.direct.Session
import java.io.OutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class SessionConnectionState {
    CONNECTING,
    AWAITING_HOST_KEY,
    AWAITING_AUTH,
    CONNECTED,
    DISCONNECTED,
    FAILED
}

data class PendingHostKeyPrompt(
    val sessionId: String,
    val challenge: HostKeyChallenge,
    val deferred: CompletableDeferred<HostKeyDecision>
)

data class PendingSecretPrompt(
    val sessionId: String,
    val serverName: String,
    val title: String,
    val instruction: String,
    val promptLabel: String,
    val echo: Boolean,
    val deferred: CompletableDeferred<String?>
)

data class SshSessionUiModel(
    val sessionId: String,
    val profile: ServerProfileEntity,
    val state: SessionConnectionState,
    val stageMessage: String,
    val errorMessage: String? = null,
    val authMethodUsed: String = "",
    val connectedAtMs: Long = 0L,
    val bytesReceived: Long = 0L,
    val bytesSent: Long = 0L,
    val snapshot: TerminalSnapshot
)

private class ActiveSessionRuntime(
    val sessionId: String,
    val profile: ServerProfileEntity,
    val buffer: TerminalBuffer,
    val parser: AnsiEscapeParser,
    var handle: ConnectedSshHandle? = null,
    var sshSession: Session? = null,
    var shell: Session.Shell? = null,
    var shellOutput: OutputStream? = null,
    var readerJob: Job? = null,
    var connectJob: Job? = null,
    var historyId: String = UUID.randomUUID().toString(),
    var connectedAtMs: Long = 0L,
    var bytesReceived: Long = 0L,
    var bytesSent: Long = 0L
)

class SshSessionManager(
    private val context: Context,
    private val repository: DristyRepository,
    private val connectionEngine: SshConnectionEngine,
    private val portForwardingManager: PortForwardingManager,
    private val sftpManager: SftpManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val runtimes = ConcurrentHashMap<String, ActiveSessionRuntime>()

    private val _sessions = MutableStateFlow<List<SshSessionUiModel>>(emptyList())
    val sessions: StateFlow<List<SshSessionUiModel>> = _sessions.asStateFlow()

    private val _activeSessionId = MutableStateFlow<String?>(null)
    val activeSessionId: StateFlow<String?> = _activeSessionId.asStateFlow()

    private val _pendingHostKeyPrompt = MutableStateFlow<PendingHostKeyPrompt?>(null)
    val pendingHostKeyPrompt: StateFlow<PendingHostKeyPrompt?> = _pendingHostKeyPrompt.asStateFlow()

    private val _pendingSecretPrompt = MutableStateFlow<PendingSecretPrompt?>(null)
    val pendingSecretPrompt: StateFlow<PendingSecretPrompt?> = _pendingSecretPrompt.asStateFlow()

    private val _isNetworkOnline = MutableStateFlow(true)
    val isNetworkOnline: StateFlow<Boolean> = _isNetworkOnline.asStateFlow()

    init {
        registerNetworkCallback()
    }

    private fun registerNetworkCallback() {
        runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm.registerNetworkCallback(request, object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    _isNetworkOnline.value = true
                }

                override fun onLost(network: Network) {
                    _isNetworkOnline.value = false
                }
            })
        }
    }

    fun selectSession(sessionId: String) {
        if (runtimes.containsKey(sessionId)) {
            _activeSessionId.value = sessionId
        }
    }

    fun getActiveSshClient(sessionId: String? = _activeSessionId.value): SSHClient? {
        val id = sessionId ?: return null
        val client = runtimes[id]?.handle?.client
        return if (client != null && client.isConnected && client.isAuthenticated) client else null
    }

    fun getAnyConnectedClient(): Pair<ServerProfileEntity, SSHClient>? {
        val activeId = _activeSessionId.value
        if (activeId != null) {
            val rt = runtimes[activeId]
            val client = rt?.handle?.client
            if (rt != null && client != null && client.isConnected && client.isAuthenticated) {
                return rt.profile to client
            }
        }
        val first = runtimes.values.firstOrNull {
            it.handle?.client?.isConnected == true && it.handle?.client?.isAuthenticated == true
        } ?: return null
        return first.profile to first.handle!!.client
    }

    fun startSession(
        profile: ServerProfileEntity,
        overridePassword: String? = null,
        overridePassphrase: String? = null,
        initialCols: Int = 80,
        initialRows: Int = 24
    ): String {
        val sessionId = UUID.randomUUID().toString()
        val settings = kotlinx.coroutines.runBlocking(Dispatchers.IO) { repository.getSettingsSnapshot() }
        val buffer = TerminalBuffer(initialCols, initialRows, settings.scrollbackLines)
        lateinit var runtime: ActiveSessionRuntime
        val parser = AnsiEscapeParser(
            buffer = buffer,
            onDeviceResponse = { response -> sendInput(sessionId, response) }
        )
        runtime = ActiveSessionRuntime(
            sessionId = sessionId,
            profile = profile,
            buffer = buffer,
            parser = parser
        )
        runtimes[sessionId] = runtime
        _activeSessionId.value = sessionId
        updateUiModel(
            sessionId = sessionId,
            state = SessionConnectionState.CONNECTING,
            stageMessage = "Resolving ${profile.hostname}:${profile.port}..."
        )
        connectRuntime(runtime, overridePassword, overridePassphrase)
        return sessionId
    }

    fun reconnectSession(sessionId: String) {
        val runtime = runtimes[sessionId] ?: return
        runtime.readerJob?.cancel()
        runtime.connectJob?.cancel()
        runCatching { runtime.shell?.close() }
        runCatching { runtime.sshSession?.close() }
        runtime.handle?.closeQuietly()
        runtime.handle = null
        updateUiModel(
            sessionId = sessionId,
            state = SessionConnectionState.CONNECTING,
            stageMessage = "Reconnecting to ${runtime.profile.hostname}...",
            errorMessage = null
        )
        connectRuntime(runtime, null, null)
    }

    private fun connectRuntime(
        runtime: ActiveSessionRuntime,
        overridePassword: String?,
        overridePassphrase: String?
    ) {
        runtime.connectJob = scope.launch {
            val hostVerifierPrompt = HostKeyPromptHandler { challenge ->
                val deferred = CompletableDeferred<HostKeyDecision>()
                updateUiModel(
                    runtime.sessionId,
                    SessionConnectionState.AWAITING_HOST_KEY,
                    "Verifying host fingerprint..."
                )
                _pendingHostKeyPrompt.value = PendingHostKeyPrompt(runtime.sessionId, challenge, deferred)
                try {
                    deferred.await()
                } finally {
                    _pendingHostKeyPrompt.value = null
                }
            }

            val interactiveHandler = InteractiveAuthHandler { title, instruction, prompt, echo ->
                val deferred = CompletableDeferred<String?>()
                updateUiModel(
                    runtime.sessionId,
                    SessionConnectionState.AWAITING_AUTH,
                    "Waiting for interactive challenge..."
                )
                _pendingSecretPrompt.value = PendingSecretPrompt(
                    sessionId = runtime.sessionId,
                    serverName = runtime.profile.name,
                    title = title,
                    instruction = instruction,
                    promptLabel = prompt,
                    echo = echo,
                    deferred = deferred
                )
                try {
                    deferred.await()
                } finally {
                    _pendingSecretPrompt.value = null
                }
            }

            val missingSecretHandler = CredentialPromptHandler { serverName, promptLabel ->
                val deferred = CompletableDeferred<String?>()
                updateUiModel(
                    runtime.sessionId,
                    SessionConnectionState.AWAITING_AUTH,
                    "Awaiting credentials..."
                )
                _pendingSecretPrompt.value = PendingSecretPrompt(
                    sessionId = runtime.sessionId,
                    serverName = serverName,
                    title = "Authentication Required",
                    instruction = "Enter credentials for ${runtime.profile.username}@${runtime.profile.hostname}",
                    promptLabel = promptLabel,
                    echo = false,
                    deferred = deferred
                )
                try {
                    deferred.await()
                } finally {
                    _pendingSecretPrompt.value = null
                }
            }

            val result = connectionEngine.connect(
                profile = runtime.profile,
                overridePassword = overridePassword,
                overridePassphrase = overridePassphrase,
                hostKeyPromptHandler = hostVerifierPrompt,
                interactiveAuthHandler = interactiveHandler,
                credentialPromptHandler = missingSecretHandler,
                onStageUpdate = { msg ->
                    updateUiModel(runtime.sessionId, SessionConnectionState.CONNECTING, msg)
                }
            )

            when (result) {
                is SshConnectResult.Failure -> {
                    repository.recordConnection(
                        ConnectionHistoryEntity(
                            id = runtime.historyId,
                            serverId = runtime.profile.id,
                            serverName = runtime.profile.name,
                            hostname = runtime.profile.hostname,
                            port = runtime.profile.port,
                            username = runtime.profile.username,
                            authType = runtime.profile.authType,
                            status = ConnectionStatus.FAILED,
                            errorMessage = result.userMessage
                        )
                    )
                    updateUiModel(
                        sessionId = runtime.sessionId,
                        state = SessionConnectionState.FAILED,
                        stageMessage = "Connection failed",
                        errorMessage = result.userMessage
                    )
                }

                is SshConnectResult.Success -> {
                    runtime.handle = result.handle
                    runtime.connectedAtMs = System.currentTimeMillis()
                    sftpManager.registerSshClient(runtime.profile.id, result.handle.client)
                    openInteractiveShell(runtime, result.handle.authMethodUsed)
                }
            }
        }
    }

    private suspend fun openInteractiveShell(runtime: ActiveSessionRuntime, authMethod: String) {
        try {
            val client = runtime.handle?.client ?: return
            val sshSession = client.startSession()
            sshSession.allocatePTY(
                "xterm-256color",
                runtime.buffer.cols,
                runtime.buffer.rows,
                0,
                0,
                emptyMap<PTYMode, Int>()
            )
            val shell = sshSession.startShell()
            runtime.sshSession = sshSession
            runtime.shell = shell
            runtime.shellOutput = shell.outputStream

            repository.recordConnection(
                ConnectionHistoryEntity(
                    id = runtime.historyId,
                    serverId = runtime.profile.id,
                    serverName = runtime.profile.name,
                    hostname = runtime.profile.hostname,
                    port = runtime.profile.port,
                    username = runtime.profile.username,
                    authType = runtime.profile.authType,
                    status = ConnectionStatus.SUCCESS,
                    connectedAt = runtime.connectedAtMs
                )
            )

            // Auto-start port forwarding rules configured for this server
            repository.getPortForwardsForServer(runtime.profile.id)
                .filter { it.autoStart }
                .forEach { rule ->
                    portForwardingManager.startForward(runtime.sessionId, client, rule)
                }

            updateUiModel(
                sessionId = runtime.sessionId,
                state = SessionConnectionState.CONNECTED,
                stageMessage = "Connected ($authMethod)",
                authMethodUsed = authMethod,
                connectedAtMs = runtime.connectedAtMs
            )
            refreshForegroundService()

            // Run startup command if configured
            val startup = runtime.profile.startupCommand.trim()
            if (startup.isNotEmpty()) {
                sendInput(runtime.sessionId, "$startup\n")
            }

            // Stream PTY output into TerminalBuffer
            runtime.readerJob = scope.launch {
                val input = shell.inputStream
                val buf = ByteArray(8192)
                try {
                    while (isActive) {
                        val read = input.read(buf)
                        if (read == -1) break
                        if (read > 0) {
                            runtime.bytesReceived += read
                            runtime.parser.feedBytes(buf, read)
                            publishSnapshot(runtime)
                        }
                    }
                } catch (_: Exception) {
                    // Stream closed
                } finally {
                    val now = System.currentTimeMillis()
                    val currentState = _sessions.value.find { it.sessionId == runtime.sessionId }?.state
                    if (currentState == SessionConnectionState.CONNECTED) {
                        repository.updateConnection(
                            ConnectionHistoryEntity(
                                id = runtime.historyId,
                                serverId = runtime.profile.id,
                                serverName = runtime.profile.name,
                                hostname = runtime.profile.hostname,
                                port = runtime.profile.port,
                                username = runtime.profile.username,
                                authType = runtime.profile.authType,
                                status = ConnectionStatus.DISCONNECTED,
                                durationMs = (now - runtime.connectedAtMs).coerceAtLeast(0L),
                                connectedAt = runtime.connectedAtMs,
                                disconnectedAt = now
                            )
                        )
                        updateUiModel(
                            sessionId = runtime.sessionId,
                            state = SessionConnectionState.DISCONNECTED,
                            stageMessage = "Remote shell closed"
                        )
                        refreshForegroundService()
                    }
                }
            }
        } catch (e: Exception) {
            runtime.handle?.closeQuietly()
            updateUiModel(
                sessionId = runtime.sessionId,
                state = SessionConnectionState.FAILED,
                stageMessage = "PTY initialization failed",
                errorMessage = e.message ?: "Unable to allocate interactive PTY shell."
            )
        }
    }

    fun resolveHostKeyPrompt(decision: HostKeyDecision) {
        _pendingHostKeyPrompt.value?.deferred?.complete(decision)
    }

    fun resolveSecretPrompt(secret: String?) {
        _pendingSecretPrompt.value?.deferred?.complete(secret)
    }

    fun sendInput(sessionId: String, text: String) {
        val runtime = runtimes[sessionId] ?: return
        scope.launch {
            runCatching {
                val out = runtime.shellOutput ?: return@launch
                val bytes = text.toByteArray(Charsets.UTF_8)
                synchronized(out) {
                    out.write(bytes)
                    out.flush()
                }
                runtime.bytesSent += bytes.size
            }
        }
    }

    fun resizeTerminal(sessionId: String, cols: Int, rows: Int) {
        val runtime = runtimes[sessionId] ?: return
        if (runtime.buffer.cols == cols && runtime.buffer.rows == rows) return
        runtime.buffer.resize(cols, rows)
        publishSnapshot(runtime)
        scope.launch {
            runCatching {
                runtime.shell?.changeWindowDimensions(cols, rows, 0, 0)
            }
        }
    }

    fun closeSession(sessionId: String) {
        val runtime = runtimes.remove(sessionId)
        if (runtime != null) {
            portForwardingManager.stopAllForSession(sessionId)
            runtime.readerJob?.cancel()
            runtime.connectJob?.cancel()
            runCatching { runtime.shell?.close() }
            runCatching { runtime.sshSession?.close() }
            runtime.handle?.closeQuietly()
        }
        _sessions.value = _sessions.value.filterNot { it.sessionId == sessionId }
        if (_activeSessionId.value == sessionId) {
            _activeSessionId.value = _sessions.value.firstOrNull()?.sessionId
        }
        refreshForegroundService()
    }

    fun closeAllSessions() {
        runtimes.keys.toList().forEach { closeSession(it) }
    }

    private fun refreshForegroundService() {
        val activeCount = _sessions.value.count { it.state == SessionConnectionState.CONNECTED }
        runCatching {
            SshSessionForegroundService.updateOrStart(context, activeCount)
        }
    }

    private fun publishSnapshot(runtime: ActiveSessionRuntime) {
        val snap = runtime.buffer.snapshotAllLines()
        _sessions.value = _sessions.value.map { model ->
            if (model.sessionId == runtime.sessionId) {
                model.copy(
                    snapshot = snap,
                    bytesReceived = runtime.bytesReceived,
                    bytesSent = runtime.bytesSent
                )
            } else {
                model
            }
        }
    }

    private fun updateUiModel(
        sessionId: String,
        state: SessionConnectionState,
        stageMessage: String,
        errorMessage: String? = null,
        authMethodUsed: String = "",
        connectedAtMs: Long = 0L
    ) {
        val runtime = runtimes[sessionId] ?: return
        val snap = runtime.buffer.snapshotAllLines()
        val existing = _sessions.value.find { it.sessionId == sessionId }
        val updated = existing?.copy(
            state = state,
            stageMessage = stageMessage,
            errorMessage = errorMessage,
            authMethodUsed = authMethodUsed.ifEmpty { existing.authMethodUsed },
            connectedAtMs = if (connectedAtMs > 0L) connectedAtMs else existing.connectedAtMs,
            snapshot = snap
        ) ?: SshSessionUiModel(
            sessionId = sessionId,
            profile = runtime.profile,
            state = state,
            stageMessage = stageMessage,
            errorMessage = errorMessage,
            authMethodUsed = authMethodUsed,
            connectedAtMs = connectedAtMs,
            snapshot = snap
        )
        _sessions.value = _sessions.value.filterNot { it.sessionId == sessionId } + updated
    }
}
