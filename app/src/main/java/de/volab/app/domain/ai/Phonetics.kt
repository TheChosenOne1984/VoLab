package de.volab.app.domain.ai

/**
 * Removes phonetic transcriptions (IPA, e.g. "/dɒɡ/", "[ˈhaʊs]") from extracted entries. The prompt already asks the
 * AI to leave them out; this is the safety net, because models do not follow every rule.
 *
 * Only a group in /…/ or […] that contains IPA-specific characters or stress/length marks is removed, so normal
 * text such as "and/or" or "[informal]" stays.
 */
object Phonetics {
    private const val IPA_CHARS =
        "ˈˌːˑəɚɝɪʊæɒʌθðʃʒŋɔɜɑɛɡʔɐɾɹʁɲʎχβɣɥɯɨʉɵøœɘɞɤʏʀɫɬɮʋɰʍʕʢʡʧʤᵻᵿ̩̯̃͡"

    private val GROUP = Regex("""\s*([/\[])([^/\[\]\n]{1,60})([/\]])""")

    fun containsIpa(s: String) = s.any { it in IPA_CHARS }

    fun strip(text: String): String {
        val out = GROUP.replace(text) { m ->
            val (open, inner, close) = m.destructured
            val pair = (open == "/" && close == "/") || (open == "[" && close == "]")
            if (pair && containsIpa(inner)) "" else m.value
        }
        return out.replace(Regex("""\s{2,}"""), " ")
            .replace(Regex("""\s+([,;])"""), "$1")
            .trim()
            .trim(',', ';')
            .trim()
    }
}
