package de.volab.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

enum class Direction { SRC_TO_TGT, TGT_TO_SRC }

/**
 * Sync (WebDAV): every synced row has a [Uids.new] id that is the same on all devices (local `id`s are not), and
 * `updatedAt`, the time of its last local change. Rows from before sync got random uids in MIGRATION_2_3.
 */
object Uids {
    fun new(): String = UUID.randomUUID().toString().replace("-", "")
}

@Entity(tableName = "learner", indices = [Index(value = ["uid"], unique = true)])
data class LearnerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** Seed for the generated background pattern + colour of the avatar. */
    val avatar: Int,
    val createdAt: Long,
    /** Import (photo, CSV) is shown for this learner at all. Default on: offline import sends nothing. */
    val importEnabled: Boolean = true,
    /** Online AI may be used for this learner's imports (only has an effect once online AI is set up). Default off. */
    val onlineImportAllowed: Boolean = false,
    /** Last per-import choice "Online-KI" (true) or "Offline" (false), remembered per learner. */
    val lastImportOnline: Boolean = false,
    @ColumnInfo(defaultValue = "") val uid: String = Uids.new(),
    @ColumnInfo(defaultValue = "0") val updatedAt: Long = 0,
    /** Sticker the child wears on the avatar ([de.volab.app.domain.game.Sticker] name), or null. Kai, Dez. 2026. */
    val badge: String? = null,
)

@Entity(
    tableName = "language",
    foreignKeys = [
        ForeignKey(
            entity = LearnerEntity::class,
            parentColumns = ["id"],
            childColumns = ["learnerId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("learnerId"), Index(value = ["uid"], unique = true)],
)
data class LanguageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val learnerId: Long,
    /** BCP-47 tag, e.g. "de". */
    val sourceLocale: String,
    /** BCP-47 tag, e.g. "en". */
    val targetLocale: String,
    val displayName: String,
    @ColumnInfo(defaultValue = "") val uid: String = Uids.new(),
    @ColumnInfo(defaultValue = "0") val updatedAt: Long = 0,
)

@Entity(
    tableName = "batch",
    foreignKeys = [
        ForeignKey(
            entity = LanguageEntity::class,
            parentColumns = ["id"],
            childColumns = ["languageId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("languageId"), Index(value = ["uid"], unique = true)],
)
data class BatchEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val languageId: Long,
    val name: String,
    val createdAt: Long,
    val sortIndex: Int,
    @ColumnInfo(defaultValue = "") val uid: String = Uids.new(),
    @ColumnInfo(defaultValue = "0") val updatedAt: Long = 0,
)

@Entity(
    tableName = "vocab",
    foreignKeys = [
        ForeignKey(
            entity = BatchEntity::class,
            parentColumns = ["id"],
            childColumns = ["batchId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("batchId"), Index(value = ["uid"], unique = true)],
)
data class VocabEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val batchId: Long,
    val sourceText: String,
    val targetText: String,
    val altTargets: List<String> = emptyList(),
    val notes: String = "",
    val createdAt: Long,
    @ColumnInfo(defaultValue = "") val uid: String = Uids.new(),
    @ColumnInfo(defaultValue = "0") val updatedAt: Long = 0,
)

@Entity(
    tableName = "review_state",
    primaryKeys = ["vocabId", "direction"],
    foreignKeys = [
        ForeignKey(
            entity = VocabEntity::class,
            parentColumns = ["id"],
            childColumns = ["vocabId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("dueAt")],
)
data class ReviewStateEntity(
    val vocabId: Long,
    val direction: Direction,
    val ease: Double,
    val intervalDays: Int,
    val dueAt: Long,
    val reps: Int,
    val lapses: Int,
    /** Last grade 0..5 (SM-2 quality), null if never reviewed. */
    val lastResult: Int?,
    /** Time of the review that produced this state; on sync the latest review wins. */
    @ColumnInfo(defaultValue = "0") val updatedAt: Long = 0,
)

@Entity(
    tableName = "session",
    foreignKeys = [
        ForeignKey(
            entity = LearnerEntity::class,
            parentColumns = ["id"],
            childColumns = ["learnerId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("learnerId"), Index(value = ["uid"], unique = true)],
)
data class SessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val learnerId: Long,
    val mode: String,
    val startedAt: Long,
    @ColumnInfo(defaultValue = "NULL") val endedAt: Long? = null,
    val correct: Int = 0,
    val wrong: Int = 0,
    @ColumnInfo(defaultValue = "") val uid: String = Uids.new(),
    @ColumnInfo(defaultValue = "0") val updatedAt: Long = 0,
)

/**
 * WebDAV sync of one learner on this device. Address and user name only: the password and the encryption key are
 * in [de.volab.app.data.secure.SecretStore]. Not part of backups.
 */
@Entity(
    tableName = "sync_account",
    foreignKeys = [
        ForeignKey(
            entity = LearnerEntity::class,
            parentColumns = ["id"],
            childColumns = ["learnerId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class SyncAccountEntity(
    @PrimaryKey val learnerId: Long,
    /** WebDAV address of the parent folder, e.g. https://cloud.example/remote.php/dav/files/anna/ */
    val url: String,
    val user: String,
    /** Folder inside [url] that holds the encrypted files, e.g. "VoLab-K3F9QX2A". */
    val folder: String,
    /** This device's file in [folder] (random, says nothing about the device). */
    val deviceFile: String,
    val lastSyncAt: Long? = null,
    /** Short error code of the last failed sync (see SyncError), null if it worked. */
    val lastError: String? = null,
    /** JSON map file name → ETag of the files already merged, so unchanged files are not downloaded again. */
    val seen: String = "{}",
)

/**
 * Where a learner was synced before a backup was restored: address, user name and folder only (never password or
 * key). Pre-fills "restore sync"; removed once sync is set up again.
 */
@Entity(
    tableName = "sync_hint",
    foreignKeys = [
        ForeignKey(
            entity = LearnerEntity::class,
            parentColumns = ["id"],
            childColumns = ["learnerId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class SyncHintEntity(@PrimaryKey val learnerId: Long, val url: String, val user: String, val folder: String)

/** Batch with its vocabulary count, for lists. */
data class BatchWithCount(
    val id: Long,
    val languageId: Long,
    val name: String,
    val createdAt: Long,
    val sortIndex: Int,
    val vocabCount: Int,
    val uid: String = "",
    val updatedAt: Long = 0,
)

data class LanguageWithCount(
    val id: Long,
    val learnerId: Long,
    val sourceLocale: String,
    val targetLocale: String,
    val displayName: String,
    val vocabCount: Int,
    val uid: String = "",
    val updatedAt: Long = 0,
)
