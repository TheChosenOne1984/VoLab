package de.volab.app.duel.game

import de.volab.app.domain.match.AnswerMatcher
import de.volab.app.domain.match.MatchQuality
import kotlin.random.Random

/** One question for one player, with what counts as right. */
class Asked(
    val id: Int,
    val vocabIndex: Int,
    val player: Int,
    val prompt: String,
    val answer: String,
    val accepted: List<String>,
    val promptLocale: String,
    val answerLocale: String,
    val choices: List<String>?,
    val startAt: Long,
    val deadline: Long?,
) {
    fun view() = QuestionView(id, prompt, promptLocale, answerLocale, choices, startAt, deadline)
}

/**
 * Builds questions from the game's word list, per player: direction (with "easier direction" handicap), typed or
 * multiple choice (with "choice" handicap), and checks answers with the same tolerant matcher as single-player
 * (typos within the usual limit and missing articles count as right).
 */
class QuestionMaker(private val ctx: DuelContext) {
    private val matcher = AnswerMatcher(ctx.ignoreArticles)
    private var nextId = 1

    /** Direction for one question (MIXED decides per question, the same for both players). */
    fun baseDirection(random: Random = ctx.random): DuelDirection = when (ctx.options.direction) {
        DuelDirection.MIXED -> if (random.nextBoolean()) DuelDirection.SRC_TO_TGT else DuelDirection.TGT_TO_SRC
        else -> ctx.options.direction
    }

    fun ask(vocabIndex: Int, player: Int, base: DuelDirection, startAt: Long, durationMs: Long?, id: Int = nextId++): Asked {
        val v = ctx.vocab[vocabIndex]
        val dir = if (ctx.options.handicap(player).easyDirection) DuelDirection.TGT_TO_SRC else base
        val forward = dir != DuelDirection.TGT_TO_SRC
        val prompt = if (forward) v.source else v.target
        val answer = if (forward) v.target else v.source
        val accepted = if (forward) listOf(v.target) + v.alternatives else listOf(v.source)
        val choices = if (ctx.options.answerTypeFor(player) == DuelAnswerType.CHOICE) choices(vocabIndex, forward, answer) else null
        return Asked(
            id = id,
            vocabIndex = vocabIndex,
            player = player,
            prompt = prompt,
            answer = answer,
            accepted = accepted,
            promptLocale = if (forward) ctx.sourceLocale else ctx.targetLocale,
            answerLocale = if (forward) ctx.targetLocale else ctx.sourceLocale,
            choices = choices,
            startAt = startAt,
            deadline = durationMs?.let { startAt + it },
        )
    }

    /** Same id for both players when they get the same word at the same time (quick duel). */
    fun newId(): Int = nextId++

    /** Up to 3 wrong options from the other words; null if there are none (then the player types). */
    private fun choices(index: Int, forward: Boolean, answer: String): List<String>? {
        val key = { s: String -> s.trim().lowercase() }
        val taken = mutableSetOf(key(answer))
        val wrong = ctx.vocab.indices.filter { it != index }.shuffled(ctx.random)
            .map { if (forward) ctx.vocab[it].target else ctx.vocab[it].source }
            .filter { it.isNotBlank() && taken.add(key(it)) }
            .take(3)
        if (wrong.isEmpty()) return null
        return (wrong + answer).shuffled(ctx.random)
    }

    fun isCorrect(q: Asked, text: String): Boolean {
        if (q.choices != null) return text.trim() == q.answer.trim()
        return matcher.match(listOf(text), q.accepted, q.answerLocale).quality != MatchQuality.WRONG
    }

    /** Reaction time as claimed by the player, limited to what is possible from the host's view. */
    fun clampReaction(q: Asked, claimed: Long, now: Long): Long =
        claimed.coerceIn(0, (now - q.startAt).coerceAtLeast(0) + REACTION_SLACK_MS)

    private companion object {
        /** Clock-offset estimates are not exact; allow this much more than the host saw. */
        const val REACTION_SLACK_MS = 500L
    }
}

/** Endless word order: shuffled, reshuffled when used up (no word twice in a row). */
class WordOrder(private val size: Int, private val random: Random) {
    private val order = mutableListOf<Int>()

    fun at(position: Int): Int {
        while (order.size <= position) {
            val next = (0 until size).shuffled(random)
            order += if (order.isNotEmpty() && size > 1 && next.first() == order.last()) next.drop(1) + next.first() else next
        }
        return order[position]
    }
}
