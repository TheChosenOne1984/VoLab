package de.volab.app.ui

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import dagger.hilt.android.testing.HiltAndroidTest
import de.volab.app.R
import de.volab.app.data.db.ImportPermission
import de.volab.app.data.repo.LibraryRepository
import de.volab.app.data.secure.PinManager
import de.volab.app.data.settings.AiKeyStore
import de.volab.app.data.settings.AiProfile
import de.volab.app.data.settings.PrivacyMode
import de.volab.app.data.settings.SettingsRepository
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test

/** The AI import must stay locked until every privacy switch allows it. */
@HiltAndroidTest
class ImportPrivacyTest : UiTestBase() {
    @Inject lateinit var pins: PinManager

    @Inject lateinit var library: LibraryRepository

    @Inject lateinit var settings: SettingsRepository

    @Inject lateinit var aiKeys: AiKeyStore

    private var learner = 0L

    @Before
    fun seed(): Unit = runBlocking {
        pins.setPin("2580")
        pins.lock()
        learner = library.addLearner("Ella")
        library.addLanguage(learner, "de", "en", "Englisch")
        Unit
    }

    private fun openChooser() {
        launch()
        clickText("Ella")
        clickText("Englisch")
        clickText(str(R.string.import_title))
    }

    private fun aiButton(id: Int) = compose.onNode(hasText(str(id)) and hasClickAction(), useUnmergedTree = false)

    @Test
    fun defaultLocalOnly_blocksAiImport_butAllowsCsv() {
        openChooser()
        compose.waitUntilExists(str(R.string.ai_blocked_local_only))
        aiButton(R.string.import_camera).assertIsNotEnabled()
        aiButton(R.string.import_gallery).assertIsNotEnabled()
        aiButton(R.string.import_csv).assertIsEnabled()
    }

    @Test
    fun allSwitchesOn_butLearnerOff_stillBlocks() {
        runBlocking {
            settings.setPrivacyMode(PrivacyMode.IMAGES_ALLOWED)
            settings.setAiConsent(true)
            aiKeys.setKey(AiProfile.OPENROUTER, "sk-test-not-real")
        }
        openChooser()
        compose.waitUntilExists(str(R.string.ai_blocked_learner))
        aiButton(R.string.import_camera).assertIsNotEnabled()
    }

    @Test
    fun allSwitchesOn_enablesAiImport() {
        runBlocking {
            settings.setPrivacyMode(PrivacyMode.IMAGES_ALLOWED)
            settings.setAiConsent(true)
            aiKeys.setKey(AiProfile.OPENROUTER, "sk-test-not-real")
            library.setImportPermission(learner, ImportPermission.IMAGE)
        }
        openChooser()
        compose.waitUntilExists(str(R.string.ai_mode_image_short))
        aiButton(R.string.import_camera).assertIsEnabled()
        compose.onNodeWithText(str(R.string.import_gallery)).assertExists()
    }
}
