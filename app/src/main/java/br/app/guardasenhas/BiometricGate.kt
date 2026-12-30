package br.app.guardasenhas

import android.app.Activity
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.crypto.Cipher
import kotlin.coroutines.resume

sealed interface GateResult {
    class Ok(val cipher: Cipher) : GateResult
    data object Cancelled : GateResult

    /** Texto do próprio Android, já no idioma do aparelho (ex.: tentativas demais). */
    class Failed(val message: String) : GateResult
}

/** Pede a digital e devolve a cifra liberada por ela. Chamar na thread principal. */
suspend fun askFingerprint(activity: Activity, cipher: Cipher, title: String): GateResult =
    suspendCancellableCoroutine { continuation ->
        val cancel = CancellationSignal()
        continuation.invokeOnCancellation { cancel.cancel() }
        fun finish(result: GateResult) {
            if (continuation.isActive) continuation.resume(result)
        }

        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                val released = result.cryptoObject?.cipher
                finish(if (released != null) GateResult.Ok(released) else GateResult.Cancelled)
            }

            override fun onAuthenticationError(code: Int, message: CharSequence) = finish(
                when (code) {
                    BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED,
                    BiometricPrompt.BIOMETRIC_ERROR_CANCELED -> GateResult.Cancelled
                    else -> GateResult.Failed(message.toString())
                },
            )
        }
        BiometricPrompt.Builder(activity)
            .setTitle(title)
            .setAllowedAuthenticators(BIOMETRIC_STRONG)
            .setConfirmationRequired(false)
            .setNegativeButton(activity.getString(R.string.cancel), activity.mainExecutor) { _, _ ->
                finish(GateResult.Cancelled)
            }
            .build()
            .authenticate(BiometricPrompt.CryptoObject(cipher), cancel, activity.mainExecutor, callback)
    }

enum class FingerprintSupport { READY, NONE_ENROLLED, UNAVAILABLE }

fun fingerprintSupport(activity: Activity): FingerprintSupport =
    when (activity.getSystemService(BiometricManager::class.java).canAuthenticate(BIOMETRIC_STRONG)) {
        BiometricManager.BIOMETRIC_SUCCESS -> FingerprintSupport.READY
        BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> FingerprintSupport.NONE_ENROLLED
        else -> FingerprintSupport.UNAVAILABLE
    }
