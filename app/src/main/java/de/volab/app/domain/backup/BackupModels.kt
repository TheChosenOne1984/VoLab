package de.volab.app.domain.backup

import kotlinx.serialization.Serializable

/**
 * Backup format. Bump [CURRENT_SCHEMA] on any incompatible change and add a step to
 * [BackupMigrator]. Ids are not exported: merge works on names/texts.
 * The API key and other settings are never part of a backup. Neither are sync password and key: [BackupLearner.sync]
 * only says where a learner was synced (optional field, older versions ignore it, so no schema bump).
 */
const val CURRENT_SCHEMA = 2

@Serializable
data class BackupFile(
    val schemaVersion: Int = CURRENT_SCHEMA,
    val app: String = "VoLab",
    val appVersion: String = "",
    val exportedAt: Long = 0,
    val learners: List<BackupLearner> = emptyList(),
)

@Serializable
data class BackupLearner(
    val name: String,
    val avatar: Int = 0,
    val createdAt: Long = 0,
    val importEnabled: Boolean = true,
    val onlineImportAllowed: Boolean = false,
    val languages: List<BackupLanguage> = emptyList(),
    val sessions: List<BackupSession> = emptyList(),
    val sync: BackupSync? = null,
    /** Sticker on the avatar (optional field, older versions ignore it, so no schema bump). */
    val badge: String? = null,
)

/** Where the learner's data was synced: WebDAV address, user name and folder. No password, no key. */
@Serializable
data class BackupSync(val url: String, val user: String, val folder: String)

@Serializable
data class BackupLanguage(
    val sourceLocale: String,
    val targetLocale: String,
    val displayName: String,
    val batches: List<BackupBatch> = emptyList(),
)

@Serializable
data class BackupBatch(val name: String, val createdAt: Long = 0, val sortIndex: Int = 0, val vocab: List<BackupVocab> = emptyList())

@Serializable
data class BackupVocab(
    val source: String,
    val target: String,
    val alternatives: List<String> = emptyList(),
    val notes: String = "",
    val createdAt: Long = 0,
    val reviews: List<BackupReview> = emptyList(),
)

@Serializable
data class BackupReview(
    val direction: String,
    val ease: Double,
    val intervalDays: Int,
    val dueAt: Long,
    val reps: Int,
    val lapses: Int,
    val lastResult: Int? = null,
)

@Serializable
data class BackupSession(val mode: String, val startedAt: Long, val endedAt: Long? = null, val correct: Int = 0, val wrong: Int = 0)

data class BackupSummary(val learners: Int, val languages: Int, val batches: Int, val vocab: Int)

fun BackupFile.summary() = BackupSummary(
    learners = learners.size,
    languages = learners.sumOf { it.languages.size },
    batches = learners.sumOf { l -> l.languages.sumOf { it.batches.size } },
    vocab = learners.sumOf { l -> l.languages.sumOf { lang -> lang.batches.sumOf { it.vocab.size } } },
)
