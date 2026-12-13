package de.volab.app.ui.learn

import de.volab.app.data.repo.ProgressRepository
import de.volab.app.domain.game.Rewards
import de.volab.app.domain.game.Sticker

/** What the end of a round shows besides the score. */
data class RewardUi(
    val stars: Int,
    val newStickers: List<Sticker> = emptyList(),
    val streak: Int = 0,
    /** Words that grew in the garden during this round. */
    val grown: Int = 0,
    /** Blitz: best score before this round, and whether it was beaten. */
    val previousBest: Int = 0,
    val newRecord: Boolean = false,
)

/** Call after the session was saved; [before] = stickers when the round started. */
suspend fun ProgressRepository.rewardAfter(
    learnerId: Long,
    mode: String,
    correct: Int,
    wrong: Int,
    before: Set<Sticker>,
    grown: Int = 0,
): RewardUi {
    val stats = stats(learnerId)
    return RewardUi(
        stars = Rewards.stars(mode, correct, wrong),
        newStickers = (Rewards.stickers(stats) - before).sortedBy { it.ordinal },
        streak = stats.currentStreak,
        grown = grown,
    )
}
