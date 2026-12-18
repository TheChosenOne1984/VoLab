package de.volab.app.ui

import androidx.compose.ui.test.onAllNodesWithText
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.HiltAndroidTest
import de.volab.app.R
import de.volab.app.data.repo.LibraryRepository
import de.volab.app.data.secure.PinManager
import de.volab.app.data.settings.AnswerType
import de.volab.app.data.settings.SettingsRepository
import de.volab.app.data.settings.StudyDirection
import de.volab.app.data.settings.StudyOrder
import de.volab.app.ui.common.Languages
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test

/**
 * Latin is neither read aloud nor recognised: speaking an answer is offered only when the answer is German, and
 * "listen & speak" (question read aloud) never, because one side of the pair is always Latin.
 */
@HiltAndroidTest
class LatinSetupTest : UiTestBase() {
    @Inject lateinit var pins: PinManager

    @Inject lateinit var library: LibraryRepository

    @Inject lateinit var settings: SettingsRepository

    @Before
    fun seed(): Unit = runBlocking {
        pins.setPin("2580")
        pins.lock()
        val learner = library.addLearner("Mia")
        val lang = library.addLanguage(learner, "de", "la", "Latein")
        library.addVocab(library.addBatch(lang, "Lektion 1"), "Freund", "amicus")
        // Remembered choice from before: speaking, German → Latin.
        settings.rememberStudyChoice(StudyOrder.SEQUENTIAL, StudyDirection.SRC_TO_TGT, AnswerType.LISTEN)
        Unit
    }

    private fun exists(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun speakingOnlyWhenAnsweringInGerman_neverReadAloud() {
        launch()
        clickText("Mia")
        clickText("Latein")
        clickText(str(R.string.learn_all))

        val la = Languages.displayName("la")
        val de = Languages.displayName("de")
        compose.waitUntilExists(str(R.string.speech_not_for_language, la, de))
        compose.waitUntilExists(str(R.string.tts_not_for_language, la))
        assertThat(exists(str(R.string.answer_listen))).isFalse()
        assertThat(exists(str(R.string.answer_speech))).isFalse()

        clickText("$la → $de")
        compose.waitUntilExists(str(R.string.answer_speech))
        assertThat(exists(str(R.string.answer_listen))).isFalse()
        assertThat(exists(str(R.string.speech_not_for_language, la, de))).isFalse()
    }
}
