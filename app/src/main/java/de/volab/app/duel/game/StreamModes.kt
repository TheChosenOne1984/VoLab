package de.volab.app.duel.game

/**
 * Base for modes where each player answers at their own pace (tug of war, race, coop): every player has their own
 * current question; after an answer they see a short feedback, then the next word. Both players get the words in the
 * same order (fair), [positionFor] can split them instead (coop).
 */
abstract class StreamMode : DuelMode {
    protected lateinit var ctx: DuelContext
    protected lateinit var maker: QuestionMaker
    protected lateinit var order: WordOrder
    protected val scores = mutableListOf(0, 0)
    protected val stats = StatsBook()
    protected var startedAt = 0L
    protected var finished = false

    /** Answered questions per player. */
    protected val answered = IntArray(2)
    private val current = arrayOfNulls<Asked>(2)
    private val reveal = arrayOfNulls<Pair<Long, Reveal>>(2)

    /** Used in [view]: no more questions for this player (race: list done). */
    protected open fun doneFor(player: Int): Boolean = false

    /** Word position in [order] for the n-th question of a player. */
    protected open fun positionFor(player: Int, n: Int): Int = n

    /** Per-question time; null = none. */
    protected open fun questionMs(player: Int): Long? = ctx.options.questionMsFor(player)

    protected open val feedbackMs: Long = FEEDBACK_MS

    protected abstract fun onCorrect(player: Int, now: Long)

    protected open fun onWrong(player: Int, now: Long) {}

    /** Called every tick before questions are advanced (time limits). */
    protected open fun checkEnd(now: Long) {}

    override fun setup(ctx: DuelContext, now: Long) {
        this.ctx = ctx
        maker = QuestionMaker(ctx)
        order = WordOrder(ctx.vocab.size, ctx.random)
        startedAt = now + DuelMode.START_COUNTDOWN_MS
        for (p in 0..1) ask(p, startedAt)
    }

    private fun ask(player: Int, startAt: Long) {
        if (doneFor(player)) {
            current[player] = null
            return
        }
        val index = order.at(positionFor(player, answered[player]))
        current[player] = maker.ask(index, player, maker.baseDirection(), startAt, questionMs(player))
    }

    override fun onAnswer(player: Int, action: PlayerAction, now: Long) {
        if (finished || action !is PlayerAction.Answer || reveal[player] != null) return
        val q = current[player] ?: return
        if (action.questionId != q.id || now < q.startAt) return
        if (q.deadline != null && now > q.deadline + LATE_MS) return
        val right = maker.isCorrect(q, action.text)
        if (right) {
            stats.correct(player, maker.clampReaction(q, action.reactionMs, now))
        } else {
            stats.wrong(player, q.vocabIndex)
        }
        finishQuestion(player, q, if (right) Feedback.CORRECT else Feedback.WRONG, now)
        if (right) onCorrect(player, now) else onWrong(player, now)
    }

    private fun finishQuestion(player: Int, q: Asked, feedback: Feedback, now: Long) {
        answered[player]++
        reveal[player] = now + feedbackMs to Reveal(q.id, feedback, q.prompt, q.answer)
        current[player] = null
    }

    override fun onTick(now: Long) {
        if (finished) return
        checkEnd(now)
        if (finished) return
        for (p in 0..1) {
            val r = reveal[p]
            if (r != null) {
                if (now >= r.first) {
                    reveal[p] = null
                    ask(p, now)
                }
                continue
            }
            val q = current[p] ?: continue
            if (q.deadline != null && now > q.deadline + LATE_MS) {
                stats.missed(p, q.vocabIndex)
                finishQuestion(p, q, Feedback.TIMEOUT, now)
                onWrong(p, now)
                if (finished) return
            }
        }
    }

    override fun isFinished() = finished

    protected fun baseView(player: Int): DuelView = DuelView(
        mode = kind,
        me = player,
        scores = scores.toList(),
        question = current[player]?.view(),
        reveal = reveal[player]?.second,
        progress = answered.toList(),
        waiting = current[player] == null && reveal[player] == null,
    )

    override fun view(player: Int, now: Long): DuelView =
        if (finished) DuelView(kind, player, DuelPhase.FINISHED, scores.toList(), result = result()) else modeView(player, now)

    protected abstract fun modeView(player: Int, now: Long): DuelView

    companion object {
        const val FEEDBACK_MS = 900L
        const val LATE_MS = 300L
    }
}

/**
 * Tauziehen: every correct answer pulls the rope one step towards that player; the first to reach the edge wins.
 * At the time limit the side the rope leans to wins (tiebreaker), in the middle it is a draw.
 */
class TugOfWarMode : StreamMode() {
    override val kind = DuelModeKind.TUG
    private var rope = 0
    private var winner: Int? = null

    private val endsAt get() = startedAt + ctx.options.timeLimitSeconds * 1000L

    override fun onCorrect(player: Int, now: Long) {
        scores[player]++
        rope += if (player == HOST) -1 else 1
        if (rope <= -ctx.options.ropeSteps || rope >= ctx.options.ropeSteps) {
            winner = player
            finished = true
        }
    }

    override fun checkEnd(now: Long) {
        if (now >= endsAt) {
            winner = when {
                rope < 0 -> HOST
                rope > 0 -> GUEST
                else -> null
            }
            finished = true
        }
    }

    override fun result() = DuelResult(kind, winner, stats.stats(scores))

    override fun modeView(player: Int, now: Long) = baseView(player).copy(rope = rope, ropeSteps = ctx.options.ropeSteps, endsAt = endsAt)
}

/**
 * Wettlauf: both play the same list at their own pace. More correct answers win; with the same number, the faster
 * player (time from start to the last answer) wins. Each question has the usual time limit, so the game always ends.
 */
class RaceMode : StreamMode() {
    override val kind = DuelModeKind.RACE
    private val finishedAt = LongArray(2)

    private val total get() = ctx.vocab.size

    override fun doneFor(player: Int) = answered[player] >= total

    override fun onCorrect(player: Int, now: Long) {
        scores[player]++
        mark(player, now)
    }

    override fun onWrong(player: Int, now: Long) = mark(player, now)

    private fun mark(player: Int, now: Long) {
        if (answered[player] >= total) finishedAt[player] = now
        if (answered.all { it >= total }) finished = true
    }

    override fun result(): DuelResult {
        val byScore = winnerByScore(scores)
        val winner = byScore ?: when {
            finishedAt[HOST] < finishedAt[GUEST] -> HOST
            finishedAt[GUEST] < finishedAt[HOST] -> GUEST
            else -> null
        }
        return DuelResult(kind, winner, stats.stats(scores))
    }

    override fun modeView(player: Int, now: Long) = baseView(player).copy(total = total)
}

/**
 * Koop: both play together against the clock towards a team goal (e.g. 30 correct in 3 minutes). The words are split:
 * one player gets the even, the other the odd positions of the list, so nobody waits for the other.
 */
class CoopMode : StreamMode() {
    override val kind = DuelModeKind.COOP
    private var team = 0
    private var success: Boolean? = null

    private val endsAt get() = startedAt + ctx.options.timeLimitSeconds * 1000L

    override fun positionFor(player: Int, n: Int) = n * 2 + player

    override fun onCorrect(player: Int, now: Long) {
        scores[player]++
        team++
        if (team >= ctx.options.coopTarget) {
            success = true
            finished = true
        }
    }

    override fun checkEnd(now: Long) {
        if (now >= endsAt) {
            success = team >= ctx.options.coopTarget
            finished = true
        }
    }

    override fun result() = DuelResult(kind, null, stats.stats(scores), coopSuccess = success ?: false)

    override fun modeView(player: Int, now: Long) = baseView(player).copy(team = team, teamTarget = ctx.options.coopTarget, endsAt = endsAt)
}
