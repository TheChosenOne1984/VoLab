package de.volab.app.data.settings

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import de.volab.app.data.secure.SecretCipher
import de.volab.app.data.secure.SecretStore
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

/** One key and one set of settings per AI service; settings and key saved before that are adopted. */
@RunWith(AndroidJUnit4::class)
class AiKeyStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    /** Reversible stand-in for the Keystore cipher (encryption itself is not under test here). */
    private val cipher = object : SecretCipher {
        override fun encrypt(plain: ByteArray, associatedData: ByteArray) = plain.reversedArray()

        override fun decrypt(cipher: ByteArray, associatedData: ByteArray) = cipher.reversedArray()

        override fun destroyKey() = Unit
    }

    private lateinit var settings: SettingsRepository
    private lateinit var secrets: SecretStore
    private lateinit var keys: AiKeyStore
    private val store by lazy {
        PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + SupervisorJob())) {
            File(tmp.root, "settings.preferences_pb")
        }
    }

    @Before
    fun setUp() {
        val prefs = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("test_secrets", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        settings = SettingsRepository(store)
        secrets = SecretStore(prefs, cipher)
        keys = AiKeyStore(settings, secrets)
    }

    @Test
    fun `each service keeps its own key and switching needs no new key`() = runBlocking {
        keys.setKey(AiProfile.OPENROUTER, "sk-or-12345678")
        keys.setKey(AiProfile.EUROUTER, "eur_abc.12345678")

        assertThat(keys.state.first().withKey).containsExactly(AiProfile.OPENROUTER, AiProfile.EUROUTER)
        assertThat(keys.ready()).isTrue() // default service: OpenRouter

        settings.setAiProfile(AiProfile.EUROUTER)
        assertThat(settings.current().provider.service).isEqualTo(AiService.EUROUTER)
        assertThat(keys.key(AiProfile.EUROUTER)).isEqualTo("eur_abc.12345678")
        assertThat(keys.key(AiProfile.OPENROUTER)).isEqualTo("sk-or-12345678")

        settings.setAiProfile(AiProfile.OPENAI)
        assertThat(keys.ready()).isFalse() // no key for OpenAI
        settings.setAiProfile(AiProfile.CUSTOM)
        assertThat(keys.ready()).isTrue() // own server: key optional
        settings.setAiProfile(AiProfile.APP)
        assertThat(keys.ready()).isTrue() // own AI app: no key at all

        keys.setKey(AiProfile.EUROUTER, null)
        assertThat(keys.state.first().withKey).containsExactly(AiProfile.OPENROUTER)
        keys.deleteAll()
        assertThat(keys.state.first().withKey).isEmpty()
    }

    @Test
    fun `settings are kept per service`() = runBlocking {
        settings.setProfileConfig(AiProfile.EUROUTER, ProviderConfig(ProviderConfig.EUROUTER_BASE_URL, "mistral-large-3", false))
        settings.setProfileConfig(AiProfile.CUSTOM, ProviderConfig("http://192.168.1.5:1234/v1", "qwen-vl"))
        // Fixed addresses cannot be changed by accident.
        settings.setProfileConfig(AiProfile.OPENROUTER, ProviderConfig("https://example.com/v1", "openai/gpt-5-mini"))

        val p = settings.current().profiles
        assertThat(p.getValue(AiProfile.EUROUTER).model).isEqualTo("mistral-large-3")
        assertThat(p.getValue(AiProfile.EUROUTER).strictProviderPrivacy).isFalse()
        assertThat(p.getValue(AiProfile.CUSTOM).baseUrl).isEqualTo("http://192.168.1.5:1234/v1")
        assertThat(p.getValue(AiProfile.OPENROUTER).baseUrl).isEqualTo(ProviderConfig.DEFAULT_BASE_URL)
        assertThat(p.getValue(AiProfile.OPENAI)).isEqualTo(AiProfile.OPENAI.defaults())
        assertThat(settings.current().provider.service).isEqualTo(AiService.OPENROUTER)
    }

    @Test
    fun `settings and key from before are adopted by the matching service`() = runBlocking {
        // Saved by the old version: one provider (EUrouter) and one key.
        store.edit {
            it[stringPreferencesKey("provider_base_url")] = ProviderConfig.EUROUTER_BASE_URL
            it[stringPreferencesKey("provider_model")] = "mistral-small-4"
        }
        secrets.setApiKey(SecretStore.API_PREFIX, "eur_old.12345678")

        val s = settings.current()
        assertThat(s.aiProfile).isEqualTo(AiProfile.EUROUTER)
        assertThat(s.provider.model).isEqualTo("mistral-small-4")
        assertThat(keys.key(AiProfile.EUROUTER)).isEqualTo("eur_old.12345678")
        assertThat(keys.key(AiProfile.OPENROUTER)).isNull()
        assertThat(keys.state.first().withKey).containsExactly(AiProfile.EUROUTER)

        // Replacing that key moves it to the service's own slot; the old slot is gone.
        keys.setKey(AiProfile.EUROUTER, "eur_new.12345678")
        assertThat(secrets.apiKeySlots.value).containsExactly("api_key_eurouter")
        assertThat(keys.key(AiProfile.EUROUTER)).isEqualTo("eur_new.12345678")
    }

    @Test
    fun `old own-server settings stay with the own-server profile`() = runBlocking {
        store.edit { it[stringPreferencesKey("provider_base_url")] = "http://192.168.0.20:11434/v1" }
        val s = settings.current()
        assertThat(s.aiProfile).isEqualTo(AiProfile.CUSTOM)
        assertThat(s.provider.baseUrl).isEqualTo("http://192.168.0.20:11434/v1")
        assertThat(AiProfile.detect("https://api.openai.com/v1")).isEqualTo(AiProfile.OPENAI)
    }
}
