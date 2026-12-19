package io.clipvault.app.security

import android.content.Context
import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Manages temporary unlock sessions for sensitive/locked lists (e.g., 密码, 卡号, 地址).
 * Uses AndroidX BiometricPrompt supporting BIOMETRIC_STRONG or DEVICE_CREDENTIAL (PIN/Pattern/Password).
 */
class VaultLockManager {

    private val _isUnlocked = MutableStateFlow(false)
    val isUnlocked: StateFlow<Boolean> = _isUnlocked.asStateFlow()

    @Volatile
    private var unlockedUntilEpochMs: Long = 0L

    fun checkSessionValid(): Boolean {
        if (!_isUnlocked.value) return false
        val now = System.currentTimeMillis()
        if (unlockedUntilEpochMs != Long.MAX_VALUE && now > unlockedUntilEpochMs) {
            lockNow()
            return false
        }
        return true
    }

    fun unlockForSeconds(seconds: Int) {
        unlockedUntilEpochMs = if (seconds <= 0) {
            System.currentTimeMillis() + 5_000L
        } else {
            System.currentTimeMillis() + seconds * 1000L
        }
        _isUnlocked.value = true
    }

    fun lockNow() {
        unlockedUntilEpochMs = 0L
        _isUnlocked.value = false
    }

    fun canAuthenticate(context: Context): Boolean {
        val bm = BiometricManager.from(context)
        val authenticators = allowedAuthenticators()
        return bm.canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS
    }

    fun authenticate(
        activity: FragmentActivity,
        title: String = "解锁私密清单",
        subtitle: String = "验证指纹、人脸或锁屏密码以查看敏感条目",
        unlockDurationSeconds: Int = 60,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val authenticators = allowedAuthenticators()
        val bm = BiometricManager.from(activity)
        val status = bm.canAuthenticate(authenticators)
        if (status != BiometricManager.BIOMETRIC_SUCCESS) {
            // If device has no screen lock configured at all, gracefully allow access with notice
            if (status == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED) {
                unlockForSeconds(unlockDurationSeconds)
                onSuccess()
            } else {
                onError("当前设备不支持生物识别或锁屏验证（状态码 $status）")
            }
            return
        }

        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    unlockForSeconds(unlockDurationSeconds)
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                        errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON
                    ) {
                        onError(errString.toString())
                    }
                }
            }
        )

        val promptBuilder = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setAllowedAuthenticators(authenticators)

        prompt.authenticate(promptBuilder.build())
    }

    private fun allowedAuthenticators(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.BIOMETRIC_WEAK or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
        } else {
            @Suppress("DEPRECATION")
            BiometricManager.Authenticators.BIOMETRIC_WEAK or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
        }
    }
}
