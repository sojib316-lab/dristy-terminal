package com.example.util

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException
import java.io.IOException

data class SafReadResult(
    val fileName: String,
    val sizeBytes: Long,
    val textContent: String
)

/**
 * Safe Android Storage Access Framework (SAF) utilities.
 * Strictly operates on content:// URIs via ContentResolver and never converts URIs to filesystem paths.
 */
object SafDocumentHelper {

    const val DEFAULT_MAX_KEY_BYTES: Long = 512 * 1024L // 512 KB cap prevents OOM on non-key files
    const val DEFAULT_MAX_CONFIG_BYTES: Long = 5 * 1024 * 1024L // 5 MB cap for JSON config imports

    fun queryDisplayNameAndSize(context: Context, uri: Uri, fallbackName: String = "document"): Pair<String, Long> {
        val resolver = context.applicationContext.contentResolver
        var displayName: String? = null
        var sizeBytes = -1L

        runCatching {
            resolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                        displayName = cursor.getString(nameIdx)?.trim()?.takeIf { it.isNotEmpty() }
                    }
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        sizeBytes = cursor.getLong(sizeIdx)
                    }
                }
            }
        }

        val resolvedName = displayName
            ?: uri.lastPathSegment
                ?.substringAfterLast('/')
                ?.substringAfterLast(':')
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
            ?: fallbackName

        return resolvedName to sizeBytes.coerceAtLeast(0L)
    }

    /**
     * Attempts to persist read permission when supported by the document provider.
     * Providers that do not support persistable grants throw SecurityException/UnsupportedOperationException,
     * which is safely ignored because immediate/in-session access is already granted by the picker result.
     */
    fun tryTakePersistableReadPermission(context: Context, uri: Uri) {
        try {
            context.applicationContext.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: SecurityException) {
            // Provider does not support persistable permissions; transient read grant remains active.
        } catch (_: UnsupportedOperationException) {
            // Provider does not support persistable permissions.
        } catch (_: Exception) {
            // Defensive guard for vendor provider quirks.
        }
    }

    /**
     * Safely opens and reads a text document from a SAF content URI with strict size bounds,
     * null-stream checks, NUL-byte binary rejection, and human-friendly error reporting.
     */
    fun readTextDocument(
        context: Context,
        uri: Uri,
        maxBytes: Long = DEFAULT_MAX_KEY_BYTES,
        fallbackName: String = "imported-key.pem"
    ): Result<SafReadResult> {
        val appContext = context.applicationContext
        val (fileName, reportedSize) = queryDisplayNameAndSize(appContext, uri, fallbackName)

        if (reportedSize > maxBytes) {
            val maxKb = maxBytes / 1024L
            return Result.failure(
                IllegalArgumentException("File '$fileName' is too large (${reportedSize / 1024L} KB). Maximum supported size is $maxKb KB.")
            )
        }

        return try {
            val inputStream = appContext.contentResolver.openInputStream(uri)
                ?: return Result.failure(
                    IOException("Unable to open '$fileName'. The storage provider returned no readable stream.")
                )

            val bytes = inputStream.use { stream ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                var totalRead = 0L
                while (true) {
                    val read = stream.read(buffer)
                    if (read == -1) break
                    totalRead += read
                    if (totalRead > maxBytes) {
                        val maxKb = maxBytes / 1024L
                        return Result.failure(
                            IllegalArgumentException("File '$fileName' exceeds the $maxKb KB limit.")
                        )
                    }
                    out.write(buffer, 0, read)
                }
                out.toByteArray()
            }

            if (bytes.isEmpty()) {
                return Result.failure(IllegalArgumentException("Selected file '$fileName' is empty."))
            }

            if (bytes.any { it == 0.toByte() }) {
                return Result.failure(
                    IllegalArgumentException("Selected file '$fileName' appears to be a binary file, not a text SSH key or config.")
                )
            }

            val rawText = bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF")
            if (rawText.isBlank()) {
                return Result.failure(IllegalArgumentException("Selected file '$fileName' contains no readable text."))
            }

            Result.success(
                SafReadResult(
                    fileName = fileName,
                    sizeBytes = bytes.size.toLong(),
                    textContent = rawText
                )
            )
        } catch (se: SecurityException) {
            Result.failure(SecurityException("Permission denied while reading '$fileName'. Please re-select the file.", se))
        } catch (fnfe: FileNotFoundException) {
            Result.failure(FileNotFoundException("Selected file '$fileName' could not be found or is unavailable."))
        } catch (ioe: IOException) {
            Result.failure(IOException("Failed to read '$fileName': ${ioe.message ?: "I/O error"}", ioe))
        } catch (oom: OutOfMemoryError) {
            Result.failure(IllegalArgumentException("Selected file '$fileName' is too large to load into memory.", oom))
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Unexpected error reading '$fileName': ${e.message ?: "Unknown error"}", e))
        }
    }

    fun writeTextDocument(
        context: Context,
        uri: Uri,
        text: String,
        fallbackName: String = "export.json"
    ): Result<Unit> {
        val appContext = context.applicationContext
        val (fileName, _) = queryDisplayNameAndSize(appContext, uri, fallbackName)
        return try {
            val outputStream = appContext.contentResolver.openOutputStream(uri, "wt")
                ?: appContext.contentResolver.openOutputStream(uri)
                ?: return Result.failure(IOException("Unable to open '$fileName' for writing."))

            outputStream.use { out ->
                out.write(text.toByteArray(Charsets.UTF_8))
                out.flush()
            }
            Result.success(Unit)
        } catch (se: SecurityException) {
            Result.failure(SecurityException("Permission denied while writing '$fileName'.", se))
        } catch (fnfe: FileNotFoundException) {
            Result.failure(FileNotFoundException("Destination file '$fileName' could not be created."))
        } catch (ioe: IOException) {
            Result.failure(IOException("Failed to write '$fileName': ${ioe.message ?: "I/O error"}", ioe))
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Unexpected error writing '$fileName': ${e.message ?: "Unknown error"}", e))
        }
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
}
