package com.example.ssh

import com.example.data.local.AuthType
import com.example.data.local.DristyRepository
import com.example.data.local.ProxyType
import com.example.data.local.ServerProfileEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.schmizz.sshj.DefaultConfig
import net.schmizz.sshj.SSHClient
import net.schmizz.sshj.connection.channel.direct.LocalPortForwarder
import net.schmizz.sshj.connection.channel.direct.Parameters
import net.schmizz.sshj.userauth.UserAuthException
import net.schmizz.sshj.userauth.method.AuthKeyboardInteractive
import net.schmizz.sshj.userauth.method.ChallengeResponseProvider
import net.schmizz.sshj.userauth.password.Resource
import java.io.BufferedReader
import java.io.DataInputStream
import java.io.IOException
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.SocketFactory

fun interface InteractiveAuthHandler {
    suspend fun promptChallenge(
        title: String,
        instruction: String,
        prompt: String,
        echo: Boolean
    ): String?
}

fun interface CredentialPromptHandler {
    suspend fun promptMissingSecret(
        serverName: String,
        promptLabel: String
    ): String?
}

data class ConnectedSshHandle(
    val client: SSHClient,
    val jumpClient: SSHClient? = null,
    val jumpForwarder: LocalPortForwarder? = null,
    val jumpServerSocket: ServerSocket? = null,
    val authMethodUsed: String
) {
    fun closeQuietly() {
        runCatching { client.disconnect() }
        runCatching { client.close() }
        runCatching { jumpForwarder?.close() }
        runCatching { jumpServerSocket?.close() }
        runCatching { jumpClient?.disconnect() }
        runCatching { jumpClient?.close() }
    }
}

sealed class SshConnectResult {
    data class Success(val handle: ConnectedSshHandle) : SshConnectResult()
    data class Failure(val userMessage: String, val cause: Throwable? = null) : SshConnectResult()
}

class SshConnectionEngine(
    private val repository: DristyRepository,
    private val keyManager: SshKeyManager
) {
    init {
        BouncyCastleInitializer.ensureInitialized()
    }

    suspend fun connect(
        profile: ServerProfileEntity,
        overridePassword: String? = null,
        overridePassphrase: String? = null,
        hostKeyPromptHandler: HostKeyPromptHandler,
        interactiveAuthHandler: InteractiveAuthHandler,
        credentialPromptHandler: CredentialPromptHandler,
        onStageUpdate: (String) -> Unit = {}
    ): SshConnectResult = withContext(Dispatchers.IO) {
        var jumpHandle: ConnectedSshHandle? = null
        var jumpServerSocket: ServerSocket? = null
        var jumpForwarder: LocalPortForwarder? = null
        var targetClient: SSHClient? = null

        try {
            // 1. Optional Jump Host / Bastion Host connection
            var connectHost = profile.hostname.trim()
            var connectPort = profile.port

            val jumpId = profile.jumpHostId?.takeIf { it.isNotBlank() && it != profile.id }
            if (jumpId != null) {
                val jumpProfile = repository.getServerById(jumpId)
                    ?: return@withContext SshConnectResult.Failure("Selected Jump Host profile no longer exists.")

                onStageUpdate("Connecting to jump host ${jumpProfile.hostname}...")
                val jumpRes = connect(
                    profile = jumpProfile,
                    hostKeyPromptHandler = hostKeyPromptHandler,
                    interactiveAuthHandler = interactiveAuthHandler,
                    credentialPromptHandler = credentialPromptHandler,
                    onStageUpdate = onStageUpdate
                )
                when (jumpRes) {
                    is SshConnectResult.Failure -> {
                        return@withContext SshConnectResult.Failure(
                            "Jump host failed (${jumpProfile.name}): ${jumpRes.userMessage}",
                            jumpRes.cause
                        )
                    }
                    is SshConnectResult.Success -> {
                        jumpHandle = jumpRes.handle
                        jumpServerSocket = ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"))
                        val ephemeralPort = jumpServerSocket.localPort
                        val params = Parameters("127.0.0.1", ephemeralPort, profile.hostname.trim(), profile.port)
                        jumpForwarder = jumpHandle.client.newLocalPortForwarder(params, jumpServerSocket)
                        Thread({
                            runCatching { jumpForwarder.listen() }
                        }, "dristy-jump-fwd-$ephemeralPort").apply {
                            isDaemon = true
                            start()
                        }
                        connectHost = "127.0.0.1"
                        connectPort = ephemeralPort
                    }
                }
            }

            // 2. Configure SSHClient + Verifier + Proxy + KeepAlive
            onStageUpdate("Establishing SSH transport to ${profile.hostname}:${profile.port}...")
            val config = DefaultConfig()
            targetClient = SSHClient(config).apply {
                connectTimeout = profile.connectionTimeoutSec.coerceIn(5, 120) * 1000
                timeout = (profile.connectionTimeoutSec.coerceIn(5, 120) + 15) * 1000
                if (profile.keepAliveIntervalSec > 0) {
                    connection.keepAlive.keepAliveInterval = profile.keepAliveIntervalSec
                }
                if (profile.proxyType != ProxyType.NONE && jumpId == null && profile.proxyHost.isNotBlank()) {
                    socketFactory = ProxySocketFactory(
                        proxyType = profile.proxyType,
                        proxyHost = profile.proxyHost.trim(),
                        proxyPort = profile.proxyPort
                    )
                }
                addHostKeyVerifier(
                    DristyHostKeyVerifier(
                        repository = repository,
                        keyManager = keyManager,
                        promptHandler = hostKeyPromptHandler,
                        expectedHostOverride = profile.hostname.trim(),
                        expectedPortOverride = profile.port
                    )
                )
            }

            targetClient.connect(connectHost, connectPort)

            // 3. Authenticate
            onStageUpdate("Authenticating as ${profile.username}...")
            val authMethodUsed = authenticateClient(
                client = targetClient,
                profile = profile,
                overridePassword = overridePassword,
                overridePassphrase = overridePassphrase,
                interactiveAuthHandler = interactiveAuthHandler,
                credentialPromptHandler = credentialPromptHandler
            )

            SshConnectResult.Success(
                ConnectedSshHandle(
                    client = targetClient,
                    jumpClient = jumpHandle?.client,
                    jumpForwarder = jumpForwarder,
                    jumpServerSocket = jumpServerSocket,
                    authMethodUsed = authMethodUsed
                )
            )
        } catch (e: Throwable) {
            runCatching { targetClient?.disconnect() }
            runCatching { targetClient?.close() }
            runCatching { jumpForwarder?.close() }
            runCatching { jumpServerSocket?.close() }
            jumpHandle?.closeQuietly()

            SshConnectResult.Failure(classifyError(e, profile), e)
        }
    }

    suspend fun testConnection(
        profile: ServerProfileEntity,
        overridePassword: String? = null,
        overridePassphrase: String? = null,
        hostKeyPromptHandler: HostKeyPromptHandler,
        interactiveAuthHandler: InteractiveAuthHandler,
        credentialPromptHandler: CredentialPromptHandler
    ): Result<String> {
        val start = System.currentTimeMillis()
        return when (val result = connect(
            profile = profile,
            overridePassword = overridePassword,
            overridePassphrase = overridePassphrase,
            hostKeyPromptHandler = hostKeyPromptHandler,
            interactiveAuthHandler = interactiveAuthHandler,
            credentialPromptHandler = credentialPromptHandler
        )) {
            is SshConnectResult.Success -> {
                val elapsed = System.currentTimeMillis() - start
                val banner = result.handle.client.transport.serverVersion.orEmpty()
                result.handle.closeQuietly()
                Result.success("Connected in ${elapsed}ms via ${result.handle.authMethodUsed}. Server: $banner")
            }
            is SshConnectResult.Failure -> {
                Result.failure(Exception(result.userMessage, result.cause))
            }
        }
    }

    private suspend fun authenticateClient(
        client: SSHClient,
        profile: ServerProfileEntity,
        overridePassword: String?,
        overridePassphrase: String?,
        interactiveAuthHandler: InteractiveAuthHandler,
        credentialPromptHandler: CredentialPromptHandler
    ): String {
        val user = profile.username.trim()
        when (profile.authType) {
            AuthType.PASSWORD -> {
                val pwd = overridePassword
                    ?: repository.getServerPassword(profile.id)
                    ?: credentialPromptHandler.promptMissingSecret(profile.name, "SSH Password")
                    ?: throw UserAuthException("Authentication cancelled (no password provided).")
                client.authPassword(user, pwd)
                return "Password"
            }

            AuthType.PRIVATE_KEY -> {
                val keyId = profile.keyId
                    ?: throw IllegalStateException("No private key selected for ${profile.name}.")
                val rawKey = repository.getKeyMaterial(keyId)
                    ?: throw IllegalStateException("Private key material not found in secure vault.")
                var passphrase = overridePassphrase
                    ?: repository.getServerPassphrase(profile.id)
                    ?: repository.getKeyPassphrase(keyId)
                if (passphrase.isNullOrEmpty() && keyManager.isKeyPassphraseEncrypted(rawKey)) {
                    passphrase = credentialPromptHandler.promptMissingSecret(
                        profile.name,
                        "Private Key Passphrase"
                    ) ?: throw UserAuthException("Passphrase entry cancelled.")
                }
                val provider = keyManager.loadKeyProvider(client, rawKey, passphrase)
                client.authPublickey(user, provider)
                return "Public Key"
            }

            AuthType.KEYBOARD_INTERACTIVE -> {
                val provider = createKeyboardInteractiveProvider(profile.name, interactiveAuthHandler)
                client.auth(user, AuthKeyboardInteractive(provider))
                return "Keyboard-Interactive"
            }

            AuthType.PASSWORD_AND_KEY -> {
                val keyId = profile.keyId
                    ?: throw IllegalStateException("No private key selected for ${profile.name}.")
                val rawKey = repository.getKeyMaterial(keyId)
                    ?: throw IllegalStateException("Private key material not found in secure vault.")
                var passphrase = overridePassphrase
                    ?: repository.getServerPassphrase(profile.id)
                    ?: repository.getKeyPassphrase(keyId)
                if (passphrase.isNullOrEmpty() && keyManager.isKeyPassphraseEncrypted(rawKey)) {
                    passphrase = credentialPromptHandler.promptMissingSecret(
                        profile.name,
                        "Private Key Passphrase"
                    )
                }
                val keyProvider = keyManager.loadKeyProvider(client, rawKey, passphrase)
                val pwd = overridePassword
                    ?: repository.getServerPassword(profile.id)
                    ?: credentialPromptHandler.promptMissingSecret(profile.name, "SSH Password")
                    ?: ""
                client.authPublickey(user, keyProvider)
                if (!client.isAuthenticated && pwd.isNotEmpty()) {
                    client.authPassword(user, pwd)
                }
                return "Public Key + Password"
            }
        }
    }

    private fun createKeyboardInteractiveProvider(
        serverName: String,
        handler: InteractiveAuthHandler
    ): ChallengeResponseProvider {
        return object : ChallengeResponseProvider {
            private var currentTitle: String = "SSH Verification ($serverName)"
            private var currentInstruction: String = ""

            override fun getSubmethods(): MutableList<String> = mutableListOf()

            override fun init(resource: Resource<*>?, name: String?, instruction: String?) {
                if (!name.isNullOrBlank()) currentTitle = name
                currentInstruction = instruction.orEmpty()
            }

            override fun getResponse(prompt: String?, echo: Boolean): CharArray {
                val answer = kotlinx.coroutines.runBlocking {
                    handler.promptChallenge(
                        title = currentTitle,
                        instruction = currentInstruction,
                        prompt = prompt.orEmpty(),
                        echo = echo
                    )
                }
                return (answer ?: "").toCharArray()
            }

            override fun shouldRetry(): Boolean = false
        }
    }

    private fun classifyError(e: Throwable, profile: ServerProfileEntity): String {
        val msg = e.message.orEmpty()
        val lower = msg.lowercase()
        return when {
            e is UnknownHostException -> "Could not resolve hostname '${profile.hostname}'. Check DNS or network connection."
            "host key" in lower || "verifier" in lower -> "Host key verification failed or was rejected by user."
            e is UserAuthException || "exhausted available authentication" in lower ->
                "Authentication failed for user '${profile.username}'. Verify your credentials or authorized_keys."
            "passphrase" in lower || "decrypt" in lower || "bad pad" in lower ->
                "Could not unlock private key. Check your passphrase."
            "connection refused" in lower ->
                "Connection refused by ${profile.hostname}:${profile.port}. Verify SSH daemon is listening on port ${profile.port}."
            "timed out" in lower || "timeout" in lower ->
                "Connection to ${profile.hostname}:${profile.port} timed out after ${profile.connectionTimeoutSec}s. Check firewall / EC2 Security Group rules."
            "network is unreachable" in lower -> "Network is unreachable. Check your internet or VPN connection."
            msg.isNotBlank() -> msg
            else -> "SSH connection failed (${e::class.java.simpleName})."
        }
    }
}

private class ProxySocketFactory(
    private val proxyType: ProxyType,
    private val proxyHost: String,
    private val proxyPort: Int
) : SocketFactory() {

    override fun createSocket(): Socket = Socket()

    override fun createSocket(host: String, port: Int): Socket {
        return connectViaProxy(host, port, 15_000)
    }

    override fun createSocket(host: String, port: Int, localHost: InetAddress?, localPort: Int): Socket {
        return connectViaProxy(host, port, 15_000)
    }

    override fun createSocket(host: InetAddress, port: Int): Socket {
        return connectViaProxy(host.hostAddress ?: host.hostName, port, 15_000)
    }

    override fun createSocket(address: InetAddress, port: Int, localAddress: InetAddress?, localPort: Int): Socket {
        return connectViaProxy(address.hostAddress ?: address.hostName, port, 15_000)
    }

    private fun connectViaProxy(targetHost: String, targetPort: Int, timeoutMs: Int): Socket {
        val socket = Socket()
        socket.connect(InetSocketAddress(proxyHost, proxyPort), timeoutMs)
        socket.soTimeout = timeoutMs
        when (proxyType) {
            ProxyType.HTTP -> {
                val req = "CONNECT $targetHost:$targetPort HTTP/1.1\r\nHost: $targetHost:$targetPort\r\n\r\n"
                socket.getOutputStream().write(req.toByteArray(Charsets.US_ASCII))
                socket.getOutputStream().flush()
                val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.US_ASCII))
                val statusLine = reader.readLine() ?: throw IOException("Empty HTTP proxy response")
                if (!statusLine.contains(" 200 ")) {
                    socket.close()
                    throw IOException("HTTP proxy rejected CONNECT: $statusLine")
                }
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isEmpty()) break
                }
            }
            ProxyType.SOCKS5 -> {
                val input = DataInputStream(socket.getInputStream())
                val output = socket.getOutputStream()
                output.write(byteArrayOf(0x05, 0x01, 0x00))
                output.flush()
                val ver = input.readUnsignedByte()
                val method = input.readUnsignedByte()
                if (ver != 0x05 || method != 0x00) {
                    socket.close()
                    throw IOException("SOCKS5 proxy authentication negotiation failed")
                }
                val hostBytes = targetHost.toByteArray(Charsets.UTF_8)
                val packet = ByteArray(7 + hostBytes.size)
                packet[0] = 0x05
                packet[1] = 0x01 // CONNECT
                packet[2] = 0x00
                packet[3] = 0x03 // DOMAINNAME
                packet[4] = hostBytes.size.toByte()
                System.arraycopy(hostBytes, 0, packet, 5, hostBytes.size)
                packet[5 + hostBytes.size] = ((targetPort shr 8) and 0xFF).toByte()
                packet[6 + hostBytes.size] = (targetPort and 0xFF).toByte()
                output.write(packet)
                output.flush()
                val repVer = input.readUnsignedByte()
                val repCode = input.readUnsignedByte()
                input.readUnsignedByte() // RSV
                val atyp = input.readUnsignedByte()
                when (atyp) {
                    0x01 -> input.readFully(ByteArray(4))
                    0x03 -> input.readFully(ByteArray(input.readUnsignedByte()))
                    0x04 -> input.readFully(ByteArray(16))
                }
                input.readUnsignedShort()
                if (repVer != 0x05 || repCode != 0x00) {
                    socket.close()
                    throw IOException("SOCKS5 CONNECT failed with code $repCode")
                }
            }
            ProxyType.NONE -> Unit
        }
        socket.soTimeout = 0
        return socket
    }
}
