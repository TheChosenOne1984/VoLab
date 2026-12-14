package de.volab.app.ui

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.Intents.intended
import androidx.test.espresso.intent.Intents.intending
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.espresso.intent.matcher.IntentMatchers.hasExtra
import androidx.test.espresso.intent.matcher.IntentMatchers.hasType
import androidx.test.espresso.intent.matcher.IntentMatchers.toPackage
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.HiltAndroidTest
import de.volab.app.R
import de.volab.app.data.repo.LibraryRepository
import de.volab.app.data.secure.PinManager
import de.volab.app.data.settings.AiProfile
import de.volab.app.data.settings.PrivacyMode
import de.volab.app.data.settings.SettingsRepository
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.hamcrest.Matchers.allOf
import org.hamcrest.Matchers.anyOf
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.equalTo
import org.junit.After
import org.junit.Before
import org.junit.Test

/**
 * "Own AI app": photo → crop → preview → parent PIN → hand-over to an AI app → paste the AI's answer →
 * review → save. VoLab sends nothing itself (the fake extractor is never used). Needs Gemini on the test device
 * (preinstalled on Google APIs emulator images).
 */
@HiltAndroidTest
class AiAppHandoffTest : UiTestBase() {
    @Inject lateinit var pins: PinManager

    @Inject lateinit var library: LibraryRepository

    @Inject lateinit var settings: SettingsRepository

    private var languageId = 0L

    @Before
    fun seed(): Unit = runBlocking {
        pins.setPin("2580")
        pins.lock()
        val learner = library.addLearner("Ella")
        library.setOnlineImportAllowed(learner, true)
        languageId = library.addLanguage(learner, "de", "en", "Englisch")
        library.addBatch(languageId, "Tiere")
        settings.setAiConsent(true)
        settings.setPrivacyMode(PrivacyMode.TEXT_ONLY)
        settings.setAiProfile(AiProfile.APP)

        // A small "vocabulary list" picture instead of the system photo picker.
        val bmp = Bitmap.createBitmap(800, 400, Bitmap.Config.ARGB_8888).apply {
            Canvas(this).apply {
                drawColor(Color.WHITE)
                val p = Paint().apply {
                    color = Color.BLACK
                    textSize = 56f
                    isAntiAlias = true
                }
                drawText("Hund      dog", 60f, 150f, p)
                drawText("Katze     cat", 60f, 280f, p)
            }
        }
        val file = File(context.cacheDir, "list.png").apply { outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        Intents.init()
        // Gemini is preinstalled on the emulator image: catch the hand-over instead of opening it.
        intending(toPackage(GEMINI)).respondWith(Instrumentation.ActivityResult(Activity.RESULT_OK, null))
        intending(
            anyOf(hasAction(MediaStore.ACTION_PICK_IMAGES), hasAction(Intent.ACTION_OPEN_DOCUMENT), hasAction(Intent.ACTION_GET_CONTENT)),
        )
            .respondWith(Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(Uri.fromFile(file))))
        Unit
    }

    private companion object {
        const val GEMINI = "com.google.android.apps.bard"
    }

    @After
    fun releaseIntents() = Intents.release()

    @Test
    fun handOver_pasteAnswer_reviewAndSave() {
        launch()
        clickText("Ella")
        clickText("Englisch")
        clickText(str(R.string.import_title))
        // Addendum 01: offline is the default; the AI app counts as online AI.
        clickText(str(R.string.import_mode_online))
        clickText(str(R.string.import_gallery))
        clickText(str(R.string.crop_confirm))

        // Preview: the button says where it goes.
        clickText(str(R.string.preview_to_app))
        compose.waitUntilExists(str(R.string.handoff_title))

        // Hand over: parents only. A wrong PIN does not open anything.
        clickText(str(R.string.handoff_open))
        compose.waitUntilExists(str(R.string.handoff_pin_text))
        enterPin("1111")
        compose.clickByDescription(str(R.string.pin_confirm))
        compose.waitUntilExists(plural(R.plurals.pin_wrong, 4))
        assertThat(Intents.getIntents().none { it.action == Intent.ACTION_SEND }).isTrue()
        enterPin("2580")
        compose.clickByDescription(str(R.string.pin_confirm))
        compose.waitUntilExists(str(R.string.handoff_pick_app))
        compose.waitUntilExists("Gemini", substring = true)
        compose.onNode(hasText("Gemini", substring = true)).performClick()
        intended(
            allOf(
                hasAction(Intent.ACTION_SEND),
                toPackage(GEMINI),
                hasType("text/plain"),
                hasExtra(equalTo(Intent.EXTRA_TEXT), containsString("vocabulary")),
            ),
        )
        // The instruction waits in the clipboard, and the screen says so clearly (many apps take only the picture).
        compose.waitUntilExists(str(R.string.handoff_clip_title))
        compose.waitUntilExists(str(R.string.handoff_copy_again))
        val clip = InstrumentationRegistry.getInstrumentation().run {
            var text = ""
            runOnMainSync {
                val cm = targetContext.getSystemService(android.content.ClipboardManager::class.java)
                text = cm.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
            }
            text
        }
        assertThat(clip).contains("vocabulary")
        // The parent area was not unlocked by this.
        assertThat(pins.unlocked.value).isFalse()

        // Something that is not an answer: clear message, stays on the step.
        val field = compose.onNode(hasSetTextAction())
        field.performTextReplacement("Sorry, I cannot read this.")
        clickText(str(R.string.action_continue))
        compose.waitUntilExists(str(R.string.handoff_answer_unreadable))

        field.performTextReplacement(
            "Here you go:\n```json\n{\"sourceLocale\":\"de\",\"targetLocale\":\"en\",\"items\":[" +
                "{\"source\":\"Hund\",\"target\":\"dog\",\"alternatives\":[],\"notes\":\"\"}," +
                "{\"source\":\"Katze\",\"target\":\"cat\",\"alternatives\":[],\"notes\":\"\"}]}\n```",
        )
        clickText(str(R.string.action_continue))
        compose.waitUntilExists(str(R.string.review_title))
        clickText(plural(R.plurals.review_save, 2))
        compose.waitUntilExists(plural(R.plurals.import_saved, 2))

        val words = runBlocking { library.getVocabForLanguage(languageId) }.map { it.targetText }
        assertThat(words).containsExactly("dog", "cat")
    }
}
