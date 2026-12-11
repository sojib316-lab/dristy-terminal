package com.example.ssh

import com.example.data.local.PortForwardRuleEntity
import com.example.data.local.PortForwardType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import net.schmizz.sshj.SSHClient
import net.schmizz.sshj.connection.channel.forwarded.RemotePortForwarder
import net.schmizz.sshj.connection.channel.forwarded.SocketForwardingConnectListener
import net.schmizz.sshj.connection.channel.direct.Parameters
import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap

data class ActivePortForward(
    val rule: PortForwardRuleEntity,
    val sessionId: String,
    val boundPort: Int,
    val isRunning: Boolean,
    val error: String? = null
)

class PortForwardingManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeHandles = ConcurrentHashMap<String, TunnelHandle>()

    private val _activeForwards = MutableStateFlow<List<ActivePortForward>>(emptyList())
    val activeForwards: StateFlow<List<ActivePortForward>> = _activeForwards.asStateFlow()

    private interface TunnelHandle {
        fun stop()
    }

    fun startForward(
        sessionId: String,
        sshClient: SSHClient,
        rule: PortForwardRuleEntity
    ): Result<ActivePortForward> {
        stopForward(rule.id)
        return runCatching {
            when (rule.type) {
                PortForwardType.LOCAL -> startLocalForward(sessionId, sshClient, rule)
                PortForwardType.REMOTE -> startRemoteForward(sessionId, sshClient, rule)
                PortForwardType.DYNAMIC_SOCKS -> startDynamicSocks5(sessionId, sshClient, rule)
            }
        }.onFailure { err ->
            updateState(
                ActivePortForward(
                    rule = rule,
                    sessionId = sessionId,
                    boundPort = rule.localPort,
                    isRunning = false,
                    error = err.message ?: "Failed to start tunnel"
                )
            )
        }
    }

    private fun startLocalForward(
        sessionId: String,
        sshClient: SSHClient,
        rule: PortForwardRuleEntity
    ): ActivePortForward {
        val serverSocket = ServerSocket()
        serverSocket.reuseAddress = true
        serverSocket.bind(InetSocketAddress(rule.bindHost, rule.localPort))
        val boundPort = serverSocket.localPort
        val params = Parameters(rule.bindHost, boundPort, rule.remoteHost, rule.remotePort)
        val forwarder = sshClient.newLocalPortForwarder(params, serverSocket)
        val job = scope.launch {
            try {
                forwarder.listen()
            } catch (_: IOException) {
                // Socket closed on stop
            }
        }
        activeHandles[rule.id] = object : TunnelHandle {
            override fun stop() {
                runCatching { forwarder.close() }
                runCatching { serverSocket.close() }
                job.cancel()
            }
        }
        val state = ActivePortForward(rule = rule, sessionId = sessionId, boundPort = boundPort, isRunning = true)
        updateState(state)
        return state
    }

    private fun startRemoteForward(
        sessionId: String,
        sshClient: SSHClient,
        rule: PortForwardRuleEntity
    ): ActivePortForward {
        val remoteForwarder = sshClient.remotePortForwarder
        val bound = remoteForwarder.bind(
            RemotePortForwarder.Forward(rule.bindHost, rule.remotePort),
            SocketForwardingConnectListener(InetSocketAddress(rule.remoteHost, rule.localPort))
        )
        activeHandles[rule.id] = object : TunnelHandle {
            override fun stop() {
                runCatching { remoteForwarder.cancel(bound) }
            }
        }
        val state = ActivePortForward(
            rule = rule,
            sessionId = sessionId,
            boundPort = bound.port,
            isRunning = true
        )
        updateState(state)
        return state
    }

    private fun startDynamicSocks5(
        sessionId: String,
        sshClient: SSHClient,
        rule: PortForwardRuleEntity
    ): ActivePortForward {
        val serverSocket = ServerSocket()
        serverSocket.reuseAddress = true
        serverSocket.bind(InetSocketAddress(rule.bindHost, rule.localPort))
        val boundPort = serverSocket.localPort
        val job = scope.launch {
            try {
                while (isActive && !serverSocket.isClosed) {
                    val clientSocket = serverSocket.accept()
                    launch { handleSocks5Client(clientSocket, sshClient) }
                }
            } catch (_: IOException) {
                // Closed normally
            }
        }
        activeHandles[rule.id] = object : TunnelHandle {
            override fun stop() {
                runCatching { serverSocket.close() }
                job.cancel()
            }
        }
        val state = ActivePortForward(rule = rule, sessionId = sessionId, boundPort = boundPort, isRunning = true)
        updateState(state)
        return state
    }

    private fun handleSocks5Client(clientSocket: Socket, sshClient: SSHClient) {
        try {
            clientSocket.use { sock ->
                val input = DataInputStream(sock.getInputStream())
                val output = sock.getOutputStream()

                // 1. Greeting: VER, NMETHODS, METHODS
                val ver = input.readUnsignedByte()
                if (ver != 0x05) return
                val nMethods = input.readUnsignedByte()
                val methods = ByteArray(nMethods)
                input.readFully(methods)
                if (!methods.contains(0x00.toByte())) {
                    output.write(byteArrayOf(0x05, 0xFF.toByte()))
                    output.flush()
                    return
                }
                output.write(byteArrayOf(0x05, 0x00))
                output.flush()

                // 2. Request: VER CMD RSV ATYP DST.ADDR DST.PORT
                val reqVer = input.readUnsignedByte()
                val cmd = input.readUnsignedByte()
                input.readUnsignedByte() // RSV
                val atyp = input.readUnsignedByte()
                if (reqVer != 0x05 || cmd != 0x01) {
                    output.write(byteArrayOf(0x05, 0x07, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
                    output.flush()
                    return
                }

                val destHost = when (atyp) {
                    0x01 -> {
                        val addr = ByteArray(4)
                        input.readFully(addr)
                        InetAddress.getByAddress(addr).hostAddress ?: return
                    }
                    0x03 -> {
                        val len = input.readUnsignedByte()
                        val domain = ByteArray(len)
                        input.readFully(domain)
                        String(domain, Charsets.UTF_8)
                    }
                    0x04 -> {
                        val addr = ByteArray(16)
                        input.readFully(addr)
                        InetAddress.getByAddress(addr).hostAddress ?: return
                    }
                    else -> return
                }
                val destPort = input.readUnsignedShort()

                val directChannel = sshClient.newDirectConnection(destHost, destPort)
                directChannel.use { channel ->
                    // Reply success
                    output.write(byteArrayOf(0x05, 0x00, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
                    output.flush()

                    val pipeOut = Thread {
                        pipeStream(sock.getInputStream(), channel.outputStream)
                    }
                    pipeOut.start()
                    pipeStream(channel.inputStream, output)
                    pipeOut.join(2000)
                }
            }
        } catch (_: Exception) {
            // Connection closed
        }
    }

    private fun pipeStream(input: InputStream, output: OutputStream) {
        val buf = ByteArray(8192)
        try {
            while (true) {
                val read = input.read(buf)
                if (read == -1) break
                output.write(buf, 0, read)
                output.flush()
            }
        } catch (_: IOException) {
        }
    }

    fun stopForward(ruleId: String) {
        activeHandles.remove(ruleId)?.stop()
        _activeForwards.value = _activeForwards.value.filterNot { it.rule.id == ruleId }
    }

    fun stopAllForSession(sessionId: String) {
        val toStop = _activeForwards.value.filter { it.sessionId == sessionId }.map { it.rule.id }
        toStop.forEach { stopForward(it) }
    }

    private fun updateState(updated: ActivePortForward) {
        val current = _activeForwards.value.filterNot { it.rule.id == updated.rule.id }
        _activeForwards.value = current + updated
    }
}
