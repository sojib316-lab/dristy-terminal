package com.example.di

import android.content.Context
import com.example.ai.AiAssistantRepository
import com.example.data.local.DristyDatabase
import com.example.data.local.DristyRepository
import com.example.monitoring.ServerMonitoringService
import com.example.monitoring.ServerToolsService
import com.example.security.BiometricLockManager
import com.example.security.SecureClipboardHelper
import com.example.security.SecureCredentialStore
import com.example.ssh.PortForwardingManager
import com.example.ssh.SftpManager
import com.example.ssh.SshConnectionEngine
import com.example.ssh.SshKeyManager
import com.example.ssh.SshSessionManager

class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext

    val database: DristyDatabase by lazy { DristyDatabase.getInstance(appContext) }
    val credentialStore: SecureCredentialStore by lazy { SecureCredentialStore(appContext) }
    val clipboardHelper: SecureClipboardHelper by lazy { SecureClipboardHelper(appContext) }
    val biometricLockManager: BiometricLockManager by lazy { BiometricLockManager(appContext) }

    val repository: DristyRepository by lazy { DristyRepository(database, credentialStore) }

    val keyManager: SshKeyManager by lazy { SshKeyManager() }
    val portForwardingManager: PortForwardingManager by lazy { PortForwardingManager() }
    val sftpManager: SftpManager by lazy { SftpManager(appContext, repository) }
    val connectionEngine: SshConnectionEngine by lazy { SshConnectionEngine(repository, keyManager) }

    val sessionManager: SshSessionManager by lazy {
        SshSessionManager(
            context = appContext,
            repository = repository,
            connectionEngine = connectionEngine,
            portForwardingManager = portForwardingManager,
            sftpManager = sftpManager
        )
    }

    val monitoringService: ServerMonitoringService by lazy { ServerMonitoringService() }
    val toolsService: ServerToolsService by lazy { ServerToolsService() }
    val aiRepository: AiAssistantRepository by lazy { AiAssistantRepository() }
}
