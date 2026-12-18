package de.volab.app.duel.game

import kotlin.random.Random

/** Everything a mode needs to set up a game. */
class DuelContext(
    val vocab: List<DuelVocab>,
    val options: DuelOptions,
    val sourceLocale: String,
    val targetLocale: String,
    val random: Random = Random.Default,
    val ignoreArticles: Boolean = true,
)

/** What a player can do. */
sealed interface PlayerAction {
    /** [reactionMs]: measured on the player's own device from showing the question to answering. */
    data class Answer(val questionId: Int, val text: String, val reactionMs: Long) : PlayerAction

    /** Memory: turn over a card. */
    data class Flip(val card: Int) : PlayerAction
}

/**
 * One game mode (Addendum 02). The host owns the only instance; it decides question order, options, scoring and the
 * end. All times are the host's game clock in ms (monotonic, paused while a player reconnects), so the rules are
 * deterministic in tests.
 */
interface DuelMode {
    val kind: DuelModeKind

    fun setup(ctx: DuelContext, now: Long)

    fun onAnswer(player: Int, action: PlayerAction, now: Long)

    fun onTick(now: Long)

    fun isFinished(): Boolean

    fun result(): DuelResult

    /** What [player] sees now (times in the host game clock). */
    fun view(player: Int, now: Long): DuelView

    companion object {
        /** Countdown before the first question, so both devices start together. */
        const val START_COUNTDOWN_MS = 3_000L

        /** Feedback is shown this long before the next question. */
        const val REVEAL_MS = 1_500L

        fun create(kind: DuelModeKind): DuelMode = when (kind) {
            DuelModeKind.QUICK -> QuickDuelMode()
            DuelModeKind.TUG -> TugOfWarMode()
            DuelModeKind.RACE -> RaceMode()
            DuelModeKind.SUDDEN_DEATH -> SuddenDeathMode()
            DuelModeKind.MEMORY -> MemoryMode()
            DuelModeKind.COOP -> CoopMode()
        }
    }
}

/** Collects per-player statistics for [DuelResult]. */
class StatsBook(players: Int = 2) {
    private val correct = IntArray(players)
    private val wrong = IntArray(players)
    private val reaction = LongArray(players)
    private val missed = List(players) { linkedSetOf<Int>() }

    fun correct(player: Int, reactionMs: Long) {
        correct[player]++
        reaction[player] += reactionMs
    }

    fun wrong(player: Int, vocabIndex: Int?) {
        wrong[player]++
        if (vocabIndex != null) missed[player] += vocabIndex
    }

    /** Not answered in time: counts as missed for practice, not as a wrong answer. */
    fun missed(player: Int, vocabIndex: Int) {
        missed[player] += vocabIndex
    }

    fun correctCount(player: Int) = correct[player]

    fun stats(scores: List<Int>): List<PlayerStats> = scores.indices.map { p ->
        PlayerStats(
            correct = correct[p],
            wrong = wrong[p],
            score = scores[p],
            meanReactionMs = if (correct[p] == 0) 0 else reaction[p] / correct[p],
            missed = missed[p].toList(),
        )
    }
}

/** Winner by score, or null for a draw. */
internal fun winnerByScore(scores: List<Int>): Int? = when {
    scores[HOST] > scores[GUEST] -> HOST
    scores[GUEST] > scores[HOST] -> GUEST
    else -> null
}
