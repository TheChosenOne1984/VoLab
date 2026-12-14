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
 * Stores the API keys (one per AI service, see [de.volab.app.data.settings.AiKeyStore]) and the PIN hash,
 * encrypted with [SecretCipher]. Values are never logged and never exported.
 */
@Singleton
class SecretStore internal constructor(private val prefs: SharedPreferences, private val cipher: SecretCipher) {
    @Inject constructor(@ApplicationContext context: Context, cipher: SecretCipher) :
        this(context.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE), cipher)

    private val _apiKeySlots = MutableStateFlow(storedSlots())

    /** Names of the stored API key slots (no values). */
    val apiKeySlots: StateFlow<Set<String>> = _apiKeySlots.asStateFlow()

    private val _hasPin = MutableStateFlow(prefs.contains(KEY_PIN))
    val hasPin: StateFlow<Boolean> = _hasPin.asStateFlow()

    suspend fun apiKey(slot: String): String? = read(checkSlot(slot))?.let { String(it, Charsets.UTF_8) }

    suspend fun setApiKey(slot: String, key: String?) {
        checkSlot(slot)
        if (key.isNullOrBlank()) remove(slot) else write(slot, key.trim().toByteArray(Charsets.UTF_8))
        _apiKeySlots.value = storedSlots()
    }

    private fun storedSlots() = prefs.all.keys.filter { it.startsWith(API_PREFIX) }.toSet()

    private fun checkSlot(slot: String) = slot.also { require(it.startsWith(API_PREFIX)) }

    suspend fun pinHash(): ByteArray? = read(KEY_PIN)

    suspend fun setPinHash(encoded: ByteArray) {
        write(KEY_PIN, encoded)
        _hasPin.value = true
    }

    /** Removes the PIN (Settings stay open without one). */
    suspend fun clearPin() {
        remove(KEY_PIN)
        _hasPin.value = false
    }

    /** Deletes all secrets and the encryption key. */
    suspend fun wipe() = withContext(Dispatchers.IO) {
        prefs.edit(commit = true) { clear() }
        cipher.destroyKey()
        _apiKeySlots.value = emptySet()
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

    companion object {
        private const val PREF_FILE = "volab_secrets"
        private const val KEY_PIN = "pin_hash"

        /** Every API key slot starts with this; the single key from before per-service keys is exactly this. */
        const val API_PREFIX = "api_key"
    }
}
