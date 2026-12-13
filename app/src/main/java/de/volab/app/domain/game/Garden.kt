package de.volab.app.domain.game

import de.volab.app.data.db.ReviewStateEntity

/** How far a word has grown in the vocabulary garden. */
enum class PlantStage { SEED, SPROUT, PLANT, BUD, FLOWER }

/**
 * The garden shows the spaced-repetition state of every word as a plant – no extra data, just a picture of what the
 * scheduler already knows. With SM-2 a word goes 1 → 6 → ~15 → ~38 days after correct answers, so each correct review
 * grows it by one stage; "Nein" sets the interval back to 1 day, i.e. back to a sprout (it never dies).
 */
object Garden {
    /** [states]: the review states of one word (both directions). */
    fun stage(states: List<ReviewStateEntity>): PlantStage {
        val reviewed = states.filter { it.lastResult != null }
        if (reviewed.isEmpty()) return PlantStage.SEED
        val interval = reviewed.maxOf { it.intervalDays }
        return when {
            interval <= 1 -> PlantStage.SPROUT
            interval <= 6 -> PlantStage.PLANT
            interval <= 20 -> PlantStage.BUD
            else -> PlantStage.FLOWER
        }
    }

    /** Due for review: the plant wants water. */
    fun thirsty(states: List<ReviewStateEntity>, now: Long): Boolean = states.any { it.lastResult != null && it.dueAt <= now }
}
