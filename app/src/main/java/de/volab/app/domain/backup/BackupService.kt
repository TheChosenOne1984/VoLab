package de.volab.app.domain.backup

import androidx.room.withTransaction
import de.volab.app.BuildConfig
import de.volab.app.data.db.BatchEntity
import de.volab.app.data.db.Direction
import de.volab.app.data.db.LanguageEntity
import de.volab.app.data.db.LearnerEntity
import de.volab.app.data.db.ReviewStateEntity
import de.volab.app.data.db.SessionEntity
import de.volab.app.data.db.SyncHintEntity
import de.volab.app.data.db.VoLabDatabase
import de.volab.app.data.db.VocabEntity
import de.volab.app.data.repo.Clock
import de.volab.app.domain.ai.BaseUrlPolicy
import de.volab.app.domain.ai.VocabCandidate
import de.volab.app.domain.csv.CsvCodec
import de.volab.app.domain.game.Sticker
import de.volab.app.domain.match.AnswerMatcher
import de.volab.app.domain.sync.RecoveryCode
import de.volab.app.domain.sync.SyncFiles
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class ImportStrategy { MERGE, REPLACE }

data class ImportReport(val learners: Int, val vocabAdded: Int, val vocabSkipped: Int)

/** Export/import of all learner data as ZIP (data.json + one CSV per batch). */
@Singleton
class BackupService @Inject constructor(private val db: VoLabDatabase, private val clock: Clock) {
    private val normalizer = AnswerMatcher(ignoreArticles = false)

    /** @param learnerId export a single learner, or all if null. */
    suspend fun snapshot(learnerId: Long? = null): BackupFile = withContext(Dispatchers.IO) {
        val learners = db.learnerDao().getAll().filter { learnerId == null || it.id == learnerId }
        BackupFile(
            schemaVersion = CURRENT_SCHEMA,
            appVersion = BuildConfig.VERSION_NAME,
            exportedAt = clock.now(),
            learners = learners.map { l ->
                BackupLearner(
                    name = l.name,
                    avatar = l.avatar,
                    badge = l.badge,
                    createdAt = l.createdAt,
                    importEnabled = l.importEnabled,
                    onlineImportAllowed = l.onlineImportAllowed,
                    languages = db.languageDao().getForLearner(l.id).map { lang ->
                        BackupLanguage(
                            sourceLocale = lang.sourceLocale,
                            targetLocale = lang.targetLocale,
                            displayName = lang.displayName,
                            batches = db.batchDao().getForLanguage(lang.id).map { b ->
                                val vocab = db.vocabDao().getForBatch(b.id)
                                val reviews = vocab.map { it.id }.chunked(500).flatMap { db.reviewDao().getFor(it) }.groupBy { it.vocabId }
                                BackupBatch(
                                    name = b.name,
                                    createdAt = b.createdAt,
                                    sortIndex = b.sortIndex,
                                    vocab = vocab.map { v ->
                                        BackupVocab(
                                            source = v.sourceText,
                                            target = v.targetText,
                                            alternatives = v.altTargets,
                                            notes = v.notes,
                                            createdAt = v.createdAt,
                                            reviews = reviews[v.id].orEmpty().map { r ->
                                                BackupReview(
                                                    r.direction.name,
                                                    r.ease,
                                                    r.intervalDays,
                                                    r.dueAt,
                                                    r.reps,
                                                    r.lapses,
                                                    r.lastResult,
                                                )
                                            },
                                        )
                                    },
                                )
                            },
                        )
                    },
                    sessions = db.sessionDao().getForLearner(l.id).map {
                        BackupSession(it.mode, it.startedAt, it.endedAt, it.correct, it.wrong)
                    },
                    sync = syncOf(l.id),
                )
            },
        )
    }

    suspend fun writeZip(file: BackupFile, out: OutputStream) = withContext(Dispatchers.IO) {
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry(DATA_JSON))
            zip.write(BackupMigrator.write(file).toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            val used = mutableSetOf<String>()
            file.learners.forEach { l ->
                l.languages.forEach { lang ->
                    lang.batches.forEachIndexed { i, b ->
                        var path = "csv/${safe(l.name)}/${safe(lang.displayName)}/${"%02d".format(i + 1)}_${safe(b.name)}.csv"
                        var n = 2
                        while (!used.add(path)) path = path.removeSuffix(".csv") + "_${n++}.csv"
                        zip.putNextEntry(ZipEntry(path))
                        val csv = CsvCodec.vocabToCsv(b.vocab.map { VocabCandidate(it.source, it.target, it.alternatives, it.notes) })
                        zip.write((CsvCodec.BOM + csv).toByteArray(Charsets.UTF_8))
                        zip.closeEntry()
                    }
                }
            }
        }
    }

    suspend fun readZip(input: InputStream): BackupFile = withContext(Dispatchers.IO) {
        ZipInputStream(input).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (!entry.isDirectory && entry.name == DATA_JSON) {
                    val bytes = zip.readBytesLimited(MAX_JSON_BYTES)
                    return@withContext BackupMigrator.read(bytes.toString(Charsets.UTF_8))
                }
                entry = zip.nextEntry
            }
        }
        throw BackupError.NotABackup()
    }

    suspend fun import(file: BackupFile, strategy: ImportStrategy): ImportReport = db.withTransaction {
        if (strategy == ImportStrategy.REPLACE) {
            // Library data only; settings, PIN and API key stay.
            db.learnerDao().getAll().forEach { db.learnerDao().delete(it.id) }
        }
        var added = 0
        var skipped = 0
        file.learners.forEach { bl ->
            val existingLearner = if (strategy == ImportStrategy.MERGE) {
                db.learnerDao().getAll().firstOrNull { it.name.equals(bl.name.trim(), ignoreCase = true) }
            } else {
                null
            }
            val learnerId = existingLearner?.id ?: db.learnerDao().insert(
                LearnerEntity(
                    name = bl.name.trim(),
                    avatar = bl.avatar,
                    badge = bl.badge?.take(Sticker.MAX_NAME),
                    createdAt = bl.createdAt.takeIf { it > 0 } ?: clock.now(),
                    importEnabled = bl.importEnabled,
                    onlineImportAllowed = bl.onlineImportAllowed,
                ),
            )
            bl.languages.forEach { blang ->
                val existingLang = db.languageDao().getForLearner(learnerId).firstOrNull {
                    it.sourceLocale == blang.sourceLocale &&
                        it.targetLocale == blang.targetLocale &&
                        it.displayName.equals(blang.displayName, ignoreCase = true)
                }
                val languageId = existingLang?.id ?: db.languageDao().insert(
                    LanguageEntity(
                        learnerId = learnerId,
                        sourceLocale = blang.sourceLocale,
                        targetLocale = blang.targetLocale,
                        displayName = blang.displayName,
                    ),
                )
                val knownVocab = db.vocabDao().getForLanguage(languageId).map { key(it.sourceText, it.targetText) }.toMutableSet()
                blang.batches.sortedBy { it.sortIndex }.forEach { bb ->
                    val existingBatch = db.batchDao().getForLanguage(languageId).firstOrNull { it.name.equals(bb.name, ignoreCase = true) }
                    val batchId = existingBatch?.id ?: db.batchDao().insert(
                        BatchEntity(
                            languageId = languageId,
                            name = bb.name,
                            createdAt = bb.createdAt.takeIf { it > 0 } ?: clock.now(),
                            sortIndex = db.batchDao().nextSortIndex(languageId),
                        ),
                    )
                    bb.vocab.forEach { bv ->
                        if (bv.source.isBlank() || bv.target.isBlank() || !knownVocab.add(key(bv.source, bv.target))) {
                            skipped++
                            return@forEach
                        }
                        val vocabId = db.vocabDao().insert(
                            VocabEntity(
                                batchId = batchId,
                                sourceText = bv.source,
                                targetText = bv.target,
                                altTargets = bv.alternatives,
                                notes = bv.notes,
                                createdAt = bv.createdAt.takeIf { it > 0 } ?: clock.now(),
                            ),
                        )
                        db.reviewDao().insertAll(
                            bv.reviews.mapNotNull { r ->
                                val dir = runCatching { Direction.valueOf(r.direction) }.getOrNull() ?: return@mapNotNull null
                                ReviewStateEntity(vocabId, dir, r.ease, r.intervalDays, r.dueAt, r.reps, r.lapses, r.lastResult)
                            },
                        )
                        added++
                    }
                }
            }
            val knownSessions = db.sessionDao().getForLearner(learnerId).map { it.startedAt }.toSet()
            db.sessionDao().insertAll(
                bl.sessions.filter { it.startedAt !in knownSessions }.map {
                    SessionEntity(
                        learnerId = learnerId,
                        mode = it.mode,
                        startedAt = it.startedAt,
                        endedAt = it.endedAt,
                        correct = it.correct,
                        wrong = it.wrong,
                    )
                },
            )
            bl.sync?.takeIf { it.isPlausible() }?.let { sync ->
                // Only a hint to pre-fill "restore sync"; a learner that is synced here already keeps its sync.
                if (db.syncDao().account(learnerId) == null) {
                    db.syncDao().upsertHint(SyncHintEntity(learnerId, sync.url.trim(), sync.user.trim(), sync.folder))
                }
            }
        }
        ImportReport(file.learners.size, added, skipped)
    }

    /** Address, user and folder of a learner's sync (set up, or remembered from a restored backup). */
    private suspend fun syncOf(learnerId: Long): BackupSync? =
        db.syncDao().account(learnerId)?.let { BackupSync(it.url, it.user, it.folder) }
            ?: db.syncDao().hint(learnerId)?.let { BackupSync(it.url, it.user, it.folder) }

    private fun BackupSync.isPlausible() = url.length <= 2_000 &&
        user.length <= 200 &&
        BaseUrlPolicy.isAllowed(url) &&
        RecoveryCode.folderId(folder) != null &&
        folder == SyncFiles.folderName(RecoveryCode.folderId(folder)!!)

    private fun key(s: String, t: String) = normalizer.normalize(s, "und") + "\u0000" + normalizer.normalize(t, "und")

    private fun safe(name: String) = name.replace(Regex("[^\\p{L}\\p{Nd} ._-]"), "_").trim().ifEmpty { "_" }.take(60)

    private fun ZipInputStream.readBytesLimited(max: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (true) {
            val n = read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
            if (out.size() > max) throw BackupError.Corrupt()
        }
        return out.toByteArray()
    }

    companion object {
        const val DATA_JSON = "data.json"

        /** Protects against zip bombs. 50 MB of JSON is far beyond any realistic vocabulary. */
        private const val MAX_JSON_BYTES = 50 * 1024 * 1024
    }
}
