package de.volab.app.ui.common

import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/**
 * Biometric unlock for the parent area. Only BIOMETRIC_STRONG and no device-credential fallback:
 * a child who knows the phone's screen lock must not get into the parent area that way.
 *
 * Bound to a Keystore key that Android invalidates when a fingerprint (or face) is added (audit M3). Otherwise a
 * child who knows the screen lock could add their own finger in the system settings and open the parent area. After
 * such a change the prompt is not shown; [prompt] calls its `onInvalidated` and biometric unlock must be turned on
 * again with the PIN.
 */
object Biometrics {
    private const val KEY = "volab_parent_biometric"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    fun isAvailable(context: Context): Boolean =
        BiometricManager.from(context).canAuthenticate(BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS

    /** Turning biometric unlock on: a fresh key for the fingerprints enrolled now, then one prompt with it. */
    fun enroll(context: Context, title: String, negative: String, onSuccess: () -> Unit) {
        val cipher = runCatching {
            deleteKey()
            createKey()
            cipherFor(loadKey() ?: return)
        }.getOrNull() ?: return
        authenticate(context, title, negative, cipher, onSuccess)
    }

    /**
     * Unlocking: [onInvalidated] instead of a prompt when the enrolled biometrics changed since [enroll] (or the key
     * is gone); the key is deleted then.
     */
    fun prompt(context: Context, title: String, negative: String, onInvalidated: () -> Unit, onSuccess: () -> Unit) {
        val key = loadKey()
        val cipher = try {
            key?.let(::cipherFor)
        } catch (e: KeyPermanentlyInvalidatedException) {
            null
        } catch (e: java.security.GeneralSecurityException) {
            null
        }
        if (cipher == null) {
            deleteKey()
            onInvalidated()
            return
        }
        authenticate(context, title, negative, cipher, onSuccess)
    }

    /** With the PIN removed or all data wiped. */
    fun deleteKey() {
        runCatching { keyStore().deleteEntry(KEY) }
    }

    private fun authenticate(context: Context, title: String, negative: String, cipher: Cipher, onSuccess: () -> Unit) {
        val activity = context.findActivity() ?: return
        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    // The key only works after a real biometric check: using it proves the prompt was not faked.
                    val ok = runCatching { result.cryptoObject?.cipher?.doFinal(byteArrayOf(1)) }.getOrNull() != null
                    if (ok) onSuccess()
                }
            },
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setNegativeButtonText(negative)
            .setAllowedAuthenticators(BIOMETRIC_STRONG)
            .setConfirmationRequired(false)
            .build()
        prompt.authenticate(info, BiometricPrompt.CryptoObject(cipher))
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun loadKey(): SecretKey? = runCatching { keyStore().getKey(KEY, null) as? SecretKey }.getOrNull()

    private fun cipherFor(key: SecretKey): Cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key) }

    private fun createKey() {
        val spec = KeyGenParameterSpec.Builder(KEY, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)
            .apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
                }
            }
            .build()
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply { init(spec) }.generateKey()
    }

    private tailrec fun Context.findActivity(): FragmentActivity? = when (this) {
        is FragmentActivity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
}
