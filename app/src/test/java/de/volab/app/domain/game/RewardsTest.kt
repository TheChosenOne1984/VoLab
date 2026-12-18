package de.volab.app.domain.game

import com.google.common.truth.Truth.assertThat
import de.volab.app.data.db.Direction
import de.volab.app.data.db.ReviewStateEntity
import de.volab.app.data.db.SessionEntity
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Test

class RewardsTest {
    private val today = LocalDate.of(2026, 12, 13)

    private fun day(d: Int) = today.minusDays(d.toLong())

    private fun session(daysAgo: Int, mode: String = "TYPED", correct: Int = 5, wrong: Int = 0, ended: Boolean = true): SessionEntity {
        val start = day(daysAgo).atTime(16, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        return SessionEntity(
            learnerId = 1,
            mode = mode,
            startedAt = start,
            endedAt = if (ended) start + 60_000 else null,
            correct = correct,
            wrong = wrong,
        )
    }

    private fun state(vocab: Long, interval: Int, reviewed: Boolean = true, due: Long = Long.MAX_VALUE) =
        ReviewStateEntity(vocab, Direction.SRC_TO_TGT, 2.5, interval, due, 1, 0, if (reviewed) 4 else null)

    @Test fun stars_byAccuracy_andBlitzByScore() {
        assertThat(Rewards.stars("TYPED", 9, 1)).isEqualTo(3)
        assertThat(Rewards.stars("TYPED", 7, 3)).isEqualTo(2)
        assertThat(Rewards.stars("TYPED", 1, 9)).isEqualTo(1)
        assertThat(Rewards.stars("TYPED", 0, 0)).isEqualTo(0)
        assertThat(Rewards.stars(GameModes.BLITZ, 4, 0)).isEqualTo(0)
        assertThat(Rewards.stars(GameModes.BLITZ, 12, 9)).isEqualTo(2)
    }

    @Test fun stars_shortRoundsEarnLess() {
        // Kai: a round of 2 words must not be worth as much as a round of 20.
        assertThat(Rewards.stars("TYPED", 2, 0)).isEqualTo(1)
        assertThat(Rewards.stars("TYPED", 4, 0)).isEqualTo(1)
        assertThat(Rewards.stars("TYPED", 5, 0)).isEqualTo(2)
        assertThat(Rewards.stars("TYPED", 9, 0)).isEqualTo(2)
        assertThat(Rewards.stars("TYPED", 10, 0)).isEqualTo(3)
        // Size only caps; accuracy still decides.
        assertThat(Rewards.stars("TYPED", 12, 8)).isEqualTo(1)
    }

    @Test fun perfect_needsAtLeastTenWords() {
        val s = Rewards.stats(listOf(session(0, correct = 9), session(0, correct = 10)), emptyList(), today, ZoneOffset.UTC)
        assertThat(s.perfectRounds).isEqualTo(1)
    }

    @Test fun stickers_haveRisingGoals_andShowProgress() {
        val stats = LearnerStats(stars = 72, correctAnswers = 1200, bestStreak = 9)
        assertThat(Sticker.STARS_25.reached(stats)).isTrue()
        assertThat(Sticker.STARS_100.reached(stats)).isFalse()
        assertThat(Sticker.STARS_100.progress(stats)).isEqualTo(72)
        assertThat(Sticker.STARS_25.progress(stats)).isEqualTo(25) // capped at the goal
        assertThat(Rewards.stickers(stats)).containsExactly(
            Sticker.STARS_25,
            Sticker.CORRECT_100,
            Sticker.CORRECT_500,
            Sticker.CORRECT_1000,
            Sticker.STREAK_3,
            Sticker.STREAK_7,
        )
        // Every family climbs: goals strictly rising in album order.
        Sticker.entries.groupBy { it.kind }.values.forEach { family ->
            assertThat(family.map { it.goal }).isInStrictOrder()
        }
        assertThat(Sticker.entries.size).isAtLeast(40)
    }

    @Test fun streak_countsUpToToday_orYesterday() {
        val days = setOf(day(0), day(1), day(2), day(5))
        assertThat(Rewards.currentStreak(days, today)).isEqualTo(3)
        // Not learned yet today: yesterday's streak still counts.
        assertThat(Rewards.currentStreak(setOf(day(1), day(2)), today)).isEqualTo(2)
        assertThat(Rewards.currentStreak(setOf(day(2)), today)).isEqualTo(0)
    }

    @Test fun bestStreak_isKeptAfterAGap() {
        val days = setOf(day(10), day(9), day(8), day(7), day(1))
        assertThat(Rewards.bestStreak(days)).isEqualTo(4)
        assertThat(Rewards.currentStreak(days, today)).isEqualTo(1)
    }

    @Test fun stats_ignoreUnfinishedAndEmptySessions() {
        val s = Rewards.stats(
            listOf(
                session(0, correct = 10, wrong = 0),
                session(0, ended = false),
                session(1, correct = 0, wrong = 0),
                session(1, mode = GameModes.BLITZ, correct = 12, wrong = 3),
                session(2, mode = GameModes.MATCH, correct = 6, wrong = 2),
            ),
            listOf(state(1, 38), state(2, 3), state(3, 0, reviewed = false)),
            today,
            ZoneOffset.UTC,
        )
        assertThat(s.sessions).isEqualTo(3)
        assertThat(s.stars).isEqualTo(3 + 2 + 2)
        assertThat(s.currentStreak).isEqualTo(3)
        assertThat(s.perfectRounds).isEqualTo(1)
        assertThat(s.bestBlitz).isEqualTo(12)
        assertThat(s.flowers).isEqualTo(1)
        assertThat(
            Rewards.stickers(s),
        ).containsAtLeast(Sticker.FIRST_ROUND, Sticker.STREAK_3, Sticker.PERFECT, Sticker.FLOWER_1, Sticker.BLITZ_10, Sticker.MATCH_FIRST)
        assertThat(Rewards.stickers(s)).doesNotContain(Sticker.STARS_25)
        assertThat(s.correctAnswers).isEqualTo(10 + 12 + 6)
    }

    @Test fun garden_growsWithTheInterval_andNeverDies() {
        assertThat(Garden.stage(emptyList())).isEqualTo(PlantStage.SEED)
        assertThat(Garden.stage(listOf(state(1, 0, reviewed = false)))).isEqualTo(PlantStage.SEED)
        assertThat(Garden.stage(listOf(state(1, 1)))).isEqualTo(PlantStage.SPROUT)
        assertThat(Garden.stage(listOf(state(1, 6)))).isEqualTo(PlantStage.PLANT)
        assertThat(Garden.stage(listOf(state(1, 15)))).isEqualTo(PlantStage.BUD)
        assertThat(Garden.stage(listOf(state(1, 1), state(1, 38)))).isEqualTo(PlantStage.FLOWER)
        assertThat(Garden.thirsty(listOf(state(1, 1, due = 100)), now = 200)).isTrue()
        assertThat(Garden.thirsty(listOf(state(1, 1, due = 300)), now = 200)).isFalse()
    }
}
