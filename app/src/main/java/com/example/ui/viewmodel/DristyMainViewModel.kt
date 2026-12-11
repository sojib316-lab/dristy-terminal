package com.example.ui.viewmodel

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import com.example.data.local.AuthType
import com.example.data.local.ConnectionHistoryEntity
import com.example.data.local.DristyRepository
import com.example.data.local.KeyMetadataEntity
import com.example.data.local.KeySourceType
import com.example.data.local.KnownHostEntity
import com.example.data.local.ProxyType
import com.example.data.local.ServerGroupEntity
import com.example.data.local.ServerProfileEntity
import com.example.data.local.TerminalSettingsEntity
import com.example.di.AppContainer
import com.example.ssh.HostKeyDecision
import com.example.ssh.InspectedSshKey
import com.example.ssh.InspectedSshPublicKey
import com.example.ssh.KeyInspectionResult
import com.example.ssh.PendingHostKeyPrompt
import com.example.ssh.PendingSecretPrompt
import com.example.ssh.SshSessionUiModel
import com.example.util.SafDocumentHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

sealed interface TestConnectionUiState {
    data object Idle : TestConnectionUiState
    data object Testing : TestConnectionUiState
    data class Success(val message: String) : TestConnectionUiState
    data class Failure(val message: String) : TestConnectionUiState
}

sealed interface KeyValidationUiStatus {
    data object Idle : KeyValidationUiStatus
    data class ValidPrivateKey(val info: InspectedSshKey) : KeyValidationUiStatus
    data class PassphraseRequired(val formatLabel: String) : KeyValidationUiStatus
    data class PublicKeyOnly(val info: InspectedSshPublicKey) : KeyValidationUiStatus
    data class Invalid(val reason: String) : KeyValidationUiStatus
}

data class KeyImportUiState(
    val alias: String = "AWS EC2 Key",
    val rawKeyText: String = "",
    val passphrase: String = "",
    val importedFileName: String? = null,
    val importedFileSizeBytes: Long? = null,
    val isLoadingFile: Boolean = false,
    val isSaving: Boolean = false,
    val validationStatus: KeyValidationUiStatus = KeyValidationUiStatus.Idle,
    val errorMessage: String? = null,
    val savedKey: KeyMetadataEntity? = null
)

class DristyMainViewModel(
    private val container: AppContainer
) : ViewModel() {

    private val repository: DristyRepository = container.repository
    val sessionManager = container.sessionManager
    val biometricLockManager = container.biometricLockManager
    val credentialStore = container.credentialStore
    val clipboardHelper = container.clipboardHelper
    val keyManager = container.keyManager

    val servers: StateFlow<List<ServerProfileEntity>> = repository.servers
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val groups: StateFlow<List<ServerGroupEntity>> = repository.groups
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val favorites: StateFlow<Set<String>> = repository.favorites
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    val connectionHistory: StateFlow<List<ConnectionHistoryEntity>> = repository.connectionHistory
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val knownHosts: StateFlow<List<KnownHostEntity>> = repository.knownHosts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val keys: StateFlow<List<KeyMetadataEntity>> = repository.keys
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val settings: StateFlow<TerminalSettingsEntity> = repository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), TerminalSettingsEntity())

    val sessions: StateFlow<List<SshSessionUiModel>> = sessionManager.sessions
    val activeSessionId: StateFlow<String?> = sessionManager.activeSessionId
    val pendingHostKeyPrompt: StateFlow<PendingHostKeyPrompt?> = sessionManager.pendingHostKeyPrompt
    val pendingSecretPrompt: StateFlow<PendingSecretPrompt?> = sessionManager.pendingSecretPrompt
    val isNetworkOnline: StateFlow<Boolean> = sessionManager.isNetworkOnline
    val isAppLocked: StateFlow<Boolean> = biometricLockManager.isLocked

    private val _testConnectionState = MutableStateFlow<TestConnectionUiState>(TestConnectionUiState.Idle)
    val testConnectionState: StateFlow<TestConnectionUiState> = _testConnectionState.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _keyImportState = MutableStateFlow(KeyImportUiState())
    val keyImportState: StateFlow<KeyImportUiState> = _keyImportState.asStateFlow()

    init {
        viewModelScope.launch {
            val current = repository.getSettingsSnapshot()
            biometricLockManager.initializeLockState(current.biometricLockEnabled)
        }
    }

    fun clearStatusBanner() {
        _statusBanner.value = null
    }

    fun reportStatusMessage(message: String) {
        _statusBanner.value = message
    }

    fun completeOnboarding() {
        viewModelScope.launch {
            repository.updateSettings { it.copy(onboardingCompleted = true) }
        }
    }

    fun updateSettings(transform: (TerminalSettingsEntity) -> TerminalSettingsEntity) {
        viewModelScope.launch {
            repository.updateSettings(transform)
        }
    }

    fun saveServer(
        profile: ServerProfileEntity,
        password: String?,
        passphrase: String?,
        onSaved: (ServerProfileEntity) -> Unit = {}
    ) {
        viewModelScope.launch {
            repository.saveServer(profile, password, passphrase)
            _statusBanner.value = "Saved ${profile.name}"
            onSaved(profile)
        }
    }

    fun duplicateServer(serverId: String) {
        viewModelScope.launch {
            val copy = repository.duplicateServer(serverId)
            if (copy != null) {
                _statusBanner.value = "Duplicated as ${copy.name}"
            }
        }
    }

    fun deleteServer(serverId: String) {
        viewModelScope.launch {
            repository.deleteServer(serverId)
            _statusBanner.value = "Server removed"
        }
    }

    fun toggleFavorite(serverId: String) {
        viewModelScope.launch {
            repository.toggleFavorite(serverId)
        }
    }

    fun saveGroup(name: String, colorHex: String, description: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            repository.saveGroup(
                ServerGroupEntity(
                    id = UUID.randomUUID().toString(),
                    name = name.trim(),
                    colorHex = colorHex,
                    description = description.trim()
                )
            )
        }
    }

    fun deleteGroup(groupId: String) {
        viewModelScope.launch {
            repository.deleteGroup(groupId)
        }
    }

    fun connectToServer(
        profile: ServerProfileEntity,
        overridePassword: String? = null,
        overridePassphrase: String? = null
    ): String {
        return sessionManager.startSession(
            profile = profile,
            overridePassword = overridePassword,
            overridePassphrase = overridePassphrase
        )
    }

    fun quickConnect(
        host: String,
        port: Int,
        username: String,
        password: String?,
        keyId: String?,
        passphrase: String?
    ): String {
        val cleanHost = host.trim()
        val cleanUser = username.trim().ifEmpty { "root" }
        val profile = ServerProfileEntity(
            id = "quick_${UUID.randomUUID()}",
            name = "$cleanUser@$cleanHost",
            hostname = cleanHost,
            port = port.coerceIn(1, 65535),
            username = cleanUser,
            authType = if (keyId != null) AuthType.PRIVATE_KEY else AuthType.PASSWORD,
            keyId = keyId,
            hasPassword = !password.isNullOrEmpty(),
            hasPassphrase = !passphrase.isNullOrEmpty(),
            proxyType = ProxyType.NONE
        )
        return sessionManager.startSession(
            profile = profile,
            overridePassword = password,
            overridePassphrase = passphrase
        )
    }

    fun testServerConnection(
        profile: ServerProfileEntity,
        overridePassword: String? = null,
        overridePassphrase: String? = null
    ) {
        viewModelScope.launch {
            _testConnectionState.value = TestConnectionUiState.Testing
            val res = container.connectionEngine.testConnection(
                profile = profile,
                overridePassword = overridePassword,
                overridePassphrase = overridePassphrase,
                hostKeyPromptHandler = { challenge ->
                    val deferred = kotlinx.coroutines.CompletableDeferred<HostKeyDecision>()
                    val field = PendingHostKeyPrompt("test", challenge, deferred)
                    if (pendingHostKeyPrompt.value == null) {
                        sessionManager.resolveHostKeyPrompt(HostKeyDecision.REJECT)
                    }
                    val existing = repository.findKnownHost(challenge.host, challenge.port)
                    if (existing != null && existing.publicKeyBase64 == challenge.publicKeyBase64) {
                        HostKeyDecision.TRUST_AND_SAVE
                    } else {
                        withContext(Dispatchers.Main) {
                            _interactiveTestChallenge.value = field
                        }
                        try {
                            deferred.await()
                        } finally {
                            _interactiveTestChallenge.value = null
                        }
                    }
                },
                interactiveAuthHandler = { _, _, _, _ -> null },
                credentialPromptHandler = { _, _ -> overridePassword ?: overridePassphrase }
            )
            _testConnectionState.value = res.fold(
                onSuccess = { TestConnectionUiState.Success(it) },
                onFailure = { TestConnectionUiState.Failure(it.message ?: "Connection test failed") }
            )
        }
    }

    private val _interactiveTestChallenge = MutableStateFlow<PendingHostKeyPrompt?>(null)
    val interactiveTestChallenge: StateFlow<PendingHostKeyPrompt?> = _interactiveTestChallenge.asStateFlow()

    fun resolveTestHostKeyPrompt(decision: HostKeyDecision) {
        _interactiveTestChallenge.value?.deferred?.complete(decision)
    }

    fun resetTestConnectionState() {
        _testConnectionState.value = TestConnectionUiState.Idle
    }

    // ---- Key Import & Validation ----

    fun updateKeyImportAlias(alias: String) {
        _keyImportState.value = _keyImportState.value.copy(alias = alias)
    }

    fun updateKeyImportRawText(rawText: String) {
        _keyImportState.value = _keyImportState.value.copy(
            rawKeyText = rawText,
            errorMessage = null,
            validationStatus = KeyValidationUiStatus.Idle,
            savedKey = null
        )
    }

    fun updateKeyImportPassphrase(passphrase: String) {
        _keyImportState.value = _keyImportState.value.copy(
            passphrase = passphrase,
            errorMessage = null
        )
    }

    fun onKeyPickerCancelled() {
        _keyImportState.value = _keyImportState.value.copy(isLoadingFile = false)
    }

    fun onKeyPickerError(message: String) {
        container.biometricLockManager.clearBackgroundLockSuppression()
        _keyImportState.value = _keyImportState.value.copy(
            isLoadingFile = false,
            errorMessage = message
        )
        _statusBanner.value = message
    }

    fun onKeyFilePicked(context: Context, uri: Uri) {
        val appContext = context.applicationContext
        _keyImportState.value = _keyImportState.value.copy(
            isLoadingFile = true,
            errorMessage = null,
            savedKey = null
        )
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val readResult = SafDocumentHelper.readTextDocument(
                    context = appContext,
                    uri = uri,
                    maxBytes = SafDocumentHelper.DEFAULT_MAX_KEY_BYTES,
                    fallbackName = "ssh-key.pem"
                )
                readResult.fold(
                    onSuccess = { doc ->
                        val current = _keyImportState.value
                        val nextAlias = if (current.alias == "AWS EC2 Key" || current.alias.isBlank()) {
                            doc.fileName.substringBeforeLast('.').ifBlank { doc.fileName }
                        } else {
                            current.alias
                        }
                        val inspection = keyManager.inspectKey(
                            doc.textContent,
                            current.passphrase.takeIf { it.isNotEmpty() }
                        )
                        val (status, err) = mapInspectionToUi(doc.textContent, inspection)
                        _keyImportState.value = _keyImportState.value.copy(
                            alias = nextAlias,
                            rawKeyText = doc.textContent,
                            importedFileName = doc.fileName,
                            importedFileSizeBytes = doc.sizeBytes,
                            isLoadingFile = false,
                            validationStatus = status,
                            errorMessage = err,
                            savedKey = null
                        )
                    },
                    onFailure = { e ->
                        Log.e("DristyPicker", "File picker error", e)
                        val (fileName, _) = SafDocumentHelper.queryDisplayNameAndSize(appContext, uri, "selected file")
                        _keyImportState.value = _keyImportState.value.copy(
                            importedFileName = fileName,
                            isLoadingFile = false,
                            validationStatus = KeyValidationUiStatus.Invalid(e.message ?: "Failed to read file."),
                            errorMessage = e.message ?: "Unable to read the selected key file."
                        )
                    }
                )
            } catch (ce: CancellationException) {
                _keyImportState.value = _keyImportState.value.copy(isLoadingFile = false)
                throw ce
            } catch (t: Throwable) {
                Log.e("DristyPicker", "File picker error", t)
                _keyImportState.value = _keyImportState.value.copy(
                    isLoadingFile = false,
                    validationStatus = KeyValidationUiStatus.Invalid(t.message ?: "Unexpected error"),
                    errorMessage = t.message ?: "Unable to process selected file."
                )
            }
        }
    }

    fun revalidateAndSaveImportedKey() {
        val state = _keyImportState.value
        val sourceType = when {
            state.rawKeyText.contains("PuTTY-User-Key-File") -> KeySourceType.IMPORTED_PPK
            state.importedFileName?.endsWith(".pem", true) == true || state.alias.contains("ec2", true) -> KeySourceType.EC2_PEM
            else -> KeySourceType.IMPORTED_PEM
        }
        _keyImportState.value = state.copy(isSaving = true, errorMessage = null)
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val passphrase = state.passphrase.takeIf { it.isNotEmpty() }
                val inspection = keyManager.inspectKey(state.rawKeyText, passphrase)
                when (inspection) {
                    is KeyInspectionResult.Valid -> {
                        val info = inspection.info
                        val meta = KeyMetadataEntity(
                            id = UUID.randomUUID().toString(),
                            alias = state.alias.trim().ifEmpty { "SSH Key (${info.keyType})" },
                            keyType = info.keyType,
                            keyFormat = info.keyFormat,
                            bitLength = info.bitLength,
                            fingerprintSha256 = info.fingerprintSha256,
                            hasPassphrase = info.isPassphraseProtected,
                            sourceType = sourceType
                        )
                        repository.saveKeyMetadata(meta, state.rawKeyText, passphrase)
                        _keyImportState.value = _keyImportState.value.copy(
                            isSaving = false,
                            validationStatus = KeyValidationUiStatus.ValidPrivateKey(info),
                            errorMessage = null,
                            savedKey = meta
                        )
                        _statusBanner.value = "Key imported securely to Android Keystore vault"
                    }
                    is KeyInspectionResult.PassphraseRequired -> {
                        _keyImportState.value = _keyImportState.value.copy(
                            isSaving = false,
                            validationStatus = KeyValidationUiStatus.PassphraseRequired(
                                keyManager.detectKeyFormatLabel(state.rawKeyText)
                            ),
                            errorMessage = "This private key is passphrase-protected. Enter the passphrase and tap Validate & Encrypt again."
                        )
                    }
                    is KeyInspectionResult.PublicKeyOnly -> {
                        _keyImportState.value = _keyImportState.value.copy(
                            isSaving = false,
                            validationStatus = KeyValidationUiStatus.PublicKeyOnly(inspection.info),
                            errorMessage = "Public key (${inspection.info.keyType}) cannot be used as an SSH login identity. Select the matching private key (.pem, .ppk, or OpenSSH private key)."
                        )
                    }
                    is KeyInspectionResult.Invalid -> {
                        _keyImportState.value = _keyImportState.value.copy(
                            isSaving = false,
                            validationStatus = KeyValidationUiStatus.Invalid(inspection.reason),
                            errorMessage = inspection.reason
                        )
                    }
                }
            } catch (ce: CancellationException) {
                _keyImportState.value = _keyImportState.value.copy(isSaving = false)
                throw ce
            } catch (t: Throwable) {
                Log.e("DristyPicker", "File picker error", t)
                _keyImportState.value = _keyImportState.value.copy(
                    isSaving = false,
                    errorMessage = t.message ?: "Failed to save key to Android Keystore vault."
                )
            }
        }
    }

    private fun mapInspectionToUi(
        rawText: String,
        inspection: KeyInspectionResult
    ): Pair<KeyValidationUiStatus, String?> {
        return when (inspection) {
            is KeyInspectionResult.Valid -> {
                KeyValidationUiStatus.ValidPrivateKey(inspection.info) to null
            }
            is KeyInspectionResult.PassphraseRequired -> {
                val fmt = keyManager.detectKeyFormatLabel(rawText)
                KeyValidationUiStatus.PassphraseRequired(fmt) to null
            }
            is KeyInspectionResult.PublicKeyOnly -> {
                KeyValidationUiStatus.PublicKeyOnly(inspection.info) to null
            }
            is KeyInspectionResult.Invalid -> {
                KeyValidationUiStatus.Invalid(inspection.reason) to inspection.reason
            }
        }
    }

    fun inspectAndSaveImportedKey(
        alias: String,
        rawKeyContent: String,
        passphrase: String?,
        sourceType: KeySourceType,
        onResult: (Result<KeyMetadataEntity>) -> Unit
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val result = when (val inspection = keyManager.inspectKey(rawKeyContent, passphrase)) {
                is KeyInspectionResult.Valid -> {
                    val info = inspection.info
                    val meta = KeyMetadataEntity(
                        id = UUID.randomUUID().toString(),
                        alias = alias.trim().ifEmpty { "SSH Key (${info.keyType})" },
                        keyType = info.keyType,
                        keyFormat = info.keyFormat,
                        bitLength = info.bitLength,
                        fingerprintSha256 = info.fingerprintSha256,
                        hasPassphrase = info.isPassphraseProtected,
                        sourceType = sourceType
                    )
                    repository.saveKeyMetadata(meta, rawKeyContent, passphrase)
                    Result.success(meta)
                }
                is KeyInspectionResult.PassphraseRequired -> {
                    Result.failure(Exception("This private key is encrypted. Please enter its passphrase."))
                }
                is KeyInspectionResult.PublicKeyOnly -> {
                    Result.failure(Exception("Public key detected (${inspection.info.keyType}). Please select the matching private key."))
                }
                is KeyInspectionResult.Invalid -> {
                    Result.failure(Exception(inspection.reason))
                }
            }
            withContext(Dispatchers.Main) {
                if (result.isSuccess) {
                    _statusBanner.value = "Key imported securely to Android Keystore vault"
                }
                onResult(result)
            }
        }
    }

    fun generateNewKey(
        alias: String,
        algorithm: String,
        passphrase: String?,
        onGenerated: (Result<Pair<KeyMetadataEntity, String>>) -> Unit
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val res = runCatching {
                val generated = keyManager.generateKeyPair(algorithm, passphrase, alias.ifBlank { "dristy-terminal" })
                val meta = KeyMetadataEntity(
                    id = UUID.randomUUID().toString(),
                    alias = alias.trim().ifEmpty { "Dristy $algorithm" },
                    keyType = generated.keyType,
                    keyFormat = generated.keyFormat,
                    bitLength = generated.bitLength,
                    fingerprintSha256 = generated.fingerprintSha256,
                    hasPassphrase = !passphrase.isNullOrEmpty(),
                    sourceType = KeySourceType.GENERATED
                )
                repository.saveKeyMetadata(meta, generated.privateKeyContent, passphrase)
                meta to generated.publicKeyOpenSsh
            }
            withContext(Dispatchers.Main) {
                if (res.isSuccess) {
                    _statusBanner.value = "Generated ${algorithm} keypair in vault"
                }
                onGenerated(res)
            }
        }
    }

    fun deleteKey(keyId: String) {
        viewModelScope.launch {
            repository.deleteKey(keyId)
            _statusBanner.value = "Key deleted from vault"
        }
    }

    fun deleteKnownHost(id: String) {
        viewModelScope.launch {
            repository.deleteKnownHost(id)
        }
    }

    fun clearKnownHosts() {
        viewModelScope.launch {
            repository.clearKnownHosts()
            _statusBanner.value = "Known hosts cleared"
        }
    }

    fun clearConnectionHistory() {
        viewModelScope.launch {
            repository.clearConnectionHistory()
            _statusBanner.value = "Connection history cleared"
        }
    }

    fun exportConfigToUri(context: Context, uri: Uri) {
        val appContext = context.applicationContext
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val json = repository.exportServerConfigJson()
                SafDocumentHelper.writeTextDocument(appContext, uri, json, "dristy-config.json").getOrThrow()
            }.onSuccess {
                _statusBanner.value = "Exported server profiles (secrets excluded)"
            }.onFailure { e ->
                _statusBanner.value = "Export failed: ${e.message ?: "Unable to write file"}"
            }
        }
    }

    fun importConfigFromUri(context: Context, uri: Uri) {
        val appContext = context.applicationContext
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val doc = SafDocumentHelper.readTextDocument(
                    context = appContext,
                    uri = uri,
                    maxBytes = SafDocumentHelper.DEFAULT_MAX_CONFIG_BYTES,
                    fallbackName = "config.json"
                ).getOrThrow()
                repository.importServerConfigJson(doc.textContent)
            }.onSuccess { count ->
                _statusBanner.value = "Imported $count server profile(s)"
            }.onFailure { e ->
                _statusBanner.value = "Import failed: ${e.message ?: "Invalid JSON configuration"}"
            }
        }
    }
}
