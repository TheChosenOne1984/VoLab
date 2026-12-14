package de.volab.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

enum class Direction { SRC_TO_TGT, TGT_TO_SRC }

@Entity(tableName = "learner")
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
    indices = [Index("learnerId")],
)
data class LanguageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val learnerId: Long,
    /** BCP-47 tag, e.g. "de". */
    val sourceLocale: String,
    /** BCP-47 tag, e.g. "en". */
    val targetLocale: String,
    val displayName: String,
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
    indices = [Index("languageId")],
)
data class BatchEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val languageId: Long,
    val name: String,
    val createdAt: Long,
    val sortIndex: Int,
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
    indices = [Index("batchId")],
)
data class VocabEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val batchId: Long,
    val sourceText: String,
    val targetText: String,
    val altTargets: List<String> = emptyList(),
    val notes: String = "",
    val createdAt: Long,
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
    indices = [Index("learnerId")],
)
data class SessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val learnerId: Long,
    val mode: String,
    val startedAt: Long,
    @ColumnInfo(defaultValue = "NULL") val endedAt: Long? = null,
    val correct: Int = 0,
    val wrong: Int = 0,
)

/** Batch with its vocabulary count, for lists. */
data class BatchWithCount(
    val id: Long,
    val languageId: Long,
    val name: String,
    val createdAt: Long,
    val sortIndex: Int,
    val vocabCount: Int,
)

data class LanguageWithCount(
    val id: Long,
    val learnerId: Long,
    val sourceLocale: String,
    val targetLocale: String,
    val displayName: String,
    val vocabCount: Int,
)
