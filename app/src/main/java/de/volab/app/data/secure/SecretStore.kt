package de.volab.app.data.secure

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * Stores the API key and the PIN hash encrypted with [SecretCipher].
 * Values are never logged and never exported.
 */
@Singleton
class SecretStore internal constructor(private val prefs: SharedPreferences, private val cipher: SecretCipher) {
    @Inject constructor(@ApplicationContext context: Context, cipher: SecretCipher) :
        this(context.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE), cipher)

    private val _hasApiKey = MutableStateFlow(prefs.contains(KEY_API))
    val hasApiKey: StateFlow<Boolean> = _hasApiKey.asStateFlow()

    private val _hasPin = MutableStateFlow(prefs.contains(KEY_PIN))
    val hasPin: StateFlow<Boolean> = _hasPin.asStateFlow()

    suspend fun apiKey(): String? = read(KEY_API)?.let { String(it, Charsets.UTF_8) }

    suspend fun setApiKey(key: String?) {
        if (key.isNullOrBlank()) remove(KEY_API) else write(KEY_API, key.trim().toByteArray(Charsets.UTF_8))
        _hasApiKey.value = prefs.contains(KEY_API)
    }

    suspend fun pinHash(): ByteArray? = read(KEY_PIN)

    suspend fun setPinHash(encoded: ByteArray) {
        write(KEY_PIN, encoded)
        _hasPin.value = true
    }

    /** Deletes all secrets and the encryption key. */
    suspend fun wipe() = withContext(Dispatchers.IO) {
        prefs.edit(commit = true) { clear() }
        cipher.destroyKey()
        _hasApiKey.value = false
        _hasPin.value = false
    }

    private suspend fun read(name: String): ByteArray? = withContext(Dispatchers.IO) {
        val stored = prefs.getString(name, null) ?: return@withContext null
        runCatching { cipher.decrypt(Base64.getDecoder().decode(stored), name.toByteArray()) }.getOrNull()
    }

    private suspend fun write(name: String, value: ByteArray) = withContext(Dispatchers.IO) {
        val enc = cipher.encrypt(value, name.toByteArray())
        prefs.edit(commit = true) { putString(name, Base64.getEncoder().encodeToString(enc)) }
    }

    private suspend fun remove(name: String) = withContext(Dispatchers.IO) {
        prefs.edit(commit = true) { remove(name) }
    }

    private companion object {
        const val PREF_FILE = "volab_secrets"
        const val KEY_API = "api_key"
        const val KEY_PIN = "pin_hash"
    }
}
