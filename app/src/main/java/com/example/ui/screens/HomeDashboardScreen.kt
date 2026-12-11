package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.ConnectionHistoryEntity
import com.example.data.local.KeyMetadataEntity
import com.example.data.local.ServerProfileEntity
import com.example.ssh.SessionConnectionState
import com.example.ssh.SshSessionUiModel
import com.example.ui.components.DristyCard
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.NavyAbyss

@Composable
fun HomeDashboardScreen(
    servers: List<ServerProfileEntity>,
    favorites: Set<String>,
    sessions: List<SshSessionUiModel>,
    history: List<ConnectionHistoryEntity>,
    keys: List<KeyMetadataEntity>,
    isNetworkOnline: Boolean,
    onQuickConnect: (host: String, port: Int, user: String, password: String?, keyId: String?) -> Unit,
    onConnectServer: (ServerProfileEntity) -> Unit,
    onOpenTerminalSession: (String) -> Unit,
    onNavigateServers: () -> Unit,
    onNavigateAddServer: (ec2Preset: Boolean) -> Unit,
    onNavigatePemImport: () -> Unit,
    onNavigateSftp: () -> Unit,
    onNavigateMonitoring: () -> Unit,
    onNavigatePortForwarding: () -> Unit,
    onNavigateAi: () -> Unit,
    onNavigateHistory: () -> Unit,
    onNavigateSecurityVault: () -> Unit,
    onNavigateSettings: () -> Unit,
    onNavigateSessionManager: () -> Unit,
    modifier: Modifier = Modifier
) {
    var quickHost by remember { mutableStateOf("") }
    var quickUser by remember { mutableStateOf("ubuntu") }
    var quickPort by remember { mutableStateOf("22") }
    var quickPassword by remember { mutableStateOf("") }
    var selectedQuickKeyId by remember { mutableStateOf<String?>(null) }

    val favoriteServers = remember(servers, favorites) {
        servers.filter { it.id in favorites }
    }
    val connectedCount = sessions.count { it.state == SessionConnectionState.CONNECTED }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Brand Hero Header
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp)
                    .clip(RoundedCornerShape(22.dp))
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_dristy_hero_1796994765949),
                    contentDescription = "Dristy Terminal dashboard banner",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    NavyAbyss.copy(alpha = 0.94f),
                                    NavyAbyss.copy(alpha = 0.72f),
                                    NavyAbyss.copy(alpha = 0.45f)
                                )
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Dristy Terminal",
                                style = MaterialTheme.typography.headlineMedium,
                                color = Color.White
                            )
                            Text(
                                text = "SSH • SFTP • Cloud Ops",
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = EmeraldBright
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            IconButton(
                                onClick = onNavigateSecurityVault,
                                modifier = Modifier.testTag("home_vault_button")
                            ) {
                                Icon(Icons.Default.Security, contentDescription = "Security Vault", tint = Color.White)
                            }
                            IconButton(
                                onClick = onNavigateSettings,
                                modifier = Modifier.testTag("home_settings_button")
                            ) {
                                Icon(Icons.Default.Settings, contentDescription = "Settings", tint = Color.White)
                            }
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusPill(
                            text = if (isNetworkOnline) "Network Ready" else "Offline",
                            color = if (isNetworkOnline) EmeraldBright else CoralDanger
                        )
                        StatusPill(
                            text = "$connectedCount Active PTY",
                            color = if (connectedCount > 0) CyanAccent else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        StatusPill(
                            text = "${keys.size} Keys",
                            color = EmeraldPrimary
                        )
                    }
                }
            }
        }

        // Quick Connect Card
        item {
            DristyCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.Bolt, contentDescription = null, tint = EmeraldPrimary)
                            Text("Quick Connect", style = MaterialTheme.typography.titleMedium)
                        }
                        TextButton(
                            onClick = onNavigatePemImport,
                            modifier = Modifier.testTag("home_ec2_quick_btn")
                        ) {
                            Text("AWS EC2 .pem")
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = quickHost,
                            onValueChange = { quickHost = it },
                            label = { Text("Host / IP / EC2 DNS") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(2.2f)
                                .testTag("quick_connect_host")
                        )
                        OutlinedTextField(
                            value = quickPort,
                            onValueChange = { quickPort = it.filter { c -> c.isDigit() }.take(5) },
                            label = { Text("Port") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("quick_connect_port")
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = quickUser,
                            onValueChange = { quickUser = it },
                            label = { Text("Username") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("quick_connect_user")
                        )
                        OutlinedTextField(
                            value = quickPassword,
                            onValueChange = { quickPassword = it },
                            label = { Text("Password (optional)") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier
                                .weight(1.2f)
                                .testTag("quick_connect_password")
                        )
                    }

                    if (keys.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            item {
                                FilledTonalButton(
                                    onClick = { selectedQuickKeyId = null },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text(if (selectedQuickKeyId == null) "✓ Password Auth" else "Password Auth")
                                }
                            }
                            items(keys, key = { it.id }) { key ->
                                val selected = selectedQuickKeyId == key.id
                                OutlinedButton(
                                    onClick = { selectedQuickKeyId = if (selected) null else key.id },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (selected) "✓ ${key.alias}" else key.alias)
                                }
                            }
                        }
                    }

                    Button(
                        onClick = {
                            if (quickHost.isNotBlank()) {
                                onQuickConnect(
                                    quickHost,
                                    quickPort.toIntOrNull() ?: 22,
                                    quickUser,
                                    quickPassword.takeIf { it.isNotEmpty() },
                                    selectedQuickKeyId
                                )
                            }
                        },
                        enabled = quickHost.isNotBlank(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("quick_connect_submit")
                    ) {
                        Icon(Icons.Default.Terminal, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Connect SSH Session")
                    }
                }
            }
        }

        // Active / Recent Sessions
        if (sessions.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "Active Sessions (${sessions.size})",
                    actionLabel = "Manage",
                    onAction = onNavigateSessionManager
                )
            }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(sessions, key = { it.sessionId }) { session ->
                        val color = when (session.state) {
                            SessionConnectionState.CONNECTED -> EmeraldPrimary
                            SessionConnectionState.CONNECTING,
                            SessionConnectionState.AWAITING_HOST_KEY,
                            SessionConnectionState.AWAITING_AUTH -> AmberWarning
                            else -> CoralDanger
                        }
                        DristyCard(
                            onClick = { onOpenTerminalSession(session.sessionId) },
                            modifier = Modifier
                                .width(230.dp)
                                .testTag("home_session_${session.sessionId}")
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = session.profile.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    StatusPill(session.state.name.take(4), color)
                                }
                                Text(
                                    text = "${session.profile.username}@${session.profile.hostname}:${session.profile.port}",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = session.stageMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = color,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }

        // Quick Tools Grid
        item {
            SectionHeader(title = "Quick Tools", actionLabel = null, onAction = null)
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    QuickToolTile(
                        icon = Icons.Default.CloudQueue,
                        title = "EC2 PEM Import",
                        subtitle = "Import .pem/.ppk",
                        accent = EmeraldPrimary,
                        onClick = onNavigatePemImport,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("tool_pem_import")
                    )
                    QuickToolTile(
                        icon = Icons.Default.FolderOpen,
                        title = "SFTP Manager",
                        subtitle = "Files & Editor",
                        accent = CyanAccent,
                        onClick = onNavigateSftp,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("tool_sftp")
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    QuickToolTile(
                        icon = Icons.Default.MonitorHeart,
                        title = "Server Monitor",
                        subtitle = "Telemetry & Tools",
                        accent = EmeraldBright,
                        onClick = onNavigateMonitoring,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("tool_monitoring")
                    )
                    QuickToolTile(
                        icon = Icons.Default.Hub,
                        title = "Port Forwarding",
                        subtitle = "Local/Remote/SOCKS",
                        accent = AmberWarning,
                        onClick = onNavigatePortForwarding,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("tool_port_forward")
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    QuickToolTile(
                        icon = Icons.Default.AutoAwesome,
                        title = "AI Assistant",
                        subtitle = "EN / বাংলা Ops",
                        accent = EmeraldPrimary,
                        onClick = onNavigateAi,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("tool_ai_assistant")
                    )
                    QuickToolTile(
                        icon = Icons.Default.History,
                        title = "Audit History",
                        subtitle = "${history.size} logs",
                        accent = CyanAccent,
                        onClick = onNavigateHistory,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("tool_history")
                    )
                }
            }
        }

        // Favorites
        if (favoriteServers.isNotEmpty()) {
            item {
                SectionHeader(title = "Favorite Servers", actionLabel = "All", onAction = onNavigateServers)
            }
            items(favoriteServers, key = { "fav_${it.id}" }) { server ->
                ServerSummaryRow(
                    server = server,
                    isFavorite = true,
                    onConnect = { onConnectServer(server) }
                )
            }
        }

        // Saved Servers Preview
        item {
            SectionHeader(
                title = "Saved Servers (${servers.size})",
                actionLabel = "Add New",
                onAction = { onNavigateAddServer(false) }
            )
        }
        if (servers.isEmpty()) {
            item {
                EmptyStatePanel(
                    icon = Icons.Default.Dns,
                    title = "No Saved SSH Hosts Yet",
                    description = "Save Linux, VPS, or AWS EC2 profiles for one-tap encrypted authentication and port forwarding.",
                    actionLabel = "Add First Server",
                    onAction = { onNavigateAddServer(false) }
                )
            }
        } else {
            items(servers.take(5), key = { it.id }) { server ->
                ServerSummaryRow(
                    server = server,
                    isFavorite = server.id in favorites,
                    onConnect = { onConnectServer(server) }
                )
            }
            if (servers.size > 5) {
                item {
                    OutlinedButton(
                        onClick = onNavigateServers,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("View All ${servers.size} Servers")
                    }
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    actionLabel: String?,
    onAction: (() -> Unit)?
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        if (actionLabel != null && onAction != null) {
            TextButton(onClick = onAction) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
private fun QuickToolTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    DristyCard(onClick = onClick, modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = accent.copy(alpha = 0.14f),
                modifier = Modifier.size(42.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = title, tint = accent, modifier = Modifier.size(22.dp))
                }
            }
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun ServerSummaryRow(
    server: ServerProfileEntity,
    isFavorite: Boolean,
    onConnect: () -> Unit
) {
    DristyCard(
        onClick = onConnect,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("home_server_${server.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(server.name, style = MaterialTheme.typography.titleSmall)
                    if (isFavorite) {
                        Icon(
                            Icons.Default.Star,
                            contentDescription = "Favorite",
                            tint = AmberWarning,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    if (server.isEc2Preset) {
                        StatusPill("EC2", EmeraldPrimary)
                    }
                }
                Text(
                    text = "${server.username}@${server.hostname}:${server.port} • ${server.authType.name}",
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            FilledTonalButton(onClick = onConnect) {
                Text("Connect")
            }
        }
    }
}
