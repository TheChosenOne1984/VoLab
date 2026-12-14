package de.volab.app.ui

import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.HiltAndroidTest
import de.volab.app.R
import de.volab.app.data.repo.LibraryRepository
import de.volab.app.data.secure.PinManager
import de.volab.app.data.settings.AiKeyStore
import de.volab.app.data.settings.AiProfile
import de.volab.app.data.settings.AiService
import de.volab.app.data.settings.ProviderConfig
import de.volab.app.data.settings.SettingsRepository
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test

/**
 * Parent area → AI import: one key per service. Choosing a service applies at once (no separate save), and
 * switching back and forth keeps each key.
 */
@HiltAndroidTest
class ParentAiProviderTest : UiTestBase() {
    @Inject lateinit var pins: PinManager

    @Inject lateinit var library: LibraryRepository

    @Inject lateinit var settings: SettingsRepository

    @Inject lateinit var aiKeys: AiKeyStore

    @Before
    fun seed(): Unit = runBlocking {
        pins.setPin("2580")
        pins.lock()
        library.addLearner("Ben")
        settings.setAiConsent(true)
        Unit
    }

    private fun enterKey(key: String) {
        compose.onNodeWithText(str(R.string.key_label)).performScrollTo().performTextInput(key)
        clickText(str(R.string.key_save))
    }

    private fun current() = runBlocking { settings.current() }

    /** Tier 2 card: Android still has to fetch the model → button → ready; the switch is stored. */
    @Test
    fun onDeviceAi_downloadAndSwitch() {
        de.volab.app.FakeOnDeviceAi.status = de.volab.app.domain.offline.OnDeviceAiStatus.DOWNLOADABLE
        launch()
        compose.waitUntilExists("Ben")
        compose.clickByDescription(str(R.string.parent_area))
        enterPin("2580")
        compose.clickByDescription(str(R.string.pin_confirm))
        clickText(str(R.string.parent_ai))
        compose.waitUntilExists(str(R.string.ondevice_title))
        clickText(str(R.string.ondevice_download))
        compose.waitUntilExists(str(R.string.ondevice_ready))
        clickText(str(R.string.ondevice_switch))
        compose.waitUntil(5_000) { !current().onDeviceAi }
    }

    @Test
    fun keyPerService_switchingAppliesAtOnce() {
        launch()
        compose.waitUntilExists("Ben")
        compose.clickByDescription(str(R.string.parent_area))
        enterPin("2580")
        compose.clickByDescription(str(R.string.pin_confirm))
        clickText(str(R.string.parent_ai))

        // OpenRouter is active by default.
        val openRouter = str(R.string.provider_preset_openrouter)
        val euRouter = str(R.string.provider_preset_eurouter)
        compose.waitUntilExists(str(R.string.ai_service_settings_title, openRouter))
        enterKey("sk-or-test-1234")
        compose.waitUntilExists(str(R.string.key_saved))

        // Switching is one tap and saved immediately.
        clickText(euRouter)
        compose.waitUntil(5_000) { current().aiProfile == AiProfile.EUROUTER }
        assertThat(current().provider.service).isEqualTo(AiService.EUROUTER)
        assertThat(current().provider.model).isEqualTo(ProviderConfig.EUROUTER_MODEL)
        compose.waitUntilExists(str(R.string.ai_service_settings_title, euRouter))
        compose.waitUntilExists(str(R.string.ai_service_missing_key, euRouter))
        compose.waitUntilExists(str(R.string.provider_where_eurouter, ProviderConfig.EUROUTER_MODEL))
        enterKey("eur_test.12345678")
        compose.waitUntilExists(str(R.string.key_saved))

        // Back to OpenRouter: its key is still there, nothing to enter.
        clickText(openRouter)
        compose.waitUntil(5_000) { current().aiProfile == AiProfile.OPENROUTER }
        compose.waitUntilExists(str(R.string.ai_service_settings_title, openRouter))
        compose.waitUntilExists(str(R.string.key_saved))

        runBlocking {
            assertThat(aiKeys.key(AiProfile.OPENROUTER)).isEqualTo("sk-or-test-1234")
            assertThat(aiKeys.key(AiProfile.EUROUTER)).isEqualTo("eur_test.12345678")
        }
    }
}
