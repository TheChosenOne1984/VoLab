package de.volab.app.ui.common

import android.content.res.Resources
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import de.volab.app.R
import java.util.Locale

/**
 * The language of VoLab's own texts: German or English. Kai: German when the device is set to German, otherwise
 * English; changeable in the settings.
 *
 * "Same as device" is Android's normal resource choice (values/ is English, values-de/ German). A fixed choice uses
 * Android's per-app language: from Android 13 the system stores it (and shows it under Settings → Apps → Language),
 * before that AppCompat stores it in the app's files (`autoStoreLocales` in the manifest).
 */
object AppLanguage {
    enum class Choice(val tag: String?) {
        SYSTEM(null),
        GERMAN("de"),
        ENGLISH("en"),
    }

    /** Language the texts on screen are in right now; set by MainActivity from the resources it got. */
    @Volatile
    var uiLocale: Locale = Locale.ENGLISH
        private set

    fun update(resources: Resources) {
        uiLocale = Locale.forLanguageTag(resources.getString(R.string.app_language_tag))
    }

    fun choice(): Choice = fromTag(AppCompatDelegate.getApplicationLocales().takeIf { !it.isEmpty }?.get(0)?.language)

    /** Applies at once: Android recreates the screen with the new texts. */
    fun set(choice: Choice) {
        if (choice == choice()) return
        AppCompatDelegate.setApplicationLocales(
            choice.tag?.let { LocaleListCompat.forLanguageTags(it) } ?: LocaleListCompat.getEmptyLocaleList(),
        )
    }

    /** A stored app language → choice; anything else (also set outside VoLab) counts as "same as device". */
    fun fromTag(language: String?): Choice = Choice.entries.firstOrNull { it.tag != null && it.tag == language } ?: Choice.SYSTEM
}
