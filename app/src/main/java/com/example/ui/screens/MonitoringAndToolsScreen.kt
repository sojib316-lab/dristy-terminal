package com.example.ui.screens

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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.monitoring.ServerToolAction
import com.example.ui.components.DristyCard
import com.example.ui.components.DristyTopBar
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.viewmodel.MonitoringUiState

@Composable
fun ServerMonitoringScreen(
    monitoringState: MonitoringUiState,
    toolTitle: String,
    toolOutput: String,
    isToolRunning: Boolean,
    onRefresh: () -> Unit,
    onRunTool: (ServerToolAction) -> Unit,
    onFetchDockerLogs: (String) -> Unit,
    onCheckGitStatus: (String) -> Unit,
    onKillProcess: (String) -> Unit,
    onNavigateServers: () -> Unit,
    onBack: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var pendingConfirmAction by remember { mutableStateOf<ServerToolAction?>(null) }
    var pendingKillPid by remember { mutableStateOf<String?>(null) }
    var dockerContainerId by remember { mutableStateOf("") }
    var gitRepoPath by remember { mutableStateOf("/var/www") }

    LaunchedEffect(Unit) {
        if (monitoringState is MonitoringUiState.NoSession || monitoringState is MonitoringUiState.Error) {
            onRefresh()
        }
    }

    Scaffold(
        topBar = {
            DristyTopBar(
                title = "Server Monitor & Tools",
                subtitle = (monitoringState as? MonitoringUiState.Ready)?.let {
                    "${it.serverName} • ${it.telemetry.hostname}"
                } ?: "Requires active SSH session",
                onBack = onBack,
                actions = {
                    IconButton(onClick = onRefresh) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh telemetry")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            TabRow(selectedTabIndex = selectedTab) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Telemetry") })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Server Tools") })
            }

            if (selectedTab == 0) {
                when (monitoringState) {
                    is MonitoringUiState.NoSession -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            EmptyStatePanel(
                                icon = Icons.Default.MonitorHeart,
                                title = "Active SSH Session Required",
                                description = "Server monitoring collects real-time telemetry directly from your connected Linux/Unix host using read-only commands.",
                                actionLabel = "Connect to a Server",
                                onAction = onNavigateServers
                            )
                        }
                    }

                    is MonitoringUiState.Loading -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }

                    is MonitoringUiState.Error -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            EmptyStatePanel(
                                icon = Icons.Default.MonitorHeart,
                                title = "Telemetry Unavailable",
                                description = monitoringState.message,
                                actionLabel = "Retry",
                                onAction = onRefresh
                            )
                        }
                    }

                    is MonitoringUiState.Ready -> {
                        val t = monitoringState.telemetry
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            item {
                                DristyCard(modifier = Modifier.fillMaxWidth()) {
                                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(t.hostname, style = MaterialTheme.typography.titleMedium)
                                            StatusPill("LIVE", EmeraldPrimary)
                                        }
                                        Text("${t.osInfo} (${t.kernelInfo})", style = MaterialTheme.typography.bodySmall)
                                        Text("Uptime: ${t.uptimeText}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(
                                            "Load Avg: ${t.load1m} / ${t.load5m} / ${t.load15m}",
                                            fontFamily = JetBrainsMonoFontFamily,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = CyanAccent
                                        )
                                        Text(
                                            "Public IP: ${t.publicIp} • Local: ${t.localIps}",
                                            fontFamily = JetBrainsMonoFontFamily,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                }
                            }

                            item {
                                DristyCard(modifier = Modifier.fillMaxWidth()) {
                                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Text("Compute & Memory", style = MaterialTheme.typography.titleSmall)

                                        val cpuPct = t.cpuUsagePercent ?: 0f
                                        MetricBar("CPU", "${String.format("%.1f", cpuPct)}%", (cpuPct / 100f).coerceIn(0f, 1f))

                                        val ramFrac = if (t.ramTotalMb > 0) (t.ramUsedMb.toFloat() / t.ramTotalMb).coerceIn(0f, 1f) else 0f
                                        MetricBar("RAM", "${t.ramUsedMb} / ${t.ramTotalMb} MB", ramFrac)

                                        val swapFrac = if (t.swapTotalMb > 0) (t.swapUsedMb.toFloat() / t.swapTotalMb).coerceIn(0f, 1f) else 0f
                                        MetricBar("Swap", "${t.swapUsedMb} / ${t.swapTotalMb} MB", swapFrac)
                                    }
                                }
                            }

                            if (t.partitions.isNotEmpty()) {
                                item {
                                    DristyCard(modifier = Modifier.fillMaxWidth()) {
                                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text("Disk Partitions", style = MaterialTheme.typography.titleSmall)
                                            t.partitions.forEach { part ->
                                                MetricBar(
                                                    label = "${part.mountPoint} (${part.filesystem})",
                                                    valueText = "${part.usagePercent}% • ${part.usedKb / 1024} / ${part.totalKb / 1024} MB",
                                                    fraction = (part.usagePercent / 100f).coerceIn(0f, 1f)
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            if (t.interfaces.isNotEmpty()) {
                                item {
                                    DristyCard(modifier = Modifier.fillMaxWidth()) {
                                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text("Network Interfaces", style = MaterialTheme.typography.titleSmall)
                                            t.interfaces.forEach { iface ->
                                                Text(
                                                    "${iface.name} [${iface.state}]: ${iface.addresses}",
                                                    fontFamily = JetBrainsMonoFontFamily,
                                                    style = MaterialTheme.typography.labelSmall
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            if (t.processes.isNotEmpty()) {
                                item {
                                    Text("Top Processes", style = MaterialTheme.typography.titleSmall)
                                }
                                items(t.processes, key = { it.pid }) { proc ->
                                    DristyCard(modifier = Modifier.fillMaxWidth()) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(12.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text("${proc.command} (PID ${proc.pid})", style = MaterialTheme.typography.titleSmall)
                                                Text(
                                                    "User: ${proc.user} • CPU: ${proc.cpuPercent}% • MEM: ${proc.memPercent}%",
                                                    fontFamily = JetBrainsMonoFontFamily,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            OutlinedButton(onClick = { pendingKillPid = proc.pid }) {
                                                Text("TERM")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                // Server Tools Tab
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (monitoringState !is MonitoringUiState.Ready) {
                        item {
                            DristyCard(borderColor = AmberWarning, modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    "Connect an SSH session first to inspect Nginx, Apache, PHP, MySQL, PostgreSQL, Docker, Git, Services, or System Logs.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AmberWarning,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }
                        }
                    }

                    if (toolOutput.isNotBlank() || isToolRunning) {
                        item {
                            DristyCard(borderColor = EmeraldPrimary, modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(toolTitle.ifBlank { "Tool Output" }, style = MaterialTheme.typography.titleSmall)
                                        if (isToolRunning) CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    }
                                    Surface(
                                        color = MaterialTheme.colorScheme.background,
                                        shape = MaterialTheme.shapes.small
                                    ) {
                                        Text(
                                            text = toolOutput.ifBlank { "Running..." },
                                            fontFamily = JetBrainsMonoFontFamily,
                                            style = MaterialTheme.typography.labelSmall,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(10.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Docker logs & Git quick input cards
                    item {
                        DristyCard(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Docker Logs & Git Inspection", style = MaterialTheme.typography.titleSmall)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedTextField(
                                        value = dockerContainerId,
                                        onValueChange = { dockerContainerId = it },
                                        label = { Text("Container Name / ID") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Button(
                                        onClick = { onFetchDockerLogs(dockerContainerId) },
                                        enabled = dockerContainerId.isNotBlank() && monitoringState is MonitoringUiState.Ready
                                    ) { Text("Logs") }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedTextField(
                                        value = gitRepoPath,
                                        onValueChange = { gitRepoPath = it },
                                        label = { Text("Git Repo Path") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Button(
                                        onClick = { onCheckGitStatus(gitRepoPath) },
                                        enabled = gitRepoPath.isNotBlank() && monitoringState is MonitoringUiState.Ready
                                    ) { Text("git status") }
                                }
                            }
                        }
                    }

                    items(ServerToolAction.entries) { action ->
                        DristyCard(
                            onClick = {
                                if (monitoringState is MonitoringUiState.Ready) {
                                    if (action.requiresConfirmation) pendingConfirmAction = action
                                    else onRunTool(action)
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Icon(Icons.Default.Build, contentDescription = null, tint = EmeraldPrimary, modifier = Modifier.size(16.dp))
                                        Text(action.title, style = MaterialTheme.typography.titleSmall)
                                        if (action.requiresConfirmation) StatusPill("Confirm", AmberWarning)
                                    }
                                    Text(action.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Icon(Icons.Default.PlayArrow, contentDescription = "Run ${action.title}")
                            }
                        }
                    }
                }
            }
        }
    }

    pendingConfirmAction?.let { action ->
        AlertDialog(
            onDismissRequest = { pendingConfirmAction = null },
            icon = { Icon(Icons.Default.Warning, contentDescription = null, tint = AmberWarning) },
            title = { Text("Confirm: ${action.title}") },
            text = { Text(action.confirmationMessage) },
            confirmButton = {
                Button(onClick = {
                    onRunTool(action)
                    pendingConfirmAction = null
                }) { Text("Confirm & Run") }
            },
            dismissButton = { TextButton(onClick = { pendingConfirmAction = null }) { Text("Cancel") } }
        )
    }

    pendingKillPid?.let { pid ->
        AlertDialog(
            onDismissRequest = { pendingKillPid = null },
            icon = { Icon(Icons.Default.Warning, contentDescription = null, tint = CoralDanger) },
            title = { Text("Terminate Process $pid?") },
            text = { Text("Send SIGTERM to process PID $pid?") },
            confirmButton = {
                Button(onClick = {
                    onKillProcess(pid)
                    pendingKillPid = null
                }) { Text("Send SIGTERM") }
            },
            dismissButton = { TextButton(onClick = { pendingKillPid = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun MetricBar(label: String, valueText: String, fraction: Float) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodySmall)
            Text(valueText, fontFamily = JetBrainsMonoFontFamily, style = MaterialTheme.typography.labelSmall)
        }
        LinearProgressIndicator(
            progress = { fraction },
            color = when {
                fraction > 0.85f -> CoralDanger
                fraction > 0.65f -> AmberWarning
                else -> EmeraldPrimary
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
        )
    }
}
