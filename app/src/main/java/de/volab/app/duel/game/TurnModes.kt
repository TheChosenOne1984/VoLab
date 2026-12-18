package de.volab.app.duel.game

/**
 * Sudden Death: players answer in turns; the first wrong (or too slow) answer loses. The time per question shrinks by
 * [SHRINK] every round, down to [MIN_MS]. Both players see the question; only the player whose turn it is answers.
 */
class SuddenDeathMode : DuelMode {
    override val kind = DuelModeKind.SUDDEN_DEATH

    private lateinit var ctx: DuelContext
    private lateinit var maker: QuestionMaker
    private lateinit var order: WordOrder
    private val scores = mutableListOf(0, 0)
    private val stats = StatsBook()
    private var turn = HOST
    private var n = 0
    private var current: Asked? = null
    private var reveal: Pair<Long, Reveal>? = null
    private var loser: Int? = null

    override fun setup(ctx: DuelContext, now: Long) {
        this.ctx = ctx
        maker = QuestionMaker(ctx)
        order = WordOrder(ctx.vocab.size, ctx.random)
        turn = if (ctx.random.nextBoolean()) HOST else GUEST
        ask(now + DuelMode.START_COUNTDOWN_MS)
    }

    /** Time for question number [n] (both players' turns count): shrinks every full round. */
    fun timeFor(player: Int, n: Int): Long {
        var ms = ctx.options.secondsPerQuestion * 1000.0
        repeat(n / 2) { ms *= SHRINK }
        return ctx.options.questionMsFor(player, ms.toLong().coerceAtLeast(MIN_MS))
    }

    private fun ask(startAt: Long) {
        current = maker.ask(order.at(n), turn, maker.baseDirection(), startAt, timeFor(turn, n))
        reveal = null
    }

    override fun onAnswer(player: Int, action: PlayerAction, now: Long) {
        val q = current ?: return
        if (loser != null || reveal != null || action !is PlayerAction.Answer) return
        if (player != turn || action.questionId != q.id || now < q.startAt) return
        if (maker.isCorrect(q, action.text)) {
            stats.correct(player, maker.clampReaction(q, action.reactionMs, now))
            scores[player]++
            reveal = now + DuelMode.REVEAL_MS to Reveal(q.id, Feedback.CORRECT, q.prompt, q.answer, byPlayer = player)
        } else {
            stats.wrong(player, q.vocabIndex)
            lose(player, q, Feedback.WRONG, now)
        }
    }

    private fun lose(player: Int, q: Asked, feedback: Feedback, now: Long) {
        loser = player
        reveal = now + DuelMode.REVEAL_MS to Reveal(q.id, feedback, q.prompt, q.answer, byPlayer = player)
    }

    override fun onTick(now: Long) {
        val q = current ?: return
        val r = reveal
        if (r != null) {
            if (now >= r.first) {
                if (loser != null) {
                    current = null
                } else {
                    n++
                    turn = 1 - turn
                    ask(now + NEXT_MS)
                }
            }
            return
        }
        if (q.deadline != null && now > q.deadline + LATE_MS) {
            stats.missed(turn, q.vocabIndex)
            lose(turn, q, Feedback.TIMEOUT, now)
        }
    }

    override fun isFinished() = loser != null && current == null

    override fun result() = DuelResult(kind, loser?.let { 1 - it }, stats.stats(scores))

    override fun view(player: Int, now: Long): DuelView {
        if (isFinished()) return DuelView(kind, player, DuelPhase.FINISHED, scores.toList(), result = result())
        val q = current
        return DuelView(
            mode = kind,
            me = player,
            scores = scores.toList(),
            // The other player watches the same question (without choices to tap).
            question = q?.takeIf { reveal == null }?.view()?.let { if (player == turn) it else it.copy(choices = null) },
            reveal = reveal?.second,
            turn = turn,
        )
    }

    companion object {
        const val SHRINK = 0.9
        const val MIN_MS = 3_000L
        const val NEXT_MS = 800L
        const val LATE_MS = 300L
    }
}

/**
 * Memory: a shared grid of word and translation cards. Players take turns turning over two cards; a pair scores
 * and keeps the turn. The host owns the board; a face-down card is never sent (no peeking at the network data).
 */
class MemoryMode : DuelMode {
    override val kind = DuelModeKind.MEMORY

    private data class Card(val vocab: Int, val text: String, var faceUp: Boolean = false, var matchedBy: Int? = null)

    private lateinit var cards: List<Card>
    private val scores = mutableListOf(0, 0)
    private val stats = StatsBook()
    private var turn = HOST
    private val open = mutableListOf<Int>()
    private var hideAt: Long? = null
    private var startAt = 0L

    override fun setup(ctx: DuelContext, now: Long) {
        val pairs = ctx.vocab.indices.shuffled(ctx.random).take(MAX_PAIRS)
        cards = pairs.flatMap { listOf(Card(it, ctx.vocab[it].source), Card(it, ctx.vocab[it].target)) }.shuffled(ctx.random)
        turn = if (ctx.random.nextBoolean()) HOST else GUEST
        startAt = now + DuelMode.START_COUNTDOWN_MS
    }

    override fun onAnswer(player: Int, action: PlayerAction, now: Long) {
        if (action !is PlayerAction.Flip || player != turn || hideAt != null || now < startAt || isFinished()) return
        val card = cards.getOrNull(action.card) ?: return
        if (card.faceUp || card.matchedBy != null) return
        card.faceUp = true
        open += action.card
        if (open.size < 2) return
        val (a, b) = open.map { cards[it] }
        if (a.vocab == b.vocab) {
            a.matchedBy = player
            b.matchedBy = player
            scores[player]++
            stats.correct(player, 0)
            open.clear()
        } else {
            stats.wrong(player, null)
            hideAt = now + SHOW_MS
        }
    }

    override fun onTick(now: Long) {
        val h = hideAt ?: return
        if (now < h) return
        open.forEach { cards[it].faceUp = false }
        open.clear()
        hideAt = null
        turn = 1 - turn
    }

    override fun isFinished() = cards.all { it.matchedBy != null }

    override fun result() = DuelResult(kind, winnerByScore(scores), stats.stats(scores))

    override fun view(player: Int, now: Long): DuelView {
        if (isFinished()) return DuelView(kind, player, DuelPhase.FINISHED, scores.toList(), result = result())
        return DuelView(
            mode = kind,
            me = player,
            scores = scores.toList(),
            turn = turn,
            board = cards.map { c ->
                val shown = c.faceUp || c.matchedBy != null
                CardView(if (shown) c.text else null, shown, c.matchedBy)
            },
            // Before the first move: the shared countdown.
            startsAt = startAt.takeIf { now < it },
        )
    }

    companion object {
        const val MAX_PAIRS = 8
        const val SHOW_MS = 1_500L
    }
}
