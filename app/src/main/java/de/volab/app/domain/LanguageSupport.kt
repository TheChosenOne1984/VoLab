package de.volab.app.domain

/**
 * What Android's speech services can do per language. Pure, unit tested.
 *
 * Latin has neither a text-to-speech voice nor a speech recogniser on Android (Google or other common engines).
 * Kai tested the earlier stand-in (Italian voice) and rejected it: a wrong pronunciation teaches the wrong thing.
 * So Latin is neither read aloud nor recognised; the app hides speaker buttons for Latin and only offers speaking
 * modes where neither the spoken question nor the spoken answer is Latin.
 */
object LanguageSupport {
    private val NO_SPEECH = setOf("la")

    private fun lang(tag: String) = tag.substringBefore('-').substringBefore('_').lowercase()

    /** False for languages that must not be read aloud (no real voice exists). */
    fun canSpeak(tag: String): Boolean = lang(tag) !in NO_SPEECH

    /** False for languages no speech recogniser understands. */
    fun canRecognize(tag: String): Boolean = lang(tag) !in NO_SPEECH
}
