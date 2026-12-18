package de.volab.app.domain.srs

import de.volab.app.data.db.Direction
import de.volab.app.data.db.ReviewStateEntity

/** Grade of one answer, mapped onto the SM-2 quality scale 0..5. */
enum class Grade(val quality: Int) {
    /** Did not know it / wrong answer. */
    AGAIN(1),

    /** Knew it with difficulty, or close but misspelled. */
    HARD(3),

    /** Correct. */
    GOOD(4),

    /** Correct and easy. */
    EASY(5),
}

/**
 * Spaced-repetition algorithm. SM-2 is the first implementation; FSRS can be added later
 * behind this interface (new fields would go into ReviewStateEntity via a migration).
 */
interface SrsScheduler {
    fun initial(vocabId: Long, direction: Direction, now: Long): ReviewStateEntity

    fun next(state: ReviewStateEntity, grade: Grade, now: Long): ReviewStateEntity
}

/**
 * Classic SuperMemo-2 (Wozniak 1990) with a minimum ease of 1.3. Correct answers before a word is due do not grow
 * the interval; wrong ones still reset it.
 */
class Sm2Scheduler : SrsScheduler {
    override fun initial(vocabId: Long, direction: Direction, now: Long) = ReviewStateEntity(
        vocabId = vocabId,
        direction = direction,
        ease = INITIAL_EASE,
        intervalDays = 0,
        dueAt = now,
        reps = 0,
        lapses = 0,
        lastResult = null,
    )

    override fun next(state: ReviewStateEntity, grade: Grade, now: Long): ReviewStateEntity {
        val q = grade.quality
        val newEase = (state.ease + (0.1 - (5 - q) * (0.08 + (5 - q) * 0.02))).coerceAtLeast(MIN_EASE)
        return if (q < 3) {
            state.copy(
                ease = newEase,
                intervalDays = 1,
                reps = 0,
                lapses = state.lapses + 1,
                dueAt = now + DAY_MS,
                lastResult = q,
            )
        } else if (state.lastResult != null && now < state.dueAt) {
            // Correct, but before it was due (e.g. "all words" or the same lesson twice in a row): the word was
            // just seen, so this says little about long-term memory. The interval stays; otherwise a few rounds
            // in a row would push a word weeks away (and make it bloom in the garden) without real learning.
            state.copy(lastResult = q)
        } else {
            val reps = state.reps + 1
            val interval = when (reps) {
                1 -> 1
                2 -> 6
                else -> Math.round(state.intervalDays * state.ease).toInt().coerceAtLeast(state.intervalDays + 1)
            }.coerceAtMost(MAX_INTERVAL_DAYS)
            state.copy(
                ease = newEase,
                intervalDays = interval,
                reps = reps,
                dueAt = now + interval * DAY_MS,
                lastResult = q,
            )
        }
    }

    companion object {
        const val INITIAL_EASE = 2.5
        const val MIN_EASE = 1.3
        const val MAX_INTERVAL_DAYS = 3650
        const val DAY_MS = 24L * 60 * 60 * 1000
    }
}
