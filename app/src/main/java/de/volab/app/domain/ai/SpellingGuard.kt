package de.volab.app.domain.ai

import de.volab.app.domain.match.AnswerMatcher

/**
 * Local safety net for AI spelling suggestions: a suggestion may only change the spelling, never
 * add, drop or swap words. Same number of words, and every word only a few letters apart.
 * Anything else (e.g. "to experiance" -> "to experience pleasure") is discarded.
 */
object SpellingGuard {
    fun accept(original: String, suggestion: String?): String {
        val fix = suggestion?.trim().orEmpty()
        if (fix.isEmpty() || fix == original.trim()) return ""
        val a = words(original)
        val b = words(fix)
        if (a.isEmpty() || a.size != b.size) return ""
        val plausible = a.zip(b).all { (x, y) ->
            val d = AnswerMatcher.levenshtein(x.lowercase(), y.lowercase())
            d <= maxOf(1, AnswerMatcher.allowedDistance(maxOf(x.length, y.length)))
        }
        return if (plausible) fix else ""
    }

    private fun words(s: String) = s.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
}
