package de.volab.app.ui

import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.HiltAndroidTest
import de.volab.app.R
import de.volab.app.data.repo.LibraryRepository
import de.volab.app.data.secure.PinManager
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test

@HiltAndroidTest
class ParentGateTest : UiTestBase() {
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
    fun wrongPin_isRejected_correctPin_opensParentArea() {
        launch()
        compose.waitUntilExists("Ben")
        compose.clickByDescription(str(R.string.parent_area))

        enterPin("1111")
        compose.clickByDescription(str(R.string.pin_confirm))
        compose.waitUntilExists(plural(R.plurals.pin_wrong, PinManager.FREE_ATTEMPTS - 1))

        enterPin("2580")
        compose.clickByDescription(str(R.string.pin_confirm))
        compose.waitUntilExists(str(R.string.parent_learners))
    }

    /** Addendum 01: the PIN is optional and can be removed again; then Settings open without it. */
    @Test
    fun removingThePin_opensSettingsWithoutPin() {
        launch()
        compose.waitUntilExists("Ben")
        compose.clickByDescription(str(R.string.parent_area))
        enterPin("2580")
        compose.clickByDescription(str(R.string.pin_confirm))
        clickText(str(R.string.parent_security))
        clickText(str(R.string.pin_remove))
        // Confirm dialog: the second "PIN entfernen" is the confirm button.
        compose.waitUntilExists(str(R.string.pin_remove_text))
        compose.onAllNodes(androidx.compose.ui.test.hasText(str(R.string.pin_remove)) and androidx.compose.ui.test.hasClickAction())
            .onLast().performClick()
        compose.waitUntilExists(str(R.string.pin_set))
        assertThat(pins.hasPin.value).isFalse()

        // Leave and come back: no PIN screen.
        androidx.test.espresso.Espresso.pressBack()
        compose.waitForIdle()
        androidx.test.espresso.Espresso.pressBack()
        compose.waitUntilExists("Ben")
        compose.clickByDescription(str(R.string.parent_area))
        compose.waitUntilExists(str(R.string.parent_learners))
    }
}
