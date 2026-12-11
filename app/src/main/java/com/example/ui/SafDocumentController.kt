package com.example.ui

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf

interface SafDocumentController {
    fun pickKeyFile()
    fun pickSftpUploadFiles()
    fun createSftpDownloadFile(suggestedName: String)
    fun importServerConfigJson()
    fun exportServerConfigJson(suggestedName: String)
}

object NoOpSafDocumentController : SafDocumentController {
    override fun pickKeyFile() = Unit
    override fun pickSftpUploadFiles() = Unit
    override fun createSftpDownloadFile(suggestedName: String) = Unit
    override fun importServerConfigJson() = Unit
    override fun exportServerConfigJson(suggestedName: String) = Unit
}

val LocalSafDocumentController = staticCompositionLocalOf<SafDocumentController> {
    NoOpSafDocumentController
}

fun formatPickerLaunchError(error: Throwable): String {
    return when (error) {
        is ActivityNotFoundException ->
            "No system file picker app is available on this device to select documents."
        is SecurityException ->
            "Document picker permission was denied by the system."
        is IllegalStateException ->
            "Unable to open document picker right now. Please try again."
        else ->
            error.message ?: "Unable to launch system document picker."
    }
}

@Composable
fun rememberFallbackSafDocumentController(
    onKeyPicked: (Uri?) -> Unit = {},
    onSftpUploadsPicked: (List<Uri>) -> Unit = {},
    onSftpDownloadCreated: (Uri?) -> Unit = {},
    onConfigImported: (Uri?) -> Unit = {},
    onConfigExported: (Uri?) -> Unit = {},
    onError: (String) -> Unit = {}
): SafDocumentController {
    val keyLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> onKeyPicked(uri) }

    val sftpUploadLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris -> onSftpUploadsPicked(uris) }

    val sftpDownloadLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("*/*")
    ) { uri -> onSftpDownloadCreated(uri) }

    val importConfigLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> onConfigImported(uri) }

    val exportConfigLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> onConfigExported(uri) }

    return remember(
        keyLauncher,
        sftpUploadLauncher,
        sftpDownloadLauncher,
        importConfigLauncher,
        exportConfigLauncher
    ) {
        object : SafDocumentController {
            override fun pickKeyFile() {
                runCatching { keyLauncher.launch(arrayOf("*/*")) }
                    .onFailure { onError(formatPickerLaunchError(it)) }
            }

            override fun pickSftpUploadFiles() {
                runCatching { sftpUploadLauncher.launch(arrayOf("*/*")) }
                    .onFailure { onError(formatPickerLaunchError(it)) }
            }

            override fun createSftpDownloadFile(suggestedName: String) {
                runCatching { sftpDownloadLauncher.launch(suggestedName.ifBlank { "download.bin" }) }
                    .onFailure { onError(formatPickerLaunchError(it)) }
            }

            override fun importServerConfigJson() {
                runCatching { importConfigLauncher.launch(arrayOf("*/*")) }
                    .onFailure { onError(formatPickerLaunchError(it)) }
            }

            override fun exportServerConfigJson(suggestedName: String) {
                runCatching { exportConfigLauncher.launch(suggestedName.ifBlank { "dristy-config.json" }) }
                    .onFailure { onError(formatPickerLaunchError(it)) }
            }
        }
    }
}
