package de.volab.app.ui

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.Intents.intending
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.HiltAndroidTest
import de.volab.app.FakeExtractor
import de.volab.app.R
import de.volab.app.data.repo.LibraryRepository
import de.volab.app.data.secure.PinManager
import de.volab.app.data.settings.AiKeyStore
import de.volab.app.data.settings.AiProfile
import de.volab.app.data.settings.PrivacyMode
import de.volab.app.data.settings.SettingsRepository
import de.volab.app.domain.ai.Extraction
import de.volab.app.domain.ai.ExtractionInput
import de.volab.app.domain.ai.TopicPolicy
import de.volab.app.domain.ai.VocabCandidate
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test

/**
 * "KI-Vorschläge" with the (fake) online AI: form checks, the request, filter, review, save. No network. The AI built
 * into devices is not used (ML Kit GenAI terms), so without online AI there are no suggestions.
 */
@HiltAndroidTest
class SuggestTest : UiTestBase() {
    @Inject lateinit var library: LibraryRepository

    @Inject lateinit var settings: SettingsRepository

    @Inject lateinit var pins: PinManager

    @Inject lateinit var aiKeys: AiKeyStore

    private var language = 0L

    @Before
    fun seed() = runBlocking<Unit> {
        settings.setOnboardingDone()
        settings.setPrivacyMode(PrivacyMode.TEXT_ONLY)
        settings.setAiConsent(true)
        aiKeys.setKey(AiProfile.OPENROUTER, "sk-test-not-real")
        val learner = library.addLearner("Ella")
        library.setOnlineImportAllowed(learner, true)
        language = library.addLanguage(learner, "de", "en", "Englisch")
        library.addVocab(library.addBatch(language, "Unit 1"), "Hund", "dog")
    }

    private fun openForm() {
        launch()
        clickText("Ella")
        clickText("Englisch")
        clickText(str(R.string.import_title))
        clickText(str(R.string.import_mode_online))
        clickText(str(R.string.suggest_option))
        compose.waitUntilExists(str(R.string.suggest_title))
    }

    private fun answer(vararg pairs: Pair<String, String>) {
        FakeExtractor.answer = Extraction(pairs.map { (s, t) -> VocabCandidate(s, t) }, "de", "en")
    }

    @Test
    fun suggestions_online_areCheckedFilteredAndSaved() {
        answer("Hund" to "dog", "Pferd" to "horse", "Kuh" to "cow", "Scheiße" to "shit", "Schaf" to "sheep")
        openForm()
        // It says what is sent, and where.
        compose.waitUntilExists(str(R.string.suggest_sent_title))

        // Only one word is allowed.
        compose.onNodeWithTag("suggest_topic").performTextInput("Tiere im Zoo")
        compose.waitUntilExists(str(R.string.suggest_topic_one_word))
        compose.onNodeWithTag("suggest_topic").performTextClearance()
        compose.onNodeWithTag("suggest_topic").performTextInput("Bauernhof")
        clickText("3")
        clickText("30")
        compose.onNodeWithTag("suggest_go").performScrollTo().performClick()

        compose.waitUntilExists(str(R.string.suggest_check_title))
        compose.waitUntilExists("Pferd")
        compose.waitUntilExists(plural(R.plurals.suggest_blocked, 1))
        // Swapping the columns (and back) keeps the AI warning and the report button (audit S2).
        compose.clickByDescription(str(R.string.review_swap))
        compose.waitUntilExists("horse")
        compose.waitUntilExists(str(R.string.suggest_check_title))
        compose.clickByDescription(str(R.string.review_swap))
        compose.waitUntilExists(str(R.string.suggest_check_title))
        // The request went out with the chosen values (the fixed instruction itself: SuggestionsTest).
        val request = (FakeExtractor.inputs.single() as ExtractionInput.Topic).request
        assertThat(request.grade).isEqualTo(3)
        assertThat(request.count).isEqualTo(30)
        assertThat(request.topic).isEqualTo("Bauernhof")

        clickText(plural(R.plurals.review_save, 3)) // Pferd, Kuh, Schaf (Hund is already there, the swear word was filtered)
        compose.waitUntilExists(plural(R.plurals.import_saved, 3))
        val batches = runBlocking { library.getBatches(language) }
        assertThat(batches.map { it.name }).containsExactly("Unit 1", "Bauernhof")
        val words = runBlocking { library.getVocabForBatches(listOf(batches.last().id)) }.map { it.sourceText }
        assertThat(words).containsExactly("Pferd", "Kuh", "Schaf")
    }

    /** Without online AI there are no suggestions: the AI built into devices is not used (ML Kit GenAI terms). */
    @Test
    fun offline_suggestionsAreOff_andSayWhy() {
        launch()
        clickText("Ella")
        clickText("Englisch")
        clickText(str(R.string.import_title))
        compose.waitUntilExists(str(R.string.import_offline_short))
        compose.onNode(hasText(str(R.string.suggest_option)) and hasClickAction()).assertIsNotEnabled()
        compose.waitUntilExists(str(R.string.suggest_option_needs_online))
        clickText(str(R.string.import_mode_online))
        compose.onNode(hasText(str(R.string.suggest_option)) and hasClickAction()).assertIsEnabled()
    }

    @Test
    fun topic_isLimitedInLength() {
        openForm()
        compose.onNodeWithTag("suggest_topic").performTextInput("a".repeat(TopicPolicy.MAX_LENGTH + 5))
        compose.waitUntilExists(str(R.string.suggest_topic_too_long, TopicPolicy.MAX_LENGTH))
        compose.onNodeWithTag("suggest_go").performScrollTo().performClick()
        assertThat(FakeExtractor.inputs).isEmpty()
    }

    @Test
    fun unsuitableWord_isReportedByMail_afterThePin_andTakenOff() {
        runBlocking {
            pins.setPin("2580")
            pins.lock()
        }
        answer("Pferd" to "horse", "Kuh" to "cow", "Schaf" to "sheep")
        Intents.init()
        try {
            intending(hasAction(Intent.ACTION_SENDTO)).respondWith(Instrumentation.ActivityResult(Activity.RESULT_OK, null))
            openForm()
            compose.onNodeWithTag("suggest_topic").performTextInput("Bauernhof")
            compose.onNodeWithTag("suggest_go").performScrollTo().performClick()
            compose.waitUntilExists("Kuh")
            compose.onNodeWithTag("suggest_report").performScrollTo().performClick()
            compose.waitUntilExists(str(R.string.suggest_report_text))
            compose.onNode(hasText("Kuh – cow") and hasClickAction()).performClick()
            compose.onNodeWithTag("suggest_report_send").performClick()
            compose.waitUntilExists(str(R.string.suggest_report_pin_text))
            enterPin("2580")
            compose.clickByDescription(str(R.string.pin_confirm))
            compose.waitUntil(5_000) { Intents.getIntents().any { it.action == Intent.ACTION_SENDTO } }
            val mail = Intents.getIntents().single { it.action == Intent.ACTION_SENDTO }
            assertThat(mail.data.toString()).startsWith("mailto:")
            val body = mail.getStringExtra(Intent.EXTRA_TEXT)!!
            assertThat(body).contains("- Kuh – cow")
            assertThat(body).doesNotContain("Pferd")
            assertThat(body).doesNotContain("Ella")
            assertThat(body).contains("Bauernhof")
            assertThat(pins.unlocked.value).isFalse()
            // The reported word is off the list.
            clickText(plural(R.plurals.review_save, 2))
            compose.waitUntilExists(plural(R.plurals.import_saved, 2))
        } finally {
            Intents.release()
        }
    }
}
