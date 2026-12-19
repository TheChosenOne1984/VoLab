package de.volab.app.ui

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.HiltAndroidTest
import de.volab.app.R
import de.volab.app.TestQr
import de.volab.app.data.repo.LibraryRepository
import de.volab.app.data.secure.PinManager
import de.volab.app.data.settings.AiKeyStore
import de.volab.app.data.settings.AiProfile
import de.volab.app.data.settings.SettingsRepository
import de.volab.app.domain.ai.KeyTransfer
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test

/** An AI key goes from a parent's phone to a child's device as one QR code (scanner faked). */
@HiltAndroidTest
class KeyTransferTest : UiTestBase() {
    @Inject lateinit var pins: PinManager

    @Inject lateinit var library: LibraryRepository

    @Inject lateinit var settings: SettingsRepository

    @Inject lateinit var aiKeys: AiKeyStore

    private val key = "sk-test-0123456789abcdefWXYZ"

    @Before
    fun seed(): Unit = runBlocking {
        pins.setPin("2580")
        pins.lock()
        library.addLearner("Ben")
        Unit
    }

    private fun openAi() {
        launch()
        compose.waitUntilExists("Ben")
        compose.clickByDescription(str(R.string.parent_area))
        enterPin("2580")
        compose.clickByDescription(str(R.string.pin_confirm))
        clickText(str(R.string.parent_ai))
    }

    /** Works without AI consent on the giving phone, and saves nothing there. */
    @Test
    fun give_showsCodeAndSavesNothing() {
        openAi()
        clickText(str(R.string.key_give_button))
        compose.onNodeWithTag("key_give_field").performTextInput(key)
        clickText(str(R.string.key_give_show))
        compose.waitUntilExists(str(R.string.key_give_compare, KeyTransfer.mask(key)))
        // Big enough to scan (was drawn tiny once: the image took its height from the 1-pixel-per-module bitmap).
        compose.onNodeWithTag("key_qr").assertWidthIsAtLeast(250.dp).assertHeightIsAtLeast(250.dp)
        clickText(str(R.string.key_give_done))
        compose.waitUntilExists(str(R.string.key_transfer_title))
        runBlocking { KeyTransfer.profiles.forEach { assertThat(aiKeys.key(it)).isNull() } }
    }

    @Test
    fun receive_rejectsWordCodes_thenSavesKeyAndSelectsService() {
        runBlocking { settings.setAiConsent(true) }
        openAi()
        clickText(str(R.string.key_receive_button))
        TestQr.codes.trySend("VL1:abcd:1:2:XYZ")
        compose.waitUntilExists(str(R.string.key_receive_not_key))
        TestQr.codes.trySend(KeyTransfer.encode(AiProfile.EUROUTER, key))
        compose.waitUntilExists(str(R.string.key_receive_compare, KeyTransfer.mask(key)))
        clickText(str(R.string.key_save))
        compose.waitUntilExists(str(R.string.key_receive_saved, str(R.string.provider_preset_eurouter)))
        runBlocking {
            assertThat(aiKeys.key(AiProfile.EUROUTER)).isEqualTo(key)
            assertThat(settings.current().aiProfile).isEqualTo(AiProfile.EUROUTER)
        }
        clickText(str(R.string.key_give_done))
        compose.waitUntilExists(str(R.string.key_saved))
    }
}
