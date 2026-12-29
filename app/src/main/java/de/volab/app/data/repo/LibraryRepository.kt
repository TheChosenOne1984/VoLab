package de.volab.app.data.repo

import androidx.room.withTransaction
import de.volab.app.data.db.BatchEntity
import de.volab.app.data.db.BatchWithCount
import de.volab.app.data.db.LanguageEntity
import de.volab.app.data.db.LanguageWithCount
import de.volab.app.data.db.LearnerEntity
import de.volab.app.data.db.VoLabDatabase
import de.volab.app.data.db.VocabEntity
import de.volab.app.domain.game.Sticker
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random
import kotlinx.coroutines.flow.Flow

/** CRUD for learners, languages, batches and vocabulary. */
@Singleton
class LibraryRepository @Inject constructor(private val db: VoLabDatabase, private val clock: Clock) {
    private val learners = db.learnerDao()
    private val languages = db.languageDao()
    private val batches = db.batchDao()
    private val vocab = db.vocabDao()

    /** All language tags in use, both sides of all pairs. */
    fun observeAllLocales(): Flow<List<String>> = languages.observeAllLocales()

    // --- Learners -------------------------------------------------------------------------
    fun observeLearners(): Flow<List<LearnerEntity>> = learners.observeAll()

    fun observeLearner(id: Long): Flow<LearnerEntity?> = learners.observe(id)

    suspend fun getLearner(id: Long): LearnerEntity? = learners.get(id)

    suspend fun addLearner(name: String, avatar: Int = Random.nextInt(0, Int.MAX_VALUE)): Long =
        clock.now().let { now -> learners.insert(LearnerEntity(name = name.trim(), avatar = avatar, createdAt = now, updatedAt = now)) }

    suspend fun renameLearner(id: Long, name: String) {
        learners.get(id)?.let { learners.update(it.copy(name = name.trim(), updatedAt = clock.now())) }
    }

    suspend fun setImportEnabled(id: Long, enabled: Boolean) {
        learners.get(id)?.let { learners.update(it.copy(importEnabled = enabled)) }
    }

    suspend fun setOnlineImportAllowed(id: Long, allowed: Boolean) {
        learners.get(id)?.let { learners.update(it.copy(onlineImportAllowed = allowed, lastImportOnline = it.lastImportOnline && allowed)) }
    }

    suspend fun rememberImportChoice(id: Long, online: Boolean) {
        learners.get(id)?.let { learners.update(it.copy(lastImportOnline = online)) }
    }

    suspend fun newAvatar(id: Long) {
        learners.get(id)?.let { learners.update(it.copy(avatar = Random.nextInt(0, Int.MAX_VALUE), updatedAt = clock.now())) }
    }

    /** The sticker the child wears on the avatar, or null to take it off. Synced like the avatar. */
    suspend fun setBadge(id: Long, sticker: Sticker?) {
        learners.get(id)?.takeIf { it.badge != sticker?.name }?.let {
            learners.update(it.copy(badge = sticker?.name, updatedAt = clock.now()))
        }
    }

    suspend fun deleteLearner(id: Long) = learners.delete(id)

    // --- Languages ------------------------------------------------------------------------
    fun observeLanguages(learnerId: Long): Flow<List<LanguageWithCount>> = languages.observeForLearner(learnerId)

    fun observeLanguage(id: Long): Flow<LanguageEntity?> = languages.observe(id)

    suspend fun getLanguage(id: Long): LanguageEntity? = languages.get(id)

    suspend fun getLanguages(learnerId: Long): List<LanguageEntity> = languages.getForLearner(learnerId)

    suspend fun addLanguage(learnerId: Long, sourceLocale: String, targetLocale: String, displayName: String): Long = languages.insert(
        LanguageEntity(
            learnerId = learnerId,
            sourceLocale = sourceLocale,
            targetLocale = targetLocale,
            displayName = displayName.trim(),
            updatedAt = clock.now(),
        ),
    )

    suspend fun updateLanguage(language: LanguageEntity) =
        languages.update(language.copy(displayName = language.displayName.trim(), updatedAt = clock.now()))

    suspend fun deleteLanguage(id: Long) = languages.delete(id)

    // --- Batches --------------------------------------------------------------------------
    fun observeBatches(languageId: Long): Flow<List<BatchWithCount>> = batches.observeForLanguage(languageId)

    suspend fun getBatches(languageId: Long): List<BatchEntity> = batches.getForLanguage(languageId)

    suspend fun addBatch(languageId: Long, name: String): Long = batches.insert(
        BatchEntity(
            languageId = languageId,
            name = name.trim(),
            createdAt = clock.now(),
            sortIndex = batches.nextSortIndex(languageId),
            updatedAt = clock.now(),
        ),
    )

    suspend fun renameBatch(id: Long, name: String) {
        batches.get(id)?.let { batches.update(it.copy(name = name.trim(), updatedAt = clock.now())) }
    }

    /** Moves a batch one position up (-1) or down (+1). */
    suspend fun moveBatch(id: Long, delta: Int) {
        db.withTransaction {
            val batch = batches.get(id) ?: return@withTransaction
            val list = batches.getForLanguage(batch.languageId).toMutableList()
            val from = list.indexOfFirst { it.id == id }
            val to = (from + delta).coerceIn(0, list.lastIndex)
            if (from == to) return@withTransaction
            val item = list.removeAt(from)
            list.add(to, item)
            val now = clock.now()
            batches.updateAll(list.mapIndexed { index, b -> if (b.sortIndex == index) b else b.copy(sortIndex = index, updatedAt = now) })
        }
    }

    suspend fun deleteBatch(id: Long) = batches.delete(id)

    // --- Vocabulary -----------------------------------------------------------------------
    fun observeVocab(batchId: Long): Flow<List<VocabEntity>> = vocab.observeForBatch(batchId)

    suspend fun getVocabForBatches(batchIds: List<Long>): List<VocabEntity> = vocab.getForBatches(batchIds)

    suspend fun getVocabForLanguage(languageId: Long): List<VocabEntity> = vocab.getForLanguage(languageId)

    suspend fun addVocab(
        batchId: Long,
        source: String,
        target: String,
        alternatives: List<String> = emptyList(),
        notes: String = "",
    ): Long = vocab.insert(
        VocabEntity(
            batchId = batchId,
            sourceText = source.trim(),
            targetText = target.trim(),
            altTargets = alternatives.map { it.trim() }.filter { it.isNotEmpty() },
            notes = notes.trim(),
            createdAt = clock.now(),
            updatedAt = clock.now(),
        ),
    )

    suspend fun addVocabList(items: List<VocabEntity>): List<Long> = db.withTransaction {
        val now = clock.now()
        // Keep the given order stable by giving each item its own timestamp offset.
        vocab.insertAll(items.mapIndexed { i, v -> v.copy(id = 0, createdAt = now + i, updatedAt = now) })
    }

    suspend fun updateVocab(item: VocabEntity) = vocab.update(
        item.copy(
            sourceText = item.sourceText.trim(),
            targetText = item.targetText.trim(),
            altTargets = item.altTargets.map { it.trim() }.filter { it.isNotEmpty() },
            notes = item.notes.trim(),
            updatedAt = clock.now(),
        ),
    )

    suspend fun deleteVocab(id: Long) = vocab.deleteById(id)
}
