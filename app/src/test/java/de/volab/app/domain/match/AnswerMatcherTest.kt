package de.volab.app.domain.match

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AnswerMatcherTest {
    private val m = AnswerMatcher(ignoreArticles = true)

    @Test
    fun `exact match ignores case, punctuation and whitespace`() {
        assertThat(m.match(listOf("  The Dog! "), listOf("the dog"), "en").quality).isEqualTo(MatchQuality.EXACT)
    }

    @Test
    fun `diacritics and sharp s are normalised`() {
        assertThat(m.match(listOf("Strasse"), listOf("Straße"), "de").quality).isEqualTo(MatchQuality.EXACT)
        assertThat(m.match(listOf("ecole"), listOf("école"), "fr").quality).isEqualTo(MatchQuality.EXACT)
    }

    @Test
    fun `articles are ignored when enabled`() {
        assertThat(m.match(listOf("dog"), listOf("the dog"), "en").quality).isEqualTo(MatchQuality.EXACT)
        assertThat(m.match(listOf("Hund"), listOf("der Hund"), "de").quality).isEqualTo(MatchQuality.EXACT)
        assertThat(m.match(listOf("go"), listOf("to go"), "en").quality).isEqualTo(MatchQuality.EXACT)
        assertThat(m.match(listOf("eau"), listOf("l'eau"), "fr").quality).isEqualTo(MatchQuality.EXACT)
    }

    @Test
    fun `articles matter when disabled`() {
        val strict = AnswerMatcher(ignoreArticles = false)
        assertThat(strict.match(listOf("Hund"), listOf("der Hund"), "de").quality).isNotEqualTo(MatchQuality.EXACT)
    }

    @Test
    fun `a single article alone is not stripped`() {
        assertThat(m.normalize("the", "en")).isEqualTo("the")
    }

    @Test
    fun `alternatives and comma variants are accepted`() {
        assertThat(m.match(listOf("big"), listOf("large", "big"), "en").quality).isEqualTo(MatchQuality.EXACT)
        assertThat(m.match(listOf("big"), listOf("large, big"), "en").quality).isEqualTo(MatchQuality.EXACT)
        assertThat(m.match(listOf("go"), listOf("to go (went, gone)"), "en").quality).isEqualTo(MatchQuality.EXACT)
    }

    @Test
    fun `small typos are close, relative to word length`() {
        assertThat(m.match(listOf("elefant"), listOf("elephant"), "en").quality).isEqualTo(MatchQuality.CLOSE)
        assertThat(m.match(listOf("bok"), listOf("book"), "en").quality).isEqualTo(MatchQuality.CLOSE)
        // 3 letters: no typo allowed
        assertThat(m.match(listOf("cat"), listOf("car"), "en").quality).isEqualTo(MatchQuality.WRONG)
        assertThat(m.match(listOf("house"), listOf("mouse"), "en").quality).isEqualTo(MatchQuality.CLOSE)
        assertThat(m.match(listOf("table"), listOf("chair"), "en").quality).isEqualTo(MatchQuality.WRONG)
    }

    @Test
    fun `all n-best speech candidates are considered`() {
        val r = m.match(listOf("their", "there", "the air"), listOf("there"), "en")
        assertThat(r.quality).isEqualTo(MatchQuality.EXACT)
        assertThat(r.bestCandidate).isEqualTo("there")
    }

    @Test
    fun `empty answer is wrong`() {
        assertThat(m.match(listOf(""), listOf("dog"), "en").quality).isEqualTo(MatchQuality.WRONG)
        assertThat(m.match(emptyList(), listOf("dog"), "en").quality).isEqualTo(MatchQuality.WRONG)
    }

    @Test
    fun `levenshtein basics`() {
        assertThat(AnswerMatcher.levenshtein("kitten", "sitting")).isEqualTo(3)
        assertThat(AnswerMatcher.levenshtein("", "abc")).isEqualTo(3)
        assertThat(AnswerMatcher.levenshtein("abc", "abc")).isEqualTo(0)
    }
}

class AnswerMatcherVariantsTest {
    @Test
    fun `parenthesised forms are hints, not answers`() {
        val m = AnswerMatcher()
        assertThat(m.match(listOf("gone"), listOf("to go (went, gone)"), "en").quality).isEqualTo(MatchQuality.WRONG)
        assertThat(m.variants("to go (went, gone)")).contains("to go")
    }

    @Test
    fun `latin length marks are ignored`() {
        val m = AnswerMatcher()
        assertThat(m.match(listOf("amicus"), listOf("amīcus"), "la").quality).isEqualTo(MatchQuality.EXACT)
        assertThat(m.match(listOf("laudāre"), listOf("laudare"), "la").quality).isEqualTo(MatchQuality.EXACT)
    }
}
