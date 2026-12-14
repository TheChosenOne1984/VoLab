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
import androidx.compose.ui.test.hasText
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.Intents.intending
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.HiltAndroidTest
import de.volab.app.FakeOnDeviceAi
import de.volab.app.R
import de.volab.app.data.repo.LibraryRepository
import de.volab.app.data.secure.PinManager
import de.volab.app.data.settings.SettingsRepository
import de.volab.app.domain.offline.OnDeviceAiStatus
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.hamcrest.Matchers.anyOf
import org.junit.After
import org.junit.Before
import org.junit.Test

/**
 * Addendum 01 M4a end to end: photo → crop → real ML Kit text recognition and language identification on the
 * device → review → save. No AI service is set up; the fake extractor would fail the test if it were called.
 */
@HiltAndroidTest
class OfflineImportTest : UiTestBase() {
    @Inject lateinit var pins: PinManager

    @Inject lateinit var library: LibraryRepository

    @Inject lateinit var settings: SettingsRepository

    private var languageId = 0L

    @Before
    fun seed(): Unit = runBlocking {
        pins.setPin("2580")
        pins.lock()
        val learner = library.addLearner("Ella")
        languageId = library.addLanguage(learner, "de", "en", "Englisch")
        library.addBatch(languageId, "Tiere")

        // Two-column vocabulary sheet with a header line; English words on the left would be wrong.
        val bmp = Bitmap.createBitmap(1000, 760, Bitmap.Config.ARGB_8888).apply {
            Canvas(this).apply {
                drawColor(Color.WHITE)
                val p = Paint().apply {
                    color = Color.BLACK
                    textSize = 52f
                    isAntiAlias = true
                }
                drawText("Unit 2", 60f, 90f, p)
                listOf("Hund" to "dog", "Katze" to "cat", "Haus" to "house", "Schule" to "school", "Freund" to "friend")
                    .forEachIndexed { i, (de, en) ->
                        drawText(de, 60f, 200f + i * 110f, p)
                        drawText(en, 560f, 200f + i * 110f, p)
                    }
            }
        }
        val file = File(context.cacheDir, "sheet.png").apply { outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        Intents.init()
        intending(
            anyOf(hasAction(MediaStore.ACTION_PICK_IMAGES), hasAction(Intent.ACTION_OPEN_DOCUMENT), hasAction(Intent.ACTION_GET_CONTENT)),
        )
            .respondWith(Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(Uri.fromFile(file))))
        Unit
    }

    @After
    fun releaseIntents() = Intents.release()

    private fun openPhoto() {
        launch()
        clickText("Ella")
        clickText("Englisch")
        clickText(str(R.string.import_title))
        clickText(str(R.string.import_gallery))
        clickText(str(R.string.crop_confirm))
    }

    private fun waitFor(text: String) = compose.waitUntil(30_000) { compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }

    /** Tier 2: the (fake) on-device model reads the real ML Kit scan again; its answer is checked against the scan. */
    @Test
    fun onDeviceAi_refinesTheScan() {
        FakeOnDeviceAi.status = OnDeviceAiStatus.READY
        FakeOnDeviceAi.answer = """{"sourceLocale":"de","targetLocale":"en","items":[""" +
            listOf("Hund" to "dog", "Katze" to "cat", "Haus" to "house", "Schule" to "school", "Freund" to "friend")
                .joinToString(",") { (s, t) -> """{"source":"$s","target":"$t","alternatives":[],"notes":""}""" } + "]}"
        openPhoto()
        waitFor(str(R.string.review_tier_ondevice))
        compose.waitUntilExists("Freund")
        // The model got the recognised lines from ML Kit, not invented input.
        assertThat(FakeOnDeviceAi.prompts.single()).contains("Hund")
    }

    /** Waiting for the on-device model can be skipped; then the rule-based result is shown. */
    @Test
    fun onDeviceAi_canBeSkipped() {
        FakeOnDeviceAi.status = OnDeviceAiStatus.READY
        FakeOnDeviceAi.gate = CompletableDeferred()
        openPhoto()
        waitFor(str(R.string.import_analyzing_ai))
        clickText(str(R.string.import_analyzing_skip))
        waitFor(str(R.string.review_tier_offline))
        compose.waitUntilExists("Hund")
    }

    /** Switched off in the settings: the model is not even asked. */
    @Test
    fun onDeviceAi_switchedOff_isNotUsed(): Unit = runBlocking {
        settings.setOnDeviceAi(false)
        FakeOnDeviceAi.status = OnDeviceAiStatus.READY
        openPhoto()
        waitFor(str(R.string.review_tier_offline))
        assertThat(FakeOnDeviceAi.prompts).isEmpty()
    }

    @Test
    fun photo_isRecognisedOnTheDevice_reviewedAndSaved() {
        launch()
        clickText("Ella")
        clickText("Englisch")
        clickText(str(R.string.import_title))
        compose.waitUntilExists(str(R.string.import_offline_short))
        clickText(str(R.string.import_gallery))
        clickText(str(R.string.crop_confirm))

        // No preview "this will be sent": nothing leaves the device.
        compose.waitUntil(30_000) { compose.onAllNodes(hasText(str(R.string.review_tier_offline))).fetchSemanticsNodes().isNotEmpty() }
        compose.waitUntilExists("Hund")
        compose.waitUntilExists("dog")
        compose.waitUntilExists("Freund")

        clickText(plural(R.plurals.review_save, 5))
        compose.waitUntilExists(plural(R.plurals.import_saved, 5))
        val saved = runBlocking { library.getVocabForLanguage(languageId) }.map { it.sourceText to it.targetText }
        assertThat(saved).containsAtLeast("Hund" to "dog", "Katze" to "cat", "Freund" to "friend")
    }
}
