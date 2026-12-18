package de.volab.app.duel.game

import kotlinx.serialization.Serializable

/**
 * Addendum 02: local two-player duel. Player 0 is always the host, player 1 the guest. Everything here is plain
 * Kotlin (no Android), so the game rules are unit tested without devices or a network.
 */
const val HOST = 0
const val GUEST = 1

@Serializable
enum class DuelModeKind { QUICK, TUG, RACE, SUDDEN_DEATH, MEMORY, COOP }

/** Which side is asked. MIXED: the host picks per question. */
@Serializable
enum class DuelDirection { SRC_TO_TGT, TGT_TO_SRC, MIXED }

@Serializable
enum class DuelAnswerType { TYPED, CHOICE }

/** One word pair of the game: only texts, never ids or learning state of the host's database. */
@Serializable
data class DuelVocab(val source: String, val target: String, val alternatives: List<String> = emptyList())

/**
 * Per-player handicap (M7b): more time, multiple choice instead of typing, or the easier direction (answer in the
 * source language, usually the learner's native language).
 */
@Serializable
data class Handicap(val extraTime: Boolean = false, val choice: Boolean = false, val easyDirection: Boolean = false) {
    val any: Boolean get() = extraTime || choice || easyDirection
}

/** Everything the host chose for one game. Numbers are validated on the guest ([de.volab.app.duel.protocol.SetupValidator]). */
@Serializable
data class DuelOptions(
    val mode: DuelModeKind = DuelModeKind.QUICK,
    val direction: DuelDirection = DuelDirection.SRC_TO_TGT,
    val answerType: DuelAnswerType = DuelAnswerType.CHOICE,
    /** Time per question. Sudden death starts with it and shrinks. */
    val secondsPerQuestion: Int = 15,
    /** Quick duel: number of questions. */
    val rounds: Int = 10,
    /** Tug of war: steps from the middle to the edge. */
    val ropeSteps: Int = 5,
    /** Tug of war (tiebreaker), coop: length of the game. */
    val timeLimitSeconds: Int = 180,
    /** Coop: correct answers the team needs. */
    val coopTarget: Int = 30,
    val handicaps: List<Handicap> = listOf(Handicap(), Handicap()),
) {
    fun handicap(player: Int): Handicap = handicaps.getOrElse(player) { Handicap() }

    fun answerTypeFor(player: Int): DuelAnswerType = if (handicap(player).choice) DuelAnswerType.CHOICE else answerType

    /** Time per question for this player; "more time" adds half. */
    fun questionMsFor(player: Int, base: Long = secondsPerQuestion * 1000L): Long = if (handicap(player).extraTime) base * 3 / 2 else base
}

/** One question as one player sees it. */
@Serializable
data class QuestionView(
    val id: Int,
    val prompt: String,
    val promptLocale: String,
    val answerLocale: String,
    /** Multiple choice options; null = type the answer. */
    val choices: List<String>? = null,
    /** In the player's own clock (ms, monotonic). Before this a countdown is shown. */
    val startAt: Long,
    /** In the player's own clock; null = no time limit. */
    val deadline: Long? = null,
)

@Serializable
enum class Feedback { CORRECT, WRONG, TIMEOUT, OPPONENT_SCORED, NOBODY }

/** Short feedback after a question: what happened and the right answer. */
@Serializable
data class Reveal(val questionId: Int, val feedback: Feedback, val prompt: String, val answer: String, val byPlayer: Int? = null)

@Serializable
data class CardView(val text: String?, val faceUp: Boolean, val matchedBy: Int? = null)

@Serializable
enum class DuelPhase { PLAYING, FINISHED }

/**
 * What one player sees: sent by the host to the guest after every change (the guest only renders it), and
 * rendered by the host for itself. All times are in the receiving player's clock.
 */
@Serializable
data class DuelView(
    val mode: DuelModeKind,
    val me: Int,
    val phase: DuelPhase = DuelPhase.PLAYING,
    val scores: List<Int> = listOf(0, 0),
    val question: QuestionView? = null,
    val reveal: Reveal? = null,
    /** This player may not answer before this time (after a wrong answer in the quick duel). */
    val lockedUntil: Long? = null,
    /** Tug of war: -ropeSteps (host wins) … +ropeSteps (guest wins). */
    val rope: Int? = null,
    val ropeSteps: Int? = null,
    /** Race: answered questions per player, out of [total]. */
    val progress: List<Int>? = null,
    val total: Int? = null,
    /** Sudden death, memory: whose turn it is. */
    val turn: Int? = null,
    val board: List<CardView>? = null,
    /** Coop: correct answers of the team and the goal. */
    val team: Int? = null,
    val teamTarget: Int? = null,
    /** End of a timed game, in the player's clock. */
    val endsAt: Long? = null,
    /** Game start (countdown) where no question carries it (memory), in the player's clock. */
    val startsAt: Long? = null,
    /** Waiting for the other player (race: finished early). */
    val waiting: Boolean = false,
    val result: DuelResult? = null,
)

@Serializable
data class PlayerStats(
    val correct: Int = 0,
    val wrong: Int = 0,
    val score: Int = 0,
    /** Mean reaction time of correct answers, ms; 0 = none. */
    val meanReactionMs: Long = 0,
    /** Indices into the game's vocab list, answered wrong or missed by this player. */
    val missed: List<Int> = emptyList(),
)

@Serializable
data class DuelResult(
    val mode: DuelModeKind,
    /** HOST, GUEST or null (draw / coop). */
    val winner: Int?,
    val players: List<PlayerStats>,
    /** Coop only: did the team reach its goal? */
    val coopSuccess: Boolean? = null,
)

/** Converts all times of a view (host game clock) into the receiving player's clock. */
fun DuelView.mapTimes(f: (Long) -> Long): DuelView = copy(
    question = question?.let { q -> q.copy(startAt = f(q.startAt), deadline = q.deadline?.let(f)) },
    lockedUntil = lockedUntil?.let(f),
    endsAt = endsAt?.let(f),
    startsAt = startsAt?.let(f),
)
