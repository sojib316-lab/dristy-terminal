package com.example.ui.screens

import android.net.Uri
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.local.AuthType
import com.example.data.local.KeyMetadataEntity
import com.example.data.local.ProxyType
import com.example.data.local.ServerGroupEntity
import com.example.data.local.ServerProfileEntity
import com.example.ui.components.DristyCard
import com.example.ui.components.DristyTopBar
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.viewmodel.TestConnectionUiState
import com.example.util.SafDocumentHelper
import java.util.UUID

@Composable
fun ServerListScreen(
    servers: List<ServerProfileEntity>,
    groups: List<ServerGroupEntity>,
    favorites: Set<String>,
    onConnect: (ServerProfileEntity) -> Unit,
    onAddServer: (Boolean) -> Unit,
    onEditServer: (String) -> Unit,
    onDuplicateServer: (String) -> Unit,
    onDeleteServer: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onTestConnection: (ServerProfileEntity) -> Unit,
    onSaveGroup: (name: String, colorHex: String, description: String) -> Unit,
    onExportConfig: (Uri) -> Unit,
    onImportConfig: (Uri) -> Unit,
    onBeforeLaunchPicker: () -> Unit = {},
    onPickerError: (String) -> Unit = {},
    testState: TestConnectionUiState,
    onResetTestState: () -> Unit,
    modifier: Modifier = Modifier
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedGroupId by remember { mutableStateOf<String?>(null) }
    var onlyFavorites by remember { mutableStateOf(false) }
    var showAddGroupDialog by remember { mutableStateOf(false) }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            Log.d("DristyPicker", "File selected: $uri")
            onImportConfig(uri)
        } else {
            Log.d("DristyPicker", "Server config import cancelled")
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            Log.d("DristyPicker", "File selected: $uri")
            onExportConfig(uri)
        } else {
            Log.d("DristyPicker", "Server config export cancelled")
        }
    }

    val filtered = remember(servers, searchQuery, selectedGroupId, onlyFavorites, favorites) {
        servers.filter { srv ->
            val matchQuery = searchQuery.isBlank() ||
                srv.name.contains(searchQuery, true) ||
                srv.hostname.contains(searchQuery, true) ||
                srv.username.contains(searchQuery, true) ||
                srv.tagsCsv.contains(searchQuery, true)
            val matchGroup = selectedGroupId == null || srv.groupId == selectedGroupId
            val matchFav = !onlyFavorites || srv.id in favorites
            matchQuery && matchGroup && matchFav
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            DristyTopBar(
                title = "Servers",
                subtitle = "${servers.size} saved hosts • ${groups.size} groups",
                actions = {
                    IconButton(
                        onClick = {
                            Log.d("DristyPicker", "Browse button clicked")
                            onBeforeLaunchPicker()
                            try {
                                Log.d("DristyPicker", "Launching document picker")
                                importLauncher.launch(arrayOf("*/*"))
                            } catch (e: Exception) {
                                Log.e("DristyPicker", "File picker error", e)
                                onPickerError(SafDocumentHelper.formatPickerLaunchError(e))
                            }
                        },
                        modifier = Modifier.testTag("server_import_json_button")
                    ) {
                        Icon(Icons.Default.Download, contentDescription = "Import config JSON")
                    }
                    IconButton(
                        onClick = {
                            Log.d("DristyPicker", "Browse button clicked")
                            onBeforeLaunchPicker()
                            try {
                                Log.d("DristyPicker", "Launching document picker")
                                exportLauncher.launch("dristy-servers-config.json")
                            } catch (e: Exception) {
                                Log.e("DristyPicker", "File picker error", e)
                                onPickerError(SafDocumentHelper.formatPickerLaunchError(e))
                            }
                        },
                        modifier = Modifier.testTag("server_export_json_button")
                    ) {
                        Icon(Icons.Default.Upload, contentDescription = "Export config JSON (no secrets)")
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { onAddServer(false) },
                modifier = Modifier.testTag("add_server_fab")
            ) {
                Icon(Icons.Default.Add, contentDescription = "Add SSH Server")
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search host, tag, username...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("server_search_input")
            )

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = !onlyFavorites && selectedGroupId == null,
                        onClick = { onlyFavorites = false; selectedGroupId = null },
                        label = { Text("All") }
                    )
                }
                item {
                    FilterChip(
                        selected = onlyFavorites,
                        onClick = { onlyFavorites = !onlyFavorites },
                        label = { Text("Favorites") },
                        leadingIcon = { Icon(Icons.Default.Star, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                }
                items(groups, key = { it.id }) { grp ->
                    FilterChip(
                        selected = selectedGroupId == grp.id,
                        onClick = { selectedGroupId = if (selectedGroupId == grp.id) null else grp.id },
                        label = { Text(grp.name) }
                    )
                }
                item {
                    OutlinedButton(onClick = { showAddGroupDialog = true }) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Group")
                    }
                }
                item {
                    OutlinedButton(onClick = { onAddServer(true) }) {
                        Icon(Icons.Default.CloudQueue, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("EC2 Host")
                    }
                }
            }

            if (testState !is TestConnectionUiState.Idle) {
                val color = when (testState) {
                    is TestConnectionUiState.Testing -> CyanAccent
                    is TestConnectionUiState.Success -> EmeraldPrimary
                    is TestConnectionUiState.Failure -> CoralDanger
                    else -> CyanAccent
                }
                DristyCard(borderColor = color, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            if (testState is TestConnectionUiState.Testing) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Text("Testing SSH handshake...", style = MaterialTheme.typography.bodySmall)
                            } else if (testState is TestConnectionUiState.Success) {
                                Text(testState.message, style = MaterialTheme.typography.bodySmall, color = EmeraldPrimary)
                            } else if (testState is TestConnectionUiState.Failure) {
                                Text(testState.message, style = MaterialTheme.typography.bodySmall, color = CoralDanger)
                            }
                        }
                        TextButton(onClick = onResetTestState) { Text("Dismiss") }
                    }
                }
            }

            if (filtered.isEmpty()) {
                EmptyStatePanel(
                    icon = Icons.Default.Dns,
                    title = "No matching servers",
                    description = "Add an SSH server profile, AWS EC2 host, or import a JSON server configuration.",
                    actionLabel = "Add Server",
                    onAction = { onAddServer(false) }
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 84.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filtered, key = { it.id }) { srv ->
                        ServerListCard(
                            server = srv,
                            isFavorite = srv.id in favorites,
                            groupName = groups.find { it.id == srv.groupId }?.name,
                            onConnect = { onConnect(srv) },
                            onEdit = { onEditServer(srv.id) },
                            onDuplicate = { onDuplicateServer(srv.id) },
                            onDelete = { onDeleteServer(srv.id) },
                            onToggleFavorite = { onToggleFavorite(srv.id) },
                            onTestConnection = { onTestConnection(srv) }
                        )
                    }
                }
            }
        }
    }

    if (showAddGroupDialog) {
        var groupName by remember { mutableStateOf("") }
        var groupDesc by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddGroupDialog = false },
            title = { Text("Create Server Group") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = groupName,
                        onValueChange = { groupName = it },
                        label = { Text("Group Name (e.g. Production, AWS)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = groupDesc,
                        onValueChange = { groupDesc = it },
                        label = { Text("Description (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSaveGroup(groupName, "#10B981", groupDesc)
                        showAddGroupDialog = false
                    },
                    enabled = groupName.isNotBlank()
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showAddGroupDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun ServerListCard(
    server: ServerProfileEntity,
    isFavorite: Boolean,
    groupName: String?,
    onConnect: () -> Unit,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    onToggleFavorite: () -> Unit,
    onTestConnection: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    DristyCard(onClick = onConnect, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(server.name, style = MaterialTheme.typography.titleMedium)
                        if (server.isEc2Preset) StatusPill("AWS EC2", EmeraldPrimary)
                        if (groupName != null) StatusPill(groupName, CyanAccent)
                    }
                    Text(
                        text = "${server.username}@${server.hostname}:${server.port}",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onToggleFavorite) {
                        Icon(
                            imageVector = if (isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                            contentDescription = "Toggle Favorite",
                            tint = if (isFavorite) AmberWarning else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "Server options")
                    }
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                        DropdownMenuItem(
                            text = { Text("Test Connection") },
                            leadingIcon = { Icon(Icons.Default.Terminal, null) },
                            onClick = { menuExpanded = false; onTestConnection() }
                        )
                        DropdownMenuItem(
                            text = { Text("Edit Profile") },
                            leadingIcon = { Icon(Icons.Default.Edit, null) },
                            onClick = { menuExpanded = false; onEdit() }
                        )
                        DropdownMenuItem(
                            text = { Text("Duplicate") },
                            leadingIcon = { Icon(Icons.Default.ContentCopy, null) },
                            onClick = { menuExpanded = false; onDuplicate() }
                        )
                        DropdownMenuItem(
                            text = { Text("Delete", color = CoralDanger) },
                            leadingIcon = { Icon(Icons.Default.Delete, null, tint = CoralDanger) },
                            onClick = { menuExpanded = false; onDelete() }
                        )
                    }
                }
            }

            if (server.tagsCsv.isNotBlank() || server.jumpHostId != null || server.proxyType != ProxyType.NONE) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = buildString {
                            append("Auth: ${server.authType.name}")
                            if (server.jumpHostId != null) append(" • JumpHost")
                            if (server.proxyType != ProxyType.NONE) append(" • ${server.proxyType.name}")
                            if (server.tagsCsv.isNotBlank()) append(" • #${server.tagsCsv}")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
fun AddEditServerScreen(
    existingServer: ServerProfileEntity?,
    ec2Preset: Boolean,
    prefilledKeyId: String?,
    allServers: List<ServerProfileEntity>,
    groups: List<ServerGroupEntity>,
    keys: List<KeyMetadataEntity>,
    testState: TestConnectionUiState,
    onSave: (ServerProfileEntity, password: String?, passphrase: String?) -> Unit,
    onTestConnection: (ServerProfileEntity, password: String?, passphrase: String?) -> Unit,
    onNavigatePemImport: () -> Unit,
    onBack: () -> Unit
) {
    val isEditing = existingServer != null
    val serverId = remember(existingServer) { existingServer?.id ?: UUID.randomUUID().toString() }

    var name by remember(existingServer) { mutableStateOf(existingServer?.name ?: if (ec2Preset) "AWS EC2 Instance" else "") }
    var hostname by remember(existingServer) { mutableStateOf(existingServer?.hostname ?: "") }
    var portText by remember(existingServer) { mutableStateOf((existingServer?.port ?: 22).toString()) }
    var username by remember(existingServer) { mutableStateOf(existingServer?.username ?: if (ec2Preset) "ubuntu" else "root") }
    var authType by remember(existingServer, ec2Preset, prefilledKeyId) {
        mutableStateOf(
            existingServer?.authType ?: if (ec2Preset || prefilledKeyId != null) AuthType.PRIVATE_KEY else AuthType.PASSWORD
        )
    }
    var selectedKeyId by remember(existingServer, prefilledKeyId) {
        mutableStateOf(existingServer?.keyId ?: prefilledKeyId ?: keys.firstOrNull()?.id)
    }
    var password by remember { mutableStateOf("") }
    var passphrase by remember { mutableStateOf("") }
    var timeoutText by remember(existingServer) { mutableStateOf((existingServer?.connectionTimeoutSec ?: 15).toString()) }
    var keepAliveText by remember(existingServer) { mutableStateOf((existingServer?.keepAliveIntervalSec ?: 30).toString()) }
    var autoReconnect by remember(existingServer) { mutableStateOf(existingServer?.autoReconnect ?: true) }
    var startupCmd by remember(existingServer) { mutableStateOf(existingServer?.startupCommand ?: "") }
    var tagsCsv by remember(existingServer) { mutableStateOf(existingServer?.tagsCsv ?: if (ec2Preset) "aws,ec2" else "") }
    var notes by remember(existingServer) { mutableStateOf(existingServer?.notes ?: "") }
    var groupId by remember(existingServer) { mutableStateOf(existingServer?.groupId) }
    var jumpHostId by remember(existingServer) { mutableStateOf(existingServer?.jumpHostId) }
    var proxyType by remember(existingServer) { mutableStateOf(existingServer?.proxyType ?: ProxyType.NONE) }
    var proxyHost by remember(existingServer) { mutableStateOf(existingServer?.proxyHost ?: "") }
    var proxyPortText by remember(existingServer) { mutableStateOf((existingServer?.proxyPort ?: 1080).toString()) }
    var isEc2 by remember(existingServer, ec2Preset) { mutableStateOf(existingServer?.isEc2Preset ?: ec2Preset) }

    LaunchedEffect(prefilledKeyId) {
        if (prefilledKeyId != null) selectedKeyId = prefilledKeyId
    }

    fun buildProfile(): ServerProfileEntity = ServerProfileEntity(
        id = serverId,
        name = name.trim().ifEmpty { "$username@$hostname" },
        hostname = hostname.trim(),
        port = portText.toIntOrNull()?.coerceIn(1, 65535) ?: 22,
        username = username.trim().ifEmpty { "root" },
        authType = authType,
        keyId = if (authType == AuthType.PRIVATE_KEY || authType == AuthType.PASSWORD_AND_KEY) selectedKeyId else null,
        hasPassword = existingServer?.hasPassword ?: false,
        hasPassphrase = existingServer?.hasPassphrase ?: false,
        connectionTimeoutSec = timeoutText.toIntOrNull()?.coerceIn(5, 120) ?: 15,
        keepAliveIntervalSec = keepAliveText.toIntOrNull()?.coerceIn(0, 300) ?: 30,
        autoReconnect = autoReconnect,
        startupCommand = startupCmd,
        tagsCsv = tagsCsv,
        notes = notes,
        groupId = groupId,
        jumpHostId = jumpHostId,
        proxyType = proxyType,
        proxyHost = proxyHost.trim(),
        proxyPort = proxyPortText.toIntOrNull()?.coerceIn(1, 65535) ?: 1080,
        isEc2Preset = isEc2,
        createdAt = existingServer?.createdAt ?: System.currentTimeMillis()
    )

    Scaffold(
        topBar = {
            DristyTopBar(
                title = if (isEditing) "Edit Server" else if (isEc2) "Add AWS EC2 Host" else "Add SSH Server",
                onBack = onBack
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (isEc2) {
                Text("Common AWS EC2 Usernames", style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf("ubuntu", "ec2-user", "admin", "debian", "centos", "bitnami")) { ec2User ->
                        FilterChip(
                            selected = username == ec2User,
                            onClick = { username = ec2User },
                            label = { Text(ec2User) }
                        )
                    }
                }
            }

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Server Label") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("server_name_input")
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = hostname,
                    onValueChange = { hostname = it },
                    label = { Text("Hostname / Public IPv4 / DNS") },
                    singleLine = true,
                    modifier = Modifier
                        .weight(2.2f)
                        .testTag("server_host_input")
                )
                OutlinedTextField(
                    value = portText,
                    onValueChange = { portText = it.filter { c -> c.isDigit() }.take(5) },
                    label = { Text("Port") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("server_port_input")
                )
            }

            OutlinedTextField(
                value = username,
                onValueChange = { username = it },
                label = { Text("SSH Username") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("server_username_input")
            )

            Text("Authentication Method", style = MaterialTheme.typography.labelLarge)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(AuthType.entries) { type ->
                    FilterChip(
                        selected = authType == type,
                        onClick = { authType = type },
                        label = { Text(type.name.replace('_', ' ')) }
                    )
                }
            }

            if (authType == AuthType.PASSWORD || authType == AuthType.PASSWORD_AND_KEY) {
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(if (existingServer?.hasPassword == true) "Password (leave blank to keep stored)" else "SSH Password") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("server_password_input")
                )
            }

            if (authType == AuthType.PRIVATE_KEY || authType == AuthType.PASSWORD_AND_KEY) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Private Key (Vault)", style = MaterialTheme.typography.labelLarge)
                    TextButton(onClick = onNavigatePemImport) {
                        Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Import .pem/.ppk")
                    }
                }
                if (keys.isEmpty()) {
                    Text(
                        "No private keys imported yet. Tap 'Import .pem/.ppk' to add one.",
                        style = MaterialTheme.typography.bodySmall,
                        color = CoralDanger
                    )
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(keys, key = { it.id }) { key ->
                            FilterChip(
                                selected = selectedKeyId == key.id,
                                onClick = { selectedKeyId = key.id },
                                label = { Text("${key.alias} (${key.keyType})") }
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = passphrase,
                    onValueChange = { passphrase = it },
                    label = { Text("Key Passphrase override (optional)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = timeoutText,
                    onValueChange = { timeoutText = it.filter { c -> c.isDigit() } },
                    label = { Text("Timeout (sec)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = keepAliveText,
                    onValueChange = { keepAliveText = it.filter { c -> c.isDigit() } },
                    label = { Text("Keep-Alive (sec)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Auto-reconnect on network drop", style = MaterialTheme.typography.bodyMedium)
                Switch(checked = autoReconnect, onCheckedChange = { autoReconnect = it })
            }

            if (groups.isNotEmpty()) {
                Text("Group", style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = groupId == null,
                            onClick = { groupId = null },
                            label = { Text("None") }
                        )
                    }
                    items(groups, key = { it.id }) { grp ->
                        FilterChip(
                            selected = groupId == grp.id,
                            onClick = { groupId = grp.id },
                            label = { Text(grp.name) }
                        )
                    }
                }
            }

            // Jump Host / Bastion
            val jumpCandidates = allServers.filter { it.id != serverId }
            if (jumpCandidates.isNotEmpty()) {
                Text("Jump Host / Bastion (ProxyJump)", style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = jumpHostId == null,
                            onClick = { jumpHostId = null },
                            label = { Text("Direct") }
                        )
                    }
                    items(jumpCandidates, key = { it.id }) { candidate ->
                        FilterChip(
                            selected = jumpHostId == candidate.id,
                            onClick = { jumpHostId = candidate.id },
                            label = { Text(candidate.name) }
                        )
                    }
                }
            }

            // HTTP / SOCKS5 Proxy
            Text("Proxy Tunnel", style = MaterialTheme.typography.labelLarge)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(ProxyType.entries) { pType ->
                    FilterChip(
                        selected = proxyType == pType,
                        onClick = { proxyType = pType },
                        label = { Text(pType.name) }
                    )
                }
            }
            if (proxyType != ProxyType.NONE) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = proxyHost,
                        onValueChange = { proxyHost = it },
                        label = { Text("Proxy Host") },
                        singleLine = true,
                        modifier = Modifier.weight(2f)
                    )
                    OutlinedTextField(
                        value = proxyPortText,
                        onValueChange = { proxyPortText = it.filter { c -> c.isDigit() } },
                        label = { Text("Proxy Port") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            OutlinedTextField(
                value = startupCmd,
                onValueChange = { startupCmd = it },
                label = { Text("Startup Command (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = tagsCsv,
                onValueChange = { tagsCsv = it },
                label = { Text("Tags (comma-separated)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Notes") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth()
            )

            if (testState !is TestConnectionUiState.Idle) {
                DristyCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        when (testState) {
                            is TestConnectionUiState.Testing -> {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Text("Testing SSH connection...", style = MaterialTheme.typography.bodySmall)
                            }
                            is TestConnectionUiState.Success -> {
                                Text(testState.message, style = MaterialTheme.typography.bodySmall, color = EmeraldPrimary)
                            }
                            is TestConnectionUiState.Failure -> {
                                Text(testState.message, style = MaterialTheme.typography.bodySmall, color = CoralDanger)
                            }
                            else -> Unit
                        }
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = {
                        onTestConnection(
                            buildProfile(),
                            password.takeIf { it.isNotEmpty() },
                            passphrase.takeIf { it.isNotEmpty() }
                        )
                    },
                    enabled = hostname.isNotBlank(),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("test_connection_button")
                ) {
                    Text("Test SSH")
                }
                Button(
                    onClick = {
                        onSave(
                            buildProfile(),
                            password.takeIf { it.isNotEmpty() },
                            passphrase.takeIf { it.isNotEmpty() }
                        )
                    },
                    enabled = hostname.isNotBlank(),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("save_server_button")
                ) {
                    Text("Save Server")
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}
