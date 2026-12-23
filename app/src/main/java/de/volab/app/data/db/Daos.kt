package de.volab.app.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface LearnerDao {
    @Query("SELECT * FROM learner ORDER BY createdAt")
    fun observeAll(): Flow<List<LearnerEntity>>

    @Query("SELECT * FROM learner ORDER BY createdAt")
    suspend fun getAll(): List<LearnerEntity>

    @Query("SELECT * FROM learner WHERE id = :id")
    fun observe(id: Long): Flow<LearnerEntity?>

    @Query("SELECT * FROM learner WHERE id = :id")
    suspend fun get(id: Long): LearnerEntity?

    @Insert
    suspend fun insert(learner: LearnerEntity): Long

    @Update
    suspend fun update(learner: LearnerEntity)

    @Query("DELETE FROM learner WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM learner WHERE uid = :uid")
    suspend fun getByUid(uid: String): LearnerEntity?

    @Query("UPDATE learner SET onlineImportAllowed = 0, lastImportOnline = 0")
    suspend fun disableAllOnlineImports()
}

@Dao
interface LanguageDao {
    @Query(
        """
        SELECT l.*, (SELECT COUNT(*) FROM vocab v JOIN batch b ON v.batchId = b.id WHERE b.languageId = l.id) AS vocabCount
        FROM language l WHERE l.learnerId = :learnerId ORDER BY l.displayName COLLATE NOCASE
        """,
    )
    fun observeForLearner(learnerId: Long): Flow<List<LanguageWithCount>>

    @Query("SELECT * FROM language WHERE learnerId = :learnerId ORDER BY displayName COLLATE NOCASE")
    suspend fun getForLearner(learnerId: Long): List<LanguageEntity>

    @Query("SELECT * FROM language WHERE id = :id")
    fun observe(id: Long): Flow<LanguageEntity?>

    @Query("SELECT * FROM language WHERE id = :id")
    suspend fun get(id: Long): LanguageEntity?

    @Insert
    suspend fun insert(language: LanguageEntity): Long

    @Update
    suspend fun update(language: LanguageEntity)

    @Query("DELETE FROM language WHERE id = :id")
    suspend fun delete(id: Long)

    /** All language tags in use (both sides of all pairs), e.g. for the speech status in the parent area. */
    @Query("SELECT sourceLocale FROM language UNION SELECT targetLocale FROM language")
    fun observeAllLocales(): Flow<List<String>>
}

@Dao
interface BatchDao {
    @Query(
        """
        SELECT b.*, (SELECT COUNT(*) FROM vocab v WHERE v.batchId = b.id) AS vocabCount
        FROM batch b WHERE b.languageId = :languageId ORDER BY b.sortIndex, b.createdAt
        """,
    )
    fun observeForLanguage(languageId: Long): Flow<List<BatchWithCount>>

    @Query("SELECT * FROM batch WHERE languageId = :languageId ORDER BY sortIndex, createdAt")
    suspend fun getForLanguage(languageId: Long): List<BatchEntity>

    @Query("SELECT * FROM batch WHERE id = :id")
    fun observe(id: Long): Flow<BatchEntity?>

    @Query("SELECT * FROM batch WHERE id = :id")
    suspend fun get(id: Long): BatchEntity?

    @Query("SELECT COALESCE(MAX(sortIndex), -1) + 1 FROM batch WHERE languageId = :languageId")
    suspend fun nextSortIndex(languageId: Long): Int

    @Insert
    suspend fun insert(batch: BatchEntity): Long

    @Update
    suspend fun update(batch: BatchEntity)

    @Update
    suspend fun updateAll(batches: List<BatchEntity>)

    @Query("DELETE FROM batch WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface VocabDao {
    @Query("SELECT * FROM vocab WHERE batchId = :batchId ORDER BY createdAt, id")
    fun observeForBatch(batchId: Long): Flow<List<VocabEntity>>

    @Query("SELECT * FROM vocab WHERE batchId = :batchId ORDER BY createdAt, id")
    suspend fun getForBatch(batchId: Long): List<VocabEntity>

    @Query("SELECT * FROM vocab WHERE batchId IN (:batchIds) ORDER BY batchId, createdAt, id")
    suspend fun getForBatches(batchIds: List<Long>): List<VocabEntity>

    @Query(
        """
        SELECT v.* FROM vocab v JOIN batch b ON v.batchId = b.id
        WHERE b.languageId = :languageId ORDER BY b.sortIndex, v.createdAt, v.id
        """,
    )
    suspend fun getForLanguage(languageId: Long): List<VocabEntity>

    @Query("SELECT * FROM vocab WHERE id = :id")
    suspend fun get(id: Long): VocabEntity?

    @Insert
    suspend fun insert(vocab: VocabEntity): Long

    @Insert
    suspend fun insertAll(vocab: List<VocabEntity>): List<Long>

    @Update
    suspend fun update(vocab: VocabEntity)

    @Delete
    suspend fun delete(vocab: VocabEntity)

    @Query("DELETE FROM vocab WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface ReviewDao {
    @Query("SELECT * FROM review_state WHERE vocabId IN (:vocabIds)")
    suspend fun getFor(vocabIds: List<Long>): List<ReviewStateEntity>

    @Upsert
    suspend fun upsert(state: ReviewStateEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(states: List<ReviewStateEntity>)

    @Delete
    suspend fun delete(state: ReviewStateEntity)

    @Query(
        """
        SELECT COUNT(*) FROM review_state r JOIN vocab v ON r.vocabId = v.id JOIN batch b ON v.batchId = b.id
        WHERE b.languageId = :languageId AND r.dueAt <= :now
        """,
    )
    fun observeDueCount(languageId: Long, now: Long): Flow<Int>

    @Query(
        """
        SELECT r.* FROM review_state r JOIN vocab v ON r.vocabId = v.id JOIN batch b ON v.batchId = b.id
        JOIN language l ON b.languageId = l.id WHERE l.learnerId = :learnerId
        """,
    )
    suspend fun getForLearner(learnerId: Long): List<ReviewStateEntity>

    @Query(
        """
        SELECT r.* FROM review_state r JOIN vocab v ON r.vocabId = v.id JOIN batch b ON v.batchId = b.id
        WHERE b.languageId = :languageId
        """,
    )
    suspend fun getForLanguage(languageId: Long): List<ReviewStateEntity>
}

@Dao
interface SessionDao {
    @Insert
    suspend fun insert(session: SessionEntity): Long

    @Update
    suspend fun update(session: SessionEntity)

    @Query("SELECT * FROM session WHERE learnerId = :learnerId ORDER BY startedAt DESC LIMIT :limit")
    fun observeRecent(learnerId: Long, limit: Int = 20): Flow<List<SessionEntity>>

    @Query("SELECT * FROM session WHERE learnerId = :learnerId ORDER BY startedAt")
    suspend fun getForLearner(learnerId: Long): List<SessionEntity>

    @Insert
    suspend fun insertAll(sessions: List<SessionEntity>)

    @Query("SELECT * FROM session WHERE id = :id")
    suspend fun get(id: Long): SessionEntity?

    @Query("DELETE FROM session WHERE id = :id")
    suspend fun delete(id: Long)

    /** Rounds that were left before the end (never finished): they count for nothing (audit L21). */
    @Query("DELETE FROM session WHERE endedAt IS NULL AND startedAt < :before")
    suspend fun deleteUnfinished(before: Long)
}

@Dao
interface SyncDao {
    @Query("SELECT * FROM sync_account")
    suspend fun accounts(): List<SyncAccountEntity>

    @Query("SELECT * FROM sync_account WHERE learnerId = :learnerId")
    suspend fun account(learnerId: Long): SyncAccountEntity?

    @Query("SELECT * FROM sync_account WHERE learnerId = :learnerId")
    fun observeAccount(learnerId: Long): Flow<SyncAccountEntity?>

    @Query("SELECT * FROM sync_account")
    fun observeAccounts(): Flow<List<SyncAccountEntity>>

    @Upsert
    suspend fun upsert(account: SyncAccountEntity)

    @Query("DELETE FROM sync_account WHERE learnerId = :learnerId")
    suspend fun delete(learnerId: Long)

    @Query("SELECT * FROM sync_hint WHERE learnerId = :learnerId")
    suspend fun hint(learnerId: Long): SyncHintEntity?

    @Query("SELECT * FROM sync_hint WHERE learnerId = :learnerId")
    fun observeHint(learnerId: Long): Flow<SyncHintEntity?>

    @Query("SELECT learnerId FROM sync_hint")
    fun observeHintLearners(): Flow<List<Long>>

    @Upsert
    suspend fun upsertHint(hint: SyncHintEntity)

    @Query("DELETE FROM sync_hint WHERE learnerId = :learnerId")
    suspend fun deleteHint(learnerId: Long)
}
