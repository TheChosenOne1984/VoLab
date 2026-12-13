package de.volab.app.data.secure

import android.content.Context
import androidx.core.content.edit
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Authenticated encryption for small secrets. Abstracted so tests can use a fake. */
interface SecretCipher {
    fun encrypt(plain: ByteArray, associatedData: ByteArray): ByteArray

    fun decrypt(cipher: ByteArray, associatedData: ByteArray): ByteArray

    /** Throws away the key material. Existing ciphertexts become unreadable. */
    fun destroyKey()
}

/**
 * Tink AES-256-GCM. The Tink keyset itself is encrypted with a master key that lives in the
 * Android Keystore (hardware-backed where available) and never leaves it.
 */
@Singleton
class TinkSecretCipher @Inject constructor(@ApplicationContext private val context: Context) : SecretCipher {
    private val lock = Any()
    private var aead: Aead? = null

    private fun aead(): Aead = synchronized(lock) {
        aead ?: run {
            AeadConfig.register()
            val handle = AndroidKeysetManager.Builder()
                .withSharedPref(context, KEYSET_NAME, PREF_FILE)
                .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
                .withMasterKeyUri(MASTER_KEY_URI)
                .build()
                .keysetHandle
            handle.getPrimitive(RegistryConfiguration.get(), Aead::class.java).also { aead = it }
        }
    }

    override fun encrypt(plain: ByteArray, associatedData: ByteArray): ByteArray = aead().encrypt(plain, associatedData)

    override fun decrypt(cipher: ByteArray, associatedData: ByteArray): ByteArray = aead().decrypt(cipher, associatedData)

    override fun destroyKey() {
        synchronized(lock) {
            aead = null
            context.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE).edit(commit = true) { clear() }
            runCatching {
                val ks = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
                ks.deleteEntry(MASTER_KEY_ALIAS)
            }
        }
    }

    private companion object {
        const val KEYSET_NAME = "volab_keyset"
        const val PREF_FILE = "volab_keyset_prefs"
        const val MASTER_KEY_ALIAS = "volab_master_key"
        const val MASTER_KEY_URI = "android-keystore://$MASTER_KEY_ALIAS"
    }
}
