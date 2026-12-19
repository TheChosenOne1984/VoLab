package de.volab.app.ui

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.HiltAndroidTest
import de.volab.app.R
import de.volab.app.data.repo.LibraryRepository
import de.volab.app.data.secure.PinManager
import de.volab.app.ui.common.AppLanguage
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test

/** Settings → App language: German and English switch the texts at once; "same as device" goes back. */
@HiltAndroidTest
class AppLanguageSwitchTest : UiTestBase() {
    @Inject lateinit var pins: PinManager

    @Inject lateinit var library: LibraryRepository

    private fun resetLanguage() = InstrumentationRegistry.getInstrumentation().runOnMainSync {
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList())
    }

    private fun inLocale(locale: Locale, @StringRes id: Int): String {
        val config = Configuration(context.resources.configuration).apply { setLocale(locale) }
        return context.createConfigurationContext(config).getString(id)
    }

    @Before
    fun seed(): Unit = runBlocking {
        resetLanguage()
        pins.setPin("2580")
        pins.lock()
        library.addLearner("Ben")
        Unit
    }

    @After
    fun reset() = resetLanguage()

    @Test
    fun switchGermanEnglishAndBack() {
        launch()
        compose.waitUntilExists("Ben")
        compose.clickByDescription(str(R.string.parent_area))
        enterPin("2580")
        compose.clickByDescription(str(R.string.pin_confirm))
        clickText(str(R.string.parent_language))
        compose.waitUntilExists(str(R.string.app_language_system_desc))

        clickText(str(R.string.app_language_de))
        compose.waitUntilExists(inLocale(Locale.GERMAN, R.string.app_language_system_desc))
        compose.waitUntilExists(inLocale(Locale.GERMAN, R.string.parent_language))
        assertThat(AppLanguage.choice()).isEqualTo(AppLanguage.Choice.GERMAN)
        assertThat(AppLanguage.uiLocale.language).isEqualTo("de")

        clickText(str(R.string.app_language_en))
        compose.waitUntilExists(inLocale(Locale.ENGLISH, R.string.app_language_system_desc))
        assertThat(AppLanguage.choice()).isEqualTo(AppLanguage.Choice.ENGLISH)

        clickText(inLocale(Locale.ENGLISH, R.string.app_language_system))
        compose.waitUntil(10_000) { AppLanguage.choice() == AppLanguage.Choice.SYSTEM }
    }
}
