package de.volab.app.domain

/**
 * What Android's speech services can do per language. Pure, unit tested.
 *
 * Latin has neither a text-to-speech voice nor a speech recogniser on Android (Google or other common engines).
 * - Reading aloud: we use a substitute voice. Italian is closest for Latin (pure vowels, every letter spoken,
 *   similar stress); German would read "v" as "f" and "ae"/"oe" as umlauts.
 * - Recognition: there is no usable substitute (an Italian recogniser turns Latin into Italian words), so speaking
 *   an answer is only offered when the answer is in a language that can be recognised.
 */
object LanguageSupport {
    private val VOICE_SUBSTITUTE = mapOf("la" to "it")
    private val NO_RECOGNITION = setOf("la")

    private fun lang(tag: String) = tag.substringBefore('-').substringBefore('_').lowercase()

    /** Language whose voice is used if [tag] has no voice of its own, or null. */
    fun voiceSubstitute(tag: String): String? = VOICE_SUBSTITUTE[lang(tag)]

    /** False for languages no speech recogniser understands. */
    fun canRecognize(tag: String): Boolean = lang(tag) !in NO_RECOGNITION
}
