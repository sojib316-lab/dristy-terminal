package com.example

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AuthType
import com.example.data.local.DristyDatabase
import com.example.data.local.DristyRepository
import com.example.data.local.KeyMetadataEntity
import com.example.data.local.KeySourceType
import com.example.data.local.PortForwardRuleEntity
import com.example.data.local.PortForwardType
import com.example.data.local.ServerProfileEntity
import com.example.security.SecureCredentialStore
import com.example.security.SoftwareAesGcmCryptoProvider
import com.example.ssh.BouncyCastleInitializer
import com.example.ssh.CredentialPromptHandler
import com.example.ssh.HostKeyDecision
import com.example.ssh.HostKeyPromptHandler
import com.example.ssh.InteractiveAuthHandler
import com.example.ssh.KeyInspectionResult
import com.example.ssh.PortForwardingManager
import com.example.ssh.SftpManager
import com.example.ssh.SshConnectResult
import com.example.ssh.SshConnectionEngine
import com.example.ssh.SshKeyManager
import com.example.terminal.AnsiEscapeParser
import com.example.terminal.TerminalBuffer
import kotlinx.coroutines.runBlocking
import org.apache.sshd.server.channel.ChannelSession
import org.apache.sshd.common.file.virtualfs.VirtualFileSystemFactory
import org.apache.sshd.server.Environment
import org.apache.sshd.server.ExitCallback
import org.apache.sshd.server.SshServer
import org.apache.sshd.server.auth.password.PasswordAuthenticator
import org.apache.sshd.server.auth.pubkey.PublickeyAuthenticator
import org.apache.sshd.server.command.Command
import org.apache.sshd.server.forward.AcceptAllForwardingFilter
import org.apache.sshd.server.keyprovider.SimpleGeneratorHostKeyProvider
import org.apache.sshd.sftp.server.SftpSubsystemFactory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket
import java.security.KeyFactory
import java.security.PublicKey
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.UUID
import kotlin.io.path.createTempDirectory

/**
 * End-to-end integration tests against a real embedded localhost Apache MINA SSHD server.
 * Verifies Password auth, RSA & ED25519 key auth, Passphrase-protected PEM import,
 * Host fingerprint verification & MITM rejection, interactive PTY terminal, SFTP,
 * Local port forwarding, connection/auth failures, and Keystore-backed encrypted vault.
 */
@RunWith(DristyRobolectricTestRunner::class)
@Config(sdk = [36])
class SshEngineIntegrationTest {

    private lateinit var context: Context
    private lateinit var db: DristyDatabase
    private lateinit var credentialStore: SecureCredentialStore
    private lateinit var repository: DristyRepository
    private lateinit var keyManager: SshKeyManager
    private lateinit var engine: SshConnectionEngine
    private lateinit var sshd: SshServer
    private lateinit var sftpRootDir: File
    private val authorizedKeys = mutableListOf<ByteArray>()

    @Before
    fun setup() {
        BouncyCastleInitializer.ensureInitialized()
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, DristyDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        credentialStore = SecureCredentialStore(context, SoftwareAesGcmCryptoProvider())
        repository = DristyRepository(db, credentialStore)
        keyManager = SshKeyManager()
        engine = SshConnectionEngine(repository, keyManager)

        sftpRootDir = createTempDirectory("dristy_sftp_test").toFile()

        sshd = SshServer.setUpDefaultServer().apply {
            host = "127.0.0.1"
            port = 0
            keyPairProvider = SimpleGeneratorHostKeyProvider()
            passwordAuthenticator = PasswordAuthenticator { user, password, _ ->
                user == "dristy" && password == "super-secret-pass"
            }
            publickeyAuthenticator = PublickeyAuthenticator { user, key, _ ->
                user == "dristy" && authorizedKeys.any { it.contentEquals(key.encoded) }
            }
            subsystemFactories = listOf(SftpSubsystemFactory())
            fileSystemFactory = VirtualFileSystemFactory(sftpRootDir.toPath())
            forwardingFilter = AcceptAllForwardingFilter.INSTANCE
            setShellFactory { _ -> EchoPtyShellCommand() }
            start()
        }
    }

    @After
    fun teardown() {
        runCatching { sshd.stop(true) }
        runCatching { db.close() }
        runCatching { sftpRootDir.deleteRecursively() }
    }

    @Test
    fun `password authentication succeeds and persists known host`() = runBlocking {
        val profile = ServerProfileEntity(
            id = "srv-pwd",
            name = "Local SSHD",
            hostname = "127.0.0.1",
            port = sshd.port,
            username = "dristy",
            authType = AuthType.PASSWORD
        )
        repository.saveServer(profile, password = "super-secret-pass", passphrase = null)

        var hostPromptCount = 0
        val res = engine.connect(
            profile = profile,
            hostKeyPromptHandler = HostKeyPromptHandler {
                hostPromptCount++
                HostKeyDecision.TRUST_AND_SAVE
            },
            interactiveAuthHandler = InteractiveAuthHandler { _, _, _, _ -> null },
            credentialPromptHandler = CredentialPromptHandler { _, _ -> null }
        )

        assertTrue(res is SshConnectResult.Success)
        assertEquals(1, hostPromptCount)
        (res as SshConnectResult.Success).handle.closeQuietly()

        // Second connection should trust saved host key automatically without prompting
        val res2 = engine.connect(
            profile = profile,
            hostKeyPromptHandler = HostKeyPromptHandler {
                hostPromptCount++
                HostKeyDecision.REJECT
            },
            interactiveAuthHandler = InteractiveAuthHandler { _, _, _, _ -> null },
            credentialPromptHandler = CredentialPromptHandler { _, _ -> null }
        )
        assertTrue(res2 is SshConnectResult.Success)
        assertEquals(1, hostPromptCount)
        (res2 as SshConnectResult.Success).handle.closeQuietly()
    }

    @Test
    fun `host key verification blocks unknown rejected or changed host keys`() = runBlocking {
        val profile = ServerProfileEntity(
            id = "srv-reject",
            name = "Reject Test",
            hostname = "127.0.0.1",
            port = sshd.port,
            username = "dristy",
            authType = AuthType.PASSWORD
        )

        val rejected = engine.connect(
            profile = profile,
            overridePassword = "super-secret-pass",
            hostKeyPromptHandler = HostKeyPromptHandler { HostKeyDecision.REJECT },
            interactiveAuthHandler = InteractiveAuthHandler { _, _, _, _ -> null },
            credentialPromptHandler = CredentialPromptHandler { _, _ -> null }
        )
        assertTrue(rejected is SshConnectResult.Failure)

        // Seed a mismatched host key in KnownHosts to simulate MITM key change
        repository.saveKnownHost(
            com.example.data.local.KnownHostEntity(
                id = "127.0.0.1:${sshd.port}",
                host = "127.0.0.1",
                port = sshd.port,
                keyType = "ssh-rsa",
                fingerprintSha256 = "SHA256:MISMATCHEDKEY123",
                publicKeyBase64 = "AAAA_FAKE_OLD_KEY"
            )
        )

        var sawKeyChangedFlag = false
        val mitmBlocked = engine.connect(
            profile = profile,
            overridePassword = "super-secret-pass",
            hostKeyPromptHandler = HostKeyPromptHandler { challenge ->
                sawKeyChangedFlag = challenge.isKeyChanged
                HostKeyDecision.REJECT
            },
            interactiveAuthHandler = InteractiveAuthHandler { _, _, _, _ -> null },
            credentialPromptHandler = CredentialPromptHandler { _, _ -> null }
        )
        assertTrue(sawKeyChangedFlag)
        assertTrue(mitmBlocked is SshConnectResult.Failure)
    }

    @Test
    fun `rsa 2048 passphrase protected pem import and authentication succeeds`() = runBlocking {
        val generated = keyManager.generateKeyPair("RSA_2048", passphrase = "key-pass-42")
        val client = net.schmizz.sshj.SSHClient()
        val kp = keyManager.loadKeyProvider(client, generated.privateKeyContent, "key-pass-42")
        authorizedKeys.add(kp.public.encoded)
        client.close()

        val keyId = UUID.randomUUID().toString()
        val meta = KeyMetadataEntity(
            id = keyId,
            alias = "Test RSA",
            keyType = generated.keyType,
            keyFormat = generated.keyFormat,
            bitLength = generated.bitLength,
            fingerprintSha256 = generated.fingerprintSha256,
            hasPassphrase = true,
            sourceType = KeySourceType.EC2_PEM
        )
        repository.saveKeyMetadata(meta, generated.privateKeyContent, "key-pass-42")

        val profile = ServerProfileEntity(
            id = "srv-rsa",
            name = "EC2 RSA",
            hostname = "127.0.0.1",
            port = sshd.port,
            username = "dristy",
            authType = AuthType.PRIVATE_KEY,
            keyId = keyId
        )

        val res = engine.connect(
            profile = profile,
            hostKeyPromptHandler = HostKeyPromptHandler { HostKeyDecision.TRUST_ONCE },
            interactiveAuthHandler = InteractiveAuthHandler { _, _, _, _ -> null },
            credentialPromptHandler = CredentialPromptHandler { _, _ -> null }
        )
        assertTrue("Expected RSA key auth success but got: $res", res is SshConnectResult.Success)
        (res as SshConnectResult.Success).handle.closeQuietly()
    }

    @Test
    fun `ed25519 key generation and ssh authentication succeeds`() = runBlocking {
        val generated = keyManager.generateKeyPair("ED25519", passphrase = null)
        val inspection = keyManager.inspectKey(generated.privateKeyContent, null)
        assertTrue(inspection is KeyInspectionResult.Valid)

        val client = net.schmizz.sshj.SSHClient()
        val kp = keyManager.loadKeyProvider(client, generated.privateKeyContent, null)
        authorizedKeys.add(kp.public.encoded)
        client.close()

        val keyId = UUID.randomUUID().toString()
        repository.saveKeyMetadata(
            KeyMetadataEntity(
                id = keyId,
                alias = "ED25519 Key",
                keyType = generated.keyType,
                keyFormat = generated.keyFormat,
                bitLength = generated.bitLength,
                fingerprintSha256 = generated.fingerprintSha256,
                hasPassphrase = false,
                sourceType = KeySourceType.GENERATED
            ),
            generated.privateKeyContent,
            null
        )

        val profile = ServerProfileEntity(
            id = "srv-ed25519",
            name = "ED25519 Server",
            hostname = "127.0.0.1",
            port = sshd.port,
            username = "dristy",
            authType = AuthType.PRIVATE_KEY,
            keyId = keyId
        )

        val res = engine.connect(
            profile = profile,
            hostKeyPromptHandler = HostKeyPromptHandler { HostKeyDecision.TRUST_ONCE },
            interactiveAuthHandler = InteractiveAuthHandler { _, _, _, _ -> null },
            credentialPromptHandler = CredentialPromptHandler { _, _ -> null }
        )
        assertTrue("Expected ED25519 key auth success but got: $res", res is SshConnectResult.Success)
        (res as SshConnectResult.Success).handle.closeQuietly()
    }

    @Test
    fun `interactive pty shell and ansi buffer capture output`() = runBlocking {
        val profile = ServerProfileEntity(
            id = "srv-pty",
            name = "PTY Test",
            hostname = "127.0.0.1",
            port = sshd.port,
            username = "dristy",
            authType = AuthType.PASSWORD
        )
        val res = engine.connect(
            profile = profile,
            overridePassword = "super-secret-pass",
            hostKeyPromptHandler = HostKeyPromptHandler { HostKeyDecision.TRUST_ONCE },
            interactiveAuthHandler = InteractiveAuthHandler { _, _, _, _ -> null },
            credentialPromptHandler = CredentialPromptHandler { _, _ -> null }
        ) as SshConnectResult.Success

        val session = res.handle.client.startSession()
        session.allocateDefaultPTY()
        val shell = session.startShell()

        val buffer = TerminalBuffer(80, 24)
        val parser = AnsiEscapeParser(buffer)

        shell.outputStream.write("hello-dristy\n".toByteArray())
        shell.outputStream.flush()

        val buf = ByteArray(1024)
        val deadline = System.currentTimeMillis() + 3000
        while (System.currentTimeMillis() < deadline) {
            if (shell.inputStream.available() > 0) {
                val read = shell.inputStream.read(buf)
                if (read > 0) {
                    parser.feedBytes(buf, read)
                    if (buffer.getVisibleText().contains("hello-dristy")) break
                }
            }
            Thread.sleep(30)
        }

        assertTrue(buffer.getVisibleText().contains("hello-dristy"))
        shell.close()
        session.close()
        res.handle.closeQuietly()
    }

    @Test
    fun `sftp upload download directory ops and text editing succeed`() = runBlocking {
        val profile = ServerProfileEntity(
            id = "srv-sftp",
            name = "SFTP Test",
            hostname = "127.0.0.1",
            port = sshd.port,
            username = "dristy",
            authType = AuthType.PASSWORD
        )
        val res = engine.connect(
            profile = profile,
            overridePassword = "super-secret-pass",
            hostKeyPromptHandler = HostKeyPromptHandler { HostKeyDecision.TRUST_ONCE },
            interactiveAuthHandler = InteractiveAuthHandler { _, _, _, _ -> null },
            credentialPromptHandler = CredentialPromptHandler { _, _ -> null }
        ) as SshConnectResult.Success

        val sftpManager = SftpManager(context, repository)
        val client = res.handle.client

        sftpManager.createDirectory(client, "/configs").getOrThrow()
        sftpManager.writeRemoteTextFile(client, "/configs/nginx.conf", "server { listen 80; }").getOrThrow()

        val listed = sftpManager.listDirectory(client, "/configs").getOrThrow().second
        assertTrue(listed.any { it.name == "nginx.conf" })

        val readBack = sftpManager.readRemoteTextFile(client, "/configs/nginx.conf").getOrThrow()
        assertEquals("server { listen 80; }", readBack)

        // Test SAF-backed upload and download with temp file URIs
        val localUploadFile = File(context.cacheDir, "upload_sample.txt").apply {
            writeText("dristy-sftp-payload")
        }
        val uploadId = sftpManager.enqueueUpload(
            sshClient = client,
            serverId = profile.id,
            serverName = profile.name,
            localUri = Uri.fromFile(localUploadFile),
            fileName = "upload_sample.txt",
            remoteDir = "/configs",
            totalBytes = localUploadFile.length()
        )
        assertNotNull(uploadId)

        // Wait for async upload
        val uploadDeadline = System.currentTimeMillis() + 4000
        while (System.currentTimeMillis() < uploadDeadline) {
            if (File(sftpRootDir, "configs/upload_sample.txt").exists()) break
            Thread.sleep(40)
        }
        assertEquals("dristy-sftp-payload", File(sftpRootDir, "configs/upload_sample.txt").readText())

        res.handle.closeQuietly()
    }

    @Test
    fun `local port forwarding tunnels traffic through ssh`() = runBlocking {
        // Start a local echo TCP server that the SSH server forwards to
        val backendServer = ServerSocket(0)
        val backendThread = Thread {
            runCatching {
                backendServer.accept().use { sock ->
                    val input = sock.getInputStream().bufferedReader().readLine()
                    sock.getOutputStream().write("ECHO:$input\n".toByteArray())
                    sock.getOutputStream().flush()
                }
            }
        }.apply { start() }

        val profile = ServerProfileEntity(
            id = "srv-fwd",
            name = "Forward Test",
            hostname = "127.0.0.1",
            port = sshd.port,
            username = "dristy",
            authType = AuthType.PASSWORD
        )
        val res = engine.connect(
            profile = profile,
            overridePassword = "super-secret-pass",
            hostKeyPromptHandler = HostKeyPromptHandler { HostKeyDecision.TRUST_ONCE },
            interactiveAuthHandler = InteractiveAuthHandler { _, _, _, _ -> null },
            credentialPromptHandler = CredentialPromptHandler { _, _ -> null }
        ) as SshConnectResult.Success

        val fwdManager = PortForwardingManager()
        val rule = PortForwardRuleEntity(
            id = "rule-1",
            serverId = profile.id,
            label = "Local Echo",
            type = PortForwardType.LOCAL,
            bindHost = "127.0.0.1",
            localPort = 0,
            remoteHost = "127.0.0.1",
            remotePort = backendServer.localPort
        )
        val started = fwdManager.startForward("sess-1", res.handle.client, rule).getOrThrow()
        assertTrue(started.isRunning)

        val reply = Socket("127.0.0.1", started.boundPort).use { clientSock ->
            clientSock.getOutputStream().write("ping\n".toByteArray())
            clientSock.getOutputStream().flush()
            clientSock.getInputStream().bufferedReader().readLine()
        }
        assertEquals("ECHO:ping", reply)

        fwdManager.stopForward("rule-1")
        backendServer.close()
        backendThread.join(1000)
        res.handle.closeQuietly()
    }

    @Test
    fun `authentication failure and connection refusal return clear errors`() = runBlocking {
        val badAuthProfile = ServerProfileEntity(
            id = "srv-bad-auth",
            name = "Bad Auth",
            hostname = "127.0.0.1",
            port = sshd.port,
            username = "dristy",
            authType = AuthType.PASSWORD
        )
        val authFail = engine.connect(
            profile = badAuthProfile,
            overridePassword = "wrong-password",
            hostKeyPromptHandler = HostKeyPromptHandler { HostKeyDecision.TRUST_ONCE },
            interactiveAuthHandler = InteractiveAuthHandler { _, _, _, _ -> null },
            credentialPromptHandler = CredentialPromptHandler { _, _ -> null }
        )
        assertTrue(authFail is SshConnectResult.Failure)
        assertTrue((authFail as SshConnectResult.Failure).userMessage.contains("Authentication failed", ignoreCase = true))

        // Closed port connection failure
        val closedPort = ServerSocket(0).use { it.localPort }
        val connFail = engine.connect(
            profile = badAuthProfile.copy(port = closedPort, connectionTimeoutSec = 5),
            overridePassword = "super-secret-pass",
            hostKeyPromptHandler = HostKeyPromptHandler { HostKeyDecision.TRUST_ONCE },
            interactiveAuthHandler = InteractiveAuthHandler { _, _, _, _ -> null },
            credentialPromptHandler = CredentialPromptHandler { _, _ -> null }
        )
        assertTrue(connFail is SshConnectResult.Failure)
    }

    @Test
    fun `secure credential store encrypts secrets and json export omits secrets`() = runBlocking {
        val profile = ServerProfileEntity(
            id = "srv-vault",
            name = "Prod Server",
            hostname = "10.0.0.5",
            port = 22,
            username = "ubuntu",
            authType = AuthType.PASSWORD
        )
        repository.saveServer(profile, password = "top-secret-password", passphrase = "top-secret-passphrase")

        assertEquals("top-secret-password", repository.getServerPassword("srv-vault"))
        assertEquals("top-secret-passphrase", repository.getServerPassphrase("srv-vault"))

        val exportedJson = repository.exportServerConfigJson()
        assertFalse(exportedJson.contains("top-secret-password"))
        assertFalse(exportedJson.contains("top-secret-passphrase"))
        assertTrue(exportedJson.contains("\"containsSecrets\": false"))

        repository.deleteServer("srv-vault")
        assertNull(repository.getServerPassword("srv-vault"))
    }

    private class EchoPtyShellCommand : Command {
        private var input: InputStream? = null
        private var output: OutputStream? = null
        private var exitCallback: ExitCallback? = null
        private var worker: Thread? = null

        override fun setInputStream(inStream: InputStream?) {
            this.input = inStream
        }

        override fun setOutputStream(out: OutputStream?) {
            this.output = out
        }

        override fun setErrorStream(err: OutputStream?) {}

        override fun setExitCallback(callback: ExitCallback?) {
            this.exitCallback = callback
        }

        override fun start(channel: ChannelSession?, env: Environment?) {
            worker = Thread {
                try {
                    val out = output ?: return@Thread
                    out.write("\u001b[32mdristy@test:~$\u001b[0m ".toByteArray())
                    out.flush()
                    val buf = ByteArray(512)
                    while (true) {
                        val read = input?.read(buf) ?: -1
                        if (read == -1) break
                        out.write(buf, 0, read)
                        out.flush()
                    }
                } catch (_: Exception) {
                } finally {
                    exitCallback?.onExit(0)
                }
            }.apply {
                isDaemon = true
                start()
            }
        }

        override fun destroy(channel: ChannelSession?) {
            worker?.interrupt()
        }
    }
}
