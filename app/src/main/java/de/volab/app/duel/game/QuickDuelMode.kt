package de.volab.app.duel.game

/**
 * Schnelles Duell: both players get the same word; the first correct answer scores. A wrong answer locks that player
 * out for [LOCKOUT_MS]. "First" is decided by the reaction time each device measured itself, not by which answer
 * arrived first: after the first correct answer the host waits [FAIR_WINDOW_MS] for a faster one from the other side,
 * so network delay never decides.
 */
class QuickDuelMode : DuelMode {
    override val kind = DuelModeKind.QUICK

    private lateinit var ctx: DuelContext
    private lateinit var maker: QuestionMaker
    private lateinit var order: WordOrder
    private val scores = mutableListOf(0, 0)
    private val stats = StatsBook()
    private var round = 0
    private var current: List<Asked> = emptyList()
    private val lockedUntil = LongArray(2)
    private val wrongThisQuestion = BooleanArray(2)
    private val pending = mutableListOf<Pair<Int, Long>>() // player, reactionMs
    private var decideAt: Long? = null
    private var reveal: Pair<Long, Map<Int, Reveal>>? = null // until, per player
    private var finished = false

    override fun setup(ctx: DuelContext, now: Long) {
        this.ctx = ctx
        maker = QuestionMaker(ctx)
        order = WordOrder(ctx.vocab.size, ctx.random)
        startQuestion(now + DuelMode.START_COUNTDOWN_MS)
    }

    private fun startQuestion(startAt: Long) {
        val index = order.at(round)
        val id = maker.newId()
        val base = maker.baseDirection()
        current = (0..1).map { p -> maker.ask(index, p, base, startAt, ctx.options.questionMsFor(p), id) }
        lockedUntil.fill(0)
        wrongThisQuestion.fill(false)
        pending.clear()
        decideAt = null
        reveal = null
    }

    override fun onAnswer(player: Int, action: PlayerAction, now: Long) {
        if (finished || reveal != null || action !is PlayerAction.Answer) return
        val q = current.getOrNull(player) ?: return
        if (action.questionId != q.id || now < q.startAt || now < lockedUntil[player]) return
        if (q.deadline != null && now > q.deadline + LATE_MS) return
        if (pending.any { it.first == player }) return
        if (maker.isCorrect(q, action.text)) {
            pending += player to maker.clampReaction(q, action.reactionMs, now)
            if (decideAt == null) decideAt = now + FAIR_WINDOW_MS
            if (pending.size == 2) decide(now)
        } else {
            stats.wrong(player, if (wrongThisQuestion[player]) null else q.vocabIndex)
            wrongThisQuestion[player] = true
            lockedUntil[player] = now + LOCKOUT_MS
        }
    }

    private fun decide(now: Long) {
        pending.forEach { (p, r) -> stats.correct(p, r) }
        val winner = pending.minBy { it.second }.first
        scores[winner]++
        val q = current[winner]
        reveal = now + DuelMode.REVEAL_MS to (0..1).associateWith { p ->
            Reveal(
                q.id,
                if (p == winner) Feedback.CORRECT else Feedback.OPPONENT_SCORED,
                current[p].prompt,
                current[p].answer,
                byPlayer = winner,
            )
        }
        decideAt = null
    }

    override fun onTick(now: Long) {
        if (finished) return
        val r = reveal
        if (r != null) {
            if (now >= r.first) next(now)
            return
        }
        decideAt?.let { if (now >= it) decide(now) }
        if (reveal == null && current.all { it.deadline != null && now > it.deadline + LATE_MS }) {
            // Nobody got it: both see the answer, and the word goes on both practice lists.
            (0..1).forEach { p -> if (!wrongThisQuestion[p]) stats.missed(p, current[p].vocabIndex) }
            reveal = now + DuelMode.REVEAL_MS to (0..1).associateWith { p ->
                Reveal(current[p].id, Feedback.NOBODY, current[p].prompt, current[p].answer)
            }
        }
    }

    private fun next(now: Long) {
        round++
        if (round >= ctx.options.rounds) {
            finished = true
            reveal = null
        } else {
            startQuestion(now + NEXT_COUNTDOWN_MS)
        }
    }

    override fun isFinished() = finished

    override fun result() = DuelResult(kind, winnerByScore(scores), stats.stats(scores))

    override fun view(player: Int, now: Long): DuelView {
        if (finished) return DuelView(kind, player, DuelPhase.FINISHED, scores.toList(), result = result())
        val r = reveal
        return DuelView(
            mode = kind,
            me = player,
            scores = scores.toList(),
            question = if (r == null) current[player].view() else null,
            reveal = r?.second?.get(player),
            lockedUntil = lockedUntil[player].takeIf { it > now },
            // Answered right, waiting for the fair window: no second answer.
            waiting = r == null && pending.any { it.first == player },
            progress = listOf(round, round),
            total = ctx.options.rounds,
        )
    }

    companion object {
        const val LOCKOUT_MS = 2_000L
        const val FAIR_WINDOW_MS = 400L
        const val NEXT_COUNTDOWN_MS = 1_000L

        /** Answers sent just before the deadline may arrive a little later. */
        const val LATE_MS = 300L
    }
}
