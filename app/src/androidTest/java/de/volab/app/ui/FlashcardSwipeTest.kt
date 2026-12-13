package de.volab.app.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.HiltAndroidTest
import de.volab.app.R
import de.volab.app.data.repo.LibraryRepository
import de.volab.app.data.secure.PinManager
import de.volab.app.data.settings.AnswerType
import de.volab.app.data.settings.SettingsRepository
import de.volab.app.data.settings.StudyDirection
import de.volab.app.data.settings.StudyOrder
import de.volab.app.ui.learn.FLASHCARD_TAG
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test

/** Flashcards: swipe to turn over, swipe right = knew it, left = again; "Los!" is always on screen. */
@HiltAndroidTest
class FlashcardSwipeTest : UiTestBase() {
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
        library.addVocab(batch, "Katze", "cat")
        // Many lessons, so the setup page has a lot to show.
        repeat(14) { i -> library.addVocab(library.addBatch(lang, "Lektion ${i + 1}"), "Wort $i", "word $i") }
        settings.rememberStudyChoice(StudyOrder.SEQUENTIAL, StudyDirection.SRC_TO_TGT, AnswerType.LISTEN)
        Unit
    }

    private fun openSetup() {
        launch()
        clickText("Ella")
        clickText("Englisch")
        clickText(str(R.string.learn_all))
    }

    @Test
    fun startButtonIsVisibleWithoutScrolling() {
        openSetup()
        compose.waitUntilExists(str(R.string.learn_start))
        compose.onNodeWithText(str(R.string.learn_start)).assertIsDisplayed()
        compose.onNodeWithText(str(R.string.answer_flashcard)).performClick()
        compose.onNodeWithText(str(R.string.learn_start)).assertIsDisplayed()
    }

    @Test
    fun swipeTurnsOver_rightIsKnown_leftIsAgain() {
        openSetup()
        // Everything is selected at first: "Alle" off, then only "Tiere".
        compose.onNodeWithText(str(R.string.learn_all_batches)).performClick()
        compose.onNodeWithText("Tiere").performClick()
        compose.onNodeWithText(str(R.string.answer_flashcard)).performClick()
        compose.onNodeWithText(str(R.string.learn_start)).performClick()

        compose.waitUntilExists("Hund")
        // A short, slow swipe only tilts the card; it springs back without turning over.
        compose.onNodeWithTag(FLASHCARD_TAG).performTouchInput {
            swipeLeft(startX = centerX, endX = centerX - width * 0.12f, durationMillis = 800)
        }
        compose.waitForIdle()
        assertThat(compose.onAllNodesWithText("dog").fetchSemanticsNodes()).isEmpty()
        compose.onNodeWithTag(FLASHCARD_TAG).performTouchInput { swipeLeft() } // turns over
        compose.waitUntilExists("dog")
        compose.onNodeWithTag(FLASHCARD_TAG).performTouchInput { swipeRight() } // knew it
        compose.waitUntilExists("Katze")
        // Tap turns over too (upper part – the middle holds the speaker button).
        compose.onNodeWithTag(FLASHCARD_TAG).performTouchInput { click(Offset(centerX, height * 0.15f)) }
        compose.waitUntilExists("cat")
        compose.onNodeWithTag(FLASHCARD_TAG).performTouchInput { swipeLeft() } // again
        compose.waitUntilExists(str(R.string.summary_title))
        compose.waitUntilExists(plural(R.plurals.summary_correct, 1))
    }
}
