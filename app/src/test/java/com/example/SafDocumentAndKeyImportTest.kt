package com.example

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.test.core.app.ApplicationProvider
import com.example.security.BiometricLockManager
import com.example.ssh.KeyInspectionResult
import com.example.ssh.SshKeyManager
import com.example.util.SafDocumentHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

        // Empty file
        val emptyUri = Uri.parse("content://com.example.test.provider/empty.pem")
        ShadowContentResolver().registerInputStream(emptyUri, ByteArrayInputStream(ByteArray(0)))
        val emptyRes = SafDocumentHelper.readTextDocument(context, emptyUri)
        assertTrue(emptyRes.isFailure)
        assertTrue(emptyRes.exceptionOrNull()?.message?.contains("empty", ignoreCase = true) == true)

        // Binary file with NUL bytes
        val binaryUri = Uri.parse("content://com.example.test.provider/photo.png")
        ShadowContentResolver().registerInputStream(binaryUri, ByteArrayInputStream(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x00, 0x01)))
        val binaryRes = SafDocumentHelper.readTextDocument(context, binaryUri)
        assertTrue(binaryRes.isFailure)
        assertTrue(binaryRes.exceptionOrNull()?.message?.contains("binary", ignoreCase = true) == true)

        // Oversized file beyond limit
        val largeUri = Uri.parse("content://com.example.test.provider/huge.pem")
        val oversizedBytes = ByteArray(1024) { 'A'.code.toByte() }
        ShadowContentResolver().registerInputStream(largeUri, ByteArrayInputStream(oversizedBytes))
        val largeRes = SafDocumentHelper.readTextDocument(context, largeUri, maxBytes = 512L)
        assertTrue(largeRes.isFailure)
        assertTrue(largeRes.exceptionOrNull()?.message?.contains("exceeds", ignoreCase = true) == true)

        // Missing provider / null stream
        val missingUri = Uri.parse("content://com.example.nonexistent.provider/missing.pem")
        val missingRes = SafDocumentHelper.readTextDocument(context, missingUri)
        assertTrue(missingRes.isFailure)

        // Provider throwing SecurityException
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

        // Subsequent background without picker suppression DOES lock when immediate timeout is set
        lockManager.onBackgrounded()
        lockManager.onForegrounded(biometricLockEnabled = true, autoLockTimeoutSec = 0)
        assertTrue(lockManager.isLocked.value)
    }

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
