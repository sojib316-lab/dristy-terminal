package com.example.ssh

import android.content.Context
import android.net.Uri
import com.example.data.local.DristyRepository
import com.example.data.local.TransferDirection
import com.example.data.local.TransferHistoryEntity
import com.example.data.local.TransferStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.schmizz.sshj.SSHClient
import net.schmizz.sshj.sftp.FileAttributes
import net.schmizz.sshj.sftp.FileMode
import net.schmizz.sshj.sftp.OpenMode
import net.schmizz.sshj.sftp.SFTPClient
import net.schmizz.sshj.xfer.FilePermission
import java.io.InputStream
import java.io.OutputStream
import java.util.EnumSet
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class RemoteFileEntry(
    val name: String,
    val fullPath: String,
    val isDirectory: Boolean,
    val isSymlink: Boolean,
    val sizeBytes: Long,
    val modifiedTimeEpochSec: Long,
    val permissionsString: String,
    val permissionsOctal: Int,
    val uid: Int,
    val gid: Int
)

data class TransferJobItem(
    val id: String,
    val serverId: String,
    val serverName: String,
    val direction: TransferDirection,
    val localUriString: String,
    val remotePath: String,
    val fileName: String,
    val totalBytes: Long,
    val transferredBytes: Long,
    val status: TransferStatus,
    val errorMessage: String? = null
)

class SftpManager(
    private val context: Context,
    private val repository: DristyRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val runningJobs = ConcurrentHashMap<String, Job>()
    private val clientRegistry = ConcurrentHashMap<String, SSHClient>()

    private val _transferQueue = MutableStateFlow<List<TransferJobItem>>(emptyList())
    val transferQueue: StateFlow<List<TransferJobItem>> = _transferQueue.asStateFlow()

    fun registerSshClient(serverId: String, sshClient: SSHClient) {
        clientRegistry[serverId] = sshClient
    }

    suspend fun listDirectory(sshClient: SSHClient, remotePath: String): Result<Pair<String, List<RemoteFileEntry>>> =
        withContext(Dispatchers.IO) {
            runCatching {
                sshClient.newSFTPClient().use { sftp ->
                    val resolved = if (remotePath.isBlank() || remotePath == "~") {
                        sftp.canonicalize(".")
                    } else {
                        sftp.canonicalize(remotePath)
                    }
                    val entries = sftp.ls(resolved)
                        .filter { it.name != "." && it.name != ".." }
                        .map { info ->
                            val attrs = info.attributes
                            RemoteFileEntry(
                                name = info.name,
                                fullPath = if (resolved == "/") "/${info.name}" else "$resolved/${info.name}",
                                isDirectory = info.isDirectory,
                                isSymlink = attrs.type == FileMode.Type.SYMLINK,
                                sizeBytes = attrs.size,
                                modifiedTimeEpochSec = attrs.mtime,
                                permissionsString = formatPermissions(attrs),
                                permissionsOctal = toOctalInt(attrs.permissions),
                                uid = attrs.uid,
                                gid = attrs.gid
                            )
                        }
                        .sortedWith(compareByDescending<RemoteFileEntry> { it.isDirectory }.thenBy { it.name.lowercase() })
                    resolved to entries
                }
            }
        }

    suspend fun createDirectory(sshClient: SSHClient, path: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                sshClient.newSFTPClient().use { sftp ->
                    sftp.mkdirs(path)
                }
            }
        }

    suspend fun renameOrMove(sshClient: SSHClient, oldPath: String, newPath: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                sshClient.newSFTPClient().use { sftp ->
                    sftp.rename(oldPath, newPath)
                }
            }
        }

    suspend fun deleteEntry(sshClient: SSHClient, entry: RemoteFileEntry): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                sshClient.newSFTPClient().use { sftp ->
                    if (entry.isDirectory) {
                        deleteDirectoryRecursive(sftp, entry.fullPath)
                    } else {
                        sftp.rm(entry.fullPath)
                    }
                }
            }
        }

    private fun deleteDirectoryRecursive(sftp: SFTPClient, dirPath: String) {
        val children = sftp.ls(dirPath).filter { it.name != "." && it.name != ".." }
        for (child in children) {
            val childPath = if (dirPath == "/") "/${child.name}" else "$dirPath/${child.name}"
            if (child.isDirectory) {
                deleteDirectoryRecursive(sftp, childPath)
            } else {
                sftp.rm(childPath)
            }
        }
        sftp.rmdir(dirPath)
    }

    suspend fun readRemoteTextFile(
        sshClient: SSHClient,
        remotePath: String,
        maxBytes: Long = 512 * 1024
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            sshClient.newSFTPClient().use { sftp ->
                val attrs = sftp.stat(remotePath)
                require(attrs.size <= maxBytes) {
                    "File is ${attrs.size / 1024} KB (editor limit is ${maxBytes / 1024} KB)."
                }
                sftp.open(remotePath, EnumSet.of(OpenMode.READ)).use { remoteFile ->
                    remoteFile.RemoteFileInputStream().use { input ->
                        input.readBytes().toString(Charsets.UTF_8)
                    }
                }
            }
        }
    }

    suspend fun writeRemoteTextFile(
        sshClient: SSHClient,
        remotePath: String,
        content: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            sshClient.newSFTPClient().use { sftp ->
                sftp.open(
                    remotePath,
                    EnumSet.of(OpenMode.WRITE, OpenMode.CREAT, OpenMode.TRUNC)
                ).use { remoteFile ->
                    remoteFile.RemoteFileOutputStream().use { output ->
                        output.write(content.toByteArray(Charsets.UTF_8))
                        output.flush()
                    }
                }
            }
        }
    }

    fun enqueueUpload(
        sshClient: SSHClient,
        serverId: String,
        serverName: String,
        localUri: Uri,
        fileName: String,
        remoteDir: String,
        totalBytes: Long
    ): String {
        registerSshClient(serverId, sshClient)
        val id = UUID.randomUUID().toString()
        val remotePath = if (remoteDir == "/") "/$fileName" else "${remoteDir.trimEnd('/')}/$fileName"
        val item = TransferJobItem(
            id = id,
            serverId = serverId,
            serverName = serverName,
            direction = TransferDirection.UPLOAD,
            localUriString = localUri.toString(),
            remotePath = remotePath,
            fileName = fileName,
            totalBytes = totalBytes,
            transferredBytes = 0L,
            status = TransferStatus.QUEUED
        )
        addOrUpdateItem(item)
        launchTransferJob(item, sshClient)
        return id
    }

    fun enqueueDownload(
        sshClient: SSHClient,
        serverId: String,
        serverName: String,
        remoteEntry: RemoteFileEntry,
        targetUri: Uri
    ): String {
        registerSshClient(serverId, sshClient)
        val id = UUID.randomUUID().toString()
        val item = TransferJobItem(
            id = id,
            serverId = serverId,
            serverName = serverName,
            direction = TransferDirection.DOWNLOAD,
            localUriString = targetUri.toString(),
            remotePath = remoteEntry.fullPath,
            fileName = remoteEntry.name,
            totalBytes = remoteEntry.sizeBytes,
            transferredBytes = 0L,
            status = TransferStatus.QUEUED
        )
        addOrUpdateItem(item)
        launchTransferJob(item, sshClient)
        return id
    }

    fun cancelTransfer(transferId: String) {
        runningJobs[transferId]?.cancel()
        runningJobs.remove(transferId)
        val current = _transferQueue.value.find { it.id == transferId } ?: return
        val cancelled = current.copy(status = TransferStatus.CANCELLED, errorMessage = "Cancelled by user")
        addOrUpdateItem(cancelled)
        scope.launch { persistHistory(cancelled) }
    }

    fun retryTransfer(transferId: String, sshClientOverride: SSHClient? = null) {
        val existing = _transferQueue.value.find { it.id == transferId } ?: return
        val client = sshClientOverride ?: clientRegistry[existing.serverId] ?: return
        val reset = existing.copy(
            transferredBytes = 0L,
            status = TransferStatus.QUEUED,
            errorMessage = null
        )
        addOrUpdateItem(reset)
        launchTransferJob(reset, client)
    }

    private fun launchTransferJob(item: TransferJobItem, sshClient: SSHClient) {
        val job = scope.launch {
            addOrUpdateItem(item.copy(status = TransferStatus.IN_PROGRESS, errorMessage = null))
            try {
                val uri = Uri.parse(item.localUriString)
                sshClient.newSFTPClient().use { sftp ->
                    when (item.direction) {
                        TransferDirection.UPLOAD -> {
                            val input: InputStream = context.contentResolver.openInputStream(uri)
                                ?: throw IllegalStateException("Cannot open selected local file.")
                            input.use { src ->
                                sftp.open(
                                    item.remotePath,
                                    EnumSet.of(OpenMode.WRITE, OpenMode.CREAT, OpenMode.TRUNC)
                                ).use { rf ->
                                    rf.RemoteFileOutputStream().use { dst ->
                                        copyWithProgress(src, dst, item.totalBytes) { transferred ->
                                            addOrUpdateItem(
                                                item.copy(
                                                    status = TransferStatus.IN_PROGRESS,
                                                    transferredBytes = transferred
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        TransferDirection.DOWNLOAD -> {
                            val output: OutputStream = context.contentResolver.openOutputStream(uri)
                                ?: throw IllegalStateException("Cannot open destination document.")
                            output.use { dst ->
                                sftp.open(item.remotePath, EnumSet.of(OpenMode.READ)).use { rf ->
                                    rf.RemoteFileInputStream().use { src ->
                                        copyWithProgress(src, dst, item.totalBytes) { transferred ->
                                            addOrUpdateItem(
                                                item.copy(
                                                    status = TransferStatus.IN_PROGRESS,
                                                    transferredBytes = transferred
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                val done = item.copy(
                    transferredBytes = item.totalBytes.coerceAtLeast(1L),
                    status = TransferStatus.COMPLETED
                )
                addOrUpdateItem(done)
                persistHistory(done)
            } catch (ce: CancellationException) {
                throw ce
            } catch (se: SecurityException) {
                val failed = item.copy(
                    status = TransferStatus.FAILED,
                    errorMessage = "Permission denied accessing selected document (${se.message ?: "URI permission expired"})."
                )
                addOrUpdateItem(failed)
                runCatching { persistHistory(failed) }
            } catch (fnfe: java.io.FileNotFoundException) {
                val failed = item.copy(
                    status = TransferStatus.FAILED,
                    errorMessage = "Selected document could not be opened (${fnfe.message ?: "not found"})."
                )
                addOrUpdateItem(failed)
                runCatching { persistHistory(failed) }
            } catch (e: Exception) {
                val failed = item.copy(
                    status = TransferStatus.FAILED,
                    errorMessage = e.message ?: "Transfer failed"
                )
                addOrUpdateItem(failed)
                runCatching { persistHistory(failed) }
            } finally {
                runningJobs.remove(item.id)
            }
        }
        runningJobs[item.id] = job
    }

    private suspend fun copyWithProgress(
        src: InputStream,
        dst: OutputStream,
        totalBytes: Long,
        onProgress: (Long) -> Unit
    ) {
        val buffer = ByteArray(32 * 1024)
        var transferred = 0L
        var lastEmit = 0L
        while (kotlinx.coroutines.currentCoroutineContext().isActive) {
            val read = src.read(buffer)
            if (read == -1) break
            dst.write(buffer, 0, read)
            transferred += read
            val now = System.currentTimeMillis()
            if (now - lastEmit > 120 || (totalBytes > 0 && transferred >= totalBytes)) {
                lastEmit = now
                onProgress(transferred)
            }
        }
        dst.flush()
        onProgress(transferred)
    }

    private suspend fun persistHistory(item: TransferJobItem) {
        repository.upsertTransfer(
            TransferHistoryEntity(
                id = item.id,
                serverId = item.serverId,
                serverName = item.serverName,
                direction = item.direction,
                localUriOrPath = item.localUriString,
                remotePath = item.remotePath,
                fileName = item.fileName,
                totalBytes = item.totalBytes,
                transferredBytes = item.transferredBytes,
                status = item.status,
                errorMessage = item.errorMessage,
                completedAt = System.currentTimeMillis()
            )
        )
    }

    private fun addOrUpdateItem(item: TransferJobItem) {
        val updated = _transferQueue.value.filterNot { it.id == item.id }
        _transferQueue.value = listOf(item) + updated
    }

    private fun formatPermissions(attrs: FileAttributes): String {
        val perms = attrs.permissions
        val typeChar = when (attrs.type) {
            FileMode.Type.DIRECTORY -> 'd'
            FileMode.Type.SYMLINK -> 'l'
            else -> '-'
        }
        fun bit(p: FilePermission, ch: Char): Char = if (perms.contains(p)) ch else '-'
        return buildString {
            append(typeChar)
            append(bit(FilePermission.USR_R, 'r'))
            append(bit(FilePermission.USR_W, 'w'))
            append(bit(FilePermission.USR_X, 'x'))
            append(bit(FilePermission.GRP_R, 'r'))
            append(bit(FilePermission.GRP_W, 'w'))
            append(bit(FilePermission.GRP_X, 'x'))
            append(bit(FilePermission.OTH_R, 'r'))
            append(bit(FilePermission.OTH_W, 'w'))
            append(bit(FilePermission.OTH_X, 'x'))
        }
    }

    private fun toOctalInt(perms: Set<FilePermission>): Int {
        var mask = 0
        if (perms.contains(FilePermission.USR_R)) mask = mask or 0b100_000_000
        if (perms.contains(FilePermission.USR_W)) mask = mask or 0b010_000_000
        if (perms.contains(FilePermission.USR_X)) mask = mask or 0b001_000_000
        if (perms.contains(FilePermission.GRP_R)) mask = mask or 0b000_100_000
        if (perms.contains(FilePermission.GRP_W)) mask = mask or 0b000_010_000
        if (perms.contains(FilePermission.GRP_X)) mask = mask or 0b000_001_000
        if (perms.contains(FilePermission.OTH_R)) mask = mask or 0b000_000_100
        if (perms.contains(FilePermission.OTH_W)) mask = mask or 0b000_000_010
        if (perms.contains(FilePermission.OTH_X)) mask = mask or 0b000_000_001
        return mask
    }
}
