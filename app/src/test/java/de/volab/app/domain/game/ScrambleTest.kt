package de.volab.app.domain.game

import com.google.common.truth.Truth.assertThat
import kotlin.random.Random
import org.junit.Test

class ScrambleTest {
    @Test fun tiles_areTheLettersWithoutSpaces_inAnotherOrder() {
        val t = Scramble.tiles("ice cream", Random(1))
        assertThat(t.sorted()).isEqualTo("icecream".toList().sorted())
        assertThat(t.joinToString("")).isNotEqualTo("icecream")
    }

    @Test fun suitable_onlyForShortishAnswers() {
        assertThat(Scramble.suitable("a")).isFalse()
        assertThat(Scramble.suitable("dog")).isTrue()
        assertThat(Scramble.suitable("a".repeat(25))).isFalse()
    }

    @Test fun display_keepsSpaces_andShowsOpenSlots() {
        val tiles = listOf('m', 'a', 'c', 'e', 'r', 'e', 'i', 'c')
        assertThat(Scramble.display("ice cream", tiles, listOf(6, 7, 3))).isEqualTo("ice _____")
    }

    @Test fun hint_removesMistakes_andAddsTheNextLetter() {
        val tiles = listOf('g', 'o', 'd')
        // "do" placed although the answer is "dog": the wrong 'o'… no – "do" is right so far, next is 'g'.
        assertThat(Scramble.hint("dog", tiles, listOf(2, 1))).isEqualTo(listOf(2, 1, 0))
        // "g" first is wrong: removed, then 'd'.
        assertThat(Scramble.hint("dog", tiles, listOf(0))).isEqualTo(listOf(2))
    }

    @Test fun hint_handlesRepeatedLetters() {
        val tiles = Scramble.tiles("Anna", Random(3))
        var placed = emptyList<Int>()
        repeat(4) { placed = Scramble.hint("Anna", tiles, placed) }
        assertThat(Scramble.display("Anna", tiles, placed).lowercase()).isEqualTo("anna")
        assertThat(placed.toSet()).hasSize(4)
    }
}
