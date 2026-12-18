package de.volab.app.ui

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.rule.GrantPermissionRule
import dagger.hilt.android.testing.HiltAndroidTest
import de.volab.app.R
import de.volab.app.TestDuel
import de.volab.app.TestQr
import de.volab.app.data.repo.LibraryRepository
import de.volab.app.data.settings.SettingsRepository
import de.volab.app.duel.net.DuelHost
import de.volab.app.duel.session.Peer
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
}
