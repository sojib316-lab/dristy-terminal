package com.example.ssh

import com.example.data.local.DristyRepository
import com.example.data.local.KnownHostEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import net.schmizz.sshj.common.KeyType
import net.schmizz.sshj.transport.verification.HostKeyVerifier
import java.security.PublicKey

data class HostKeyChallenge(
    val host: String,
    val port: Int,
    val keyType: String,
    val fingerprintSha256: String,
    val publicKeyBase64: String,
    val previousFingerprintSha256: String? = null
) {
    val isKeyChanged: Boolean get() = previousFingerprintSha256 != null
}

enum class HostKeyDecision {
    TRUST_AND_SAVE,
    TRUST_ONCE,
    REJECT
}

fun interface HostKeyPromptHandler {
    suspend fun promptHostKeyVerification(challenge: HostKeyChallenge): HostKeyDecision
}

/**
 * Zero-trust SSH host key verifier.
 * Never blindly accepts unknown or changed host keys.
 */
class DristyHostKeyVerifier(
    private val repository: DristyRepository,
    private val keyManager: SshKeyManager,
    private val promptHandler: HostKeyPromptHandler,
    private val expectedHostOverride: String? = null,
    private val expectedPortOverride: Int? = null
) : HostKeyVerifier {

    override fun verify(hostname: String, port: Int, key: PublicKey): Boolean {
        val targetHost = expectedHostOverride ?: hostname
        val targetPort = expectedPortOverride ?: port
        val fingerprint = keyManager.computeSha256Fingerprint(key)
        val pubBase64 = keyManager.encodePublicKeyBase64(key)
        val keyType = KeyType.fromKey(key).toString()

        return runBlocking(Dispatchers.IO) {
            val existing = repository.findKnownHost(targetHost, targetPort)
            if (existing != null && existing.trustedByUser && existing.publicKeyBase64 == pubBase64) {
                repository.saveKnownHost(
                    existing.copy(lastVerifiedAt = System.currentTimeMillis())
                )
                return@runBlocking true
            }

            val challenge = HostKeyChallenge(
                host = targetHost,
                port = targetPort,
                keyType = keyType,
                fingerprintSha256 = fingerprint,
                publicKeyBase64 = pubBase64,
                previousFingerprintSha256 = existing?.fingerprintSha256
            )

            when (promptHandler.promptHostKeyVerification(challenge)) {
                HostKeyDecision.TRUST_AND_SAVE -> {
                    val now = System.currentTimeMillis()
                    repository.saveKnownHost(
                        KnownHostEntity(
                            id = "$targetHost:$targetPort",
                            host = targetHost,
                            port = targetPort,
                            keyType = keyType,
                            fingerprintSha256 = fingerprint,
                            publicKeyBase64 = pubBase64,
                            firstSeenAt = existing?.firstSeenAt ?: now,
                            lastVerifiedAt = now,
                            trustedByUser = true
                        )
                    )
                    true
                }
                HostKeyDecision.TRUST_ONCE -> true
                HostKeyDecision.REJECT -> false
            }
        }
    }

    override fun findExistingAlgorithms(hostname: String, port: Int): List<String> {
        val targetHost = expectedHostOverride ?: hostname
        val targetPort = expectedPortOverride ?: port
        return runBlocking(Dispatchers.IO) {
            val existing = repository.findKnownHost(targetHost, targetPort)
            if (existing != null && existing.trustedByUser) listOf(existing.keyType) else emptyList()
        }
    }
}
