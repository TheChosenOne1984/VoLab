package de.volab.app.domain.game

import kotlin.random.Random

/**
 * "Buchstabensalat": the letters of the answer are shuffled into tiles, the child taps them in order. Spaces stay
 * fixed gaps (they are not tiles). Placed tiles are kept as indices into [tiles], so repeated letters work.
 */
object Scramble {
    const val MIN_LETTERS = 2
    const val MAX_LETTERS = 24

    fun letters(answer: String): List<Char> = answer.trim().filter { !it.isWhitespace() }.toList()

    fun suitable(answer: String): Boolean = letters(answer).size in MIN_LETTERS..MAX_LETTERS

    /** Shuffled tiles; never in the original order if another order exists. */
    fun tiles(answer: String, random: Random = Random.Default): List<Char> {
        val letters = letters(answer)
        if (letters.map { it.lowercaseChar() }.distinct().size < 2) return letters
        repeat(20) {
            val t = letters.shuffled(random)
            if (!t.same(letters)) return t
        }
        return letters.reversed()
    }

    /** The answer as far as it is placed: letters in the slots, spaces kept, open slots as '_'. */
    fun display(answer: String, tiles: List<Char>, placed: List<Int>): String {
        var i = 0
        return buildString {
            for (c in answer.trim()) {
                if (c.isWhitespace()) {
                    append(' ')
                } else {
                    append(placed.getOrNull(i)?.let { tiles[it] } ?: '_')
                    i++
                }
            }
        }
    }

    fun complete(answer: String, placed: List<Int>) = placed.size == letters(answer).size

    /**
     * Help: removes wrongly placed tiles (from the first mistake on) and places the next correct letter.
     * Returns the new placement.
     */
    fun hint(answer: String, tiles: List<Char>, placed: List<Int>): List<Int> {
        val letters = letters(answer)
        val firstWrong = placed.indices.firstOrNull { !tiles[placed[it]].equals(letters[it], ignoreCase = true) } ?: placed.size
        val kept = placed.take(firstWrong)
        if (kept.size >= letters.size) return kept
        val wanted = letters[kept.size]
        val free = tiles.indices.filter { it !in kept }
        val pick = free.firstOrNull { tiles[it] == wanted } ?: free.firstOrNull { tiles[it].equals(wanted, ignoreCase = true) }
        return if (pick == null) kept else kept + pick
    }

    private fun List<Char>.same(other: List<Char>) = zip(other).all { (a, b) -> a.equals(b, ignoreCase = true) }
}
