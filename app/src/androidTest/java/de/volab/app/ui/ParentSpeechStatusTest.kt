package de.volab.app.ui

import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.HiltAndroidTest
import de.volab.app.FakeVoice
import de.volab.app.R
import de.volab.app.data.repo.LibraryRepository
import de.volab.app.data.secure.PinManager
import de.volab.app.speech.OnDeviceStatus
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test

/** Parent area → privacy: shows the on-device speech status per language; a parent starts the download. */
@HiltAndroidTest
class ParentSpeechStatusTest : UiTestBase() {
    @Inject lateinit var pins: PinManager

    @Inject lateinit var library: LibraryRepository

    @Before
    fun seed(): Unit = runBlocking {
        pins.setPin("2580")
        pins.lock()
        val learner = library.addLearner("Ben")
        library.addLanguage(learner, "de", "en", "Englisch")
        Unit
    }

    @Test
    fun missingPack_canBeDownloadedByAParent() {
        FakeVoice.status["en"] = OnDeviceStatus.DOWNLOADABLE
        launch()
        compose.waitUntilExists("Ben")
        compose.clickByDescription(str(R.string.parent_area))
        enterPin("2580")
        compose.clickByDescription(str(R.string.pin_confirm))
        clickText(str(R.string.parent_privacy))

        compose.waitUntilExists(str(R.string.speech_local_downloadable))
        compose.waitUntilExists(str(R.string.speech_local_installed)) // German is ready
        assertThat(FakeVoice.downloads).isEmpty() // nothing happens without the parent
        clickText(str(R.string.speech_local_download))
        compose.waitUntilExists(str(R.string.speech_local_downloading))
        assertThat(FakeVoice.downloads).containsExactly("en")
    }
}
