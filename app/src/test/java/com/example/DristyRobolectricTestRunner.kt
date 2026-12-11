package com.example

import org.junit.runners.model.FrameworkMethod
import org.robolectric.RobolectricTestRunner
import org.robolectric.internal.bytecode.InstrumentationConfiguration

/**
 * Custom Robolectric runner that keeps JCA / SSH / Apache SSHD classes in the parent
 * application classloader so ServiceLoader providers (like SftpFileSystemProvider) and
 * JCA Security Providers (BouncyCastle, EdDSA) are never split across sandbox classloaders.
 */
class DristyRobolectricTestRunner(testClass: Class<*>) : RobolectricTestRunner(testClass) {
    override fun createClassLoaderConfig(method: FrameworkMethod): InstrumentationConfiguration {
        return InstrumentationConfiguration.Builder(super.createClassLoaderConfig(method))
            .doNotAcquirePackage("org.apache.sshd")
            .doNotAcquirePackage("net.schmizz")
            .doNotAcquirePackage("org.bouncycastle")
            .doNotAcquirePackage("net.i2p.crypto")
            .build()
    }
}
