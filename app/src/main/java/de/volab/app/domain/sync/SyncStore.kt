package de.volab.app.domain.sync

import androidx.room.withTransaction
import de.volab.app.data.db.LearnerEntity
import de.volab.app.data.db.ReviewStateEntity
import de.volab.app.data.db.VoLabDatabase
import java.text.Normalizer
import javax.inject.Inject
import javax.inject.Singleton

/** A learner's rows on this device as sync fields, keyed by uid. */
data class LocalTree(val learnerId: Long, val learnerUid: String, val rows: Map<String, LocalRow>)

/** Reads a learner's data for sync and writes merged data back. All in database transactions. */
@Singleton
class SyncStore @Inject constructor(private val db: VoLabDatabase) {
    suspend fun read(learnerId: Long): LocalTree? = db.withTransaction { readNow(learnerId)?.tree }

    /**
     * Writes the merged [state] into the database, unless the learner's data changed since [expected] was read
     * (then nothing is written and false comes back: the caller syncs again with the new data).
     */
    suspend fun materialize(expected: LocalTree, state: SyncState): Boolean = db.withTransaction {
        val now = readNow(expected.learnerId) ?: return@withTransaction false
        if (now.tree != expected) return@withTransaction false
        apply(now, state.live(expected.learnerUid))
        true
    }

    /**
     * Joining an existing sync space with a learner that is already on this device: the learner and every
     * language, lesson and word that matches one in [remote] takes over the remote uid, so both sides become the
     * same rows instead of duplicates. Matching: same uid, else languages by language pair and name, lessons by
     * name, words by word + translation (case and extra spaces ignored). Reviews follow their word.
     */
    suspend fun adopt(learnerId: Long, remote: SyncState, remoteLearnerUid: String) = db.withTransaction {
        val learner = db.learnerDao().get(learnerId) ?: return@withTransaction
        val live = remote.live(remoteLearnerUid)
        if (learner.uid != remoteLearnerUid) db.learnerDao().update(learner.copy(uid = remoteLearnerUid))
        val children = live.entries.groupBy({ it.value.parent }, { it.key to it.value })

        val languages = db.languageDao().getForLearner(learnerId)
        val remoteLangs = children[remoteLearnerUid].orEmpty().filter { it.second.k == Kind.LANGUAGE }
        val langPairs = match(
            languages,
            remoteLangs,
            { it.uid },
            listOf({ l -> key(l.sourceLocale, l.targetLocale, l.displayName) }, { l -> key(l.sourceLocale, l.targetLocale) }),
            listOf({ r -> key(r.s("src"), r.s("tgt"), r.s("name")) }, { r -> key(r.s("src"), r.s("tgt")) }),
        )
        for ((lang, langUid) in langPairs) {
            if (lang.uid != langUid) db.languageDao().update(lang.copy(uid = langUid))
            val batches = db.batchDao().getForLanguage(lang.id)
            val remoteBatches = children[langUid].orEmpty().filter { it.second.k == Kind.BATCH }
            val batchPairs = match(batches, remoteBatches, { it.uid }, listOf({ b -> key(b.name) }), listOf({ r -> key(r.s("name")) }))
            for ((batch, batchUid) in batchPairs) {
                if (batch.uid != batchUid) db.batchDao().update(batch.copy(uid = batchUid))
                val words = db.vocabDao().getForBatch(batch.id)
                val remoteWords = children[batchUid].orEmpty().filter { it.second.k == Kind.VOCAB }
                val wordPairs = match(
                    words,
                    remoteWords,
                    { it.uid },
                    listOf({ v -> key(v.sourceText, v.targetText) }),
                    listOf({ r -> key(r.s("s"), r.s("t")) }),
                )
                for ((word, wordUid) in wordPairs) if (word.uid != wordUid) db.vocabDao().update(word.copy(uid = wordUid))
            }
        }
    }

    /** Creates a learner for a sync space that has none on this device yet; its data comes with the first sync. */
    suspend fun createLearner(remote: SyncState, learnerUid: String, now: Long): Long {
        val rec = remote.records[learnerUid]
        val base = LearnerEntity(name = "", avatar = 0, createdAt = now, uid = learnerUid, updatedAt = 0)
        return db.learnerDao().insert(if (rec != null) SyncCodec.toLearner(rec, base) else base)
    }

    suspend fun learnerUidExists(uid: String) = db.learnerDao().getByUid(uid) != null

    // --------------------------------------------------------------------------------------------------------------

    private class Snapshot(
        val tree: LocalTree,
        val learner: LearnerEntity,
        val languages: List<de.volab.app.data.db.LanguageEntity>,
        val batches: List<de.volab.app.data.db.BatchEntity>,
        val vocab: List<de.volab.app.data.db.VocabEntity>,
        val reviews: List<ReviewStateEntity>,
        val sessions: List<de.volab.app.data.db.SessionEntity>,
    )

    private suspend fun readNow(learnerId: Long): Snapshot? {
        val learner = db.learnerDao().get(learnerId) ?: return null
        val rows = HashMap<String, LocalRow>()
        rows[learner.uid] = SyncCodec.learner(learner)
        val languages = db.languageDao().getForLearner(learnerId)
        val batches = languages.flatMap { db.batchDao().getForLanguage(it.id) }
        val vocab = languages.flatMap { db.vocabDao().getForLanguage(it.id) }
        val langUid = languages.associate { it.id to it.uid }
        val batchUid = batches.associate { it.id to it.uid }
        val vocabUid = vocab.associate { it.id to it.uid }
        languages.forEach { rows[it.uid] = SyncCodec.language(it, learner.uid) }
        batches.forEach { b -> langUid[b.languageId]?.let { rows[b.uid] = SyncCodec.batch(b, it) } }
        vocab.forEach { v -> batchUid[v.batchId]?.let { rows[v.uid] = SyncCodec.vocab(v, it) } }
        val reviews = db.reviewDao().getForLearner(learnerId)
        reviews.forEach { r -> vocabUid[r.vocabId]?.let { rows[SyncCodec.reviewUid(it, r.direction)] = SyncCodec.review(r, it) } }
        // Only finished rounds: one still running (or left halfway) is no learning history yet (audit L21). Left out
        // of the snapshot entirely, so a sync never deletes a round that is still running either.
        val sessions = db.sessionDao().getForLearner(learnerId).filter { it.endedAt != null }
        sessions.forEach { rows[it.uid] = SyncCodec.session(it, learner.uid) }
        return Snapshot(LocalTree(learnerId, learner.uid, rows), learner, languages, batches, vocab, reviews, sessions)
    }

    /**
     * Inserts and updates parents first, then deletes what is gone, children first (so a word moved out of a
     * deleted lesson is moved before the lesson goes).
     */
    private suspend fun apply(now: Snapshot, live: Map<String, Rec>) {
        val learnerRec = live[now.learner.uid] ?: return
        val learner = SyncCodec.toLearner(learnerRec, now.learner)
        if (learner != now.learner) db.learnerDao().update(learner)

        val byKind = live.entries.groupBy({ it.value.k }, { it.key to it.value })
        val ids = HashMap<String, Long>().apply { put(now.learner.uid, now.learner.id) }

        val languages = now.languages.associateBy { it.uid }
        for ((uid, rec) in byKind[Kind.LANGUAGE].orEmpty()) {
            val old = languages[uid]
            val e = SyncCodec.toLanguage(uid, rec, now.learner.id, old)
            ids[uid] = when {
                old == null -> db.languageDao().insert(e)
                e != old -> old.id.also { db.languageDao().update(e) }
                else -> old.id
            }
        }
        val batches = now.batches.associateBy { it.uid }
        for ((uid, rec) in byKind[Kind.BATCH].orEmpty()) {
            val parent = ids[rec.parent] ?: continue
            val old = batches[uid]
            val e = SyncCodec.toBatch(uid, rec, parent, old)
            ids[uid] = when {
                old == null -> db.batchDao().insert(e)
                e != old -> old.id.also { db.batchDao().update(e) }
                else -> old.id
            }
        }
        val vocab = now.vocab.associateBy { it.uid }
        for ((uid, rec) in byKind[Kind.VOCAB].orEmpty()) {
            val parent = ids[rec.parent] ?: continue
            val old = vocab[uid]
            val e = SyncCodec.toVocab(uid, rec, parent, old)
            ids[uid] = when {
                old == null -> db.vocabDao().insert(e)
                e != old -> old.id.also { db.vocabDao().update(e) }
                else -> old.id
            }
        }
        val vocabUidById = now.vocab.associate { it.id to it.uid }
        val reviews = now.reviews.associateBy { r -> vocabUidById[r.vocabId]?.let { SyncCodec.reviewUid(it, r.direction) } }
        for ((uid, rec) in byKind[Kind.REVIEW].orEmpty()) {
            val vocabId = ids[rec.parent] ?: continue
            val e = SyncCodec.toReview(uid, rec, vocabId) ?: continue
            val old = reviews[uid]
            if (old == null || old.copy(updatedAt = 0) != e.copy(updatedAt = 0)) db.reviewDao().upsert(e)
        }
        val sessions = now.sessions.associateBy { it.uid }
        for ((uid, rec) in byKind[Kind.SESSION].orEmpty()) {
            val old = sessions[uid]
            val e = SyncCodec.toSession(uid, rec, now.learner.id, old) ?: continue
            if (old == null) {
                db.sessionDao().insert(e)
            } else if (e != old) {
                db.sessionDao().update(e)
            }
        }

        // Deletions, children first. A row that is not live was deleted somewhere (or its parent was).
        now.sessions.filter { it.uid !in live }.forEach { db.sessionDao().delete(it.id) }
        now.reviews.forEach { r ->
            val uid = vocabUidById[r.vocabId]?.let { SyncCodec.reviewUid(it, r.direction) }
            if (uid == null || uid !in live) db.reviewDao().delete(r)
        }
        now.vocab.filter { it.uid !in live }.forEach { db.vocabDao().deleteById(it.id) }
        now.batches.filter { it.uid !in live }.forEach { db.batchDao().delete(it.id) }
        now.languages.filter { it.uid !in live }.forEach { db.languageDao().delete(it.id) }
    }

    private fun Rec.s(name: String) = (f[name]?.v as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()

    private fun key(vararg parts: String) = parts.joinToString("\u0000") { normalize(it) }

    /** One-to-one matching: first the same uid, then each key function in turn, in list order. */
    private fun <L> match(
        locals: List<L>,
        remotes: List<Pair<String, Rec>>,
        uidOf: (L) -> String,
        localKeys: List<(L) -> String>,
        remoteKeys: List<(Rec) -> String>,
    ): List<Pair<L, String>> {
        val result = ArrayList<Pair<L, String>>()
        val freeLocals = locals.toMutableList()
        val freeRemotes = remotes.toMutableList()
        freeLocals.toList().forEach { l ->
            val r = freeRemotes.firstOrNull { it.first == uidOf(l) } ?: return@forEach
            result += l to r.first
            freeLocals.remove(l)
            freeRemotes.remove(r)
        }
        for ((lk, rk) in localKeys.zip(remoteKeys)) {
            val byKey = freeRemotes.groupBy { rk(it.second) }.mapValues { it.value.toMutableList() }
            freeLocals.toList().forEach { l ->
                val r = byKey[lk(l)]?.removeFirstOrNull() ?: return@forEach
                result += l to r.first
                freeLocals.remove(l)
                freeRemotes.remove(r)
            }
        }
        return result
    }

    companion object {
        internal fun normalize(s: String) = Normalizer.normalize(s, Normalizer.Form.NFC).trim().replace(Regex("\\s+"), " ").lowercase()
    }
}
