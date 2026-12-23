package de.volab.app.ui

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.Intents.intending
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.HiltAndroidTest
import de.volab.app.R
import de.volab.app.TestHurdle
import de.volab.app.data.repo.LibraryRepository
import de.volab.app.data.secure.PinManager
import de.volab.app.data.settings.SettingsRepository
import de.volab.app.ui.common.NumberWords
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test

/**
 * Families policy: nothing leaves the app without a grown-up check. Tested on "Als Bild teilen" (the share sheet),
 * which a child can reach; the other places use the same [de.volab.app.ui.common.rememberParentHurdle].
 */
@HiltAndroidTest
class ParentHurdleTest : UiTestBase() {
    @Inject lateinit var library: LibraryRepository

    @Inject lateinit var settings: SettingsRepository

    @Inject lateinit var pins: PinManager

    @Before
    fun seed() = runBlocking<Unit> {
        settings.setOnboardingDone()
        val learner = library.addLearner("Ella")
        val language = library.addLanguage(learner, "de", "en", "Englisch")
        val batch = library.addBatch(language, "Tiere")
        library.addVocab(batch, "Hund", "dog")
        Intents.init()
        intending(hasAction(Intent.ACTION_CHOOSER)).respondWith(Instrumentation.ActivityResult(Activity.RESULT_OK, null))
    }

    @After
    fun release() = Intents.release()

    private fun shared() = Intents.getIntents().any { it.action == Intent.ACTION_CHOOSER }

    private fun tapShareAsPictures() {
        launch()
        clickText("Ella")
        clickText("Englisch")
        compose.clickByDescription(str(R.string.share_send_open))
        compose.waitUntilExists(str(R.string.share_send_intro))
        compose.onNodeWithTag("share_images").performScrollTo().performClick()
    }

    @Test
    fun withoutPin_numberInWords_mustBeTypedInDigits() {
        tapShareAsPictures()
        compose.waitUntil(5_000) { grownUpCheckShown() }
        val language = context.resources.configuration.locales[0].language
        compose.onNodeWithTag("hurdle_words").assertTextEquals(NumberWords.of(TestHurdle.NUMBER, language))

        // A wrong number opens nothing and says so.
        compose.onNodeWithTag("hurdle_answer").performTextReplacement("111")
        compose.onNodeWithTag("hurdle_ok").performClick()
        compose.waitUntilExists(str(R.string.hurdle_number_wrong))
        assertThat(shared()).isFalse()

        // Cancel: still nothing.
        clickText(str(R.string.action_cancel))
        compose.waitForIdle()
        assertThat(grownUpCheckShown()).isFalse()
        assertThat(shared()).isFalse()

        // Again, right this time: the share sheet opens.
        compose.onNodeWithTag("share_images").performScrollTo().performClick()
        passGrownUpCheck()
        compose.waitUntil(15_000) { shared() }
    }

    @Test
    fun withPin_askedForThePin_andSettingsStayLocked() {
        runBlocking {
            pins.setPin("2580")
            pins.lock()
        }
        tapShareAsPictures()
        compose.waitUntilExists(str(R.string.hurdle_pin_text))
        assertThat(grownUpCheckShown()).isFalse()
        enterPin("1111")
        compose.clickByDescription(str(R.string.pin_confirm))
        compose.waitUntilExists(plural(R.plurals.pin_wrong, 4))
        assertThat(shared()).isFalse()
        enterPin("2580")
        compose.clickByDescription(str(R.string.pin_confirm))
        compose.waitUntil(15_000) { shared() }
        assertThat(pins.unlocked.value).isFalse()
    }

    @Test
    fun withPin_settingsUnlocked_nothingIsAsked() {
        runBlocking { pins.setPin("2580") } // setting the PIN unlocks the settings
        tapShareAsPictures()
        compose.waitUntil(15_000) { shared() }
        assertThat(grownUpCheckShown()).isFalse()
    }

    /** Kai, Dez. 2026 (audit): deleting a language (with all its lists) is for grown-ups only. */
    @Test
    fun deletingALanguage_needsTheGrownUpCheck() {
        launch()
        clickText("Ella")
        compose.clickByDescription(str(R.string.action_more_options))
        clickText(str(R.string.action_delete))
        passGrownUpCheck()
        compose.waitUntilExists(str(R.string.language_delete_title, "Englisch"))
        clickText(str(R.string.action_delete))
        compose.waitUntil(5_000) {
            runBlocking { library.observeLanguages(library.observeLearners().first().single().id).first() }.isEmpty()
        }
    }

    @Test
    fun deletingALanguage_wrongNumber_deletesNothing() {
        launch()
        clickText("Ella")
        compose.clickByDescription(str(R.string.action_more_options))
        clickText(str(R.string.action_delete))
        compose.waitUntil(5_000) { grownUpCheckShown() }
        compose.onNodeWithTag("hurdle_answer").performTextReplacement("111")
        compose.onNodeWithTag("hurdle_ok").performClick()
        compose.waitUntilExists(str(R.string.hurdle_number_wrong))
        clickText(str(R.string.action_cancel))
        compose.waitForIdle()
        assertThat(compose.onAllNodesWithText(str(R.string.language_delete_title, "Englisch")).fetchSemanticsNodes()).isEmpty()
    }

    /** Audit L24: a language deleted elsewhere (e.g. by a sync) must not leave an empty page behind. */
    @Test
    fun languageDeletedWhileOpen_goesBackToTheList() {
        launch()
        clickText("Ella")
        clickText("Englisch")
        compose.waitUntilExists("Tiere")
        runBlocking {
            val learner = library.observeLearners().first().single().id
            library.deleteLanguage(library.observeLanguages(learner).first().single().id)
        }
        compose.waitUntilExists(str(R.string.language_empty))
    }
}
