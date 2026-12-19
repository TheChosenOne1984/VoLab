package de.volab.app.ui.common

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import de.volab.app.R
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Kai: German when the device is German, otherwise English. */
@RunWith(AndroidJUnit4::class)
class AppLanguageTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun texts() = context.getString(R.string.app_language_tag) to context.getString(R.string.parent_language)

    @Test
    @Config(qualifiers = "de-rDE")
    fun germanDevice_german() {
        assertThat(texts()).isEqualTo("de" to "Sprache der App")
    }

    @Test
    @Config(qualifiers = "de-rAT")
    fun austrianGerman_german() {
        assertThat(texts().first).isEqualTo("de")
    }

    @Test
    @Config(qualifiers = "fr-rFR")
    fun otherLanguage_english() {
        assertThat(texts()).isEqualTo("en" to "App language")
    }

    @Test
    @Config(qualifiers = "en-rUS")
    fun english_english() {
        assertThat(texts().first).isEqualTo("en")
    }

    @Test
    fun storedTags_mapToChoices() {
        assertThat(AppLanguage.fromTag(null)).isEqualTo(AppLanguage.Choice.SYSTEM)
        assertThat(AppLanguage.fromTag("de")).isEqualTo(AppLanguage.Choice.GERMAN)
        assertThat(AppLanguage.fromTag("en")).isEqualTo(AppLanguage.Choice.ENGLISH)
        // Set outside VoLab (system settings) to a language VoLab does not have: shown as "same as device".
        assertThat(AppLanguage.fromTag("fr")).isEqualTo(AppLanguage.Choice.SYSTEM)
    }
}
