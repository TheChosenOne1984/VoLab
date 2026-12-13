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
    /** 0–3 stars for one session. */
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
        return when {
            ratio >= 0.9 -> 3
            ratio >= 0.7 -> 2
            else -> 1
        }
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
            perfectRounds = done.count { it.mode != GameModes.BLITZ && it.wrong == 0 && it.correct >= 5 },
            flowers = flowers,
            bestBlitz = done.filter { it.mode == GameModes.BLITZ }.maxOfOrNull { it.correct } ?: 0,
            matchGames = done.count { it.mode == GameModes.MATCH },
            scrambleGames = done.count { it.mode == "SCRAMBLE" },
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
)

/** Collectable stickers, in album order. Each is earned once and kept. */
enum class Sticker(val reached: (LearnerStats) -> Boolean) {
    FIRST_ROUND({ it.sessions >= 1 }),
    STARS_10({ it.stars >= 10 }),
    STARS_50({ it.stars >= 50 }),
    STARS_200({ it.stars >= 200 }),
    STREAK_3({ it.bestStreak >= 3 }),
    STREAK_7({ it.bestStreak >= 7 }),
    STREAK_30({ it.bestStreak >= 30 }),
    DAYS_20({ it.learningDays >= 20 }),
    PERFECT({ it.perfectRounds >= 1 }),
    PERFECT_10({ it.perfectRounds >= 10 }),
    FLOWER_1({ it.flowers >= 1 }),
    FLOWER_25({ it.flowers >= 25 }),
    FLOWER_100({ it.flowers >= 100 }),
    BLITZ_10({ it.bestBlitz >= 10 }),
    BLITZ_20({ it.bestBlitz >= 20 }),
    MATCH_FIRST({ it.matchGames >= 1 }),
    SCRAMBLE_FIRST({ it.scrambleGames >= 1 }),
}
