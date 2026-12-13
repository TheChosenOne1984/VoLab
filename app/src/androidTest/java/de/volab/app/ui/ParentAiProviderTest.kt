package de.volab.app.ui

import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.HiltAndroidTest
import de.volab.app.R
import de.volab.app.data.repo.LibraryRepository
import de.volab.app.data.secure.PinManager
import de.volab.app.data.settings.AiService
import de.volab.app.data.settings.ProviderConfig
import de.volab.app.data.settings.SettingsRepository
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test

/** Parent area → AI import: the EUrouter preset fills address and model, explains where data goes and is saved. */
@HiltAndroidTest
class ParentAiProviderTest : UiTestBase() {
    @Inject lateinit var pins: PinManager

    @Inject lateinit var library: LibraryRepository

    @Inject lateinit var settings: SettingsRepository

    @Before
    fun seed(): Unit = runBlocking {
        pins.setPin("2580")
        pins.lock()
        library.addLearner("Ben")
        settings.setAiConsent(true)
        Unit
    }

    @Test
    fun euRouterPreset_isExplainedAndSaved() {
        launch()
        compose.waitUntilExists("Ben")
        compose.clickByDescription(str(R.string.parent_area))
        enterPin("2580")
        compose.clickByDescription(str(R.string.pin_confirm))
        clickText(str(R.string.parent_ai))

        clickText(str(R.string.provider_preset_eurouter))
        compose.waitUntilExists(ProviderConfig.EUROUTER_BASE_URL)
        compose.waitUntilExists(str(R.string.provider_where_eurouter, ProviderConfig.EUROUTER_MODEL))
        compose.onNodeWithText(str(R.string.provider_strict)).performScrollTo()
        clickText(str(R.string.action_save))

        compose.waitUntil(5_000) { runBlocking { settings.current().provider.service == AiService.EUROUTER } }
        val saved = runBlocking { settings.current().provider }
        assertThat(saved.model).isEqualTo(ProviderConfig.EUROUTER_MODEL)
        assertThat(saved.strictProviderPrivacy).isTrue()
        // The key notice now names EUrouter.
        compose.waitUntilExists(str(R.string.key_notice_eurouter))
    }
}
