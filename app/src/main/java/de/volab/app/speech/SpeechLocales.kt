package de.volab.app.speech

import java.util.Locale

/**
 * Speech services want full language tags ("en-US"), our language pairs store only the language
 * ("en"). Pure functions, unit tested.
 */
object SpeechLocales {
    /** Usual region per language when nothing better is known. */
    private val DEFAULT_REGION = mapOf(
        "en" to "US", "de" to "DE", "fr" to "FR", "es" to "ES", "it" to "IT", "pt" to "BR", "nl" to "NL",
        "pl" to "PL", "tr" to "TR", "ru" to "RU", "uk" to "UA", "sv" to "SE", "da" to "DK", "nb" to "NO",
        "fi" to "FI", "cs" to "CZ", "el" to "GR", "ja" to "JP", "zh" to "CN", "ko" to "KR", "ar" to "SA",
    )

    private fun lang(tag: String) = tag.substringBefore('-').substringBefore('_').lowercase()

    fun has(tags: List<String>, localeTag: String) = tags.any { lang(it) == lang(localeTag) }

    /**
     * Full tag for [localeTag]. Picks from [available] (tags the service knows) if possible:
     * same region as the device first, then the usual region, then any. Otherwise builds one.
     */
    fun fullTag(localeTag: String, available: List<String>, device: Locale = Locale.getDefault()): String {
        if (localeTag.contains('-')) return localeTag
        val l = lang(localeTag)
        val preferred = listOfNotNull(
            device.country.takeIf { device.language == l && it.isNotEmpty() },
            DEFAULT_REGION[l],
        ).map { "$l-$it" }
        val candidates = available.map { it.replace('_', '-') }.filter { lang(it) == l }
        preferred.firstOrNull { p -> candidates.any { it.equals(p, ignoreCase = true) } }?.let { return it }
        candidates.firstOrNull()?.let { return it }
        return preferred.firstOrNull() ?: l
    }
}
