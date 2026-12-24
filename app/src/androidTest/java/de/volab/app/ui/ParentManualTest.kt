package de.volab.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.HiltAndroidTest
import de.volab.app.R
import de.volab.app.data.repo.LibraryRepository
import de.volab.app.data.secure.PinManager
import de.volab.app.ui.parent.Manual
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test

/** Kai, Dez. 2026: a manual for parents, the last entry in the parent area; chapters open one at a time. */
@HiltAndroidTest
class ParentManualTest : UiTestBase() {
    @Inject lateinit var pins: PinManager

    @Inject lateinit var library: LibraryRepository

    @Before
    fun seed(): Unit = runBlocking {
        pins.setPin("2580")
        pins.lock()
        library.addLearner("Ben")
        Unit
    }

    @Test
    fun manual_opensFromTheParentArea_andExplainsTheChecks() {
        launch()
        compose.waitUntilExists("Ben")
        compose.clickByDescription(str(R.string.parent_area))
        enterPin("2580")
        compose.clickByDescription(str(R.string.pin_confirm))
        clickText(str(R.string.parent_manual))

        compose.waitUntilExists(str(R.string.manual_intro))
        // Closed at first: titles only.
        assertThat(compose.onAllNodesWithTag("manual_checks_text").fetchSemanticsNodes()).isEmpty()

        compose.onNodeWithTag("manual_list").performScrollToNode(hasTestTag("manual_checks"))
        compose.onNodeWithTag("manual_checks").performClick()
        compose.onNodeWithTag("manual_checks_text").assertIsDisplayed()
        compose.waitUntilExists(str(R.string.manual_checks_text))

        // Opening another chapter closes the first one.
        compose.onNodeWithTag("manual_list").performScrollToNode(hasTestTag("manual_protect"))
        compose.onNodeWithTag("manual_protect").performClick()
        compose.waitUntilExists(str(R.string.manual_protect_text))
        assertThat(compose.onAllNodesWithTag("manual_checks_text").fetchSemanticsNodes()).isEmpty()

        // FAQ: every question is its own heading, its answer below.
        compose.onNodeWithTag("manual_list").performScrollToNode(hasTestTag("manual_faq"))
        compose.onNodeWithTag("manual_faq").performClick()
        compose.onNodeWithTag("manual_list").performScrollToNode(hasText(str(R.string.manual_faq_q5)))
        compose.onNode(hasText(str(R.string.manual_faq_q5)) and isHeading()).assertIsDisplayed()
        compose.waitUntilExists(str(R.string.manual_faq_a5))
    }

    @Test
    fun fullVariant_explainsTheApiKeyAndSync() {
        val chapters = Manual.chapters()
        assertThat(chapters.flatMap { it.body }).contains(R.string.manual_ai_key_text)
        assertThat(chapters.map { it.key }).containsAtLeast("checks", "protect", "sync", "duel", "faq")
        assertThat(chapters.map { it.key }).containsNoDuplicates()
    }
}
