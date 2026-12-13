package de.volab.app.domain.game

import de.volab.app.domain.learn.StudyItem

/**
 * "Paare finden": the words are split into rounds of up to [size] pairs. Within a round every prompt and every answer
 * must be unique (ignoring case), otherwise two pairs could not be told apart; such a word moves to a later round.
 */
object MatchRounds {
    const val ROUND_SIZE = 6

    fun build(items: List<StudyItem>, size: Int = ROUND_SIZE): List<List<StudyItem>> {
        val rounds = mutableListOf<MutableList<StudyItem>>()
        val seen = mutableSetOf<Long>()
        for (item in items) {
            if (!seen.add(item.vocab.id)) continue // each word once, even if both directions were planned
            val round = rounds.firstOrNull { r -> r.size < size && r.none { it.clashesWith(item) } }
                ?: mutableListOf<StudyItem>().also { rounds += it }
            round += item
        }
        return rounds
    }

    private fun StudyItem.clashesWith(o: StudyItem) =
        prompt.trim().equals(o.prompt.trim(), ignoreCase = true) || answer.trim().equals(o.answer.trim(), ignoreCase = true)
}
