package com.example.ui.screens

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.TerminalSettingsEntity
import com.example.data.local.TerminalThemeId
import com.example.ssh.SessionConnectionState
import com.example.ssh.SshSessionUiModel
import com.example.terminal.TerminalColorPalettes
import com.example.terminal.TerminalEmulatorView
import com.example.ui.components.DristyCard
import com.example.ui.components.DristyTopBar
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.JetBrainsMonoFontFamily

@Composable
fun TerminalScreen(
    sessions: List<SshSessionUiModel>,
    activeSessionId: String?,
    requestedSessionId: String?,
    settings: TerminalSettingsEntity,
    isNetworkOnline: Boolean,
    onSelectSession: (String) -> Unit,
    onCloseSession: (String) -> Unit,
    onReconnectSession: (String) -> Unit,
    onSendInput: (sessionId: String, text: String) -> Unit,
    onResize: (sessionId: String, cols: Int, rows: Int) -> Unit,
    onUpdateFontSize: (Float) -> Unit,
    onUpdateTerminalTheme: (TerminalThemeId) -> Unit,
    onCopyToClipboard: (String) -> Unit,
    onOpenSftp: () -> Unit,
    onOpenMonitoring: () -> Unit,
    onOpenPortForwarding: () -> Unit,
    onOpenAiAssistant: () -> Unit,
    onOpenSessionManager: () -> Unit,
    onOpenServers: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var showFontControls by remember { mutableStateOf(false) }
    var showThemeMenu by remember { mutableStateOf(false) }

    LaunchedEffect(requestedSessionId) {
        if (requestedSessionId != null) {
            onSelectSession(requestedSessionId)
        }
    }

    val activeSession = remember(sessions, activeSessionId) {
        sessions.find { it.sessionId == activeSessionId } ?: sessions.firstOrNull()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Compact Terminal Top Header + Tab Bar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        IconButton(onClick = onBack, modifier = Modifier.testTag("terminal_back_btn")) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = activeSession?.profile?.name ?: "No Active Session",
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = activeSession?.let {
                                    "${it.profile.username}@${it.profile.hostname} (${it.snapshot.cols}x${it.snapshot.rows})"
                                } ?: "Start or select an SSH connection",
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onOpenSftp) {
                            Icon(Icons.Default.FolderOpen, contentDescription = "SFTP", modifier = Modifier.size(20.dp))
                        }
                        IconButton(onClick = onOpenMonitoring) {
                            Icon(Icons.Default.MonitorHeart, contentDescription = "Monitoring", modifier = Modifier.size(20.dp))
                        }
                        IconButton(onClick = onOpenPortForwarding) {
                            Icon(Icons.Default.Hub, contentDescription = "Port Forwarding", modifier = Modifier.size(20.dp))
                        }
                        IconButton(onClick = onOpenAiAssistant) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = "AI Assistant", tint = EmeraldPrimary, modifier = Modifier.size(20.dp))
                        }
                        IconButton(onClick = { showFontControls = !showFontControls }) {
                            Icon(Icons.Default.FormatSize, contentDescription = "Font size", modifier = Modifier.size(20.dp))
                        }
                        Box {
                            IconButton(onClick = { showThemeMenu = true }) {
                                Icon(Icons.Default.Palette, contentDescription = "Terminal Theme", modifier = Modifier.size(20.dp))
                            }
                            DropdownMenu(expanded = showThemeMenu, onDismissRequest = { showThemeMenu = false }) {
                                TerminalThemeId.entries.forEach { tid ->
                                    val t = TerminalColorPalettes.getTheme(tid)
                                    DropdownMenuItem(
                                        text = {
                                            Text(if (settings.themeId == tid) "✓ ${t.displayName}" else t.displayName)
                                        },
                                        onClick = {
                                            onUpdateTerminalTheme(tid)
                                            showThemeMenu = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // Multi-session tab bar
                if (sessions.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        sessions.forEach { sess ->
                            val selected = sess.sessionId == activeSession?.sessionId
                            val dotColor = when (sess.state) {
                                SessionConnectionState.CONNECTED -> EmeraldPrimary
                                SessionConnectionState.DISCONNECTED,
                                SessionConnectionState.FAILED -> CoralDanger
                                else -> AmberWarning
                            }
                            Surface(
                                onClick = { onSelectSession(sess.sessionId) },
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent,
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) EmeraldPrimary.copy(alpha = 0.7f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                                )
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                    ) {
                                        Surface(color = dotColor, modifier = Modifier.fillMaxSize()) {}
                                    }
                                    Text(
                                        text = sess.profile.name,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1
                                    )
                                    IconButton(
                                        onClick = { onCloseSession(sess.sessionId) },
                                        modifier = Modifier.size(22.dp)
                                    ) {
                                        Icon(Icons.Default.Close, contentDescription = "Close tab", modifier = Modifier.size(14.dp))
                                    }
                                }
                            }
                        }
                        Surface(
                            onClick = onOpenServers,
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = "New session", modifier = Modifier.size(14.dp), tint = EmeraldPrimary)
                                Text("New", style = MaterialTheme.typography.labelSmall, color = EmeraldPrimary)
                            }
                        }
                    }
                }
            }
        }

        if (showFontControls) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Font: ${settings.fontSizeSp.toInt()}sp", style = MaterialTheme.typography.labelSmall)
                    Slider(
                        value = settings.fontSizeSp,
                        onValueChange = onUpdateFontSize,
                        valueRange = 9f..22f,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        if (!isNetworkOnline || (activeSession != null && (activeSession.state == SessionConnectionState.DISCONNECTED || activeSession.state == SessionConnectionState.FAILED))) {
            Surface(
                color = CoralDanger.copy(alpha = 0.15f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (!isNetworkOnline) "Network offline. SSH link paused."
                        else activeSession?.errorMessage ?: activeSession?.stageMessage ?: "Disconnected",
                        style = MaterialTheme.typography.bodySmall,
                        color = CoralDanger,
                        modifier = Modifier.weight(1f)
                    )
                    if (activeSession != null) {
                        OutlinedButton(
                            onClick = { onReconnectSession(activeSession.sessionId) },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Reconnect")
                        }
                    }
                }
            }
        }

        if (activeSession == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                EmptyStatePanel(
                    icon = Icons.Default.Terminal,
                    title = "No Active Terminal Session",
                    description = "Connect to any saved SSH host or start a Quick Connect session from Home.",
                    actionLabel = "Browse Servers",
                    onAction = onOpenServers
                )
            }
        } else {
            TerminalEmulatorView(
                snapshot = activeSession.snapshot,
                fontSizeSp = settings.fontSizeSp,
                themeId = settings.themeId,
                cursorStyle = settings.cursorStyle,
                onSendInput = { text -> onSendInput(activeSession.sessionId, text) },
                onResize = { cols, rows -> onResize(activeSession.sessionId, cols, rows) },
                onCopyText = onCopyToClipboard,
                onRequestPaste = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.primaryClip?.getItemAt(0)?.text?.toString()
                },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
fun SessionManagerScreen(
    sessions: List<SshSessionUiModel>,
    activeSessionId: String?,
    onOpenTerminal: (String) -> Unit,
    onReconnect: (String) -> Unit,
    onCloseSession: (String) -> Unit,
    onNewConnection: () -> Unit,
    onBack: () -> Unit
) {
    Scaffold(
        topBar = {
            DristyTopBar(
                title = "Session Manager",
                subtitle = "${sessions.size} terminal tab(s)",
                onBack = onBack,
                actions = {
                    IconButton(onClick = onNewConnection) {
                        Icon(Icons.Default.Add, contentDescription = "New SSH session")
                    }
                }
            )
        }
    ) { innerPadding ->
        if (sessions.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                EmptyStatePanel(
                    icon = Icons.Default.Terminal,
                    title = "No Open Sessions",
                    description = "Open multiple SSH connections in parallel and switch between tabs seamlessly.",
                    actionLabel = "Select a Server",
                    onAction = onNewConnection
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(sessions, key = { it.sessionId }) { session ->
                    val isActive = session.sessionId == activeSessionId
                    val color = when (session.state) {
                        SessionConnectionState.CONNECTED -> EmeraldPrimary
                        SessionConnectionState.DISCONNECTED,
                        SessionConnectionState.FAILED -> CoralDanger
                        else -> AmberWarning
                    }
                    DristyCard(
                        borderColor = if (isActive) EmeraldPrimary else MaterialTheme.colorScheme.outline,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(session.profile.name, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "${session.profile.username}@${session.profile.hostname}:${session.profile.port}",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                StatusPill(session.state.name, color)
                            }
                            Text(
                                text = "Auth: ${session.authMethodUsed.ifBlank { session.profile.authType.name }} • RX: ${session.bytesReceived / 1024} KB • TX: ${session.bytesSent / 1024} KB",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                Button(
                                    onClick = { onOpenTerminal(session.sessionId) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Open Tab")
                                }
                                OutlinedButton(
                                    onClick = { onReconnect(session.sessionId) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Reconnect")
                                }
                                OutlinedButton(onClick = { onCloseSession(session.sessionId) }) {
                                    Icon(Icons.Default.Close, contentDescription = "Close session")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
