package de.volab.app.domain.game

import de.volab.app.data.db.ReviewStateEntity
import de.volab.app.data.db.SessionEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Session modes stored in [SessionEntity.mode] besides the answer types. */
object GameModes {
    const val MATCH = "MATCH"
    const val BLITZ = "BLITZ"
}

/**
 * Rewards are computed from data the app keeps anyway (finished sessions, review states) – nothing extra is stored,
 * so they survive backups and need no migration. Kind on purpose: no ranking, nothing can be lost, a missed day only
 * ends the current streak while the best streak and all stickers stay.
 */
object Rewards {
    /** A round needs at least this many answers for 2 stars, and [FULL_ROUND] for 3 – a round of 2 words is quick. */
    const val MID_ROUND = 5
    const val FULL_ROUND = 10

    /** "Flawless" only counts for rounds of at least this many answers without a mistake. */
    const val PERFECT_MIN = 10

    /**
     * 0–3 stars for one session: accuracy decides, but a short round can earn at most 1 star (under [MID_ROUND]
     * answers) or 2 (under [FULL_ROUND]). Kai: rewards came too easily with only a few words per round.
     */
    fun stars(mode: String, correct: Int, wrong: Int): Int {
        if (mode == GameModes.BLITZ) {
            return when {
                correct >= 15 -> 3
                correct >= 10 -> 2
                correct >= 5 -> 1
                else -> 0
            }
        }
        val total = correct + wrong
        if (total == 0) return 0
        val ratio = correct.toDouble() / total
        val byAccuracy = when {
            ratio >= 0.9 -> 3
            ratio >= 0.7 -> 2
            else -> 1
        }
        val bySize = when {
            total >= FULL_ROUND -> 3
            total >= MID_ROUND -> 2
            else -> 1
        }
        return minOf(byAccuracy, bySize)
    }

    /** Days in a row up to today – or up to yesterday, so the streak is not "gone" before today is over. */
    fun currentStreak(days: Set<LocalDate>, today: LocalDate): Int {
        var day = if (today in days) today else today.minusDays(1)
        var n = 0
        while (day in days) {
            n++
            day = day.minusDays(1)
        }
        return n
    }

    fun bestStreak(days: Set<LocalDate>): Int {
        var best = 0
        for (d in days) {
            if (d.minusDays(1) in days) continue // not the start of a run
            var n = 0
            var x = d
            while (x in days) {
                n++
                x = x.plusDays(1)
            }
            best = maxOf(best, n)
        }
        return best
    }

    fun stats(
        sessions: List<SessionEntity>,
        states: List<ReviewStateEntity>,
        today: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(),
    ): LearnerStats {
        val done = sessions.filter { it.endedAt != null && it.correct + it.wrong > 0 }
        val days = done.map { Instant.ofEpochMilli(it.startedAt).atZone(zone).toLocalDate() }.toSet()
        val flowers = states.groupBy { it.vocabId }.values.count { Garden.stage(it) == PlantStage.FLOWER }
        return LearnerStats(
            sessions = done.size,
            stars = done.sumOf { stars(it.mode, it.correct, it.wrong) },
            learningDays = days.size,
            currentStreak = currentStreak(days, today),
            bestStreak = bestStreak(days),
            perfectRounds = done.count { it.mode != GameModes.BLITZ && it.wrong == 0 && it.correct >= PERFECT_MIN },
            flowers = flowers,
            bestBlitz = done.filter { it.mode == GameModes.BLITZ }.maxOfOrNull { it.correct } ?: 0,
            matchGames = done.count { it.mode == GameModes.MATCH },
            scrambleGames = done.count { it.mode == "SCRAMBLE" },
            correctAnswers = done.sumOf { it.correct },
        )
    }

    fun stickers(stats: LearnerStats): Set<Sticker> = Sticker.entries.filter { it.reached(stats) }.toSet()
}

data class LearnerStats(
    val sessions: Int = 0,
    val stars: Int = 0,
    val learningDays: Int = 0,
    val currentStreak: Int = 0,
    val bestStreak: Int = 0,
    val perfectRounds: Int = 0,
    val flowers: Int = 0,
    val bestBlitz: Int = 0,
    val matchGames: Int = 0,
    val scrambleGames: Int = 0,
    val correctAnswers: Int = 0,
)

/** What a family of stickers counts. */
enum class StickerKind(val value: (LearnerStats) -> Int) {
    ROUNDS({ it.sessions }),
    STARS({ it.stars }),
    STREAK({ it.bestStreak }),
    DAYS({ it.learningDays }),
    PERFECT({ it.perfectRounds }),
    FLOWERS({ it.flowers }),
    CORRECT({ it.correctAnswers }),
    BLITZ({ it.bestBlitz }),
    MATCH({ it.matchGames }),
    SCRAMBLE({ it.scrambleGames }),
}

/**
 * Collectable stickers, in album order: families with rising goals, from a first quick win to goals that take a
 * year (365 days in a row, 10,000 correct answers). Each is earned once; the album shows how far along a locked one is.
 */
enum class Sticker(val kind: StickerKind, val goal: Int) {
    FIRST_ROUND(StickerKind.ROUNDS, 1),
    ROUNDS_25(StickerKind.ROUNDS, 25),
    ROUNDS_100(StickerKind.ROUNDS, 100),
    ROUNDS_250(StickerKind.ROUNDS, 250),
    STARS_25(StickerKind.STARS, 25),
    STARS_100(StickerKind.STARS, 100),
    STARS_300(StickerKind.STARS, 300),
    STARS_750(StickerKind.STARS, 750),
    STARS_1500(StickerKind.STARS, 1500),
    STREAK_3(StickerKind.STREAK, 3),
    STREAK_7(StickerKind.STREAK, 7),
    STREAK_14(StickerKind.STREAK, 14),
    STREAK_30(StickerKind.STREAK, 30),
    STREAK_100(StickerKind.STREAK, 100),
    STREAK_365(StickerKind.STREAK, 365),
    DAYS_10(StickerKind.DAYS, 10),
    DAYS_30(StickerKind.DAYS, 30),
    DAYS_100(StickerKind.DAYS, 100),
    DAYS_200(StickerKind.DAYS, 200),
    DAYS_365(StickerKind.DAYS, 365),
    PERFECT(StickerKind.PERFECT, 1),
    PERFECT_10(StickerKind.PERFECT, 10),
    PERFECT_50(StickerKind.PERFECT, 50),
    FLOWER_1(StickerKind.FLOWERS, 1),
    FLOWER_10(StickerKind.FLOWERS, 10),
    FLOWER_25(StickerKind.FLOWERS, 25),
    FLOWER_100(StickerKind.FLOWERS, 100),
    FLOWER_250(StickerKind.FLOWERS, 250),
    FLOWER_500(StickerKind.FLOWERS, 500),
    CORRECT_100(StickerKind.CORRECT, 100),
    CORRECT_500(StickerKind.CORRECT, 500),
    CORRECT_1000(StickerKind.CORRECT, 1000),
    CORRECT_2500(StickerKind.CORRECT, 2500),
    CORRECT_5000(StickerKind.CORRECT, 5000),
    CORRECT_10000(StickerKind.CORRECT, 10000),
    BLITZ_10(StickerKind.BLITZ, 10),
    BLITZ_20(StickerKind.BLITZ, 20),
    BLITZ_30(StickerKind.BLITZ, 30),
    MATCH_FIRST(StickerKind.MATCH, 1),
    MATCH_10(StickerKind.MATCH, 10),
    MATCH_50(StickerKind.MATCH, 50),
    SCRAMBLE_FIRST(StickerKind.SCRAMBLE, 1),
    SCRAMBLE_10(StickerKind.SCRAMBLE, 10),
    SCRAMBLE_50(StickerKind.SCRAMBLE, 50),
    ;

    /** Current count towards [goal], capped at the goal. */
    fun progress(stats: LearnerStats): Int = kind.value(stats).coerceAtMost(goal)

    fun reached(stats: LearnerStats): Boolean = kind.value(stats) >= goal

    companion object {
        /** Longest sticker name stored from outside (backup, sync, duel); real names are far shorter. */
        const val MAX_NAME = 40

        /** The sticker stored or received under [name]; null for none or a name this version does not know. */
        fun fromName(name: String?): Sticker? = name?.let { n -> entries.firstOrNull { it.name == n } }
    }
}
