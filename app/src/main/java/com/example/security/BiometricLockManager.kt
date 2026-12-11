package com.example.security

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class BiometricCapability {
    AVAILABLE,
    NOT_ENROLLED,
    UNAVAILABLE
}

class BiometricLockManager(private val context: Context) {
    private val _isLocked = MutableStateFlow(false)
    val isLocked: StateFlow<Boolean> = _isLocked.asStateFlow()

    private var backgroundedAtMs: Long? = null
    @Volatile
    private var suppressNextLockForPicker: Boolean = false

    fun checkCapability(): BiometricCapability {
        val manager = BiometricManager.from(context)
        val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL
        return when (manager.canAuthenticate(authenticators)) {
            BiometricManager.BIOMETRIC_SUCCESS -> BiometricCapability.AVAILABLE
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> BiometricCapability.NOT_ENROLLED
            else -> BiometricCapability.UNAVAILABLE
        }
    }

    fun initializeLockState(biometricLockEnabled: Boolean) {
        if (biometricLockEnabled) {
            _isLocked.value = true
        }
    }

    fun suppressNextBackgroundLock() {
        suppressNextLockForPicker = true
    }

    fun clearBackgroundLockSuppression() {
        suppressNextLockForPicker = false
    }

    fun onBackgrounded() {
        if (!suppressNextLockForPicker) {
            backgroundedAtMs = System.currentTimeMillis()
        }
    }

    fun onForegrounded(biometricLockEnabled: Boolean, autoLockTimeoutSec: Int) {
        if (suppressNextLockForPicker) {
            suppressNextLockForPicker = false
            backgroundedAtMs = null
            return
        }
        if (!biometricLockEnabled) {
            _isLocked.value = false
            return
        }
        val bgAt = backgroundedAtMs ?: return
        backgroundedAtMs = null
        if (autoLockTimeoutSec < 0) return // Never auto-lock on background
        val elapsedSec = (System.currentTimeMillis() - bgAt) / 1000L
        if (elapsedSec >= autoLockTimeoutSec) {
            _isLocked.value = true
        }
    }

    fun lockNow() {
        _isLocked.value = true
    }

    fun unlockBypassedWhenUnavailable() {
        _isLocked.value = false
    }

    fun authenticate(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    _isLocked.value = false
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    onError(errString.toString())
                }

                override fun onAuthenticationFailed() {
                    onError("Authentication not recognized. Try again.")
                }
            }
        )
        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
            .build()
        prompt.authenticate(promptInfo)
    }
}
