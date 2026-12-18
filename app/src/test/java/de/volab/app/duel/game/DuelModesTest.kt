package de.volab.app.duel.game

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DuelModesTest {
    private val vocab = listOf(
        DuelVocab("Hund", "dog"),
        DuelVocab("Katze", "cat"),
        DuelVocab("Haus", "house", listOf("home")),
        DuelVocab("Baum", "tree"),
        DuelVocab("Buch", "book"),
        DuelVocab("Tisch", "table"),
    )

    private fun ctx(options: DuelOptions, seed: Int = 1) = DuelContext(vocab, options, "de", "en", Random(seed))

    private fun start(kind: DuelModeKind, options: DuelOptions = DuelOptions(mode = kind), seed: Int = 1): DuelMode =
        DuelMode.create(kind).also { it.setup(ctx(options.copy(mode = kind), seed), 0) }

    /** The right answer for what [view] asks (both directions). */
    private fun answerOf(q: QuestionView): String =
        vocab.firstOrNull { it.source == q.prompt }?.target ?: vocab.first { it.target == q.prompt }.source

    private fun wrongOf(q: QuestionView): String = q.choices?.first { it != answerOf(q) } ?: "xyzxyz"

    private fun DuelMode.q(player: Int, now: Long) = assertNotNull(view(player, now).question).let { view(player, now).question!! }

    private fun DuelMode.answer(player: Int, now: Long, right: Boolean, reactionMs: Long = 500) {
        val q = q(player, now)
        onAnswer(player, PlayerAction.Answer(q.id, if (right) answerOf(q) else wrongOf(q), reactionMs), now)
    }

    /** Ticks until the next question is shown to [player] (after feedback and countdown). */
    private fun DuelMode.advance(from: Long, player: Int = HOST): Long {
        var t = from
        while (t < from + 20_000) {
            t += 50
            onTick(t)
            val q = view(player, t).question
            if (isFinished() || view(player, t).waiting || (q != null && t >= q.startAt)) return t
        }
        error("no next question")
    }

    private val t0 = DuelMode.START_COUNTDOWN_MS

    // --- Quick duel ---

    @Test
    fun quick_bothSeeSameWordAndFasterReactionWinsEvenIfLater() {
        val m = start(DuelModeKind.QUICK)
        assertEquals(m.q(HOST, t0).prompt, m.q(GUEST, t0).prompt)
        assertEquals(m.q(HOST, t0).id, m.q(GUEST, t0).id)
        m.answer(HOST, t0 + 900, right = true, reactionMs = 900)
        assertTrue(m.view(HOST, t0 + 900).waiting)
        // Arrives later over the network, but the guest's device measured a faster reaction.
        m.answer(GUEST, t0 + 1_000, right = true, reactionMs = 700)
        val reveal = m.view(HOST, t0 + 1_000).reveal!!
        assertEquals(GUEST, reveal.byPlayer)
        assertEquals(Feedback.OPPONENT_SCORED, reveal.feedback)
        assertEquals(listOf(0, 1), m.view(HOST, t0 + 1_000).scores)
    }

    @Test
    fun quick_firstCorrectWinsAfterFairWindow() {
        val m = start(DuelModeKind.QUICK)
        m.answer(GUEST, t0 + 800, right = true, reactionMs = 800)
        m.onTick(t0 + 800 + QuickDuelMode.FAIR_WINDOW_MS - 1)
        assertNull(m.view(GUEST, t0 + 1_000).reveal)
        m.onTick(t0 + 800 + QuickDuelMode.FAIR_WINDOW_MS)
        assertEquals(Feedback.CORRECT, m.view(GUEST, t0 + 1_300).reveal!!.feedback)
        assertEquals(listOf(0, 1), m.view(GUEST, t0 + 1_300).scores)
    }

    @Test
    fun quick_wrongAnswerLocksOut() {
        val m = start(DuelModeKind.QUICK)
        m.answer(HOST, t0 + 500, right = false)
        assertEquals(t0 + 500 + QuickDuelMode.LOCKOUT_MS, m.view(HOST, t0 + 600).lockedUntil)
        m.answer(HOST, t0 + 1_000, right = true) // ignored: locked
        m.onTick(t0 + 2_000)
        assertNull(m.view(HOST, t0 + 2_000).reveal)
        m.answer(HOST, t0 + 2_600, right = true)
        m.onTick(t0 + 3_100)
        assertEquals(listOf(1, 0), m.view(HOST, t0 + 3_100).scores)
        assertEquals(1, m.result().players[HOST].wrong)
    }

    @Test
    fun quick_nobodyAnswersRevealsAndCountsAsMissed() {
        val m = start(DuelModeKind.QUICK, DuelOptions(secondsPerQuestion = 5))
        val prompt = m.q(HOST, t0).prompt
        m.onTick(t0 + 5_000 + QuickDuelMode.LATE_MS + 1)
        val r = m.view(GUEST, t0 + 5_400).reveal!!
        assertEquals(Feedback.NOBODY, r.feedback)
        assertEquals(prompt, r.prompt)
        assertEquals(1, m.result().players[HOST].missed.size)
        assertEquals(0, m.result().players[HOST].wrong)
    }

    @Test
    fun quick_staleOrEarlyAnswersAreIgnored() {
        val m = start(DuelModeKind.QUICK)
        val q = m.q(HOST, t0)
        m.onAnswer(HOST, PlayerAction.Answer(q.id + 99, answerOf(q), 100), t0 + 100)
        m.onAnswer(HOST, PlayerAction.Answer(q.id, answerOf(q), 100), t0 - 100) // before start
        m.onTick(t0 + 1_000)
        assertEquals(listOf(0, 0), m.view(HOST, t0 + 1_000).scores)
    }

    @Test
    fun quick_endsAfterRoundsWithWinner() {
        val m = start(DuelModeKind.QUICK, DuelOptions(rounds = 3))
        var t = t0
        repeat(3) {
            m.answer(HOST, t + 100, right = true)
            m.onTick(t + 100 + QuickDuelMode.FAIR_WINDOW_MS)
            t = m.advance(t + 100 + QuickDuelMode.FAIR_WINDOW_MS)
        }
        assertTrue(m.isFinished())
        val result = m.result()
        assertEquals(HOST, result.winner)
        assertEquals(3, result.players[HOST].correct)
        assertEquals(DuelPhase.FINISHED, m.view(GUEST, t).phase)
    }

    @Test
    fun quick_typedAnswerUsesTolerantMatcher() {
        val m = start(DuelModeKind.QUICK, DuelOptions(answerType = DuelAnswerType.TYPED))
        val q = m.q(HOST, t0)
        assertNull(q.choices)
        val answer = answerOf(q)
        // One typo, upper case.
        val typo = answer.uppercase().dropLast(1) + if (answer.last() == 'x') "y" else "x"
        m.onAnswer(HOST, PlayerAction.Answer(q.id, typo, 400), t0 + 400)
        m.onTick(t0 + 400 + QuickDuelMode.FAIR_WINDOW_MS)
        assertEquals(listOf(1, 0), m.view(HOST, t0 + 1_000).scores)
    }

    // --- Tug of war ---

    @Test
    fun tug_correctAnswersPullTheRopeToTheEdge() {
        val m = start(DuelModeKind.TUG, DuelOptions(ropeSteps = 3))
        var t = t0
        m.answer(GUEST, t + 100, right = true)
        assertEquals(1, m.view(HOST, t + 100).rope)
        repeat(4) {
            m.answer(HOST, t + 100, right = true)
            t = m.advance(t + 100)
        }
        assertTrue(m.isFinished())
        assertEquals(HOST, m.result().winner)
    }

    @Test
    fun tug_timeLimitDecidesByRopeSide() {
        val m = start(DuelModeKind.TUG, DuelOptions(ropeSteps = 5, timeLimitSeconds = 30))
        m.answer(GUEST, t0 + 100, right = true)
        m.answer(HOST, t0 + 100, right = false)
        m.onTick(t0 + 30_000)
        assertTrue(m.isFinished())
        assertEquals(GUEST, m.result().winner)
    }

    @Test
    fun tug_drawWhenRopeInMiddle() {
        val m = start(DuelModeKind.TUG, DuelOptions(timeLimitSeconds = 30))
        m.onTick(t0 + 30_000)
        assertNull(m.result().winner)
    }

    @Test
    fun tug_playersAnswerIndependently() {
        val m = start(DuelModeKind.TUG)
        m.answer(HOST, t0 + 100, right = true)
        // Guest still has its own open question.
        assertNotNull(m.view(GUEST, t0 + 200).question)
        assertEquals(Feedback.CORRECT, m.view(HOST, t0 + 200).reveal!!.feedback)
    }

    // --- Race ---

    @Test
    fun race_moreCorrectWins() {
        val m = start(DuelModeKind.RACE)
        var th = t0
        var tg = t0
        repeat(vocab.size) {
            m.answer(HOST, th + 100, right = true)
            th = m.advance(th + 100, HOST)
        }
        assertFalse(m.isFinished())
        assertTrue(m.view(HOST, th).waiting)
        repeat(vocab.size) { i ->
            m.answer(GUEST, maxOf(tg, th) + 100, right = i > 0)
            tg = m.advance(maxOf(tg, th) + 100, GUEST)
        }
        assertTrue(m.isFinished())
        assertEquals(HOST, m.result().winner)
        assertEquals(1, m.result().players[GUEST].missed.size)
    }

    @Test
    fun race_sameScoreFasterWins() {
        val m = start(DuelModeKind.RACE)
        var t = t0
        repeat(vocab.size) {
            m.answer(GUEST, t + 100, right = true)
            m.answer(HOST, t + 300, right = true)
            t = m.advance(t + 300, HOST)
        }
        assertTrue(m.isFinished())
        assertEquals(GUEST, m.result().winner)
    }

    @Test
    fun race_timeoutsAlwaysEndTheGame() {
        val m = start(DuelModeKind.RACE, DuelOptions(secondsPerQuestion = 3))
        var t = t0
        while (!m.isFinished() && t < 200_000) {
            t += 100
            m.onTick(t)
        }
        assertTrue(m.isFinished())
        assertNull(m.result().winner)
        assertEquals(vocab.size, m.result().players[HOST].missed.size)
    }

    // --- Sudden death ---

    @Test
    fun suddenDeath_wrongAnswerLoses() {
        val m = start(DuelModeKind.SUDDEN_DEATH)
        val first = m.view(HOST, t0).turn!!
        m.answer(first, t0 + 100, right = true)
        val t = m.advance(t0 + 100)
        val second = 1 - first
        assertEquals(second, m.view(HOST, t).turn)
        m.answer(second, t + 100, right = false)
        m.advance(t + 100)
        assertTrue(m.isFinished())
        assertEquals(first, m.result().winner)
    }

    @Test
    fun suddenDeath_onlyActivePlayerAnswersAndWatcherHasNoChoices() {
        val m = start(DuelModeKind.SUDDEN_DEATH)
        val active = m.view(HOST, t0).turn!!
        val watcher = 1 - active
        assertNotNull(m.q(active, t0).choices)
        assertNull(m.q(watcher, t0).choices)
        val q = m.q(active, t0)
        m.onAnswer(watcher, PlayerAction.Answer(q.id, "nonsense", 100), t0 + 100)
        assertNull(m.view(HOST, t0 + 100).reveal)
    }

    @Test
    fun suddenDeath_timeoutLosesAndTimeShrinks() {
        val m = DuelMode.create(DuelModeKind.SUDDEN_DEATH) as SuddenDeathMode
        m.setup(ctx(DuelOptions(mode = DuelModeKind.SUDDEN_DEATH, secondsPerQuestion = 10)), 0)
        assertEquals(10_000, m.timeFor(HOST, 0))
        assertEquals(10_000, m.timeFor(HOST, 1))
        assertEquals(9_000, m.timeFor(HOST, 2))
        assertEquals(SuddenDeathMode.MIN_MS, m.timeFor(HOST, 200))
        val active = m.view(HOST, t0).turn!!
        m.onTick(t0 + 10_000 + SuddenDeathMode.LATE_MS + 1)
        assertEquals(Feedback.TIMEOUT, m.view(HOST, t0 + 10_400).reveal!!.feedback)
        m.onTick(t0 + 20_000)
        assertTrue(m.isFinished())
        assertEquals(1 - active, m.result().winner)
    }

    // --- Memory ---

    @Test
    fun memory_faceDownCardsAreNeverSent() {
        val m = start(DuelModeKind.MEMORY)
        val board = m.view(GUEST, t0).board!!
        assertEquals(2 * minOf(vocab.size, MemoryMode.MAX_PAIRS), board.size)
        assertTrue(board.all { it.text == null && !it.faceUp })
        assertEquals(t0, m.view(GUEST, 0).startsAt)
    }

    @Test
    fun memory_pairKeepsTurnMismatchPassesIt() {
        val m = start(DuelModeKind.MEMORY)
        val player = m.view(HOST, t0).turn!!
        val texts = revealAll(m)
        val pairOf = { i: Int -> texts.indices.first { j -> j != i && sameVocab(texts[i], texts[j]) } }
        // A pair: scores, keeps the turn.
        m.onAnswer(player, PlayerAction.Flip(0), t0)
        m.onAnswer(player, PlayerAction.Flip(pairOf(0)), t0)
        assertEquals(1, m.view(HOST, t0).scores[player])
        assertEquals(player, m.view(HOST, t0).turn)
        assertEquals(player, m.view(HOST, t0).board!![0].matchedBy)
        // A mismatch: shown briefly, then the other player.
        val a = texts.indices.first { it != 0 && it != pairOf(0) }
        val b = texts.indices.first { it != 0 && it != pairOf(0) && it != a && it != pairOf(a) }
        m.onAnswer(player, PlayerAction.Flip(a), t0 + 10)
        m.onAnswer(player, PlayerAction.Flip(b), t0 + 10)
        assertEquals(texts[b], m.view(1 - player, t0 + 20).board!![b].text)
        m.onAnswer(player, PlayerAction.Flip(pairOf(a)), t0 + 20) // ignored while showing
        m.onTick(t0 + 10 + MemoryMode.SHOW_MS)
        val after = m.view(HOST, t0 + 2_000)
        assertEquals(1 - player, after.turn)
        assertNull(after.board!![a].text)
        // Wrong player cannot flip.
        m.onAnswer(player, PlayerAction.Flip(a), t0 + 2_000)
        assertFalse(m.view(HOST, t0 + 2_000).board!![a].faceUp)
    }

    @Test
    fun memory_endsWhenAllPairsFound() {
        val m = start(DuelModeKind.MEMORY)
        val texts = revealAll(m)
        val done = mutableSetOf<Int>()
        for (i in texts.indices) {
            if (i in done) continue
            val j = texts.indices.first { it != i && it !in done && sameVocab(texts[i], texts[it]) }
            val p = m.view(HOST, t0).turn!!
            m.onAnswer(p, PlayerAction.Flip(i), t0)
            m.onAnswer(p, PlayerAction.Flip(j), t0)
            done += listOf(i, j)
        }
        assertTrue(m.isFinished())
        assertEquals(texts.size / 2, m.result().players.sumOf { it.score })
    }

    /** Learns the hidden board by flipping two cards at a time on a copy (same seed). */
    private fun revealAll(original: DuelMode): List<String> {
        val copy = start(DuelModeKind.MEMORY)
        val size = original.view(HOST, t0).board!!.size
        var t = t0
        return (0 until size).map { i ->
            val p = copy.view(HOST, t).turn!!
            copy.onAnswer(p, PlayerAction.Flip(i), t)
            val text = copy.view(HOST, t).board!![i].text!!
            // Second flip on a card that is surely different (or completes nothing): flip i back via a mismatch.
            val other = (0 until size).first {
                it != i &&
                    copy.view(HOST, t).board!![it].matchedBy == null &&
                    !copy.view(HOST, t).board!![it].faceUp
            }
            copy.onAnswer(p, PlayerAction.Flip(other), t)
            t += MemoryMode.SHOW_MS
            copy.onTick(t)
            text
        }
    }

    private fun sameVocab(a: String, b: String) = vocab.any { (it.source == a && it.target == b) || (it.source == b && it.target == a) }

    // --- Coop ---

    @Test
    fun coop_teamReachesTarget() {
        val m = start(DuelModeKind.COOP, DuelOptions(coopTarget = 4))
        assertNotEquals(m.q(HOST, t0).prompt, m.q(GUEST, t0).prompt)
        var t = t0
        repeat(2) {
            m.answer(HOST, t + 100, right = true)
            m.answer(GUEST, t + 100, right = true)
            t = m.advance(t + 100)
        }
        assertTrue(m.isFinished())
        val result = m.result()
        assertEquals(true, result.coopSuccess)
        assertNull(result.winner)
    }

    @Test
    fun coop_timeUpFails() {
        val m = start(DuelModeKind.COOP, DuelOptions(coopTarget = 10, timeLimitSeconds = 20))
        m.answer(HOST, t0 + 100, right = true)
        assertEquals(1, m.view(GUEST, t0 + 100).team)
        m.onTick(t0 + 20_000)
        assertTrue(m.isFinished())
        assertEquals(false, m.result().coopSuccess)
    }

    // --- Handicaps ---

    @Test
    fun handicaps_applyPerPlayer() {
        val options = DuelOptions(
            answerType = DuelAnswerType.TYPED,
            secondsPerQuestion = 10,
            handicaps = listOf(Handicap(), Handicap(extraTime = true, choice = true, easyDirection = true)),
        )
        val m = start(DuelModeKind.QUICK, options)
        val host = m.q(HOST, t0)
        val guest = m.q(GUEST, t0)
        assertNull(host.choices)
        assertNotNull(guest.choices)
        assertEquals("de", host.promptLocale)
        assertEquals("en", guest.promptLocale) // easier direction: answer in German
        assertEquals(10_000, host.deadline!! - host.startAt)
        assertEquals(15_000, guest.deadline!! - guest.startAt)
        assertEquals(host.id, guest.id)
        assertTrue(guest.choices!!.contains(answerOf(guest)))
    }

    @Test
    fun mixedDirection_usesBoth() {
        val m = start(DuelModeKind.TUG, DuelOptions(direction = DuelDirection.MIXED))
        val locales = mutableSetOf<String>()
        var t = t0
        repeat(12) {
            locales += m.q(HOST, t).promptLocale
            m.answer(HOST, t + 10, right = false)
            t = m.advance(t + 10)
        }
        assertEquals(setOf("de", "en"), locales)
    }

    @Test
    fun wordOrder_neverRepeatsBackToBack() {
        val order = WordOrder(3, Random(7))
        val list = (0 until 300).map { order.at(it) }
        assertTrue(list.zipWithNext().none { (a, b) -> a == b })
        assertEquals(setOf(0, 1, 2), list.take(3).toSet())
    }

    @Test
    fun reactionTimeIsClampedToWhatTheHostSaw() {
        val maker = QuestionMaker(ctx(DuelOptions()))
        val q = maker.ask(0, HOST, DuelDirection.SRC_TO_TGT, startAt = 1_000, durationMs = 10_000)
        assertEquals(0, maker.clampReaction(q, -50, 1_200))
        assertEquals(700, maker.clampReaction(q, 5_000, 1_200))
        assertEquals(150, maker.clampReaction(q, 150, 1_200))
    }

    @Test
    fun viewTimesAreMapped() {
        val v = DuelView(
            mode = DuelModeKind.QUICK,
            me = GUEST,
            question = QuestionView(1, "a", "de", "en", null, startAt = 100, deadline = 200),
            lockedUntil = 300,
            endsAt = 400,
            startsAt = 50,
        ).mapTimes { it + 1_000 }
        assertEquals(1_100L, v.question!!.startAt)
        assertEquals(1_200L, v.question.deadline)
        assertEquals(1_300L, v.lockedUntil)
        assertEquals(1_400L, v.endsAt)
        assertEquals(1_050L, v.startsAt)
    }
}
