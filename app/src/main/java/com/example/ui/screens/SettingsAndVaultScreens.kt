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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.local.AiLanguage
import com.example.data.local.CursorStyle
import com.example.data.local.KeyMetadataEntity
import com.example.data.local.KnownHostEntity
import com.example.data.local.TerminalSettingsEntity
import com.example.data.local.TerminalThemeId
import com.example.security.BiometricCapability
import com.example.terminal.TerminalColorPalettes
import com.example.ui.components.DristyCard
import com.example.ui.components.DristyTopBar
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.util.SafDocumentHelper

@Composable
fun SettingsScreen(
    settings: TerminalSettingsEntity,
    onUpdateSettings: ((TerminalSettingsEntity) -> TerminalSettingsEntity) -> Unit,
    onExportConfig: (Uri) -> Unit,
    onImportConfig: (Uri) -> Unit,
    onBeforeLaunchPicker: () -> Unit = {},
    onPickerError: (String) -> Unit = {},
    onOpenSecurityVault: () -> Unit,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            Log.d("DristyPicker", "File selected: $uri")
            onImportConfig(uri)
        } else {
            Log.d("DristyPicker", "Settings config import cancelled")
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            Log.d("DristyPicker", "File selected: $uri")
            onExportConfig(uri)
        } else {
            Log.d("DristyPicker", "Settings config export cancelled")
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            DristyTopBar(title = "Settings", subtitle = "Terminal, Appearance & Config", onBack = onBack)
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                DristyCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("App & Terminal Theme", style = MaterialTheme.typography.titleMedium)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Dark App Theme (Navy + Emerald)", style = MaterialTheme.typography.bodyMedium)
                            Switch(
                                checked = settings.appDarkTheme,
                                onCheckedChange = { checked -> onUpdateSettings { it.copy(appDarkTheme = checked) } }
                            )
                        }
                        Text("Terminal Color Scheme", style = MaterialTheme.typography.labelLarge)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(TerminalThemeId.entries) { tid ->
                                val t = TerminalColorPalettes.getTheme(tid)
                                FilterChip(
                                    selected = settings.themeId == tid,
                                    onClick = { onUpdateSettings { it.copy(themeId = tid) } },
                                    label = { Text(t.displayName) }
                                )
                            }
                        }
                    }
                }
            }

            item {
                DristyCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Terminal Behavior", style = MaterialTheme.typography.titleMedium)
                        Text("Font Size: ${settings.fontSizeSp.toInt()} sp", style = MaterialTheme.typography.bodyMedium)
                        Slider(
                            value = settings.fontSizeSp,
                            onValueChange = { v -> onUpdateSettings { it.copy(fontSizeSp = v) } },
                            valueRange = 9f..22f
                        )
                        Text("Scrollback Buffer: ${settings.scrollbackLines} lines", style = MaterialTheme.typography.bodyMedium)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(listOf(1000, 2500, 5000, 10000)) { lines ->
                                FilterChip(
                                    selected = settings.scrollbackLines == lines,
                                    onClick = { onUpdateSettings { it.copy(scrollbackLines = lines) } },
                                    label = { Text("$lines") }
                                )
                            }
                        }
                        Text("Cursor Style", style = MaterialTheme.typography.labelLarge)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(CursorStyle.entries) { style ->
                                FilterChip(
                                    selected = settings.cursorStyle == style,
                                    onClick = { onUpdateSettings { it.copy(cursorStyle = style) } },
                                    label = { Text(style.name) }
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Keep screen awake during terminal", style = MaterialTheme.typography.bodyMedium)
                            Switch(
                                checked = settings.keepScreenOn,
                                onCheckedChange = { checked -> onUpdateSettings { it.copy(keepScreenOn = checked) } }
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Haptic feedback on terminal bell", style = MaterialTheme.typography.bodyMedium)
                            Switch(
                                checked = settings.bellVibrate,
                                onCheckedChange = { checked -> onUpdateSettings { it.copy(bellVibrate = checked) } }
                            )
                        }
                    }
                }
            }

            item {
                DristyCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("AI Assistant Language", style = MaterialTheme.typography.titleMedium)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(AiLanguage.entries) { lang ->
                                FilterChip(
                                    selected = settings.aiLanguage == lang,
                                    onClick = { onUpdateSettings { it.copy(aiLanguage = lang) } },
                                    label = { Text(lang.name) }
                                )
                            }
                        }
                    }
                }
            }

            item {
                DristyCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Backup & Security", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Export server profiles & port forwarding rules as JSON. Passwords, passphrases, and private keys are excluded by default.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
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
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_import_json_button")
                            ) {
                                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Import JSON")
                            }
                            Button(
                                onClick = {
                                    Log.d("DristyPicker", "Browse button clicked")
                                    onBeforeLaunchPicker()
                                    try {
                                        Log.d("DristyPicker", "Launching document picker")
                                        exportLauncher.launch("dristy-config.json")
                                    } catch (e: Exception) {
                                        Log.e("DristyPicker", "File picker error", e)
                                        onPickerError(SafDocumentHelper.formatPickerLaunchError(e))
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_export_json_button")
                            ) {
                                Icon(Icons.Default.Upload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Export JSON")
                            }
                        }
                        OutlinedButton(
                            onClick = onOpenSecurityVault,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Security, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Open Security & Key Vault")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SecurityVaultScreen(
    isKeystoreBacked: Boolean,
    isHardwareBacked: Boolean,
    biometricCapability: BiometricCapability,
    settings: TerminalSettingsEntity,
    keys: List<KeyMetadataEntity>,
    knownHosts: List<KnownHostEntity>,
    onUpdateSettings: ((TerminalSettingsEntity) -> TerminalSettingsEntity) -> Unit,
    onImportPem: () -> Unit,
    onGenerateKey: (
        alias: String,
        algorithm: String,
        passphrase: String?,
        onDone: (Result<Pair<KeyMetadataEntity, String>>) -> Unit
    ) -> Unit,
    onDeleteKey: (String) -> Unit,
    onDeleteKnownHost: (String) -> Unit,
    onClearKnownHosts: () -> Unit,
    onCopyPublicKey: (String) -> Unit,
    onLockNow: () -> Unit,
    onBack: () -> Unit
) {
    var showGenerateDialog by remember { mutableStateOf(false) }
    var generatedPubKeyPreview by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            DristyTopBar(
                title = "Security & Key Vault",
                subtitle = "Android Keystore • Biometrics • Known Hosts",
                onBack = onBack,
                actions = {
                    IconButton(onClick = onImportPem) {
                        Icon(Icons.Default.Add, contentDescription = "Import SSH Key")
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                DristyCard(borderColor = EmeraldPrimary, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = EmeraldPrimary)
                            Text("Cryptographic Storage Status", style = MaterialTheme.typography.titleMedium)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatusPill(
                                text = if (isKeystoreBacked) "AndroidKeyStore AES-256-GCM" else "Software Vault",
                                color = if (isKeystoreBacked) EmeraldPrimary else AmberWarning
                            )
                            if (isHardwareBacked) {
                                StatusPill("TEE / StrongBox", CyanAccent)
                            }
                        }
                        Text(
                            "Passwords, passphrases, and imported private keys are AES-256-GCM encrypted in noBackupFilesDir and never written to Room plaintext.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item {
                DristyCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Biometric App Lock", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    when (biometricCapability) {
                                        BiometricCapability.AVAILABLE -> "Protect vault with fingerprint, face, or device PIN"
                                        BiometricCapability.NOT_ENROLLED -> "Enroll biometrics or PIN in Android Settings first"
                                        BiometricCapability.UNAVAILABLE -> "Biometric hardware unavailable on this device"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = settings.biometricLockEnabled,
                                enabled = biometricCapability == BiometricCapability.AVAILABLE,
                                onCheckedChange = { enabled ->
                                    onUpdateSettings { it.copy(biometricLockEnabled = enabled) }
                                }
                            )
                        }

                        Text("Auto-Lock Timeout", style = MaterialTheme.typography.labelLarge)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(
                                listOf(
                                    0 to "Immediate",
                                    60 to "1 min",
                                    300 to "5 min",
                                    900 to "15 min",
                                    -1 to "Never"
                                )
                            ) { (sec, label) ->
                                FilterChip(
                                    selected = settings.autoLockTimeoutSec == sec,
                                    onClick = { onUpdateSettings { it.copy(autoLockTimeoutSec = sec) } },
                                    label = { Text(label) }
                                )
                            }
                        }

                        if (settings.biometricLockEnabled) {
                            OutlinedButton(
                                onClick = onLockNow,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Default.Fingerprint, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Lock App Now")
                            }
                        }
                    }
                }
            }

            // Private Keys Section
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("SSH Private Keys (${keys.size})", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = onImportPem) { Text("Import PEM/PPK") }
                        Button(
                            onClick = { showGenerateDialog = true },
                            modifier = Modifier.testTag("generate_key_button")
                        ) { Text("Generate") }
                    }
                }
            }

            if (keys.isEmpty()) {
                item {
                    EmptyStatePanel(
                        icon = Icons.Default.Key,
                        title = "No SSH Keys in Vault",
                        description = "Generate an ED25519 or RSA 4096 keypair or import AWS EC2 .pem / .ppk keys."
                    )
                }
            } else {
                items(keys, key = { it.id }) { key ->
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
                                    Text(key.alias, style = MaterialTheme.typography.titleSmall)
                                    StatusPill("${key.keyType} ${key.bitLength}", EmeraldPrimary)
                                    if (key.hasPassphrase) StatusPill("Encrypted", CyanAccent)
                                }
                                Text(
                                    key.fingerprintSha256,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { onDeleteKey(key.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete key", tint = CoralDanger)
                            }
                        }
                    }
                }
            }

            // Known Hosts Section
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Trusted Known Hosts (${knownHosts.size})", style = MaterialTheme.typography.titleMedium)
                    if (knownHosts.isNotEmpty()) {
                        TextButton(onClick = onClearKnownHosts) { Text("Clear All", color = CoralDanger) }
                    }
                }
            }

            if (knownHosts.isEmpty()) {
                item {
                    DristyCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "No host fingerprints cached yet. Unknown hosts always require explicit user verification during SSH handshake.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            } else {
                items(knownHosts, key = { it.id }) { host ->
                    DristyCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text("${host.host}:${host.port} (${host.keyType})", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    host.fingerprintSha256,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = EmeraldPrimary
                                )
                            }
                            IconButton(onClick = { onDeleteKnownHost(host.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Revoke host trust", tint = CoralDanger)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showGenerateDialog) {
        var alias by remember { mutableStateOf("Dristy ED25519") }
        var algo by remember { mutableStateOf("ED25519") }
        var passphrase by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showGenerateDialog = false },
            title = { Text("Generate SSH Keypair") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(listOf("ED25519", "RSA_2048", "RSA_4096")) { opt ->
                            FilterChip(selected = algo == opt, onClick = { algo = opt }, label = { Text(opt) })
                        }
                    }
                    OutlinedTextField(
                        value = alias,
                        onValueChange = { alias = it },
                        label = { Text("Key Alias") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = passphrase,
                        onValueChange = { passphrase = it },
                        label = { Text("Passphrase (optional)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onGenerateKey(alias, algo, passphrase.takeIf { it.isNotEmpty() }) { res ->
                        res.onSuccess { (_, pubStr) ->
                            generatedPubKeyPreview = pubStr
                        }
                    }
                    showGenerateDialog = false
                }) { Text("Generate") }
            },
            dismissButton = { TextButton(onClick = { showGenerateDialog = false }) { Text("Cancel") } }
        )
    }

    generatedPubKeyPreview?.let { pubKey ->
        AlertDialog(
            onDismissRequest = { generatedPubKeyPreview = null },
            title = { Text("Public Key Ready") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Add this line to ~/.ssh/authorized_keys on your server:",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        pubKey,
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onCopyPublicKey(pubKey)
                    generatedPubKeyPreview = null
                }) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Copy Public Key")
                }
            },
            dismissButton = {
                TextButton(onClick = { generatedPubKeyPreview = null }) { Text("Done") }
            }
        )
    }
}
