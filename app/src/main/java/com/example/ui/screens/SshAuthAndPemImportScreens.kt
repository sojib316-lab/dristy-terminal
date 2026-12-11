package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import com.example.data.local.KeyMetadataEntity
import com.example.data.local.KeySourceType
import com.example.ssh.SessionConnectionState
import com.example.ssh.SshSessionUiModel
import com.example.ui.components.DristyCard
import com.example.ui.components.DristyTopBar
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.JetBrainsMonoFontFamily

@Composable
fun SshAuthScreen(
    session: SshSessionUiModel?,
    onOpenTerminal: (String) -> Unit,
    onRetryConnect: (String) -> Unit,
    onCancelAndBack: (String?) -> Unit
) {
    // Auto-advance into Terminal as soon as PTY shell becomes CONNECTED
    LaunchedEffect(session?.state) {
        if (session?.state == SessionConnectionState.CONNECTED) {
            onOpenTerminal(session.sessionId)
        }
    }

    Scaffold(
        topBar = {
            DristyTopBar(
                title = "SSH Authentication",
                subtitle = session?.profile?.let { "${it.username}@${it.hostname}:${it.port}" },
                onBack = { onCancelAndBack(session?.sessionId) }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(20.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (session == null) {
                Text("Session no longer active.", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(12.dp))
                Button(onClick = { onCancelAndBack(null) }) { Text("Back") }
                return@Column
            }

            DristyCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    when (session.state) {
                        SessionConnectionState.CONNECTING,
                        SessionConnectionState.AWAITING_HOST_KEY,
                        SessionConnectionState.AWAITING_AUTH -> {
                            CircularProgressIndicator(modifier = Modifier.size(44.dp))
                            Text(
                                text = session.profile.name,
                                style = MaterialTheme.typography.titleLarge
                            )
                            StatusPill(
                                text = session.state.name.replace('_', ' '),
                                color = if (session.state == SessionConnectionState.CONNECTING) CyanAccent else AmberWarning
                            )
                            Text(
                                text = session.stageMessage,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        SessionConnectionState.CONNECTED -> {
                            Icon(
                                Icons.Default.CheckCircle,
                                contentDescription = "Connected",
                                tint = EmeraldPrimary,
                                modifier = Modifier.size(48.dp)
                            )
                            Text("Authenticated (${session.authMethodUsed})", style = MaterialTheme.typography.titleLarge)
                            Button(
                                onClick = { onOpenTerminal(session.sessionId) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Default.Terminal, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Open Interactive Terminal")
                            }
                        }

                        SessionConnectionState.FAILED,
                        SessionConnectionState.DISCONNECTED -> {
                            Icon(
                                Icons.Default.Error,
                                contentDescription = "Connection error",
                                tint = CoralDanger,
                                modifier = Modifier.size(48.dp)
                            )
                            Text(
                                text = session.stageMessage,
                                style = MaterialTheme.typography.titleLarge,
                                color = CoralDanger
                            )
                            if (!session.errorMessage.isNullOrBlank()) {
                                Text(
                                    text = session.errorMessage,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                OutlinedButton(
                                    onClick = { onCancelAndBack(session.sessionId) },
                                    modifier = Modifier.weight(1f)
                                ) { Text("Close") }
                                Button(
                                    onClick = { onRetryConnect(session.sessionId) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.Refresh, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Retry")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PemKeyImportScreen(
    onInspectAndSaveKey: (
        alias: String,
        rawKeyContent: String,
        passphrase: String?,
        sourceType: KeySourceType,
        onResult: (Result<KeyMetadataEntity>) -> Unit
    ) -> Unit,
    onQuickConnectEc2: (host: String, port: Int, username: String, keyId: String, passphrase: String?) -> Unit,
    onSaveEc2Profile: (keyId: String, host: String, port: Int, username: String) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var alias by remember { mutableStateOf("AWS EC2 Key") }
    var rawKeyText by remember { mutableStateOf("") }
    var passphrase by remember { mutableStateOf("") }
    var pickedFileName by remember { mutableStateOf<String?>(null) }
    var isSaving by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var savedKey by remember { mutableStateOf<KeyMetadataEntity?>(null) }

    // EC2 Connection Section
    var ec2Host by remember { mutableStateOf("") }
    var ec2Port by remember { mutableStateOf("22") }
    var ec2Username by remember { mutableStateOf("ubuntu") }

    val safPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: error("Could not read selected file")
                val text = bytes.toString(Charsets.UTF_8)
                rawKeyText = text
                val fileName = uri.lastPathSegment?.substringAfterLast('/') ?: "ec2-key.pem"
                pickedFileName = fileName
                if (alias == "AWS EC2 Key" || alias.isBlank()) {
                    alias = fileName.substringBeforeLast('.')
                }
                errorMessage = null
            }.onFailure {
                errorMessage = it.message ?: "Failed to read key file"
            }
        }
    }

    Scaffold(
        topBar = {
            DristyTopBar(
                title = "AWS EC2 & PEM Key Import",
                subtitle = "SAF Key Picker • OpenSSH / PEM / PKCS#8 / PPK",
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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            DristyCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Security, contentDescription = null, tint = EmeraldPrimary)
                        Text("Zero-Exposure Keystore Storage", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        "Imported .pem, .ppk, OpenSSH, and PKCS#8 keys are encrypted using Android Keystore AES-256-GCM. Keys never leave your device or get sent to AI.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = { safPicker.launch(arrayOf("*/*")) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("pick_pem_file_button")
                    ) {
                        Icon(Icons.Default.FileOpen, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(pickedFileName?.let { "Selected: $it" } ?: "Pick .pem / .ppk / Key via Android Files")
                    }
                }
            }

            OutlinedTextField(
                value = alias,
                onValueChange = { alias = it },
                label = { Text("Key Name / Alias") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pem_alias_input")
            )

            OutlinedTextField(
                value = rawKeyText,
                onValueChange = { rawKeyText = it; errorMessage = null },
                label = { Text("Private Key Contents (PEM / OpenSSH / PKCS#8 / PPK)") },
                minLines = 5,
                maxLines = 8,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pem_raw_input")
            )

            OutlinedTextField(
                value = passphrase,
                onValueChange = { passphrase = it },
                label = { Text("Passphrase (if key is encrypted)") },
                leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pem_passphrase_input")
            )

            if (!errorMessage.isNullOrBlank()) {
                Text(errorMessage!!, style = MaterialTheme.typography.bodySmall, color = CoralDanger)
            }

            Button(
                onClick = {
                    isSaving = true
                    errorMessage = null
                    val sourceType = when {
                        rawKeyText.contains("PuTTY-User-Key-File") -> KeySourceType.IMPORTED_PPK
                        pickedFileName?.endsWith(".pem", true) == true || alias.contains("ec2", true) -> KeySourceType.EC2_PEM
                        else -> KeySourceType.IMPORTED_PEM
                    }
                    onInspectAndSaveKey(
                        alias,
                        rawKeyText,
                        passphrase.takeIf { it.isNotEmpty() },
                        sourceType
                    ) { res ->
                        isSaving = false
                        res.onSuccess { meta -> savedKey = meta }
                            .onFailure { err -> errorMessage = err.message ?: "Key validation failed" }
                    }
                },
                enabled = rawKeyText.isNotBlank() && !isSaving,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("validate_save_pem_button")
            ) {
                if (isSaving) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                } else {
                    Icon(Icons.Default.Key, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                }
                Text("Validate & Encrypt Key in Vault")
            }

            savedKey?.let { keyMeta ->
                DristyCard(borderColor = EmeraldPrimary, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.CloudQueue, contentDescription = null, tint = EmeraldPrimary)
                            Text("Key Verified & Stored: ${keyMeta.alias}", style = MaterialTheme.typography.titleMedium)
                        }
                        Text(
                            text = "${keyMeta.keyType} ${keyMeta.bitLength}-bit (${keyMeta.keyFormat})",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            text = keyMeta.fingerprintSha256,
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = EmeraldPrimary
                        )

                        Text("Connect AWS EC2 Instance", style = MaterialTheme.typography.titleSmall)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(listOf("ubuntu", "ec2-user", "admin", "debian", "centos", "bitnami")) { userChip ->
                                FilterChip(
                                    selected = ec2Username == userChip,
                                    onClick = { ec2Username = userChip },
                                    label = { Text(userChip) }
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = ec2Host,
                                onValueChange = { ec2Host = it },
                                label = { Text("EC2 Public IPv4 / DNS") },
                                singleLine = true,
                                modifier = Modifier.weight(2.2f)
                            )
                            OutlinedTextField(
                                value = ec2Port,
                                onValueChange = { ec2Port = it.filter { c -> c.isDigit() } },
                                label = { Text("Port") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = {
                                    onSaveEc2Profile(
                                        keyMeta.id,
                                        ec2Host.trim(),
                                        ec2Port.toIntOrNull() ?: 22,
                                        ec2Username.trim()
                                    )
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text("Save Profile") }
                            Button(
                                onClick = {
                                    onQuickConnectEc2(
                                        ec2Host.trim(),
                                        ec2Port.toIntOrNull() ?: 22,
                                        ec2Username.trim(),
                                        keyMeta.id,
                                        passphrase.takeIf { it.isNotEmpty() }
                                    )
                                },
                                enabled = ec2Host.isNotBlank(),
                                modifier = Modifier.weight(1f)
                            ) { Text("Connect Now") }
                        }
                    }
                }
            }
        }
    }
}
