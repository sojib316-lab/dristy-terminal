package com.example.ssh

import net.i2p.crypto.eddsa.EdDSAEngine
import net.i2p.crypto.eddsa.KeyPairGenerator as Ed25519KeyPairGenerator
import net.schmizz.sshj.SSHClient
import net.schmizz.sshj.common.Buffer
import net.schmizz.sshj.common.KeyType
import net.schmizz.sshj.userauth.keyprovider.KeyFormat
import net.schmizz.sshj.userauth.keyprovider.KeyProvider
import net.schmizz.sshj.userauth.keyprovider.KeyProviderUtil
import net.schmizz.sshj.userauth.password.PasswordFinder
import net.schmizz.sshj.userauth.password.Resource
import org.bouncycastle.crypto.util.OpenSSHPrivateKeyUtil
import org.bouncycastle.crypto.util.PrivateKeyFactory
import org.bouncycastle.openssl.jcajce.JcaPEMWriter
import org.bouncycastle.openssl.jcajce.JcePEMEncryptorBuilder
import java.io.StringWriter
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PublicKey
import java.security.SecureRandom
import java.security.interfaces.ECPublicKey
import java.security.interfaces.RSAPublicKey
import java.util.Base64

data class InspectedSshKey(
    val keyType: String,
    val keyFormat: String,
    val bitLength: Int,
    val fingerprintSha256: String,
    val isPassphraseProtected: Boolean,
    val publicKeyOpenSsh: String
)

data class InspectedSshPublicKey(
    val keyType: String,
    val bitLength: Int,
    val fingerprintSha256: String,
    val comment: String?
)

sealed class KeyInspectionResult {
    data class Valid(val info: InspectedSshKey) : KeyInspectionResult()
    data object PassphraseRequired : KeyInspectionResult()
    data class PublicKeyOnly(val info: InspectedSshPublicKey) : KeyInspectionResult()
    data class Invalid(val reason: String) : KeyInspectionResult()
}

class SshKeyManager {

    init {
        BouncyCastleInitializer.ensureInitialized()
    }

    fun detectKeyFormatLabel(rawKey: String): String {
        val trimmed = rawKey.trim()
        return when {
            trimmed.contains("PuTTY-User-Key-File") -> "PPK"
            trimmed.contains("BEGIN OPENSSH PRIVATE KEY") -> "OPENSSH"
            trimmed.contains("BEGIN ENCRYPTED PRIVATE KEY") -> "PKCS8"
            trimmed.contains("BEGIN PRIVATE KEY") -> "PKCS8"
            trimmed.contains("BEGIN RSA PRIVATE KEY") -> "PEM"
            trimmed.contains("BEGIN EC PRIVATE KEY") -> "PEM"
            trimmed.contains("BEGIN DSA PRIVATE KEY") -> "PEM"
            looksLikePublicKey(trimmed) -> "PUBLIC_KEY"
            else -> "UNKNOWN"
        }
    }

    fun isKeyPassphraseEncrypted(rawKey: String): Boolean {
        val trimmed = rawKey.trim()
        if (trimmed.contains("BEGIN ENCRYPTED PRIVATE KEY") || trimmed.contains("Proc-Type: 4,ENCRYPTED")) {
            return true
        }
        if (trimmed.contains("PuTTY-User-Key-File") && !trimmed.contains("Encryption: none")) {
            return true
        }
        // Check if SSHJ can inspect without passphrase
        return when (inspectKey(trimmed, passphrase = null)) {
            is KeyInspectionResult.PassphraseRequired -> true
            else -> false
        }
    }

    fun inspectKey(rawKey: String, passphrase: String?): KeyInspectionResult {
        BouncyCastleInitializer.ensureInitialized()
        val trimmed = rawKey.trim()
        if (trimmed.isEmpty()) {
            return KeyInspectionResult.Invalid("Key content is empty.")
        }

        // Handle .pub / public-only keys gracefully before private-key parsing
        tryParseOpenSshPublicKey(trimmed)?.let { pubInfo ->
            return KeyInspectionResult.PublicKeyOnly(pubInfo)
        }
        if (trimmed.contains("BEGIN PUBLIC KEY") ||
            trimmed.contains("BEGIN RSA PUBLIC KEY") ||
            trimmed.contains("BEGIN SSH2 PUBLIC KEY")
        ) {
            return KeyInspectionResult.PublicKeyOnly(
                InspectedSshPublicKey(
                    keyType = "PUBLIC KEY",
                    bitLength = 0,
                    fingerprintSha256 = computeRawSha256Fingerprint(trimmed.toByteArray(Charsets.UTF_8)),
                    comment = null
                )
            )
        }

        val format = runCatching {
            KeyProviderUtil.detectKeyFileFormat(trimmed, false)
        }.getOrElse {
            return KeyInspectionResult.Invalid("Unrecognized SSH private key format.")
        }
        if (format == KeyFormat.Unknown) {
            return KeyInspectionResult.Invalid(
                "Unsupported or invalid SSH key file. Expected .pem (PEM/PKCS#8), OpenSSH private key, or .ppk."
            )
        }

        val client = SSHClient()
        return try {
            val passwordFinder = passphrase?.takeIf { it.isNotEmpty() }?.let { createPasswordFinder(it) }
            val provider = client.loadKeys(trimmed, null, passwordFinder)
            val pubKey = provider.public
            val algo = when (pubKey) {
                is RSAPublicKey -> "RSA"
                is ECPublicKey -> "ECDSA"
                else -> if (KeyType.fromKey(pubKey) == KeyType.ED25519) "ED25519" else pubKey.algorithm
            }
            val bits = when (pubKey) {
                is RSAPublicKey -> pubKey.modulus.bitLength()
                is ECPublicKey -> pubKey.params.curve.field.fieldSize
                else -> if (algo == "ED25519") 256 else 0
            }
            val fingerprint = computeSha256Fingerprint(pubKey)
            val openSshPub = formatPublicKeyOpenSsh(pubKey, "dristy-key")
            KeyInspectionResult.Valid(
                InspectedSshKey(
                    keyType = algo,
                    keyFormat = detectKeyFormatLabel(trimmed),
                    bitLength = bits,
                    fingerprintSha256 = fingerprint,
                    isPassphraseProtected = !passphrase.isNullOrEmpty() || hasEncryptedHeader(trimmed),
                    publicKeyOpenSsh = openSshPub
                )
            )
        } catch (e: Exception) {
            val msg = e.message.orEmpty().lowercase()
            if ("passphrase" in msg || "password" in msg || "encrypted" in msg || "cipher" in msg || "mac" in msg || "decrypt" in msg || "bad pad" in msg) {
                if (passphrase.isNullOrEmpty()) {
                    KeyInspectionResult.PassphraseRequired
                } else {
                    KeyInspectionResult.Invalid("Incorrect passphrase for private key.")
                }
            } else {
                KeyInspectionResult.Invalid(e.message ?: "Failed to parse private key.")
            }
        } finally {
            runCatching { client.close() }
        }
    }

    private fun looksLikePublicKey(trimmed: String): Boolean {
        val prefixes = listOf(
            "ssh-ed25519 ", "ssh-rsa ", "ssh-dss ",
            "ecdsa-sha2-nistp256 ", "ecdsa-sha2-nistp384 ", "ecdsa-sha2-nistp521 ",
            "sk-ssh-ed25519@", "sk-ecdsa-sha2-nistp256@"
        )
        return prefixes.any { trimmed.startsWith(it) } ||
            trimmed.contains("BEGIN PUBLIC KEY") ||
            trimmed.contains("BEGIN RSA PUBLIC KEY") ||
            trimmed.contains("BEGIN SSH2 PUBLIC KEY")
    }

    private fun tryParseOpenSshPublicKey(trimmed: String): InspectedSshPublicKey? {
        val firstLine = trimmed.lineSequence().firstOrNull { it.isNotBlank() }?.trim() ?: return null
        val parts = firstLine.split(Regex("\\s+"), limit = 3)
        if (parts.size < 2) return null
        val prefix = parts[0]
        val supportedPrefixes = setOf(
            "ssh-ed25519", "ssh-rsa", "ssh-dss",
            "ecdsa-sha2-nistp256", "ecdsa-sha2-nistp384", "ecdsa-sha2-nistp521"
        )
        if (prefix !in supportedPrefixes) return null

        val blob = runCatching { Base64.getDecoder().decode(parts[1]) }.getOrNull() ?: return null
        if (blob.isEmpty()) return null

        val pubKey = runCatching {
            Buffer.PlainBuffer(blob).readPublicKey()
        }.getOrNull()

        val algo = when {
            pubKey is RSAPublicKey -> "RSA"
            pubKey is ECPublicKey -> "ECDSA"
            prefix == "ssh-ed25519" -> "ED25519"
            prefix == "ssh-rsa" -> "RSA"
            prefix.startsWith("ecdsa-sha2") -> "ECDSA"
            else -> prefix.uppercase()
        }
        val bits = when (pubKey) {
            is RSAPublicKey -> pubKey.modulus.bitLength()
            is ECPublicKey -> pubKey.params.curve.field.fieldSize
            else -> when (prefix) {
                "ssh-ed25519" -> 256
                "ecdsa-sha2-nistp256" -> 256
                "ecdsa-sha2-nistp384" -> 384
                "ecdsa-sha2-nistp521" -> 521
                else -> 0
            }
        }
        val fp = if (pubKey != null) computeSha256Fingerprint(pubKey) else computeRawSha256Fingerprint(blob)
        val comment = parts.getOrNull(2)?.trim()?.takeIf { it.isNotEmpty() }
        return InspectedSshPublicKey(
            keyType = algo,
            bitLength = bits,
            fingerprintSha256 = fp,
            comment = comment
        )
    }

    private fun computeRawSha256Fingerprint(blob: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(blob)
        val b64 = Base64.getEncoder().withoutPadding().encodeToString(digest)
        return "SHA256:$b64"
    }

    private fun hasEncryptedHeader(rawKey: String): Boolean {
        return rawKey.contains("ENCRYPTED") ||
            (rawKey.contains("PuTTY-User-Key-File") && !rawKey.contains("Encryption: none"))
    }

    fun loadKeyProvider(
        sshClient: SSHClient,
        rawKey: String,
        passphrase: String?,
        certificateContent: String? = null
    ): KeyProvider {
        BouncyCastleInitializer.ensureInitialized()
        val passwordFinder = passphrase?.takeIf { it.isNotEmpty() }?.let { createPasswordFinder(it) }
        return sshClient.loadKeys(rawKey.trim(), certificateContent?.trim()?.takeIf { it.isNotEmpty() }, passwordFinder)
    }

    fun generateKeyPair(
        algorithm: String, // "ED25519" or "RSA_2048" or "RSA_4096"
        passphrase: String? = null,
        comment: String = "dristy-terminal"
    ): GeneratedKeyResult {
        BouncyCastleInitializer.ensureInitialized()
        return when (algorithm) {
            "ED25519" -> {
                val kpg = Ed25519KeyPairGenerator()
                kpg.initialize(256, SecureRandom())
                val kp = kpg.generateKeyPair()
                val encodedPriv = OpenSSHPrivateKeyUtil.encodePrivateKey(
                    PrivateKeyFactory.createKey(kp.private.encoded)
                )
                val b64 = Base64.getMimeEncoder(70, "\n".toByteArray()).encodeToString(encodedPriv)
                val openSshPrivate = "-----BEGIN OPENSSH PRIVATE KEY-----\n$b64\n-----END OPENSSH PRIVATE KEY-----\n"
                val fp = computeSha256Fingerprint(kp.public)
                val pubStr = formatPublicKeyOpenSsh(kp.public, comment)
                GeneratedKeyResult(
                    privateKeyContent = openSshPrivate,
                    publicKeyOpenSsh = pubStr,
                    keyType = "ED25519",
                    keyFormat = "OPENSSH",
                    bitLength = 256,
                    fingerprintSha256 = fp
                )
            }
            else -> {
                val bits = if (algorithm == "RSA_4096") 4096 else 2048
                val kpg = KeyPairGenerator.getInstance("RSA")
                kpg.initialize(bits, SecureRandom())
                val kp = kpg.generateKeyPair()
                val sw = StringWriter()
                JcaPEMWriter(sw).use { writer ->
                    if (!passphrase.isNullOrEmpty()) {
                        val encryptor = JcePEMEncryptorBuilder("AES-256-CBC")
                            .setProvider("BC")
                            .build(passphrase.toCharArray())
                        writer.writeObject(kp.private, encryptor)
                    } else {
                        writer.writeObject(kp.private)
                    }
                }
                val fp = computeSha256Fingerprint(kp.public)
                val pubStr = formatPublicKeyOpenSsh(kp.public, comment)
                GeneratedKeyResult(
                    privateKeyContent = sw.toString(),
                    publicKeyOpenSsh = pubStr,
                    keyType = "RSA",
                    keyFormat = "PEM",
                    bitLength = bits,
                    fingerprintSha256 = fp
                )
            }
        }
    }

    fun computeSha256Fingerprint(publicKey: PublicKey): String {
        val blob = Buffer.PlainBuffer().putPublicKey(publicKey).compactData
        val digest = MessageDigest.getInstance("SHA-256").digest(blob)
        val b64 = Base64.getEncoder().withoutPadding().encodeToString(digest)
        return "SHA256:$b64"
    }

    fun encodePublicKeyBase64(publicKey: PublicKey): String {
        val blob = Buffer.PlainBuffer().putPublicKey(publicKey).compactData
        return Base64.getEncoder().encodeToString(blob)
    }

    fun formatPublicKeyOpenSsh(publicKey: PublicKey, comment: String = ""): String {
        val keyType = KeyType.fromKey(publicKey).toString()
        val b64 = encodePublicKeyBase64(publicKey)
        return if (comment.isNotBlank()) "$keyType $b64 $comment" else "$keyType $b64"
    }

    private fun createPasswordFinder(passphrase: String): PasswordFinder {
        return object : PasswordFinder {
            override fun reqPassword(resource: Resource<*>?): CharArray = passphrase.toCharArray()
            override fun shouldRetry(resource: Resource<*>?): Boolean = false
        }
    }
}

data class GeneratedKeyResult(
    val privateKeyContent: String,
    val publicKeyOpenSsh: String,
    val keyType: String,
    val keyFormat: String,
    val bitLength: Int,
    val fingerprintSha256: String
)
