package de.volab.app.data.repo

import de.volab.app.data.db.VoLabDatabase
import de.volab.app.data.db.VocabEntity
import de.volab.app.domain.game.Garden
import de.volab.app.domain.game.LearnerStats
import de.volab.app.domain.game.PlantStage
import de.volab.app.domain.game.Rewards
import de.volab.app.domain.game.Sticker
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/** One word in the garden. */
data class GardenPlant(val vocab: VocabEntity, val stage: PlantStage, val thirsty: Boolean)

/** Stars, streak, stickers and garden – all derived from sessions and review states (see [Rewards]). */
@Singleton
class ProgressRepository @Inject constructor(private val db: VoLabDatabase, private val clock: Clock) {
    suspend fun stats(learnerId: Long): LearnerStats {
        val today = Instant.ofEpochMilli(clock.now()).atZone(ZoneId.systemDefault()).toLocalDate()
        return Rewards.stats(db.sessionDao().getForLearner(learnerId), db.reviewDao().getForLearner(learnerId), today)
    }

    suspend fun stickers(learnerId: Long): Set<Sticker> = Rewards.stickers(stats(learnerId))

    suspend fun garden(languageId: Long): List<GardenPlant> {
        val vocab = db.vocabDao().getForLanguage(languageId)
        val states = db.reviewDao().getForLanguage(languageId).groupBy { it.vocabId }
        val now = clock.now()
        return vocab.map { v ->
            val s = states[v.id].orEmpty()
            GardenPlant(v, Garden.stage(s), Garden.thirsty(s, now))
        }
    }
}
