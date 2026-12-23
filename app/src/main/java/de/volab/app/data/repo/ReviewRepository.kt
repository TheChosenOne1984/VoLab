package de.volab.app.data.repo

import de.volab.app.data.db.ReviewStateEntity
import de.volab.app.data.db.SessionEntity
import de.volab.app.data.db.VoLabDatabase
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

@Singleton
class ReviewRepository @Inject constructor(db: VoLabDatabase, private val clock: Clock) {
    private val reviews = db.reviewDao()
    private val sessions = db.sessionDao()

    suspend fun statesFor(vocabIds: List<Long>): List<ReviewStateEntity> = vocabIds.chunked(500).flatMap { reviews.getFor(it) }

    suspend fun save(state: ReviewStateEntity) = reviews.upsert(state.copy(updatedAt = clock.now()))

    fun observeDueCount(languageId: Long, now: Long): Flow<Int> = reviews.observeDueCount(languageId, now)

    suspend fun startSession(learnerId: Long, mode: String, startedAt: Long): Long =
        sessions.insert(SessionEntity(learnerId = learnerId, mode = mode, startedAt = startedAt, updatedAt = clock.now()))

    /** Keeps the session's sync id (the row is read and copied, not rebuilt). */
    suspend fun finishSession(id: Long, learnerId: Long, mode: String, startedAt: Long, endedAt: Long, correct: Int, wrong: Int) {
        val base = sessions.get(id) ?: SessionEntity(id = id, learnerId = learnerId, mode = mode, startedAt = startedAt)
        sessions.update(
            base.copy(mode = mode, startedAt = startedAt, endedAt = endedAt, correct = correct, wrong = wrong, updatedAt = clock.now()),
        )
    }

    /** Removes rounds left before the end, started before [before] (so none still running). */
    suspend fun purgeUnfinishedSessions(before: Long) = sessions.deleteUnfinished(before)

    fun observeRecentSessions(learnerId: Long): Flow<List<SessionEntity>> = sessions.observeRecent(learnerId)
}
