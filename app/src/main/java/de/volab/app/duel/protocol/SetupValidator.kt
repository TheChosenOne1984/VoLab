package de.volab.app.duel.protocol

import de.volab.app.duel.game.DuelModeKind
import de.volab.app.duel.game.DuelOptions
import de.volab.app.duel.game.DuelResult
import de.volab.app.duel.game.DuelView
import de.volab.app.duel.game.DuelVocab
import de.volab.app.duel.game.Handicap
import de.volab.app.duel.game.MemoryMode
import de.volab.app.duel.game.PlayerStats

/**
 * Checks everything that comes from the other device (Addendum 02: "validate all received data; never trust the
 * peer"). Texts are trimmed and shortened, control characters removed; impossible numbers make the setup invalid.
 */
object SetupValidator {
    private val LOCALE = Regex("^[A-Za-z]{2,3}(-[A-Za-z0-9]{2,8}){0,3}$")
    private val CONTROL = Regex("[\\p{Cc}\\p{Cf}]")

    fun clean(text: String, max: Int = Protocol.MAX_TEXT): String = text.replace(CONTROL, " ").trim().take(max)

    fun deviceName(raw: String): String = clean(raw, Protocol.MAX_DEVICE_NAME).ifBlank { "?" }

    /** The cleaned setup, or null if it cannot be played. */
    fun validate(setup: GameSetup): GameSetup? {
        if (!LOCALE.matches(setup.sourceLocale) || !LOCALE.matches(setup.targetLocale)) return null
        if (setup.vocab.size !in 2..Protocol.MAX_VOCAB) return null
        val vocab = setup.vocab.map { v ->
            DuelVocab(clean(v.source), clean(v.target), v.alternatives.take(MAX_ALTERNATIVES).map { clean(it) }.filter { it.isNotEmpty() })
        }
        if (vocab.any { it.source.isEmpty() || it.target.isEmpty() }) return null
        val options = validOptions(setup.options) ?: return null
        if (options.mode == DuelModeKind.MEMORY && vocab.size < MIN_MEMORY_PAIRS) return null
        return setup.copy(vocab = vocab, options = options)
    }

    fun validOptions(o: DuelOptions): DuelOptions? {
        if (o.secondsPerQuestion !in 3..120) return null
        if (o.rounds !in 1..100) return null
        if (o.ropeSteps !in 1..20) return null
        if (o.timeLimitSeconds !in 10..1800) return null
        if (o.coopTarget !in 1..500) return null
        if (o.handicaps.size > 2) return null
        return o.copy(handicaps = (o.handicaps + listOf(Handicap(), Handicap())).take(2))
    }

    /**
     * The host's result, made safe to show (audit M1): exactly two players, numbers in range, missed words only as
     * indices of this game's list. Null if it cannot be shown at all.
     */
    fun validResult(r: DuelResult, vocabSize: Int): DuelResult? {
        if (r.players.size != 2) return null
        if (r.winner != null && r.winner !in 0..1) return null
        val players = r.players.map { p ->
            PlayerStats(
                correct = p.correct.coerceIn(0, MAX_COUNT),
                wrong = p.wrong.coerceIn(0, MAX_COUNT),
                score = p.score.coerceIn(-MAX_COUNT, MAX_COUNT),
                meanReactionMs = p.meanReactionMs.coerceIn(0, MAX_REACTION_MS),
                missed = p.missed.filter { it in 0 until vocabSize }.distinct(),
            )
        }
        return r.copy(players = players)
    }

    /** A view from the host for the guest: texts cleaned, lists and numbers kept to what the screen can show. */
    fun validView(v: DuelView): DuelView? {
        if (v.me !in 0..1) return null
        val steps = v.ropeSteps?.coerceIn(1, 20)
        return v.copy(
            scores = (v.scores.take(2) + listOf(0, 0)).take(2).map { it.coerceIn(-MAX_COUNT, MAX_COUNT) },
            question = v.question?.let { q ->
                q.copy(prompt = clean(q.prompt), choices = q.choices?.take(MAX_CHOICES)?.map { clean(it) })
            },
            reveal = v.reveal?.let {
                it.copy(
                    prompt = clean(it.prompt),
                    answer = clean(it.answer),
                    byPlayer = it.byPlayer?.takeIf { p ->
                        p in
                            0..1
                    },
                )
            },
            rope = v.rope?.let { r -> steps?.let { r.coerceIn(-it, it) } ?: 0 },
            ropeSteps = steps,
            progress = v.progress?.take(2)?.map { it.coerceIn(0, MAX_COUNT) },
            total = v.total?.coerceIn(1, MAX_COUNT),
            turn = v.turn?.takeIf { it in 0..1 },
            board = v.board?.take(2 * MemoryMode.MAX_PAIRS)?.map { c ->
                c.copy(text = c.text?.let { clean(it) }, matchedBy = c.matchedBy?.takeIf { it in 0..1 })
            },
            team = v.team?.coerceIn(0, MAX_COUNT),
            teamTarget = v.teamTarget?.coerceIn(1, MAX_COUNT),
            result = null,
        )
    }

    private const val MAX_COUNT = 10_000
    private const val MAX_REACTION_MS = 600_000L
    private const val MAX_CHOICES = 6
    private const val MAX_ALTERNATIVES = 10
    private const val MIN_MEMORY_PAIRS = 2

    init {
        check(MemoryMode.MAX_PAIRS >= MIN_MEMORY_PAIRS)
    }
}
