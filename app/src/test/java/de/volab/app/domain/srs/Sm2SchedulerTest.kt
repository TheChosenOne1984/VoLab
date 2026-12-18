package de.volab.app.domain.srs

import com.google.common.truth.Truth.assertThat
import de.volab.app.data.db.Direction
import de.volab.app.domain.srs.Sm2Scheduler.Companion.DAY_MS
import org.junit.Test

class Sm2SchedulerTest {
    private val sm2 = Sm2Scheduler()
    private val now = 1_000_000L

    @Test
    fun `initial state is due immediately with default ease`() {
        val s = sm2.initial(1, Direction.SRC_TO_TGT, now)
        assertThat(s.dueAt).isEqualTo(now)
        assertThat(s.ease).isEqualTo(2.5)
        assertThat(s.reps).isEqualTo(0)
        assertThat(s.lastResult).isNull()
    }

    @Test
    fun `correct answers grow the interval 1, 6, then by ease`() {
        var s = sm2.initial(1, Direction.SRC_TO_TGT, now)
        s = sm2.next(s, Grade.GOOD, now)
        assertThat(s.intervalDays).isEqualTo(1)
        assertThat(s.dueAt).isEqualTo(now + DAY_MS)
        s = sm2.next(s, Grade.GOOD, s.dueAt)
        assertThat(s.intervalDays).isEqualTo(6)
        s = sm2.next(s, Grade.GOOD, s.dueAt)
        // ease stays 2.5 for quality 4 -> 6 * 2.5 = 15
        assertThat(s.intervalDays).isEqualTo(15)
        assertThat(s.reps).isEqualTo(3)
    }

    @Test
    fun `wrong answer resets repetitions and counts a lapse`() {
        var s = sm2.initial(1, Direction.SRC_TO_TGT, now)
        repeat(3) { s = sm2.next(s, Grade.GOOD, now) }
        s = sm2.next(s, Grade.AGAIN, now)
        assertThat(s.reps).isEqualTo(0)
        assertThat(s.lapses).isEqualTo(1)
        assertThat(s.intervalDays).isEqualTo(1)
        assertThat(s.lastResult).isEqualTo(1)
    }

    @Test
    fun `ease never drops below minimum`() {
        var s = sm2.initial(1, Direction.SRC_TO_TGT, now)
        repeat(20) { s = sm2.next(s, Grade.AGAIN, now) }
        assertThat(s.ease).isAtLeast(Sm2Scheduler.MIN_EASE)
    }

    @Test
    fun `easy raises ease, hard lowers it`() {
        val base = sm2.initial(1, Direction.SRC_TO_TGT, now)
        assertThat(sm2.next(base, Grade.EASY, now).ease).isGreaterThan(2.5)
        assertThat(sm2.next(base, Grade.HARD, now).ease).isLessThan(2.5)
    }

    @Test
    fun `interval is capped`() {
        var s = sm2.initial(1, Direction.SRC_TO_TGT, now).copy(intervalDays = 3000, reps = 5, ease = 2.5)
        s = sm2.next(s, Grade.EASY, now)
        assertThat(s.intervalDays).isEqualTo(Sm2Scheduler.MAX_INTERVAL_DAYS)
    }

    @Test
    fun `correct answers before the word is due do not grow the interval`() {
        var s = sm2.next(sm2.initial(1, Direction.SRC_TO_TGT, now), Grade.GOOD, now)
        val learned = s
        // The same lesson three more times on the same day.
        repeat(3) { s = sm2.next(s, Grade.GOOD, now + 60_000) }
        assertThat(s.intervalDays).isEqualTo(learned.intervalDays)
        assertThat(s.reps).isEqualTo(learned.reps)
        assertThat(s.dueAt).isEqualTo(learned.dueAt)
        // Once due, it grows as usual.
        s = sm2.next(s, Grade.GOOD, s.dueAt)
        assertThat(s.intervalDays).isEqualTo(6)
    }

    @Test
    fun `a wrong answer before the word is due still sets it back`() {
        var s = sm2.next(sm2.initial(1, Direction.SRC_TO_TGT, now), Grade.GOOD, now)
        s = sm2.next(s, Grade.GOOD, s.dueAt) // 6 days
        s = sm2.next(s, Grade.AGAIN, s.dueAt - DAY_MS)
        assertThat(s.intervalDays).isEqualTo(1)
        assertThat(s.lapses).isEqualTo(1)
    }
}
