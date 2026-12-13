package de.volab.app.ui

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
}
