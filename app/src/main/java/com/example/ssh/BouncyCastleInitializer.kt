package com.example.ssh

import org.bouncycastle.jce.provider.BouncyCastleProvider
import java.security.Security

object BouncyCastleInitializer {
    @Volatile
    private var initialized = false

    fun ensureInitialized() {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            // Replace Android's stripped-down BC provider with full BouncyCastle
            // at the end of the provider list so Conscrypt TLS / AndroidKeyStore stay primary.
            val existing = Security.getProvider(BouncyCastleProvider.PROVIDER_NAME)
            if (existing == null || existing !is BouncyCastleProvider) {
                Security.removeProvider(BouncyCastleProvider.PROVIDER_NAME)
                Security.addProvider(BouncyCastleProvider())
            }
            initialized = true
        }
    }
}
