package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.local.ConnectionHistoryEntity
import com.example.data.local.ConnectionStatus
import com.example.data.local.PortForwardRuleEntity
import com.example.data.local.PortForwardType
import com.example.data.local.ServerProfileEntity
import com.example.ssh.ActivePortForward
import com.example.ui.components.DristyCard
import com.example.ui.components.DristyTopBar
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.JetBrainsMonoFontFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun PortForwardingScreen(
    rules: List<PortForwardRuleEntity>,
    activeForwards: List<ActivePortForward>,
    servers: List<ServerProfileEntity>,
    hasActiveSshSession: Boolean,
    onAddRule: (
        serverId: String,
        label: String,
        type: PortForwardType,
        bindHost: String,
        localPort: Int,
        remoteHost: String,
        remotePort: Int,
        autoStart: Boolean
    ) -> Unit,
    onToggleRule: (PortForwardRuleEntity) -> Unit,
    onDeleteRule: (String) -> Unit,
    onBack: () -> Unit
) {
    var showAddDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            DristyTopBar(
                title = "Port Forwarding & Tunnels",
                subtitle = "${activeForwards.count { it.isRunning }} active tunnel(s)",
                onBack = onBack
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showAddDialog = true }) {
                Icon(Icons.Default.Add, contentDescription = "Add Port Forward")
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (!hasActiveSshSession) {
                item {
                    DristyCard(borderColor = AmberWarning, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "Connect an SSH session to start or stop Local (-L), Remote (-R), or Dynamic SOCKS5 (-D) tunnels.",
                            style = MaterialTheme.typography.bodySmall,
                            color = AmberWarning,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }

            if (rules.isEmpty()) {
                item {
                    EmptyStatePanel(
                        icon = Icons.Default.Hub,
                        title = "No Port Forward Rules",
                        description = "Create Local (-L), Remote (-R), or Dynamic SOCKS5 (-D) tunnels to reach internal databases and dashboards securely.",
                        actionLabel = "Create Tunnel Rule",
                        onAction = { showAddDialog = true }
                    )
                }
            } else {
                items(rules, key = { it.id }) { rule ->
                    val active = activeForwards.find { it.rule.id == rule.id }
                    val isRunning = active?.isRunning == true
                    val serverName = servers.find { it.id == rule.serverId }?.name ?: "Any Server"
                    DristyCard(
                        borderColor = if (isRunning) EmeraldPrimary else MaterialTheme.colorScheme.outline,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(rule.label, style = MaterialTheme.typography.titleSmall)
                                        StatusPill(rule.type.name, CyanAccent)
                                    }
                                    Text(
                                        text = when (rule.type) {
                                            PortForwardType.LOCAL -> "${rule.bindHost}:${rule.localPort} -> ${rule.remoteHost}:${rule.remotePort}"
                                            PortForwardType.REMOTE -> "Remote :${rule.remotePort} -> ${rule.remoteHost}:${rule.localPort}"
                                            PortForwardType.DYNAMIC_SOCKS -> "SOCKS5 Proxy ${rule.bindHost}:${rule.localPort}"
                                        },
                                        fontFamily = JetBrainsMonoFontFamily,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = EmeraldPrimary
                                    )
                                    Text("Server: $serverName", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Row {
                                    IconButton(
                                        onClick = { onToggleRule(rule) },
                                        enabled = hasActiveSshSession || isRunning
                                    ) {
                                        Icon(
                                            imageVector = if (isRunning) Icons.Default.Stop else Icons.Default.PlayArrow,
                                            contentDescription = if (isRunning) "Stop tunnel" else "Start tunnel",
                                            tint = if (isRunning) CoralDanger else EmeraldPrimary
                                        )
                                    }
                                    IconButton(onClick = { onDeleteRule(rule.id) }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Delete rule", tint = CoralDanger)
                                    }
                                }
                            }
                            if (!active?.error.isNullOrBlank()) {
                                Text(active?.error.orEmpty(), style = MaterialTheme.typography.bodySmall, color = CoralDanger)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        var label by remember { mutableStateOf("") }
        var type by remember { mutableStateOf(PortForwardType.LOCAL) }
        var bindHost by remember { mutableStateOf("127.0.0.1") }
        var localPort by remember { mutableStateOf("8080") }
        var remoteHost by remember { mutableStateOf("127.0.0.1") }
        var remotePort by remember { mutableStateOf("80") }
        var selectedServerId by remember { mutableStateOf(servers.firstOrNull()?.id ?: "") }
        var autoStart by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("New SSH Tunnel") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(PortForwardType.entries) { t ->
                            FilterChip(selected = type == t, onClick = { type = t }, label = { Text(t.name) })
                        }
                    }
                    OutlinedTextField(
                        value = label,
                        onValueChange = { label = it },
                        label = { Text("Label (e.g. Postgres, SOCKS5)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (servers.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(servers, key = { it.id }) { srv ->
                                FilterChip(
                                    selected = selectedServerId == srv.id,
                                    onClick = { selectedServerId = srv.id },
                                    label = { Text(srv.name) }
                                )
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = bindHost,
                            onValueChange = { bindHost = it },
                            label = { Text("Bind IP") },
                            singleLine = true,
                            modifier = Modifier.weight(1.4f)
                        )
                        OutlinedTextField(
                            value = localPort,
                            onValueChange = { localPort = it.filter { c -> c.isDigit() } },
                            label = { Text("Local Port") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (type != PortForwardType.DYNAMIC_SOCKS) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = remoteHost,
                                onValueChange = { remoteHost = it },
                                label = { Text("Target Host") },
                                singleLine = true,
                                modifier = Modifier.weight(1.4f)
                            )
                            OutlinedTextField(
                                value = remotePort,
                                onValueChange = { remotePort = it.filter { c -> c.isDigit() } },
                                label = { Text("Target Port") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Auto-start on connect", style = MaterialTheme.typography.bodySmall)
                        Switch(checked = autoStart, onCheckedChange = { autoStart = it })
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    onAddRule(
                        selectedServerId,
                        label,
                        type,
                        bindHost,
                        localPort.toIntOrNull() ?: 8080,
                        remoteHost,
                        remotePort.toIntOrNull() ?: 80,
                        autoStart
                    )
                    showAddDialog = false
                }) { Text("Save Rule") }
            },
            dismissButton = { TextButton(onClick = { showAddDialog = false }) { Text("Cancel") } }
        )
    }
}

@Composable
fun ConnectionHistoryScreen(
    history: List<ConnectionHistoryEntity>,
    onReconnectFromHistory: (ConnectionHistoryEntity) -> Unit,
    onClearHistory: () -> Unit,
    onBack: () -> Unit
) {
    val dateFormat = remember { SimpleDateFormat("MMM dd, yyyy HH:mm", Locale.US) }

    Scaffold(
        topBar = {
            DristyTopBar(
                title = "Connection History",
                subtitle = "${history.size} recorded session(s)",
                onBack = onBack,
                actions = {
                    if (history.isNotEmpty()) {
                        IconButton(onClick = onClearHistory) {
                            Icon(Icons.Default.Delete, contentDescription = "Clear history")
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        if (history.isEmpty()) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(24.dp)
            ) {
                item {
                    EmptyStatePanel(
                        icon = Icons.Default.History,
                        title = "No Connection History",
                        description = "SSH connection attempts, authentication methods, durations, and errors are recorded locally here."
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(history, key = { it.id }) { item ->
                    val statusColor = when (item.status) {
                        ConnectionStatus.SUCCESS -> EmeraldPrimary
                        ConnectionStatus.DISCONNECTED -> CyanAccent
                        ConnectionStatus.FAILED -> CoralDanger
                    }
                    DristyCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(item.serverName, style = MaterialTheme.typography.titleSmall)
                                    StatusPill(item.status.name, statusColor)
                                }
                                Text(
                                    "${item.username}@${item.hostname}:${item.port} • ${item.authType.name}",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    dateFormat.format(Date(item.connectedAt)) +
                                        if (item.durationMs > 0) " • ${item.durationMs / 1000}s" else "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (!item.errorMessage.isNullOrBlank()) {
                                    Text(item.errorMessage, style = MaterialTheme.typography.bodySmall, color = CoralDanger)
                                }
                            }
                            if (item.serverId != null) {
                                IconButton(onClick = { onReconnectFromHistory(item) }) {
                                    Icon(Icons.Default.Refresh, contentDescription = "Reconnect", tint = EmeraldPrimary)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
