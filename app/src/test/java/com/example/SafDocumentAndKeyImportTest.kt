package com.example

import android.content.ActivityNotFoundException
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.core.app.ActivityOptionsCompat
import androidx.fragment.app.FragmentActivity
import androidx.test.core.app.ApplicationProvider
import org.robolectric.Shadows
import com.example.data.local.TerminalSettingsEntity
import com.example.security.BiometricLockManager
import com.example.ssh.KeyInspectionResult
import com.example.ssh.RemoteFileEntry
import com.example.ssh.SshKeyManager
import com.example.ui.screens.PemKeyImportScreen
import com.example.ui.screens.ServerListScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SftpFileManagerScreen
import com.example.ui.theme.DristyTerminalTheme
import com.example.ui.viewmodel.KeyImportUiState
import com.example.ui.viewmodel.KeyValidationUiStatus
import com.example.ui.viewmodel.RemoteEditorState
import com.example.ui.viewmodel.SftpUiState
import com.example.ui.viewmodel.TestConnectionUiState
import com.example.util.SafDocumentHelper
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import java.io.ByteArrayInputStream
import java.io.FileNotFoundException

@RunWith(DristyRobolectricTestRunner::class)
@Config(sdk = [36])
class SafDocumentAndKeyImportTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `browse button on pem import launches OpenDocument reads key validates and displays filename`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val km = SshKeyManager()
        val generated = km.generateKeyPair("ED25519")
        val pemUri = Uri.parse("content://com.example.test.provider/documents/aws-ec2-prod.pem")
        ShadowContentResolver().registerInputStream(
            pemUri,
            ByteArrayInputStream(generated.privateKeyContent.toByteArray(Charsets.UTF_8))
        )

        var launchedContract: ActivityResultContract<*, *>? = null
        var launchedInput: Any? = null
        var lockSuppressed = false
        var uiState by mutableStateOf(KeyImportUiState())

        val owner = FakeRegistryOwner(object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(
                requestCode: Int,
                contract: ActivityResultContract<I, O>,
                input: I,
                options: ActivityOptionsCompat?
            ) {
                launchedContract = contract
                launchedInput = input
                @Suppress("UNCHECKED_CAST")
                dispatchResult(requestCode, pemUri as O)
            }
        })

        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                DristyTerminalTheme {
                    PemKeyImportScreen(
                        state = uiState,
                        onAliasChange = { uiState = uiState.copy(alias = it) },
                        onRawKeyChange = { uiState = uiState.copy(rawKeyText = it) },
                        onPassphraseChange = { uiState = uiState.copy(passphrase = it) },
                        onFileSelected = { selectedUri ->
                            val doc = SafDocumentHelper.readTextDocument(context, selectedUri).getOrThrow()
                            val inspection = km.inspectKey(doc.textContent, null) as KeyInspectionResult.Valid
                            uiState = uiState.copy(
                                alias = doc.fileName.substringBeforeLast('.'),
                                rawKeyText = doc.textContent,
                                importedFileName = doc.fileName,
                                importedFileSizeBytes = doc.sizeBytes,
                                isLoadingFile = false,
                                validationStatus = KeyValidationUiStatus.ValidPrivateKey(inspection.info),
                                errorMessage = null
                            )
                        },
                        onPickerCancelled = { uiState = uiState.copy(isLoadingFile = false) },
                        onPickerError = { err -> uiState = uiState.copy(errorMessage = err) },
                        onBeforeLaunchPicker = { lockSuppressed = true },
                        onValidateAndSaveKey = {},
                        onQuickConnectEc2 = { _, _, _, _, _ -> },
                        onSaveEc2Profile = { _, _, _, _ -> },
                        onBack = {}
                    )
                }
            }
        }

        composeRule.onNodeWithTag("validate_save_pem_button").assertIsNotEnabled()
        composeRule.onNodeWithTag("pick_pem_file_button").assertIsEnabled().performClick()
        composeRule.waitForIdle()

        assertTrue(lockSuppressed)
        assertTrue(launchedContract is ActivityResultContracts.OpenDocument)
        assertArrayEquals(arrayOf("*/*"), launchedInput as Array<*>)
        assertEquals("aws-ec2-prod.pem", uiState.importedFileName)
        assertTrue(uiState.validationStatus is KeyValidationUiStatus.ValidPrivateKey)
        composeRule.onNodeWithText("Browse Another File (aws-ec2-prod.pem)").assertIsDisplayed()
        composeRule.onNodeWithText("Valid ED25519 256-bit (OPENSSH)").assertIsDisplayed()
        composeRule.onNodeWithTag("validate_save_pem_button").assertIsEnabled()
    }

    @Test
    fun `browse button on real FragmentActivity uses 32-bit ActivityResultRegistry requestCode without lower-16-bit crash`() {
        val realFragmentActivity = Robolectric.buildActivity(FragmentActivity::class.java).setup().get()
        var errorCaptured: String? = null
        var uiState by mutableStateOf(KeyImportUiState())

        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides realFragmentActivity) {
                DristyTerminalTheme {
                    PemKeyImportScreen(
                        state = uiState,
                        onAliasChange = {},
                        onRawKeyChange = {},
                        onPassphraseChange = {},
                        onFileSelected = {},
                        onPickerCancelled = {},
                        onPickerError = { err ->
                            errorCaptured = err
                            uiState = uiState.copy(errorMessage = err)
                        },
                        onBeforeLaunchPicker = {},
                        onValidateAndSaveKey = {},
                        onQuickConnectEc2 = { _, _, _, _, _ -> },
                        onSaveEc2Profile = { _, _, _, _ -> },
                        onBack = {}
                    )
                }
            }
        }

        composeRule.onNodeWithTag("pick_pem_file_button").performClick()
        composeRule.waitForIdle()

        assertEquals(null, errorCaptured)
        val started = Shadows.shadowOf(realFragmentActivity).nextStartedActivityForResult
        assertTrue("Expected Intent.ACTION_OPEN_DOCUMENT to launch", started != null)
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, started.intent.action)
        assertTrue(
            "Expected ActivityResultRegistry 32-bit requestCode >= 0x10000, got ${started.requestCode}",
            started.requestCode >= 0x00010000
        )
    }

    @Test
    fun `browse button handles user cancellation and launch failure gracefully`() {
        var cancelCount = 0
        var errorCaptured: String? = null
        var nextAction: (() -> Unit)? = null
        var uiState by mutableStateOf(KeyImportUiState())

        val owner = FakeRegistryOwner(object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(
                requestCode: Int,
                contract: ActivityResultContract<I, O>,
                input: I,
                options: ActivityOptionsCompat?
            ) {
                if (nextAction != null) {
                    nextAction!!.invoke()
                } else {
                    @Suppress("UNCHECKED_CAST")
                    dispatchResult(requestCode, null as O)
                }
            }
        })

        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                DristyTerminalTheme {
                    PemKeyImportScreen(
                        state = uiState,
                        onAliasChange = {},
                        onRawKeyChange = {},
                        onPassphraseChange = {},
                        onFileSelected = {},
                        onPickerCancelled = {
                            cancelCount++
                            uiState = uiState.copy(isLoadingFile = false)
                        },
                        onPickerError = { err ->
                            errorCaptured = err
                            uiState = uiState.copy(isLoadingFile = false, errorMessage = err)
                        },
                        onBeforeLaunchPicker = {},
                        onValidateAndSaveKey = {},
                        onQuickConnectEc2 = { _, _, _, _, _ -> },
                        onSaveEc2Profile = { _, _, _, _ -> },
                        onBack = {}
                    )
                }
            }
        }

        // First click: user cancels picker (null URI)
        composeRule.onNodeWithTag("pick_pem_file_button").performClick()
        composeRule.waitForIdle()
        assertEquals(1, cancelCount)
        assertFalse(uiState.isLoadingFile)
        composeRule.onNodeWithTag("pick_pem_file_button").assertIsEnabled()

        // Second click: device throws ActivityNotFoundException
        nextAction = { throw ActivityNotFoundException("No DocumentsUI") }
        composeRule.onNodeWithTag("pick_pem_file_button").performClick()
        composeRule.waitForIdle()
        assertTrue(errorCaptured?.contains("No system file picker app") == true)
        composeRule.onNodeWithText(errorCaptured!!).assertIsDisplayed()
        composeRule.onNodeWithTag("pick_pem_file_button").assertIsEnabled()
    }

    @Test
    fun `sftp upload button launches OpenMultipleDocuments contract`() {
        val launchedContracts = mutableListOf<String>()
        val owner = FakeRegistryOwner(object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(
                requestCode: Int,
                contract: ActivityResultContract<I, O>,
                input: I,
                options: ActivityOptionsCompat?
            ) {
                launchedContracts += contract::class.java.simpleName
                @Suppress("UNCHECKED_CAST")
                dispatchResult(requestCode, emptyList<Uri>() as O)
            }
        })

        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                DristyTerminalTheme {
                    SftpFileManagerScreen(
                        sftpState = SftpUiState.Ready(
                            serverName = "prod",
                            currentPath = "/home/ubuntu",
                            entries = listOf(
                                RemoteFileEntry("notes.txt", "/home/ubuntu/notes.txt", false, false, 10, 0, "-rw-r--r--", 644, 1000, 1000)
                            )
                        ),
                        selectedPaths = emptySet(),
                        activeTransfers = emptyList(),
                        transferHistory = emptyList(),
                        editorState = RemoteEditorState(),
                        onLoadDirectory = {},
                        onToggleSelect = {},
                        onClearSelection = {},
                        onCreateFolder = {},
                        onRenameOrMove = { _, _ -> },
                        onDeleteEntries = {},
                        onUploadUris = {},
                        onPrepareDownload = {},
                        onCompleteDownload = {},
                        onCancelTransfer = {},
                        onRetryTransfer = {},
                        onOpenEditor = {},
                        onEditorContentChange = {},
                        onSaveEditor = {},
                        onCloseEditor = {},
                        onNavigateServers = {},
                        onBack = {}
                    )
                }
            }
        }
        composeRule.onNodeWithTag("sftp_upload_button").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("OpenMultipleDocuments"), launchedContracts)
    }

    @Test
    fun `server list import and export buttons launch SAF contracts`() {
        val launchedContracts = mutableListOf<String>()
        val owner = FakeRegistryOwner(object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(
                requestCode: Int,
                contract: ActivityResultContract<I, O>,
                input: I,
                options: ActivityOptionsCompat?
            ) {
                launchedContracts += contract::class.java.simpleName
                @Suppress("UNCHECKED_CAST")
                dispatchResult(requestCode, null as O)
            }
        })

        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                DristyTerminalTheme {
                    ServerListScreen(
                        servers = emptyList(),
                        groups = emptyList(),
                        favorites = emptySet(),
                        onConnect = {},
                        onAddServer = {},
                        onEditServer = {},
                        onDuplicateServer = {},
                        onDeleteServer = {},
                        onToggleFavorite = {},
                        onTestConnection = {},
                        onSaveGroup = { _, _, _ -> },
                        onExportConfig = {},
                        onImportConfig = {},
                        testState = TestConnectionUiState.Idle,
                        onResetTestState = {}
                    )
                }
            }
        }
        composeRule.onNodeWithTag("server_import_json_button").performClick()
        composeRule.onNodeWithTag("server_export_json_button").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("OpenDocument", "CreateDocument"), launchedContracts)
    }

    @Test
    fun `settings import and export buttons launch SAF contracts`() {
        val launchedContracts = mutableListOf<String>()
        val owner = FakeRegistryOwner(object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(
                requestCode: Int,
                contract: ActivityResultContract<I, O>,
                input: I,
                options: ActivityOptionsCompat?
            ) {
                launchedContracts += contract::class.java.simpleName
                @Suppress("UNCHECKED_CAST")
                dispatchResult(requestCode, null as O)
            }
        })

        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                DristyTerminalTheme {
                    SettingsScreen(
                        settings = TerminalSettingsEntity(),
                        onUpdateSettings = {},
                        onExportConfig = {},
                        onImportConfig = {},
                        onOpenSecurityVault = {},
                        onBack = {}
                    )
                }
            }
        }
        composeRule.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToIndex(3)
        composeRule.onNodeWithTag("settings_import_json_button").performClick()
        composeRule.onNodeWithTag("settings_export_json_button").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("OpenDocument", "CreateDocument"), launchedContracts)
    }

    @Test
    fun `saf helper reads valid pem and public key regardless of extension and strips bom`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val km = SshKeyManager()
        val generated = km.generateKeyPair("ED25519")

        val extensionlessUri = Uri.parse("content://com.example.test.provider/documents/id_ed25519")
        val contentWithBom = "\uFEFF" + generated.privateKeyContent
        ShadowContentResolver().registerInputStream(
            extensionlessUri,
            ByteArrayInputStream(contentWithBom.toByteArray(Charsets.UTF_8))
        )

        val readRes = SafDocumentHelper.readTextDocument(context, extensionlessUri)
        assertTrue(readRes.isSuccess)
        val doc = readRes.getOrThrow()
        assertFalse(doc.textContent.startsWith("\uFEFF"))

        val inspection = km.inspectKey(doc.textContent, null)
        assertTrue(inspection is KeyInspectionResult.Valid)
        assertEquals("ED25519", (inspection as KeyInspectionResult.Valid).info.keyType)

        val pubUri = Uri.parse("content://com.example.test.provider/documents/id_ed25519.pub")
        ShadowContentResolver().registerInputStream(
            pubUri,
            ByteArrayInputStream(generated.publicKeyOpenSsh.toByteArray(Charsets.UTF_8))
        )
        val pubDoc = SafDocumentHelper.readTextDocument(context, pubUri).getOrThrow()
        val pubInspection = km.inspectKey(pubDoc.textContent, null)
        assertTrue(pubInspection is KeyInspectionResult.PublicKeyOnly)
        assertEquals("ED25519", (pubInspection as KeyInspectionResult.PublicKeyOnly).info.keyType)
    }

    @Test
    fun `saf helper rejects empty binary oversized missing and permission denied files without crashing`() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        val emptyUri = Uri.parse("content://com.example.test.provider/empty.pem")
        ShadowContentResolver().registerInputStream(emptyUri, ByteArrayInputStream(ByteArray(0)))
        val emptyRes = SafDocumentHelper.readTextDocument(context, emptyUri)
        assertTrue(emptyRes.isFailure)
        assertTrue(emptyRes.exceptionOrNull()?.message?.contains("empty", ignoreCase = true) == true)

        val binaryUri = Uri.parse("content://com.example.test.provider/photo.png")
        ShadowContentResolver().registerInputStream(binaryUri, ByteArrayInputStream(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x00, 0x01)))
        val binaryRes = SafDocumentHelper.readTextDocument(context, binaryUri)
        assertTrue(binaryRes.isFailure)
        assertTrue(binaryRes.exceptionOrNull()?.message?.contains("binary", ignoreCase = true) == true)

        val largeUri = Uri.parse("content://com.example.test.provider/huge.pem")
        val oversizedBytes = ByteArray(1024) { 'A'.code.toByte() }
        ShadowContentResolver().registerInputStream(largeUri, ByteArrayInputStream(oversizedBytes))
        val largeRes = SafDocumentHelper.readTextDocument(context, largeUri, maxBytes = 512L)
        assertTrue(largeRes.isFailure)
        assertTrue(largeRes.exceptionOrNull()?.message?.contains("exceeds", ignoreCase = true) == true)

        val missingUri = Uri.parse("content://com.example.nonexistent.provider/missing.pem")
        val missingRes = SafDocumentHelper.readTextDocument(context, missingUri)
        assertTrue(missingRes.isFailure)

        Robolectric.setupContentProvider(SecurityThrowingProvider::class.java, "com.example.security.provider")
        val deniedUri = Uri.parse("content://com.example.security.provider/secret.pem")
        val deniedRes = SafDocumentHelper.readTextDocument(context, deniedUri)
        assertTrue(deniedRes.isFailure)
        assertTrue(deniedRes.exceptionOrNull() is SecurityException)
    }

    @Test
    fun `saf helper extracts display name and size from content provider cursor`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Robolectric.setupContentProvider(MetadataProvider::class.java, "com.example.meta.provider")
        val uri = Uri.parse("content://com.example.meta.provider/item/42")
        val (name, size) = SafDocumentHelper.queryDisplayNameAndSize(context, uri, "fallback.pem")
        assertEquals("aws-prod-bastion.pem", name)
        assertEquals(1679L, size)
    }

    @Test
    fun `biometric lock manager suppresses immediate lock while system saf picker is open`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val lockManager = BiometricLockManager(context)
        lockManager.suppressNextBackgroundLock()
        lockManager.onBackgrounded()
        lockManager.onForegrounded(biometricLockEnabled = true, autoLockTimeoutSec = 0)
        assertFalse(lockManager.isLocked.value)

        lockManager.onBackgrounded()
        lockManager.onForegrounded(biometricLockEnabled = true, autoLockTimeoutSec = 0)
        assertTrue(lockManager.isLocked.value)
    }

    private class FakeRegistryOwner(
        override val activityResultRegistry: ActivityResultRegistry
    ) : ActivityResultRegistryOwner

    class SecurityThrowingProvider : ContentProvider() {
        override fun onCreate(): Boolean = true
        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
            throw SecurityException("Permission Denial: reading provider denied")
        }
    }

    class MetadataProvider : ContentProvider() {
        override fun onCreate(): Boolean = true
        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
            return MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)).apply {
                addRow(arrayOf<Any>("aws-prod-bastion.pem", 1679L))
            }
        }
        override fun getType(uri: Uri): String = "application/x-pem-file"
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
            throw FileNotFoundException("Metadata-only test provider")
        }
    }
}
