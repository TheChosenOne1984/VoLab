package de.volab.app.ui

import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.HiltAndroidTest
import de.volab.app.FakeVoice
import de.volab.app.R
import de.volab.app.data.repo.LibraryRepository
import de.volab.app.data.secure.PinManager
import de.volab.app.data.settings.AnswerType
import de.volab.app.data.settings.SettingsRepository
import de.volab.app.data.settings.StudyDirection
import de.volab.app.data.settings.StudyOrder
import de.volab.app.speech.OnDeviceStatus
import de.volab.app.speech.RecognizerKind
import de.volab.app.speech.SpeechResult
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test

/** "Hören & sprechen": read aloud → listen → right: next card; wrong: read the answer, then next. */
@HiltAndroidTest
class HandsFreeSessionTest : UiTestBase() {
    @Inject lateinit var pins: PinManager

    @Inject lateinit var library: LibraryRepository

    @Inject lateinit var settings: SettingsRepository

    private var batchId = 0L

    @Before
    fun seed(): Unit = runBlocking {
        pins.setPin("2580")
        pins.lock()
        val learner = library.addLearner("Ella")
        val lang = library.addLanguage(learner, "de", "en", "Englisch")
        batchId = library.addBatch(lang, "Tiere")
        library.addVocab(batchId, "Hund", "dog")
        library.addVocab(batchId, "Katze", "cat")
        settings.rememberStudyChoice(StudyOrder.SEQUENTIAL, StudyDirection.SRC_TO_TGT, AnswerType.LISTEN)
        Unit
    }

    private fun heard(vararg text: String) = SpeechResult.Heard(text.toList(), RecognizerKind.ON_DEVICE)

    private fun startSession() {
        launch()
        clickText("Ella")
        clickText("Englisch")
        clickText(str(R.string.learn_all))
        clickText(str(R.string.learn_start))
    }

    @Test
    fun rightAnswerMovesOn_wrongAnswerIsReadAloud() {
        FakeVoice.answers += heard("dog")
        FakeVoice.answers += heard("mouse")
        startSession()

        compose.waitUntilExists(str(R.string.summary_title))
        // Both prompts read, the correct answer only for the wrong one.
        assertThat(FakeVoice.spoken).containsAtLeast("Hund", "Katze", "cat").inOrder()
        assertThat(FakeVoice.spoken).doesNotContain("dog")
        compose.waitUntilExists(plural(R.plurals.summary_correct, 1))
    }

    @Test
    fun nothingHeard_pausesUntilTheChildIsReady() {
        startSession()
        compose.waitUntilExists(str(R.string.learn_auto_nothing))

        FakeVoice.answers += heard("dog")
        FakeVoice.answers += heard("cat")
        clickText(str(R.string.learn_auto_resume))
        compose.waitUntilExists(str(R.string.summary_title))
        compose.waitUntilExists(plural(R.plurals.summary_correct, 2))
    }

    @Test
    fun screenStaysOnWhileRunning_butNotWhenPaused() {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        FakeVoice.listenGate = gate
        startSession()
        compose.waitUntil(5_000) { FakeVoice.spoken.contains("Hund") }
        assertThat(screenKeptOn()).isTrue()

        gate.complete(Unit) // nothing heard twice → pause
        compose.waitUntilExists(str(R.string.learn_auto_nothing))
        assertThat(screenKeptOn()).isFalse()
    }

    @Test
    fun almostRight_countsButTheAnswerIsReadAloud() {
        runBlocking { library.addVocab(batchId, "Schmetterling", "butterfly") }
        FakeVoice.answers += heard("dog")
        FakeVoice.answers += heard("cat")
        FakeVoice.answers += heard("buterfly") // one letter missing → yellow
        startSession()

        compose.waitUntilExists(str(R.string.summary_title))
        assertThat(FakeVoice.spoken).contains("butterfly")
        assertThat(FakeVoice.spoken).containsNoneOf("dog", "cat")
        compose.waitUntilExists(plural(R.plurals.summary_correct, 3))
    }

    @Test
    fun missingLanguagePack_explainsAndFallsBackToTyping() {
        FakeVoice.answers += SpeechResult.LanguagePackMissing
        startSession()
        compose.waitUntilExists(str(R.string.speech_pack_missing))
    }

    @Test
    fun missingLanguagePack_aGrownUpGetsItFromTheHint_andBackLocksAgain() {
        FakeVoice.status["en"] = OnDeviceStatus.DOWNLOADABLE
        FakeVoice.answers += SpeechResult.LanguagePackMissing
        startSession()
        compose.waitUntilExists(str(R.string.speech_pack_missing))

        compose.onNodeWithTag("speech_get_pack").performScrollTo().performClick()
        enterPin("2580")
        compose.clickByDescription(str(R.string.pin_confirm))
        compose.waitUntil(5_000) { FakeVoice.downloads.contains("en") }
        compose.waitUntilExists(str(R.string.speech_local_downloading))

        // Back to the child's word, and the parent area is locked again.
        androidx.test.espresso.Espresso.pressBack()
        compose.waitUntilExists(str(R.string.speech_pack_missing))
        assertThat(pins.unlocked.value).isFalse()
    }
}
