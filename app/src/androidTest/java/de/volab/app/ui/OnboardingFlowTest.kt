package de.volab.app.ui

import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import dagger.hilt.android.testing.HiltAndroidTest
import de.volab.app.R
import de.volab.app.data.secure.SecretStore
import javax.inject.Inject
import org.junit.Assert.assertTrue
import org.junit.Test

@HiltAndroidTest
class OnboardingFlowTest : UiTestBase() {
    @Inject lateinit var secrets: SecretStore

    @Test
    fun firstStart_setsPin_createsLearner_showsHome() {
        launch()
        clickText(str(R.string.onboarding_start))

        // PIN must be entered twice; a mismatch restarts the choice.
        enterPin("1357")
        compose.clickByDescription(str(R.string.pin_confirm))
        enterPin("1357")
        compose.clickByDescription(str(R.string.pin_confirm))

        // Emulators have no enrolled biometrics, so the flow goes straight to the learner step.
        compose.waitUntilExists(str(R.string.onboarding_learner_title))
        compose.onNodeWithText(str(R.string.label_name)).performTextInput("Mia")
        clickText(str(R.string.action_continue))

        compose.waitUntilExists("Mia")
        assertTrue(secrets.hasPin.value)
    }

    @Test
    fun pinMismatch_showsError() {
        launch()
        clickText(str(R.string.onboarding_start))
        enterPin("1357")
        compose.clickByDescription(str(R.string.pin_confirm))
        enterPin("2468")
        compose.clickByDescription(str(R.string.pin_confirm))
        compose.waitUntilExists(str(R.string.pin_mismatch))
    }
}
