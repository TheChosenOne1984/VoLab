package de.volab.app.ui

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
import dagger.hilt.android.testing.HiltAndroidTest
import de.volab.app.FakeExtractor
import de.volab.app.R
import de.volab.app.data.repo.LibraryRepository
import de.volab.app.data.settings.AiKeyStore
import de.volab.app.data.settings.AiProfile
import de.volab.app.data.settings.AnswerType
import de.volab.app.data.settings.PrivacyMode
import de.volab.app.data.settings.SettingsRepository
import de.volab.app.data.settings.StudyDirection
import de.volab.app.data.settings.StudyOrder
import de.volab.app.domain.ai.Extraction
import de.volab.app.domain.ai.VocabCandidate
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/**
 * Screenshots for the Play Store, not a regular test: runs only with `-Pandroid.testInstrumentationRunnerArguments.storeShots=de`
 * (or `en`; set the app language before with `adb shell cmd locale set-app-locales de.volab.app --locales de`).
 * Seeds example data, opens the screens and saves PNGs to /data/local/tmp/store/ (see docs/store/README.md).
 */
@HiltAndroidTest
class StoreScreenshots : UiTestBase() {
    @get:org.junit.Rule(order = 2)
    val onFail = object : org.junit.rules.TestWatcher() {
        override fun failed(e: Throwable?, description: org.junit.runner.Description) = shot("fail_" + description.methodName)
    }

    @Inject lateinit var library: LibraryRepository

    @Inject lateinit var settings: SettingsRepository

    @Inject lateinit var aiKeys: AiKeyStore

    private val lang: String? = InstrumentationRegistry.getArguments().getString("storeShots")
    private val prefix: String = InstrumentationRegistry.getArguments().getString("storePrefix") ?: "phone"
    private val de get() = lang == "de"
    private val languageName get() = if (de) "Englisch" else "German"

    private val animals get() = if (de) {
        listOf(
            "Hund" to "dog",
            "Katze" to "cat",
            "Pferd" to "horse",
            "Vogel" to "bird",
            "Kuh" to "cow",
            "Schaf" to "sheep",
            "Maus" to "mouse",
        )
    } else {
        listOf(
            "dog" to "Hund",
            "cat" to "Katze",
            "horse" to "Pferd",
            "bird" to "Vogel",
            "cow" to "Kuh",
            "sheep" to "Schaf",
            "mouse" to "Maus",
        )
    }

    private val school get() = if (de) {
        listOf("Schule" to "school", "Buch" to "book", "Stift" to "pen", "Lehrerin" to "teacher", "Tafel" to "board")
    } else {
        listOf("school" to "Schule", "book" to "Buch", "pen" to "Stift", "teacher" to "Lehrerin", "board" to "Tafel")
    }

    private fun t(@StringRes id: Int, vararg args: Any): String {
        val config = Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag(lang ?: "en")) }
        return context.createConfigurationContext(config).getString(id, *args)
    }

    @Before
    fun seed() = runBlocking<Unit> {
        assumeTrue("only with storeShots=de|en", lang != null)
        settings.setOnboardingDone()
        val mia = library.addLearner("Mia", avatar = 3)
        library.addLearner("Ben", avatar = 8)
        library.addLearner("Lena", avatar = 12)
        val language = if (de) library.addLanguage(mia, "de", "en", languageName) else library.addLanguage(mia, "en", "de", languageName)
        val first = library.addBatch(language, if (de) "Unit 3 – Tiere" else "Unit 3 – Animals")
        animals.forEach { (s, t) -> library.addVocab(first, s, t) }
        val second = library.addBatch(language, if (de) "Unit 4 – Schule" else "Unit 4 – School")
        school.forEach { (s, t) -> library.addVocab(second, s, t) }
        settings.rememberStudyChoice(StudyOrder.SEQUENTIAL, StudyDirection.SRC_TO_TGT, AnswerType.MULTIPLE_CHOICE)
    }

    private fun shot(name: String) {
        compose.waitForIdle()
        Thread.sleep(1_200)
        val ui = InstrumentationRegistry.getInstrumentation().uiAutomation
        ui.executeShellCommand("mkdir -p /data/local/tmp/store").close()
        ui.executeShellCommand("screencap -p /data/local/tmp/store/${lang}_${prefix}_$name.png").close()
        Thread.sleep(1_500)
    }

    @Test
    fun s1_home() {
        launch()
        compose.waitUntilExists("Mia")
        shot("1_home")
    }

    @Test
    fun s2_language() {
        launch()
        clickText("Mia")
        clickText(languageName)
        compose.waitUntilExists(if (de) "Unit 3 – Tiere" else "Unit 3 – Animals")
        shot("2_language")
    }

    @Test
    fun s3_choice() {
        launch()
        clickText("Mia")
        clickText(languageName)
        clickText(t(R.string.learn_all))
        clickText(t(R.string.learn_start))
        compose.waitUntilExists(animals.first().first)
        shot("3_choice")
    }

    @Test
    fun s4_match() = runBlocking {
        settings.rememberStudyChoice(StudyOrder.SEQUENTIAL, StudyDirection.SRC_TO_TGT, AnswerType.MATCH)
        launch()
        clickText("Mia")
        clickText(languageName)
        clickText(t(R.string.learn_all))
        clickText(t(R.string.learn_start))
        compose.waitUntilExists(animals.first().first)
        clickText(animals.first().first)
        clickText(animals.first().second)
        shot("4_match")
    }

    @Test
    fun s5_duel() {
        launch()
        clickText("Mia")
        compose.clickByDescription(t(R.string.duel_open))
        compose.waitUntilExists(t(R.string.duel_privacy_title))
        clickText(t(R.string.duel_create))
        shot("5_duel")
    }

    @Test
    fun s6_suggest() {
        // Suggestions come from the online AI (here a fake): consent, key and the learner's permission are set.
        runBlocking {
            settings.setPrivacyMode(PrivacyMode.TEXT_ONLY)
            settings.setAiConsent(true)
            aiKeys.setKey(AiProfile.OPENROUTER, "sk-demo-not-real")
            library.observeLearners().first().forEach { library.setOnlineImportAllowed(it.id, true) }
        }
        val farm = if (de) {
            listOf(
                "Bauernhof" to "farm",
                "Traktor" to "tractor",
                "Scheune" to "barn",
                "Ziege" to "goat",
                "Huhn" to "chicken",
                "Ente" to "duck",
            )
        } else {
            listOf(
                "farm" to "Bauernhof",
                "tractor" to "Traktor",
                "barn" to "Scheune",
                "goat" to "Ziege",
                "chicken" to "Huhn",
                "duck" to "Ente",
            )
        }
        FakeExtractor.answer = Extraction(farm.map { (s, t) -> VocabCandidate(s, t) }, null, null)
        launch()
        clickText("Mia")
        clickText(languageName)
        clickText(t(R.string.import_title))
        clickText(t(R.string.import_mode_online))
        clickText(t(R.string.suggest_option))
        compose.waitUntilExists(t(R.string.suggest_title))
        compose.onNodeWithTag("suggest_topic").performTextInput(if (de) "Bauernhof" else "Farm")
        clickText("5")
        compose.onNodeWithTag("suggest_go").performScrollTo().performClick()
        compose.waitUntilExists(t(R.string.suggest_check_title))
        // Show the words, not only the notice above them.
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText(farm.last().first))
        shot("6_suggest")
    }

    @Test
    fun s7_privacy() {
        launch()
        compose.clickByDescription(t(R.string.parent_area))
        clickText(t(R.string.parent_about))
        compose.waitUntilExists(t(R.string.about_h_summary))
        shot("7_privacy")
    }
}
