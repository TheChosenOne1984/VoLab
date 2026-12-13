package de.volab.app.data.repo

import de.volab.app.data.db.ReviewStateEntity
import de.volab.app.data.db.SessionEntity
import de.volab.app.data.db.VoLabDatabase
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ReviewRepository @Inject constructor(db: VoLabDatabase) {
    private val reviews = db.reviewDao()
    private val sessions = db.sessionDao()

    suspend fun statesFor(vocabIds: List<Long>): List<ReviewStateEntity> =
        vocabIds.chunked(500).flatMap { reviews.getFor(it) }

    suspend fun save(state: ReviewStateEntity) = reviews.upsert(state)

    fun observeDueCount(languageId: Long, now: Long): Flow<Int> = reviews.observeDueCount(languageId, now)

    suspend fun startSession(learnerId: Long, mode: String, startedAt: Long): Long =
        sessions.insert(SessionEntity(learnerId = learnerId, mode = mode, startedAt = startedAt))

    suspend fun finishSession(id: Long, learnerId: Long, mode: String, startedAt: Long, endedAt: Long, correct: Int, wrong: Int) =
        sessions.update(
            SessionEntity(
                id = id,
                learnerId = learnerId,
                mode = mode,
                startedAt = startedAt,
                endedAt = endedAt,
                correct = correct,
                wrong = wrong,
            ),
        )

    fun observeRecentSessions(learnerId: Long): Flow<List<SessionEntity>> = sessions.observeRecent(learnerId)
}
