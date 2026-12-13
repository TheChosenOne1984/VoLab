package de.volab.app.ui

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo

private const val TIMEOUT_MS = 10_000L

fun ComposeTestRule.waitUntilExists(text: String, substring: Boolean = false) {
    waitUntil(TIMEOUT_MS) { onAllNodes(hasText(text, substring = substring)).fetchSemanticsNodes().isNotEmpty() }
}

/** Clicks the node with the given content description (icon buttons). */
fun ComposeTestRule.clickByDescription(description: String) {
    waitUntil(TIMEOUT_MS) { onAllNodes(hasContentDescription(description)).fetchSemanticsNodes().isNotEmpty() }
    runCatching { onNode(hasContentDescription(description)).performScrollTo() }
    onNode(hasContentDescription(description)).performClick()
}
