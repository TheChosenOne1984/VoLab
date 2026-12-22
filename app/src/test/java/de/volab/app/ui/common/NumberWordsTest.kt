package de.volab.app.ui.common

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test

/** The grown-up check shows numbers in words; they have to be spelled right, or adults get stuck. */
class NumberWordsTest {
    @Test
    fun german() {
        val expected = mapOf(
            1 to "eins",
            7 to "sieben",
            11 to "elf",
            16 to "sechzehn",
            17 to "siebzehn",
            20 to "zwanzig",
            21 to "einundzwanzig",
            30 to "dreißig",
            67 to "siebenundsechzig",
            100 to "einhundert",
            101 to "einhunderteins",
            111 to "einhundertelf",
            354 to "dreihundertvierundfünfzig",
            470 to "vierhundertsiebzig",
            716 to "siebenhundertsechzehn",
            999 to "neunhundertneunundneunzig",
        )
        expected.forEach { (n, words) -> assertThat(NumberWords.german(n)).isEqualTo(words) }
    }

    @Test
    fun english() {
        val expected = mapOf(
            1 to "one",
            13 to "thirteen",
            40 to "forty",
            42 to "forty-two",
            100 to "one hundred",
            105 to "one hundred five",
            354 to "three hundred fifty-four",
            810 to "eight hundred ten",
            999 to "nine hundred ninety-nine",
        )
        expected.forEach { (n, words) -> assertThat(NumberWords.english(n)).isEqualTo(words) }
    }

    @Test
    fun languageChoice_germanOnlyForDe() {
        assertThat(NumberWords.of(354, "de")).isEqualTo("dreihundertvierundfünfzig")
        assertThat(NumberWords.of(354, "en")).isEqualTo("three hundred fifty-four")
        assertThat(NumberWords.of(354, "fr")).isEqualTo("three hundred fifty-four")
    }

    @Test
    fun everyNumberHasWords_andNoTwoAreTheSame() {
        val de = (NumberWords.MIN..NumberWords.MAX).map(NumberWords::german)
        val en = (NumberWords.MIN..NumberWords.MAX).map(NumberWords::english)
        assertThat(de.all { it.isNotBlank() && it.none(Char::isDigit) }).isTrue()
        assertThat(de.toSet()).hasSize(de.size)
        assertThat(en.toSet()).hasSize(en.size)
    }

    @Test
    fun outOfRange_isRefused() {
        assertThrows(IllegalArgumentException::class.java) { NumberWords.german(0) }
        assertThrows(IllegalArgumentException::class.java) { NumberWords.english(1000) }
    }
}
