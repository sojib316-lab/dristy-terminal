package com.example.ui.screens

import android.net.Uri
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.local.TransferDirection
import com.example.data.local.TransferHistoryEntity
import com.example.data.local.TransferStatus
import com.example.ssh.RemoteFileEntry
import com.example.ssh.TransferJobItem
import com.example.ui.components.DristyCard
import com.example.ui.components.DristyTopBar
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.StatusPill
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.viewmodel.RemoteEditorState
import com.example.ui.viewmodel.SftpUiState
import com.example.util.SafDocumentHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SftpFileManagerScreen(
    sftpState: SftpUiState,
    selectedPaths: Set<String>,
    activeTransfers: List<TransferJobItem>,
    transferHistory: List<TransferHistoryEntity>,
    editorState: RemoteEditorState,
    onLoadDirectory: (String) -> Unit,
    onToggleSelect: (String) -> Unit,
    onClearSelection: () -> Unit,
    onCreateFolder: (String) -> Unit,
    onRenameOrMove: (RemoteFileEntry, String) -> Unit,
    onDeleteEntries: (List<RemoteFileEntry>) -> Unit,
    onUploadUris: (List<Uri>) -> Unit,
    onPrepareDownload: (RemoteFileEntry) -> Unit,
    onCompleteDownload: (Uri?) -> Unit,
    onBeforeLaunchPicker: () -> Unit = {},
    onPickerError: (String) -> Unit = {},
    onCancelTransfer: (String) -> Unit,
    onRetryTransfer: (String) -> Unit,
    onOpenEditor: (RemoteFileEntry) -> Unit,
    onEditorContentChange: (String) -> Unit,
    onSaveEditor: () -> Unit,
    onCloseEditor: () -> Unit,
    onNavigateServers: () -> Unit,
    onBack: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<RemoteFileEntry?>(null) }
    var moveTarget by remember { mutableStateOf<RemoteFileEntry?>(null) }
    var deleteConfirmEntries by remember { mutableStateOf<List<RemoteFileEntry>?>(null) }

    val uploadLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            Log.d("DristyPicker", "File selected: ${uris.joinToString()}")
            onUploadUris(uris)
        } else {
            Log.d("DristyPicker", "SFTP upload file selection cancelled")
        }
    }

    val downloadLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        if (uri != null) {
            Log.d("DristyPicker", "File selected: $uri")
        } else {
            Log.d("DristyPicker", "SFTP download destination cancelled")
        }
        onCompleteDownload(uri)
    }

    LaunchedEffect(Unit) {
        if (sftpState is SftpUiState.NoSession || sftpState is SftpUiState.Error) {
            onLoadDirectory("~")
        }
    }

    val readyState = sftpState as? SftpUiState.Ready

    Scaffold(
        topBar = {
            DristyTopBar(
                title = "SFTP File Manager",
                subtitle = readyState?.let { "${it.serverName} • ${it.currentPath}" },
                onBack = onBack,
                actions = {
                    if (readyState != null) {
                        IconButton(onClick = { showNewFolderDialog = true }) {
                            Icon(Icons.Default.CreateNewFolder, contentDescription = "New Folder")
                        }
                        IconButton(
                            onClick = {
                                Log.d("DristyPicker", "Browse button clicked")
                                onBeforeLaunchPicker()
                                try {
                                    Log.d("DristyPicker", "Launching document picker")
                                    uploadLauncher.launch(arrayOf("*/*"))
                                } catch (e: Exception) {
                                    Log.e("DristyPicker", "File picker error", e)
                                    onPickerError(SafDocumentHelper.formatPickerLaunchError(e))
                                }
                            },
                            modifier = Modifier.testTag("sftp_upload_button")
                        ) {
                            Icon(Icons.Default.Upload, contentDescription = "Upload files")
                        }
                        IconButton(onClick = { onLoadDirectory(readyState.currentPath) }) {
                            Icon(Icons.Default.Refresh, contentDescription = "Refresh directory")
                        }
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
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("Remote Files") }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Transfers (${activeTransfers.size})") }
                )
            }

            if (selectedTab == 0) {
                when (sftpState) {
                    is SftpUiState.NoSession -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            EmptyStatePanel(
                                icon = Icons.Default.FolderOpen,
                                title = "No Connected SSH Session",
                                description = "SFTP operates over an active authenticated SSH connection. Connect to a server first.",
                                actionLabel = "Open Servers",
                                onAction = onNavigateServers
                            )
                        }
                    }

                    is SftpUiState.Loading -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }

                    is SftpUiState.Error -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            EmptyStatePanel(
                                icon = Icons.Default.FolderOpen,
                                title = "SFTP Error",
                                description = sftpState.message,
                                actionLabel = "Retry",
                                onAction = { onLoadDirectory("~") }
                            )
                        }
                    }

                    is SftpUiState.Ready -> {
                        // Breadcrumb & Selection Actions Bar
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.horizontalScroll(rememberScrollState())
                                ) {
                                    if (sftpState.currentPath != "/") {
                                        OutlinedButton(
                                            onClick = {
                                                val parent = sftpState.currentPath.substringBeforeLast('/').ifEmpty { "/" }
                                                onLoadDirectory(parent)
                                            },
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                        ) {
                                            Icon(Icons.Default.ArrowUpward, contentDescription = "Parent folder", modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Up")
                                        }
                                    }
                                    Text(
                                        text = sftpState.currentPath,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = EmeraldPrimary
                                    )
                                }

                                if (selectedPaths.isNotEmpty()) {
                                    val selectedEntries = sftpState.entries.filter { it.fullPath in selectedPaths }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 6.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("${selectedEntries.size} selected", style = MaterialTheme.typography.labelMedium)
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            TextButton(onClick = onClearSelection) { Text("Clear") }
                                            Button(
                                                onClick = { deleteConfirmEntries = selectedEntries },
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                            ) {
                                                Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text("Delete")
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(sftpState.entries, key = { it.fullPath }) { entry ->
                                RemoteFileRow(
                                    entry = entry,
                                    isSelected = entry.fullPath in selectedPaths,
                                    onToggleSelect = { onToggleSelect(entry.fullPath) },
                                    onOpen = {
                                        if (entry.isDirectory) {
                                            onLoadDirectory(entry.fullPath)
                                        } else {
                                            onOpenEditor(entry)
                                        }
                                    },
                                    onDownload = {
                                        Log.d("DristyPicker", "Browse button clicked")
                                        onPrepareDownload(entry)
                                        onBeforeLaunchPicker()
                                        try {
                                            Log.d("DristyPicker", "Launching document picker")
                                            downloadLauncher.launch(entry.name)
                                        } catch (e: Exception) {
                                            Log.e("DristyPicker", "File picker error", e)
                                            onPickerError(SafDocumentHelper.formatPickerLaunchError(e))
                                        }
                                    },
                                    onEditText = { onOpenEditor(entry) },
                                    onRename = { renameTarget = entry },
                                    onMove = { moveTarget = entry },
                                    onDelete = { deleteConfirmEntries = listOf(entry) }
                                )
                            }
                        }
                    }
                }
            } else {
                TransferQueueTab(
                    activeTransfers = activeTransfers,
                    history = transferHistory,
                    onCancel = onCancelTransfer,
                    onRetry = onRetryTransfer
                )
            }
        }
    }

    if (showNewFolderDialog) {
        var folderName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            title = { Text("Create Remote Folder") },
            text = {
                OutlinedTextField(
                    value = folderName,
                    onValueChange = { folderName = it },
                    label = { Text("Folder Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onCreateFolder(folderName.trim())
                        showNewFolderDialog = false
                    },
                    enabled = folderName.isNotBlank()
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showNewFolderDialog = false }) { Text("Cancel") }
            }
        )
    }

    renameTarget?.let { target ->
        var newName by remember(target) { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename") },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("New Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val parent = target.fullPath.substringBeforeLast('/').ifEmpty { "" }
                        val dest = if (parent.isEmpty()) "/${newName.trim()}" else "$parent/${newName.trim()}"
                        onRenameOrMove(target, dest)
                        renameTarget = null
                    },
                    enabled = newName.isNotBlank()
                ) { Text("Rename") }
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("Cancel") } }
        )
    }

    moveTarget?.let { target ->
        var destPath by remember(target) { mutableStateOf(target.fullPath) }
        AlertDialog(
            onDismissRequest = { moveTarget = null },
            title = { Text("Move File / Folder") },
            text = {
                OutlinedTextField(
                    value = destPath,
                    onValueChange = { destPath = it },
                    label = { Text("Destination Full Path") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRenameOrMove(target, destPath.trim())
                        moveTarget = null
                    },
                    enabled = destPath.isNotBlank()
                ) { Text("Move") }
            },
            dismissButton = { TextButton(onClick = { moveTarget = null }) { Text("Cancel") } }
        )
    }

    deleteConfirmEntries?.let { targets ->
        AlertDialog(
            onDismissRequest = { deleteConfirmEntries = null },
            title = { Text("Delete ${targets.size} item(s)?") },
            text = {
                Text("This permanently deletes the selected remote file(s)/folder(s) on the server.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteEntries(targets)
                        deleteConfirmEntries = null
                    }
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleteConfirmEntries = null }) { Text("Cancel") } }
        )
    }

    if (editorState.isOpen) {
        Dialog(
            onDismissRequest = onCloseEditor,
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    DristyTopBar(
                        title = editorState.fileName,
                        subtitle = editorState.remotePath,
                        onBack = onCloseEditor,
                        actions = {
                            IconButton(
                                onClick = onSaveEditor,
                                enabled = !editorState.isLoading && !editorState.isSaving
                            ) {
                                if (editorState.isSaving) {
                                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Default.Save, contentDescription = "Save remote file", tint = EmeraldPrimary)
                                }
                            }
                        }
                    )
                    if (!editorState.errorMessage.isNullOrBlank()) {
                        Text(
                            text = editorState.errorMessage,
                            color = CoralDanger,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                        )
                    }
                    if (editorState.isLoading) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    } else {
                        OutlinedTextField(
                            value = editorState.content,
                            onValueChange = onEditorContentChange,
                            textStyle = TextStyle(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onBackground
                            ),
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(12.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RemoteFileRow(
    entry: RemoteFileEntry,
    isSelected: Boolean,
    onToggleSelect: () -> Unit,
    onOpen: () -> Unit,
    onDownload: () -> Unit,
    onEditText: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val dateFormat = remember { SimpleDateFormat("MMM dd HH:mm", Locale.US) }

    DristyCard(
        borderColor = if (isSelected) EmeraldPrimary else MaterialTheme.colorScheme.outline,
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(checked = isSelected, onCheckedChange = { onToggleSelect() })
            Icon(
                imageVector = if (entry.isDirectory) Icons.Default.Folder else Icons.Default.Description,
                contentDescription = null,
                tint = if (entry.isDirectory) EmeraldPrimary else CyanAccent,
                modifier = Modifier.size(26.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${entry.permissionsString} • uid:${entry.uid} gid:${entry.gid} • ${formatBytes(entry.sizeBytes)} • ${dateFormat.format(Date(entry.modifiedTimeEpochSec * 1000L))}",
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = "File actions")
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    if (!entry.isDirectory) {
                        DropdownMenuItem(
                            text = { Text("Download") },
                            leadingIcon = { Icon(Icons.Default.Download, null) },
                            onClick = { menuExpanded = false; onDownload() }
                        )
                        DropdownMenuItem(
                            text = { Text("Edit Text") },
                            leadingIcon = { Icon(Icons.Default.Edit, null) },
                            onClick = { menuExpanded = false; onEditText() }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Rename") },
                        leadingIcon = { Icon(Icons.Default.Edit, null) },
                        onClick = { menuExpanded = false; onRename() }
                    )
                    DropdownMenuItem(
                        text = { Text("Move") },
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.DriveFileMove, null) },
                        onClick = { menuExpanded = false; onMove() }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete", color = CoralDanger) },
                        leadingIcon = { Icon(Icons.Default.Delete, null, tint = CoralDanger) },
                        onClick = { menuExpanded = false; onDelete() }
                    )
                }
            }
        }
    }
}

@Composable
private fun TransferQueueTab(
    activeTransfers: List<TransferJobItem>,
    history: List<TransferHistoryEntity>,
    onCancel: (String) -> Unit,
    onRetry: (String) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (activeTransfers.isEmpty() && history.isEmpty()) {
            item {
                EmptyStatePanel(
                    icon = Icons.Default.Upload,
                    title = "No Transfers Yet",
                    description = "Upload files or download remote files to track transfer progress, cancel, or retry."
                )
            }
        }
        items(activeTransfers, key = { it.id }) { job ->
            val progress = if (job.totalBytes > 0) (job.transferredBytes.toFloat() / job.totalBytes).coerceIn(0f, 1f) else 0f
            DristyCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("${job.direction.name}: ${job.fileName}", style = MaterialTheme.typography.titleSmall)
                        StatusPill(
                            text = job.status.name,
                            color = when (job.status) {
                                TransferStatus.COMPLETED -> EmeraldPrimary
                                TransferStatus.FAILED, TransferStatus.CANCELLED -> CoralDanger
                                else -> CyanAccent
                            }
                        )
                    }
                    Text(
                        text = "${formatBytes(job.transferredBytes)} / ${formatBytes(job.totalBytes)} • ${job.remotePath}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (job.status == TransferStatus.IN_PROGRESS || job.status == TransferStatus.QUEUED) {
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                            TextButton(onClick = { onCancel(job.id) }) {
                                Icon(Icons.Default.Cancel, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Cancel")
                            }
                        }
                    } else if (job.status == TransferStatus.FAILED || job.status == TransferStatus.CANCELLED) {
                        if (!job.errorMessage.isNullOrBlank()) {
                            Text(job.errorMessage, style = MaterialTheme.typography.bodySmall, color = CoralDanger)
                        }
                        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(onClick = { onRetry(job.id) }) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Retry")
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatBytes(bytes: Long): String {
    return when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "${bytes / 1024} KB"
        bytes < 1024L * 1024 * 1024 -> String.format(Locale.US, "%.1f MB", bytes / (1024f * 1024f))
        else -> String.format(Locale.US, "%.2f GB", bytes / (1024f * 1024f * 1024f))
    }
}
