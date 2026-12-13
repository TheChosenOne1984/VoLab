package de.volab.app.ui

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performTextReplacement
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.Intents.intending
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.HiltAndroidTest
import de.volab.app.R
import de.volab.app.data.repo.LibraryRepository
import de.volab.app.data.secure.PinManager
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test

/**
 * Import review via CSV: the system file picker is stubbed with Espresso-Intents, so the test
 * covers review → duplicate marking → save without any system UI or network.
 */
@HiltAndroidTest
class ImportReviewTest : UiTestBase() {
    @Inject lateinit var pins: PinManager

    @Inject lateinit var library: LibraryRepository

    private var languageId = 0L

    @Before
    fun seed(): Unit = runBlocking {
        pins.setPin("2580")
        pins.lock()
        val learner = library.addLearner("Ella")
        languageId = library.addLanguage(learner, "de", "en", "Englisch")
        val batch = library.addBatch(languageId, "Tiere")
        library.addVocab(batch, "Hund", "dog")
        Intents.init()
        val csv = File(context.cacheDir, "import-test.csv").apply {
            writeText("source;target;alternatives;notes\r\nHund;dog;;\r\nKatze;cat;;\r\nMaus;mouse;;\r\n")
        }
        intending(hasAction(Intent.ACTION_OPEN_DOCUMENT)).respondWith(
            Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(Uri.fromFile(csv))),
        )
        Unit
    }

    @After
    fun releaseIntents() = Intents.release()

    @Test
    fun csvImport_marksDuplicate_savesOnlyNewWords() {
        launch()
        clickText("Ella")
        clickText("Englisch")
        clickText(str(R.string.import_title))
        clickText(str(R.string.import_csv))

        // Review: "Hund – dog" already exists and is excluded by default, so only 2 are saved.
        compose.waitUntilExists(str(R.string.review_title))
        clickText(plural(R.plurals.review_save, 2))
        compose.waitUntilExists(plural(R.plurals.import_saved, 2))

        val words = runBlocking { library.getVocabForLanguage(languageId) }.map { it.sourceText }
        assertThat(words).containsExactly("Hund", "Katze", "Maus")
    }

    @Test
    fun tappingARowOpensTheEditor_changesAreSaved() {
        launch()
        clickText("Ella")
        clickText("Englisch")
        clickText(str(R.string.import_title))
        clickText(str(R.string.import_csv))

        compose.waitUntilExists(str(R.string.review_title))
        clickText("Katze")
        compose.waitUntilExists(str(R.string.review_edit_row))
        compose.onNode(hasText("cat") and hasSetTextAction()).performTextReplacement("kitten")
        clickText(str(R.string.action_done))
        compose.waitUntilExists("kitten")
        clickText(plural(R.plurals.review_save, 2))
        compose.waitUntilExists(plural(R.plurals.import_saved, 2))

        val targets = runBlocking { library.getVocabForLanguage(languageId) }.map { it.targetText }
        assertThat(targets).containsExactly("dog", "kitten", "mouse")
    }
}
