package de.volab.app.domain.match

import java.text.Normalizer
import java.util.Locale

enum class MatchQuality { EXACT, CLOSE, WRONG }

data class MatchResult(
    val quality: MatchQuality,
    /** The heard/typed candidate that matched best. */
    val bestCandidate: String?,
    /** The expected answer it was compared against. */
    val matchedExpected: String?,
)

/**
 * Tolerant comparison of a user answer with the expected answers.
 *
 * Normalisation: case, punctuation, diacritics, whitespace; optionally leading articles.
 * Expected answers include the main target, all alternatives, comma/slash separated variants
 * and the form without parentheses ("to go (went)" -> "to go").
 * Typos are tolerated with a Levenshtein threshold relative to the word length.
 */
class AnswerMatcher(private val ignoreArticles: Boolean = true) {
    fun match(candidates: List<String>, expected: List<String>, localeTag: String): MatchResult {
        val lang = Locale.forLanguageTag(localeTag).language.ifEmpty { localeTag.take(2) }
        val expectedForms = expected.flatMap { variants(it) }
            .map { normalize(it, lang) }
            .filter { it.isNotEmpty() }
            .distinct()
        if (expectedForms.isEmpty()) return MatchResult(MatchQuality.WRONG, candidates.firstOrNull(), null)

        var best: MatchResult = MatchResult(MatchQuality.WRONG, candidates.firstOrNull(), null)
        var bestDistance = Int.MAX_VALUE
        for (raw in candidates) {
            val cand = normalize(raw, lang)
            if (cand.isEmpty()) continue
            for (exp in expectedForms) {
                if (cand == exp) return MatchResult(MatchQuality.EXACT, raw, exp)
                val d = levenshtein(cand, exp)
                if (d <= allowedDistance(exp.length) && d < bestDistance) {
                    bestDistance = d
                    best = MatchResult(MatchQuality.CLOSE, raw, exp)
                }
            }
        }
        return best
    }

    /** Splits "a, b / c" into variants and adds forms without parenthesised parts. */
    internal fun variants(text: String): List<String> {
        // Remove parenthesised hints first, so "to go (went, gone)" does not accept "gone".
        val withoutParens = text.replace(PARENS, " ")
        val parts = withoutParens.split(',', ';', '/').map { it.trim() }.filter { it.isNotEmpty() }
        return (listOf(text, withoutParens) + parts).map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    }

    fun normalize(text: String, lang: String): String {
        var s = text.lowercase(Locale.forLanguageTag(lang))
        s = s.replace("ß", "ss").replace("æ", "ae").replace("œ", "oe")
        s = Normalizer.normalize(s, Normalizer.Form.NFD).replace(MARKS, "")
        // Apostrophes inside French/Italian elisions: "l'eau" -> "l eau"
        s = s.replace(PUNCT, " ").replace(SPACES, " ").trim()
        if (ignoreArticles) s = stripArticle(s, lang)
        return s
    }

    private fun stripArticle(s: String, lang: String): String {
        val articles = ARTICLES[lang] ?: return s
        val words = s.split(' ')
        if (words.size < 2) return s
        return if (words.first() in articles) words.drop(1).joinToString(" ") else s
    }

    companion object {
        private val MARKS = Regex("\\p{Mn}+")
        private val PUNCT = Regex("[^\\p{L}\\p{Nd}]+")
        private val SPACES = Regex("\\s+")
        private val PARENS = Regex("\\([^)]*\\)|\\[[^]]*]")

        /** Leading words dropped before comparison (also "to" for English infinitives). */
        val ARTICLES: Map<String, Set<String>> = mapOf(
            "de" to setOf("der", "die", "das", "den", "dem", "des", "ein", "eine", "einen", "einem", "einer", "eines"),
            "en" to setOf("the", "a", "an", "to"),
            "fr" to setOf("le", "la", "les", "l", "un", "une", "des", "du"),
            "es" to setOf("el", "la", "los", "las", "un", "una", "unos", "unas"),
            "it" to setOf("il", "lo", "la", "i", "gli", "le", "l", "un", "uno", "una"),
            "nl" to setOf("de", "het", "een"),
            "pt" to setOf("o", "a", "os", "as", "um", "uma"),
        )

        /** Allowed typos: none up to 3 letters, 1 up to 6, 2 up to 10, else 3. */
        fun allowedDistance(length: Int): Int = when {
            length <= 3 -> 0
            length <= 6 -> 1
            length <= 10 -> 2
            else -> 3
        }

        fun levenshtein(a: String, b: String): Int {
            if (a == b) return 0
            if (a.isEmpty()) return b.length
            if (b.isEmpty()) return a.length
            var prev = IntArray(b.length + 1) { it }
            var curr = IntArray(b.length + 1)
            for (i in 1..a.length) {
                curr[0] = i
                for (j in 1..b.length) {
                    val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                    curr[j] = minOf(curr[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
                }
                val t = prev
                prev = curr
                curr = t
            }
            return prev[b.length]
        }
    }
}
