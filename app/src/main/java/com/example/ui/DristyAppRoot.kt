package com.example.ui

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.data.local.AuthType
import com.example.data.local.ServerProfileEntity
import com.example.ssh.HostKeyDecision
import com.example.ui.components.BiometricLockOverlay
import com.example.ui.components.HostKeyVerificationDialog
import com.example.ui.components.SecretChallengeDialog
import com.example.ui.navigation.DristyRoute
import com.example.ui.screens.AddEditServerScreen
import com.example.ui.screens.AiAssistantScreen
import com.example.ui.screens.ConnectionHistoryScreen
import com.example.ui.screens.HomeDashboardScreen
import com.example.ui.screens.OnboardingScreen
import com.example.ui.screens.PemKeyImportScreen
import com.example.ui.screens.PortForwardingScreen
import com.example.ui.screens.SecurityVaultScreen
import com.example.ui.screens.ServerListScreen
import com.example.ui.screens.ServerMonitoringScreen
import com.example.ui.screens.SessionManagerScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SftpFileManagerScreen
import com.example.ui.screens.SplashScreen
import com.example.ui.screens.SshAuthScreen
import com.example.ui.screens.TerminalScreen
import com.example.ui.theme.DristyTerminalTheme
import com.example.ui.viewmodel.DristyMainViewModel
import com.example.ui.viewmodel.OperationsViewModel
import java.util.UUID

private data class BottomNavItem(
    val label: String,
    val icon: ImageVector,
    val route: DristyRoute
)

@Composable
fun DristyAppRoot(
    mainViewModel: DristyMainViewModel,
    opsViewModel: OperationsViewModel,
    activity: FragmentActivity?
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    val settings by mainViewModel.settings.collectAsStateWithLifecycle()
    val servers by mainViewModel.servers.collectAsStateWithLifecycle()
    val groups by mainViewModel.groups.collectAsStateWithLifecycle()
    val favorites by mainViewModel.favorites.collectAsStateWithLifecycle()
    val history by mainViewModel.connectionHistory.collectAsStateWithLifecycle()
    val knownHosts by mainViewModel.knownHosts.collectAsStateWithLifecycle()
    val keys by mainViewModel.keys.collectAsStateWithLifecycle()
    val sessions by mainViewModel.sessions.collectAsStateWithLifecycle()
    val activeSessionId by mainViewModel.activeSessionId.collectAsStateWithLifecycle()
    val isNetworkOnline by mainViewModel.isNetworkOnline.collectAsStateWithLifecycle()
    val isAppLocked by mainViewModel.isAppLocked.collectAsStateWithLifecycle()
    val statusBanner by mainViewModel.statusBanner.collectAsStateWithLifecycle()
    val testConnectionState by mainViewModel.testConnectionState.collectAsStateWithLifecycle()
    val pendingHostKeyPrompt by mainViewModel.pendingHostKeyPrompt.collectAsStateWithLifecycle()
    val testHostKeyPrompt by mainViewModel.interactiveTestChallenge.collectAsStateWithLifecycle()
    val pendingSecretPrompt by mainViewModel.pendingSecretPrompt.collectAsStateWithLifecycle()
    val keyImportState by mainViewModel.keyImportState.collectAsStateWithLifecycle()

    val sftpState by opsViewModel.sftpState.collectAsStateWithLifecycle()
    val selectedSftpPaths by opsViewModel.selectedRemotePaths.collectAsStateWithLifecycle()
    val activeTransfers by opsViewModel.activeTransfers.collectAsStateWithLifecycle()
    val transferHistory by opsViewModel.transferHistory.collectAsStateWithLifecycle()
    val editorState by opsViewModel.editorState.collectAsStateWithLifecycle()
    val sftpBanner by opsViewModel.sftpBanner.collectAsStateWithLifecycle()
    val portForwardRules by opsViewModel.portForwardRules.collectAsStateWithLifecycle()
    val activeForwards by opsViewModel.activeForwards.collectAsStateWithLifecycle()
    val monitoringState by opsViewModel.monitoringState.collectAsStateWithLifecycle()
    val toolTitle by opsViewModel.toolTitle.collectAsStateWithLifecycle()
    val toolOutput by opsViewModel.toolOutput.collectAsStateWithLifecycle()
    val isToolRunning by opsViewModel.isToolRunning.collectAsStateWithLifecycle()
    val aiMessages by opsViewModel.aiMessages.collectAsStateWithLifecycle()
    val aiStreamingText by opsViewModel.aiStreamingText.collectAsStateWithLifecycle()
    val isAiLoading by opsViewModel.isAiLoading.collectAsStateWithLifecycle()

    var lockError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(statusBanner) {
        val msg = statusBanner ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        mainViewModel.clearStatusBanner()
    }

    LaunchedEffect(sftpBanner) {
        val msg = sftpBanner ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        opsViewModel.clearSftpBanner()
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = navBackStackEntry?.destination

    val topLevelItems = remember {
        listOf(
            BottomNavItem("Home", Icons.Default.Home, DristyRoute.Home),
            BottomNavItem("Servers", Icons.Default.Dns, DristyRoute.ServerList),
            BottomNavItem("Terminal", Icons.Default.Terminal, DristyRoute.Terminal()),
            BottomNavItem("SFTP", Icons.Default.FolderOpen, DristyRoute.Sftp()),
            BottomNavItem("AI Ops", Icons.Default.AutoAwesome, DristyRoute.AiAssistant)
        )
    }

    val showTopLevelNav = currentDest?.let { dest ->
        dest.hasRoute<DristyRoute.Home>() ||
            dest.hasRoute<DristyRoute.ServerList>() ||
            dest.hasRoute<DristyRoute.Sftp>() ||
            dest.hasRoute<DristyRoute.AiAssistant>()
    } ?: false

    fun navigateTopLevel(route: DristyRoute) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    DristyTerminalTheme(darkTheme = settings.appDarkTheme) {
        if (isAppLocked) {
            BiometricLockOverlay(
                errorText = lockError,
                onUnlockClick = {
                    val act = activity
                    if (act != null) {
                        mainViewModel.biometricLockManager.authenticate(
                            activity = act,
                            title = "Unlock Dristy Terminal",
                            subtitle = "Verify identity to access SSH sessions and Keystore vault",
                            onSuccess = { lockError = null },
                            onError = { err -> lockError = err }
                        )
                    } else {
                        mainViewModel.biometricLockManager.unlockBypassedWhenUnavailable()
                    }
                }
            )
            return@DristyTerminalTheme
        }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavRail = maxWidth >= 600.dp && showTopLevelNav

            Scaffold(
                snackbarHost = { SnackbarHost(snackbarHostState) },
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                bottomBar = {
                    if (showTopLevelNav && !useNavRail) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface
                        ) {
                            topLevelItems.forEach { item ->
                                val selected = when (item.route) {
                                    is DristyRoute.Home -> currentDest?.hasRoute<DristyRoute.Home>() == true
                                    is DristyRoute.ServerList -> currentDest?.hasRoute<DristyRoute.ServerList>() == true
                                    is DristyRoute.Terminal -> currentDest?.hasRoute<DristyRoute.Terminal>() == true
                                    is DristyRoute.Sftp -> currentDest?.hasRoute<DristyRoute.Sftp>() == true
                                    is DristyRoute.AiAssistant -> currentDest?.hasRoute<DristyRoute.AiAssistant>() == true
                                    else -> false
                                }
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateTopLevel(item.route) },
                                    icon = { Icon(item.icon, contentDescription = item.label) },
                                    label = { Text(item.label) }
                                )
                            }
                        }
                    }
                }
            ) { outerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(outerPadding)
                ) {
                    if (useNavRail) {
                        NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                            topLevelItems.forEach { item ->
                                val selected = when (item.route) {
                                    is DristyRoute.Home -> currentDest?.hasRoute<DristyRoute.Home>() == true
                                    is DristyRoute.ServerList -> currentDest?.hasRoute<DristyRoute.ServerList>() == true
                                    is DristyRoute.Terminal -> currentDest?.hasRoute<DristyRoute.Terminal>() == true
                                    is DristyRoute.Sftp -> currentDest?.hasRoute<DristyRoute.Sftp>() == true
                                    is DristyRoute.AiAssistant -> currentDest?.hasRoute<DristyRoute.AiAssistant>() == true
                                    else -> false
                                }
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { navigateTopLevel(item.route) },
                                    icon = { Icon(item.icon, contentDescription = item.label) },
                                    label = { Text(item.label) }
                                )
                            }
                        }
                    }

                    NavHost(
                        navController = navController,
                        startDestination = DristyRoute.Splash,
                        modifier = Modifier.weight(1f)
                    ) {
                        composable<DristyRoute.Splash> {
                            SplashScreen(
                                onboardingCompleted = settings.onboardingCompleted,
                                onNavigateToOnboarding = {
                                    navController.navigate(DristyRoute.Onboarding) {
                                        popUpTo<DristyRoute.Splash> { inclusive = true }
                                    }
                                },
                                onNavigateToHome = {
                                    navController.navigate(DristyRoute.Home) {
                                        popUpTo<DristyRoute.Splash> { inclusive = true }
                                    }
                                }
                            )
                        }

                        composable<DristyRoute.Onboarding> {
                            OnboardingScreen(
                                onFinish = {
                                    mainViewModel.completeOnboarding()
                                    navController.navigate(DristyRoute.Home) {
                                        popUpTo<DristyRoute.Onboarding> { inclusive = true }
                                    }
                                }
                            )
                        }

                        composable<DristyRoute.Home> {
                            HomeDashboardScreen(
                                servers = servers,
                                favorites = favorites,
                                sessions = sessions,
                                history = history,
                                keys = keys,
                                isNetworkOnline = isNetworkOnline,
                                onQuickConnect = { host, port, user, pwd, keyId ->
                                    val sid = mainViewModel.quickConnect(host, port, user, pwd, keyId, null)
                                    navController.navigate(DristyRoute.SshAuth(sid))
                                },
                                onConnectServer = { srv ->
                                    val sid = mainViewModel.connectToServer(srv)
                                    navController.navigate(DristyRoute.SshAuth(sid))
                                },
                                onOpenTerminalSession = { sid ->
                                    navController.navigate(DristyRoute.Terminal(sid))
                                },
                                onNavigateServers = { navigateTopLevel(DristyRoute.ServerList) },
                                onNavigateAddServer = { ec2 ->
                                    navController.navigate(DristyRoute.AddEditServer(ec2Preset = ec2))
                                },
                                onNavigatePemImport = { navController.navigate(DristyRoute.PemKeyImport) },
                                onNavigateSftp = { navigateTopLevel(DristyRoute.Sftp()) },
                                onNavigateMonitoring = { navController.navigate(DristyRoute.Monitoring) },
                                onNavigatePortForwarding = { navController.navigate(DristyRoute.PortForwarding()) },
                                onNavigateAi = { navigateTopLevel(DristyRoute.AiAssistant) },
                                onNavigateHistory = { navController.navigate(DristyRoute.ConnectionHistory) },
                                onNavigateSecurityVault = { navController.navigate(DristyRoute.SecurityVault) },
                                onNavigateSettings = { navController.navigate(DristyRoute.Settings) },
                                onNavigateSessionManager = { navController.navigate(DristyRoute.SessionManager) }
                            )
                        }

                        composable<DristyRoute.ServerList> {
                            ServerListScreen(
                                servers = servers,
                                groups = groups,
                                favorites = favorites,
                                onConnect = { srv ->
                                    val sid = mainViewModel.connectToServer(srv)
                                    navController.navigate(DristyRoute.SshAuth(sid))
                                },
                                onAddServer = { ec2 ->
                                    navController.navigate(DristyRoute.AddEditServer(ec2Preset = ec2))
                                },
                                onEditServer = { id ->
                                    navController.navigate(DristyRoute.AddEditServer(serverId = id))
                                },
                                onDuplicateServer = mainViewModel::duplicateServer,
                                onDeleteServer = mainViewModel::deleteServer,
                                onToggleFavorite = mainViewModel::toggleFavorite,
                                onTestConnection = { srv -> mainViewModel.testServerConnection(srv) },
                                onSaveGroup = mainViewModel::saveGroup,
                                onExportConfig = { uri -> mainViewModel.exportConfigToUri(context, uri) },
                                onImportConfig = { uri -> mainViewModel.importConfigFromUri(context, uri) },
                                onBeforeLaunchPicker = mainViewModel.biometricLockManager::suppressNextBackgroundLock,
                                onPickerError = { msg ->
                                    mainViewModel.biometricLockManager.clearBackgroundLockSuppression()
                                    mainViewModel.reportStatusMessage(msg)
                                },
                                testState = testConnectionState,
                                onResetTestState = mainViewModel::resetTestConnectionState
                            )
                        }

                        composable<DristyRoute.AddEditServer> { entry ->
                            val args = entry.toRoute<DristyRoute.AddEditServer>()
                            val existing = servers.find { it.id == args.serverId }
                            AddEditServerScreen(
                                existingServer = existing,
                                ec2Preset = args.ec2Preset,
                                prefilledKeyId = args.prefilledKeyId,
                                allServers = servers,
                                groups = groups,
                                keys = keys,
                                testState = testConnectionState,
                                onSave = { profile, pwd, pp ->
                                    mainViewModel.saveServer(profile, pwd, pp) {
                                        navController.popBackStack()
                                    }
                                },
                                onTestConnection = { profile, pwd, pp ->
                                    mainViewModel.testServerConnection(profile, pwd, pp)
                                },
                                onNavigatePemImport = { navController.navigate(DristyRoute.PemKeyImport) },
                                onBack = {
                                    mainViewModel.resetTestConnectionState()
                                    navController.popBackStack()
                                }
                            )
                        }

                        composable<DristyRoute.SshAuth> { entry ->
                            val args = entry.toRoute<DristyRoute.SshAuth>()
                            val session = sessions.find { it.sessionId == args.sessionId }
                            SshAuthScreen(
                                session = session,
                                onOpenTerminal = { sid ->
                                    navController.navigate(DristyRoute.Terminal(sid)) {
                                        popUpTo<DristyRoute.SshAuth> { inclusive = true }
                                    }
                                },
                                onRetryConnect = { sid -> mainViewModel.sessionManager.reconnectSession(sid) },
                                onCancelAndBack = { sid ->
                                    if (sid != null) mainViewModel.sessionManager.closeSession(sid)
                                    navController.popBackStack()
                                }
                            )
                        }

                        composable<DristyRoute.PemKeyImport> {
                            PemKeyImportScreen(
                                state = keyImportState,
                                onAliasChange = mainViewModel::updateKeyImportAlias,
                                onRawKeyChange = mainViewModel::updateKeyImportRawText,
                                onPassphraseChange = mainViewModel::updateKeyImportPassphrase,
                                onFileSelected = { uri -> mainViewModel.onKeyFilePicked(context, uri) },
                                onPickerCancelled = mainViewModel::onKeyPickerCancelled,
                                onPickerError = mainViewModel::onKeyPickerError,
                                onBeforeLaunchPicker = mainViewModel.biometricLockManager::suppressNextBackgroundLock,
                                onValidateAndSaveKey = mainViewModel::revalidateAndSaveImportedKey,
                                onQuickConnectEc2 = { host, port, user, keyId, pp ->
                                    val sid = mainViewModel.quickConnect(host, port, user, null, keyId, pp)
                                    navController.navigate(DristyRoute.SshAuth(sid))
                                },
                                onSaveEc2Profile = { keyId, host, port, user ->
                                    val profile = ServerProfileEntity(
                                        id = UUID.randomUUID().toString(),
                                        name = if (host.isNotBlank()) "EC2 ($host)" else "AWS EC2 Instance",
                                        hostname = host,
                                        port = port,
                                        username = user,
                                        authType = AuthType.PRIVATE_KEY,
                                        keyId = keyId,
                                        isEc2Preset = true,
                                        tagsCsv = "aws,ec2"
                                    )
                                    mainViewModel.saveServer(profile, null, null) {
                                        navController.navigate(DristyRoute.ServerList)
                                    }
                                },
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable<DristyRoute.Terminal> { entry ->
                            val args = entry.toRoute<DristyRoute.Terminal>()
                            TerminalScreen(
                                sessions = sessions,
                                activeSessionId = activeSessionId,
                                requestedSessionId = args.sessionId,
                                settings = settings,
                                isNetworkOnline = isNetworkOnline,
                                onSelectSession = mainViewModel.sessionManager::selectSession,
                                onCloseSession = mainViewModel.sessionManager::closeSession,
                                onReconnectSession = mainViewModel.sessionManager::reconnectSession,
                                onSendInput = mainViewModel.sessionManager::sendInput,
                                onResize = mainViewModel.sessionManager::resizeTerminal,
                                onUpdateFontSize = { newSize ->
                                    mainViewModel.updateSettings { it.copy(fontSizeSp = newSize) }
                                },
                                onUpdateTerminalTheme = { newTheme ->
                                    mainViewModel.updateSettings { it.copy(themeId = newTheme) }
                                },
                                onCopyToClipboard = { text ->
                                    mainViewModel.clipboardHelper.copyText(
                                        label = "Terminal output",
                                        text = text,
                                        isSensitive = false,
                                        autoClearSeconds = 0
                                    )
                                },
                                onOpenSftp = { navController.navigate(DristyRoute.Sftp()) },
                                onOpenMonitoring = { navController.navigate(DristyRoute.Monitoring) },
                                onOpenPortForwarding = { navController.navigate(DristyRoute.PortForwarding()) },
                                onOpenAiAssistant = { navController.navigate(DristyRoute.AiAssistant) },
                                onOpenSessionManager = { navController.navigate(DristyRoute.SessionManager) },
                                onOpenServers = { navigateTopLevel(DristyRoute.ServerList) },
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable<DristyRoute.SessionManager> {
                            SessionManagerScreen(
                                sessions = sessions,
                                activeSessionId = activeSessionId,
                                onOpenTerminal = { sid -> navController.navigate(DristyRoute.Terminal(sid)) },
                                onReconnect = mainViewModel.sessionManager::reconnectSession,
                                onCloseSession = mainViewModel.sessionManager::closeSession,
                                onNewConnection = { navigateTopLevel(DristyRoute.ServerList) },
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable<DristyRoute.Sftp> {
                            SftpFileManagerScreen(
                                sftpState = sftpState,
                                selectedPaths = selectedSftpPaths,
                                activeTransfers = activeTransfers,
                                transferHistory = transferHistory,
                                editorState = editorState,
                                onLoadDirectory = opsViewModel::loadSftpDirectory,
                                onToggleSelect = opsViewModel::toggleRemoteSelection,
                                onClearSelection = opsViewModel::clearRemoteSelection,
                                onCreateFolder = opsViewModel::createRemoteFolder,
                                onRenameOrMove = opsViewModel::renameOrMoveRemote,
                                onDeleteEntries = opsViewModel::deleteSelectedRemote,
                                onUploadUris = { uris -> opsViewModel.uploadFromUris(context, uris) },
                                onPrepareDownload = opsViewModel::prepareDownload,
                                onCompleteDownload = opsViewModel::completePendingDownload,
                                onBeforeLaunchPicker = mainViewModel.biometricLockManager::suppressNextBackgroundLock,
                                onPickerError = { msg ->
                                    mainViewModel.biometricLockManager.clearBackgroundLockSuppression()
                                    opsViewModel.clearPendingDownload()
                                    opsViewModel.reportSftpPickerError(msg)
                                },
                                onCancelTransfer = opsViewModel::cancelTransfer,
                                onRetryTransfer = opsViewModel::retryTransfer,
                                onOpenEditor = opsViewModel::openRemoteEditor,
                                onEditorContentChange = opsViewModel::updateEditorContent,
                                onSaveEditor = opsViewModel::saveRemoteEditor,
                                onCloseEditor = opsViewModel::closeRemoteEditor,
                                onNavigateServers = { navigateTopLevel(DristyRoute.ServerList) },
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable<DristyRoute.Monitoring> {
                            ServerMonitoringScreen(
                                monitoringState = monitoringState,
                                toolTitle = toolTitle,
                                toolOutput = toolOutput,
                                isToolRunning = isToolRunning,
                                onRefresh = opsViewModel::refreshMonitoring,
                                onRunTool = opsViewModel::runServerTool,
                                onFetchDockerLogs = opsViewModel::fetchDockerLogs,
                                onCheckGitStatus = opsViewModel::checkGitStatus,
                                onKillProcess = opsViewModel::killRemoteProcess,
                                onNavigateServers = { navigateTopLevel(DristyRoute.ServerList) },
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable<DristyRoute.PortForwarding> {
                            PortForwardingScreen(
                                rules = portForwardRules,
                                activeForwards = activeForwards,
                                servers = servers,
                                hasActiveSshSession = mainViewModel.sessionManager.getActiveSshClient() != null,
                                onAddRule = opsViewModel::addPortForwardRule,
                                onToggleRule = opsViewModel::togglePortForward,
                                onDeleteRule = opsViewModel::deletePortForwardRule,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable<DristyRoute.AiAssistant> {
                            AiAssistantScreen(
                                messages = aiMessages,
                                streamingText = aiStreamingText,
                                isLoading = isAiLoading,
                                language = settings.aiLanguage,
                                hasActiveTerminal = mainViewModel.sessionManager.getActiveSshClient() != null,
                                onChangeLanguage = { lang ->
                                    mainViewModel.updateSettings { it.copy(aiLanguage = lang) }
                                },
                                onSendPrompt = { prompt, includeCtx ->
                                    opsViewModel.sendAiPrompt(prompt, settings.aiLanguage, includeCtx)
                                },
                                onClearChat = opsViewModel::clearAiConversation,
                                onCopyCommand = { cmd ->
                                    mainViewModel.clipboardHelper.copyText("AI Command", cmd, isSensitive = false, autoClearSeconds = 0)
                                },
                                onExecuteCommand = opsViewModel::executeCommandInActiveTerminal
                            )
                        }

                        composable<DristyRoute.ConnectionHistory> {
                            ConnectionHistoryScreen(
                                history = history,
                                onReconnectFromHistory = { item ->
                                    val profile = item.serverId?.let { id -> servers.find { it.id == id } }
                                        ?: ServerProfileEntity(
                                            id = item.serverId ?: UUID.randomUUID().toString(),
                                            name = item.serverName,
                                            hostname = item.hostname,
                                            port = item.port,
                                            username = item.username,
                                            authType = item.authType
                                        )
                                    val sid = mainViewModel.connectToServer(profile)
                                    navController.navigate(DristyRoute.SshAuth(sid))
                                },
                                onClearHistory = mainViewModel::clearConnectionHistory,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable<DristyRoute.Settings> {
                            SettingsScreen(
                                settings = settings,
                                onUpdateSettings = mainViewModel::updateSettings,
                                onExportConfig = { uri -> mainViewModel.exportConfigToUri(context, uri) },
                                onImportConfig = { uri -> mainViewModel.importConfigFromUri(context, uri) },
                                onBeforeLaunchPicker = mainViewModel.biometricLockManager::suppressNextBackgroundLock,
                                onPickerError = { msg ->
                                    mainViewModel.biometricLockManager.clearBackgroundLockSuppression()
                                    mainViewModel.reportStatusMessage(msg)
                                },
                                onOpenSecurityVault = { navController.navigate(DristyRoute.SecurityVault) },
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable<DristyRoute.SecurityVault> {
                            SecurityVaultScreen(
                                isKeystoreBacked = mainViewModel.credentialStore.isKeystoreBacked,
                                isHardwareBacked = mainViewModel.credentialStore.isHardwareBacked,
                                biometricCapability = mainViewModel.biometricLockManager.checkCapability(),
                                settings = settings,
                                keys = keys,
                                knownHosts = knownHosts,
                                onUpdateSettings = mainViewModel::updateSettings,
                                onImportPem = { navController.navigate(DristyRoute.PemKeyImport) },
                                onGenerateKey = mainViewModel::generateNewKey,
                                onDeleteKey = mainViewModel::deleteKey,
                                onDeleteKnownHost = mainViewModel::deleteKnownHost,
                                onClearKnownHosts = mainViewModel::clearKnownHosts,
                                onCopyPublicKey = { pubKey ->
                                    mainViewModel.clipboardHelper.copyText(
                                        label = "SSH Public Key",
                                        text = pubKey,
                                        isSensitive = false,
                                        autoClearSeconds = settings.autoClearClipboardSec
                                    )
                                },
                                onLockNow = mainViewModel.biometricLockManager::lockNow,
                                onBack = { navController.popBackStack() }
                            )
                        }
                    }
                }
            }
        }

        // Global Host Key Verification Dialog
        pendingHostKeyPrompt?.let { prompt ->
            HostKeyVerificationDialog(
                prompt = prompt,
                onDecision = mainViewModel.sessionManager::resolveHostKeyPrompt
            )
        }

        // Global Host Key Verification Dialog for Test Connection
        testHostKeyPrompt?.let { prompt ->
            HostKeyVerificationDialog(
                prompt = prompt,
                onDecision = { decision: HostKeyDecision ->
                    mainViewModel.resolveTestHostKeyPrompt(decision)
                }
            )
        }

        // Global Interactive Auth / Password / Passphrase Prompt Dialog
        pendingSecretPrompt?.let { prompt ->
            SecretChallengeDialog(
                prompt = prompt,
                onSubmit = mainViewModel.sessionManager::resolveSecretPrompt
            )
        }
    }
}
