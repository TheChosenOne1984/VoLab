package de.volab.app.ui

import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import dagger.hilt.android.testing.HiltAndroidTest
import de.volab.app.R
import de.volab.app.data.repo.LibraryRepository
import de.volab.app.data.secure.PinManager
import de.volab.app.data.settings.AnswerType
import de.volab.app.data.settings.SettingsRepository
import de.volab.app.data.settings.StudyDirection
import de.volab.app.data.settings.StudyOrder
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test

@HiltAndroidTest
class LearnSessionTest : UiTestBase() {
    @Inject lateinit var pins: PinManager

    @Inject lateinit var library: LibraryRepository

    @Inject lateinit var settings: SettingsRepository

    @Before
    fun seed(): Unit = runBlocking {
        pins.setPin("2580")
        pins.lock()
        val learner = library.addLearner("Ella")
        val lang = library.addLanguage(learner, "de", "en", "Englisch")
        val batch = library.addBatch(lang, "Tiere")
        library.addVocab(batch, "Hund", "dog")
        settings.rememberStudyChoice(StudyOrder.SPACED, StudyDirection.SRC_TO_TGT, AnswerType.TYPED)
        Unit
    }

    @Test
    fun typedAnswer_isChecked_andSessionFinishes() {
        launch()
        clickText("Ella")
        clickText("Englisch")
        clickText(str(R.string.learn_all))
        clickText(str(R.string.learn_start))

        compose.waitUntilExists("Hund")
        compose.onNodeWithText(str(R.string.learn_type_answer)).performTextInput("dog")
        clickText(str(R.string.learn_check))
        compose.waitUntilExists(str(R.string.result_correct))
        clickText(str(R.string.action_continue))
        compose.waitUntilExists(str(R.string.summary_title))
    }
}
