package de.volab.app.ui

import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import dagger.hilt.android.testing.HiltAndroidTest
import de.volab.app.R
import de.volab.app.data.secure.SecretStore
import javax.inject.Inject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Addendum 01: first start needs no PIN; a short hint offers one, and Settings open without it. */
@HiltAndroidTest
class OnboardingFlowTest : UiTestBase() {
    @Inject lateinit var secrets: SecretStore

    @Test
    fun firstStart_withoutPin_createsLearner_settingsOpenWithoutPin() {
        launch()
        clickText(str(R.string.onboarding_start))
        compose.waitUntilExists(str(R.string.onboarding_learner_title))
        compose.onNodeWithText(str(R.string.label_name)).performTextInput("Mia")
        clickText(str(R.string.action_continue))

        // Skippable PIN hint.
        compose.waitUntilExists(str(R.string.onboarding_pin_hint))
        clickText(str(R.string.onboarding_pin_hint_skip))

        compose.waitUntilExists("Mia")
        assertFalse(secrets.hasPin.value)

        // No PIN set: Settings open directly.
        compose.clickByDescription(str(R.string.parent_area))
        compose.waitUntilExists(str(R.string.parent_learners))
    }

    @Test
    fun pinCanBeSetFromTheHint() {
        launch()
        clickText(str(R.string.onboarding_start))
        clickText(str(R.string.action_later))
        compose.waitUntilExists(str(R.string.onboarding_pin_hint))
        clickText(str(R.string.pin_set))

        enterPin("1357")
        compose.clickByDescription(str(R.string.pin_confirm))
        enterPin("1357")
        compose.clickByDescription(str(R.string.pin_confirm))

        // Emulators have no enrolled biometrics, so the flow ends on Home (empty: no learner was added).
        compose.waitUntilExists(str(R.string.home_empty))
        assertTrue(secrets.hasPin.value)
    }

    @Test
    fun pinMismatch_showsError() {
        launch()
        clickText(str(R.string.onboarding_start))
        clickText(str(R.string.action_later))
        clickText(str(R.string.pin_set))
        enterPin("1357")
        compose.clickByDescription(str(R.string.pin_confirm))
        enterPin("2468")
        compose.clickByDescription(str(R.string.pin_confirm))
        compose.waitUntilExists(str(R.string.pin_mismatch))
    }
}
