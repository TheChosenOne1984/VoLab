package de.volab.app.duel

import de.volab.app.data.settings.DuelOutcome
import de.volab.app.duel.game.DuelModeKind
import de.volab.app.duel.game.DuelResult
import de.volab.app.duel.game.DuelVocab
import de.volab.app.duel.protocol.Protocol
import kotlin.random.Random

/** Pure helpers between the vocabulary database and the duel (unit tested). */
object DuelContent {
    /** A game needs at least this many words (multiple choice needs wrong options, memory needs pairs). */
    const val MIN_WORDS = 4

    val CAPS = listOf(10, 20, 30)

    /** Picks the game's words: no duplicates, empty pairs dropped, shuffled, at most [cap] (and [Protocol.MAX_VOCAB]). */
    fun pick(all: List<DuelVocab>, cap: Int?, random: Random): List<DuelVocab> {
        val seen = mutableSetOf<String>()
        val unique = all.filter { it.source.isNotBlank() && it.target.isNotBlank() && seen.add(key(it.source, it.target)) }
        return unique.shuffled(random).take(minOf(cap ?: Int.MAX_VALUE, Protocol.MAX_VOCAB))
    }

    /**
     * The received words to save into a list of the guest, turned around if the guest's language has the opposite
     * direction, without words the language already has (or twice in the game).
     */
    fun toSave(game: List<DuelVocab>, swapped: Boolean, existing: List<Pair<String, String>>): List<DuelVocab> {
        val seen = existing.map { (s, t) -> key(s, t) }.toMutableSet()
        return game
            .map { if (swapped) DuelVocab(it.target, it.source) else it }
            .filter { seen.add(key(it.source, it.target)) }
    }

    private fun key(source: String, target: String) = source.trim().lowercase() + "\u0000" + target.trim().lowercase()

    /** The words this player got wrong or missed, in game order. */
    fun missedWords(result: DuelResult, player: Int, vocab: List<DuelVocab>): List<DuelVocab> =
        result.players.getOrNull(player)?.missed.orEmpty().sorted().mapNotNull { vocab.getOrNull(it) }

    fun outcome(result: DuelResult, me: Int): DuelOutcome = when {
        result.mode == DuelModeKind.COOP -> if (result.coopSuccess == true) DuelOutcome.TEAM_WON else DuelOutcome.TEAM_LOST
        result.winner == null -> DuelOutcome.DRAW
        result.winner == me -> DuelOutcome.WON
        else -> DuelOutcome.LOST
    }
}
