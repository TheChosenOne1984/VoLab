package de.volab.app.ui

import android.app.Activity
import android.app.Instrumentation
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.Intents.intending
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.rule.GrantPermissionRule
import dagger.hilt.android.testing.HiltAndroidTest
import de.volab.app.R
import de.volab.app.TestDuel
import de.volab.app.TestQr
import de.volab.app.data.repo.LibraryRepository
import de.volab.app.data.settings.SettingsRepository
import de.volab.app.duel.net.DuelHost
import de.volab.app.duel.session.Peer
import de.volab.app.share.QrImageReader
import de.volab.app.share.QrImages
import de.volab.app.share.QrTransfer
import de.volab.app.share.ShareList
import de.volab.app.share.SharePackage
import de.volab.app.share.ShareReceiver
import de.volab.app.share.ShareSender
import de.volab.app.share.ShareWord
import de.volab.app.ui.duel.LOCAL_NETWORK_PERMISSION
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.hamcrest.Matchers.anyOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Passing words between devices: QR codes via a fake camera, Wi-Fi via loopback sockets. No network. */
@HiltAndroidTest
class ShareTest : UiTestBase() {
    @get:Rule(order = 2)
    val permission: GrantPermissionRule = GrantPermissionRule.grant(LOCAL_NETWORK_PERMISSION)

    @Inject lateinit var library: LibraryRepository

    @Inject lateinit var settings: SettingsRepository

    @Inject lateinit var imageReader: QrImageReader

    private val other = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var learner = 0L
    private var language = 0L

    @Before
    fun seed() = runBlocking<Unit> {
        TestDuel.reset()
        while (TestQr.codes.tryReceive().isSuccess) Unit
        settings.setOnboardingDone()
        learner = library.addLearner("Ella")
        language = library.addLanguage(learner, "de", "en", "Englisch")
        val batch = library.addBatch(language, "Tiere")
        library.addVocab(batch, "Hund", "dog")
        library.addVocab(batch, "Katze", "cat")
    }

    @After
    fun stopOther() = other.cancel()

    private fun openLearner() {
        launch()
        clickText("Ella")
    }

    private fun openShareSend() {
        openLearner()
        clickText("Englisch")
        compose.clickByDescription(str(R.string.share_send_open))
        compose.waitUntilExists(str(R.string.share_send_intro))
    }

    private fun wordsOf(languageId: Long) = runBlocking { library.getVocabForLanguage(languageId).map { it.sourceText to it.targetText } }

    @Test
    fun send_showsQrCode() {
        openShareSend()
        compose.waitUntilExists(plural(R.plurals.share_qr_count, 1))
        clickText(str(R.string.share_send_qr))
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("share_qr").fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodesWithTag("share_qr").assertCountEquals(1)
        compose.onNodeWithTag("share_qr").assertWidthIsAtLeast(250.dp).assertHeightIsAtLeast(250.dp)
    }

    @Test
    fun receive_isHiddenWhenImportIsOff() {
        runBlocking { library.setImportEnabled(learner, false) }
        openLearner()
        compose.waitUntilExists("Englisch")
        compose.onAllNodes(hasContentDescription(str(R.string.share_receive_open))).assertCountEquals(0)
    }

    @Test
    fun receive_scansSeveralCodes_turnsWordsAround_andSkipsKnownOnes() {
        // The other device learns English → German: the words arrive turned around for Ella's German → English.
        val many = (1..300).map { ShareWord("word$it-${it * 7919 % 1000}", "Wort$it-${it * 104729 % 1000}") }
        val pkg = SharePackage(
            src = "en",
            tgt = "de",
            lang = "English",
            lists = listOf(ShareList("Tiere", listOf(ShareWord("dog", "Hund"), ShareWord("bird", "Vogel"))), ShareList("Unit 5", many)),
        )
        val codes = QrTransfer.encode(pkg)
        assertTrue("needs several codes", codes.size > 1)
        openLearner()
        compose.clickByDescription(str(R.string.share_receive_open))
        clickText(str(R.string.share_receive_scan))
        codes.reversed().forEach { TestQr.codes.trySend(it) }
        compose.waitUntilExists(str(R.string.share_preview_qr))
        compose.waitUntilExists(plural(R.plurals.share_preview_new, 301), substring = true)
        compose.onNodeWithTag("share_save").performClick()
        compose.waitUntilExists(str(R.string.share_open_language))
        val words = wordsOf(language)
        assertEquals(2 + 301, words.size)
        assertTrue(words.contains("Vogel" to "bird"))
        assertEquals(1, words.count { it == ("Hund" to "dog") })
        val batches = runBlocking { library.getBatches(language) }.map { it.name }
        assertEquals(listOf("Tiere", "Unit 5"), batches) // same-named list filled up, not doubled
    }

    @Test
    fun receive_overWifi_fromATeacher() {
        val pkg =
            SharePackage(
                src = "de",
                tgt = "fr",
                lang = "Französisch",
                lists = listOf(ShareList("Lektion 1", listOf(ShareWord("Haus", "maison")))),
            )
        val teacher = ShareSender(other, Peer("Lehrer-Tablet", 2), "test", TestDuel.discovery, pkg)
        teacher.start()
        openLearner()
        compose.clickByDescription(str(R.string.share_receive_open))
        clickText(str(R.string.share_receive_wifi))
        compose.waitUntilExists("Lehrer-Tablet")
        clickText("Lehrer-Tablet")
        compose.waitUntilExists(str(R.string.share_receive_wait, "Lehrer-Tablet"))
        runBlocking { withTimeout(10_000) { teacher.receivers.first { it.size == 1 } } }
        teacher.sendAll()
        compose.waitUntilExists(str(R.string.share_preview_from, "Lehrer-Tablet"))
        // No French yet: a new language is created.
        compose.onNodeWithTag("share_save").performClick()
        compose.waitUntilExists(str(R.string.share_open_language))
        val fr = runBlocking { library.getLanguages(learner) }.first { it.targetLocale == "fr" }
        assertEquals("Französisch", fr.displayName)
        assertEquals(listOf("Haus" to "maison"), wordsOf(fr.id))
        runBlocking { withTimeout(10_000) { teacher.receivers.first { l -> l.single().status == ShareSender.Status.SAVED } } }
    }

    @Test
    fun send_overWifi_toTwoDevices() {
        openShareSend()
        clickText(str(R.string.share_send_wifi))
        compose.waitUntilExists(str(R.string.share_wifi_privacy_title))
        val host = runBlocking { withTimeout(10_000) { TestDuel.hosts.first { it.isNotEmpty() } }.single() }
        assertEquals(DuelHost.KIND_SHARE, host.kind)
        val a = ShareReceiver(other, Peer("Kind A", 1), "test").also { it.join(host) }
        val b = ShareReceiver(other, Peer("Kind B", 2), "test").also { it.join(host) }
        compose.waitUntilExists("Kind A")
        compose.waitUntilExists("Kind B")
        compose.onNodeWithTag("share_send_all").performClick()
        listOf(a, b).forEach { r ->
            val got = runBlocking {
                withTimeout(10_000) { r.state.first { it is ShareReceiver.State.Received } }
            } as ShareReceiver.State.Received
            assertEquals(listOf(ShareWord("Hund", "dog"), ShareWord("Katze", "cat")), got.pkg.lists.single().words)
            assertEquals("Tiere", got.pkg.lists.single().name)
        }
        a.finish(saved = true)
        compose.waitUntilExists(str(R.string.share_status_saved))
    }

    private fun addManyWords(n: Int) = runBlocking {
        val batch = library.addBatch(language, "Unit 7")
        (1..n).forEach { library.addVocab(batch, "Wort $it-${it * 7919 % 1000}", "word $it-${it * 104729 % 1000}") }
    }

    /** Real round trip: the PNGs handed to the share sheet are read back by ML Kit into the same words. */
    @Test
    fun send_asPictures_handsAllCodesToTheShareSheet() {
        addManyWords(200)
        Intents.init()
        try {
            intending(hasAction(Intent.ACTION_CHOOSER)).respondWith(Instrumentation.ActivityResult(Activity.RESULT_OK, null))
            openShareSend()
            compose.onNodeWithTag("share_images").performScrollTo().performClick()
            // Leaving the app: the grown-up check comes first (no PIN set here).
            passGrownUpCheck()
            compose.waitUntil(15_000) { Intents.getIntents().any { it.action == Intent.ACTION_CHOOSER } }
            val chooser = Intents.getIntents().first { it.action == Intent.ACTION_CHOOSER }

            @Suppress("DEPRECATION")
            val send = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
            assertEquals(Intent.ACTION_SEND_MULTIPLE, send.action)
            assertEquals("image/png", send.type)
            assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
            assertTrue(send.getStringExtra(Intent.EXTRA_TEXT)!!.contains("Englisch"))
            @Suppress("DEPRECATION")
            val uris = send.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)!!
            assertTrue("several pictures", uris.size > 1)
            val collector = QrTransfer.Collector()
            val codes = runBlocking { imageReader.read(uris) }
            assertEquals(uris.size, codes.size)
            val done = codes.map { collector.add(it) }.last() as QrTransfer.Collector.State.Done
            assertEquals(202, done.pkg.wordCount)
            assertEquals(listOf("Tiere", "Unit 7"), done.pkg.lists.map { it.name })
        } finally {
            Intents.release()
        }
    }

    @Test
    fun receive_fromPictures_readsAllCodesAndSaves() {
        val pkg = SharePackage(
            src = "de",
            tgt = "en",
            lang = "Englisch",
            lists = listOf(ShareList("Unit 9", (1..250).map { ShareWord("Ding $it-${it * 31 % 97}", "thing $it-${it * 17 % 89}") })),
        )
        val files = QrImages.write(context, QrTransfer.encode(pkg)) { i, n -> "Code $i/$n" }
        assertTrue(files.size > 1)
        val uris = files.map { FileProvider.getUriForFile(context, "${context.packageName}.share", it) }
        val result = Intent().apply {
            clipData =
                ClipData.newRawUri(null, uris.first()).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
        }
        Intents.init()
        try {
            intending(
                anyOf(
                    hasAction(MediaStore.ACTION_PICK_IMAGES),
                    hasAction(Intent.ACTION_OPEN_DOCUMENT),
                    hasAction(Intent.ACTION_GET_CONTENT),
                ),
            )
                .respondWith(Instrumentation.ActivityResult(Activity.RESULT_OK, result))
            openLearner()
            compose.clickByDescription(str(R.string.share_receive_open))
            clickText(str(R.string.share_receive_images))
            compose.waitUntil(30_000) { compose.onAllNodes(hasText(str(R.string.share_preview_qr))).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("share_save").performScrollTo().performClick()
            compose.waitUntilExists(str(R.string.share_open_language))
            assertEquals(2 + 250, wordsOf(language).size)
        } finally {
            Intents.release()
        }
    }
}
