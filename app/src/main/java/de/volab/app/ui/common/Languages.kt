package de.volab.app.ui.common

import java.util.Locale

/** Languages offered when creating a language pair. Names come from the system, in the app's language. */
object Languages {
    val tags = listOf(
        "de", "en", "fr", "es", "it", "la", "nl", "pt", "pl", "tr", "ru", "uk", "sv", "da", "no", "fi",
        "cs", "el", "hu", "ro", "hr", "ar", "zh", "ja", "ko",
    )

    fun displayName(tag: String, inLocale: Locale = AppLanguage.uiLocale): String =
        Locale.forLanguageTag(tag).getDisplayLanguage(inLocale).replaceFirstChar { it.titlecase(inLocale) }.ifEmpty { tag }

    fun pairName(source: String, target: String): String = "${displayName(source)} → ${displayName(target)}"
}
