package de.volab.app.ui

import android.os.SystemClock
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.rule.GrantPermissionRule
import dagger.hilt.android.testing.HiltAndroidTest
import de.volab.app.R
import de.volab.app.TestDuel
import de.volab.app.data.repo.LibraryRepository
import de.volab.app.data.settings.SettingsRepository
import de.volab.app.duel.game.DuelModeKind
import de.volab.app.duel.game.DuelOptions
import de.volab.app.duel.game.DuelVocab
import de.volab.app.duel.net.DuelTiming
import de.volab.app.duel.net.MonoClock
import de.volab.app.duel.session.DuelGame
import de.volab.app.duel.session.DuelGuestSession
import de.volab.app.duel.session.DuelHostSession
import de.volab.app.duel.session.Peer
import de.volab.app.duel.session.SessionState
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * Addendum 02: the duel UI, with the other device simulated in the test (a real session over loopback sockets).
 * No Wi-Fi, no internet.
 */
@HiltAndroidTest
class DuelTest : UiTestBase() {
    @get:Rule(order = 2)
    val permission: GrantPermissionRule = GrantPermissionRule.grant(LOCAL_NETWORK_PERMISSION)

    @Inject lateinit var library: LibraryRepository

    @Inject lateinit var settings: SettingsRepository

    private val other = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val clock = MonoClock { SystemClock.elapsedRealtime() }
    private val words = listOf("Hund" to "dog", "Katze" to "cat", "Haus" to "house", "Baum" to "tree", "Buch" to "book", "Tisch" to "table")

    @Before
    fun seed() = runBlocking {
        TestDuel.reset()
        settings.setOnboardingDone()
        val learner = library.addLearner("Ella")
        val lang = library.addLanguage(learner, "de", "en", "Englisch")
        val batch = library.addBatch(lang, "Tiere")
        words.forEach { (s, t) -> library.addVocab(batch, s, t) }
    }

    @After
    fun stopOther() = other.cancel()

    private fun openLobby() {
        launch()
        clickText("Ella")
        compose.clickByDescription(str(R.string.duel_open))
        compose.waitUntilExists(str(R.string.duel_privacy_title))
    }

    /** Setup is a lazy list: scroll the item into view first. */
    private fun scrollClick(text: String) {
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(text))
        clickText(text)
    }

    private fun answerFor(prompt: String) = words.first { it.first == prompt }.second

    /** Waits for the host's question on screen, then taps the right choice. */
    private fun tapRightAnswer() {
        compose.waitUntil(15_000) { compose.onAllNodesWithTag("duel_prompt").fetchSemanticsNodes().isNotEmpty() }
        val prompt = compose.onAllNodesWithTag("duel_prompt").fetchSemanticsNodes().first()
            .config[SemanticsProperties.Text].joinToString { it.text }
        compose.onNode(hasText(answerFor(prompt)) and hasClickAction()).performClick()
    }

    @Test
    fun host_guestAsksToJoin_hostAnswersAndWins_thenRematchAndHistory() {
        openLobby()
        clickText(str(R.string.duel_create))
        // Quick duel (default) with 3 words.
        scrollClick(str(R.string.duel_mode_quick))
        scrollClick("5")
        scrollClick(str(R.string.duel_setup_start))
        compose.waitUntilExists(str(R.string.duel_waiting_guest))
        compose.waitUntilExists(str(R.string.duel_waiting_name, TestDuel.DEVICE_NAME))
        // Waiting must not let the display go dark: the system would freeze the app (Kai, Dez. 2026).
        assertTrue(screenKeptOn())

        val guest = DuelGuestSession(other, Peer("Gast-Tablet", 3), "test", clock)
        guest.join(runBlocking { withTimeout(5_000) { TestDuel.hosts.first { it.isNotEmpty() } }.first() })
        compose.waitUntilExists(str(R.string.duel_request_title, "Gast-Tablet"))
        clickText(str(R.string.duel_request_accept))
        // Announcement ends once the guest is in.
        compose.waitUntil(5_000) { TestDuel.hosts.value.isEmpty() }

        repeat(5) {
            tapRightAnswer()
            compose.waitUntil(10_000) { compose.onAllNodes(hasText(str(R.string.duel_fb_correct))).fetchSemanticsNodes().isNotEmpty() }
        }
        compose.waitUntilExists(str(R.string.duel_result_won))
        // The game screen is gone, the result (waiting for a rematch) still keeps the display on.
        assertTrue(screenKeptOn())
        val guestResult = runBlocking { withTimeout(5_000) { guest.state.first { it is SessionState.Over } } } as SessionState.Over
        assertEquals(0, guestResult.result.winner)
        assertEquals(5, guestResult.result.players[0].score)

        // Rematch: the same guest, a new game.
        clickText(str(R.string.duel_rematch))
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("duel_prompt").fetchSemanticsNodes().isNotEmpty() }
        // Quit: confirm, the guest is told, the history shows the first game.
        compose.clickByDescription(str(R.string.action_back))
        clickText(str(R.string.duel_leave))
        runBlocking { withTimeout(5_000) { guest.state.first { it is SessionState.Ended } } }
        compose.waitUntilExists(str(R.string.duel_history))
        compose.waitUntilExists(str(R.string.duel_history_line, str(R.string.duel_mode_quick), "Gast-Tablet"))
        assertFalse(screenKeptOn())
    }

    @Test
    fun guest_joinsListedGame_playsAndSavesTheWords() {
        val spanish = listOf(DuelVocab("Hund", "perro"), DuelVocab("Katze", "gato"), DuelVocab("Haus", "casa"), DuelVocab("Baum", "árbol"))
        val host = DuelHostSession(other, Peer("Host-Handy", 5), "test", TestDuel.discovery, clock, DuelTiming())
        host.start(DuelGame(DuelOptions(mode = DuelModeKind.QUICK, rounds = 2), spanish, "de", "es"))
        openLobby()
        clickText(str(R.string.duel_join))
        compose.waitUntilExists("Host-Handy")
        assertTrue(screenKeptOn())
        clickText("Host-Handy")
        compose.waitUntilExists(str(R.string.duel_asking, "Host-Handy"))
        runBlocking { withTimeout(5_000) { host.state.first { it is SessionState.JoinRequest } } }
        host.accept()

        repeat(2) {
            compose.waitUntil(15_000) { compose.onAllNodesWithTag("duel_prompt").fetchSemanticsNodes().isNotEmpty() }
            val prompt = compose.onAllNodesWithTag("duel_prompt").fetchSemanticsNodes().first()
                .config[SemanticsProperties.Text].joinToString { it.text }
            compose.onNode(hasText(spanish.first { it.source == prompt }.target) and hasClickAction()).performClick()
            compose.waitUntil(10_000) { compose.onAllNodes(hasText(str(R.string.duel_fb_correct))).fetchSemanticsNodes().isNotEmpty() }
        }
        compose.waitUntilExists(str(R.string.duel_result_won))
        compose.waitUntilExists(str(R.string.duel_result_guest_wait, "Host-Handy"))

        clickText(str(R.string.duel_save_words))
        clickText(str(R.string.action_save))
        compose.waitUntilExists(plural(R.plurals.duel_saved, 4))
        // A new language German → Spanish with a list "Duell mit Host-Handy".
        val saved = runBlocking {
            val learner = library.observeLearners().first().first()
            val lang = library.getLanguages(learner.id).first { it.targetLocale == "es" }
            library.getVocabForLanguage(lang.id).map { it.sourceText to it.targetText }
        }
        assertEquals(spanish.map { it.source to it.target }.toSet(), saved.toSet())
        assertTrue(saved.size == 4)
    }
}
