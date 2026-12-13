package de.volab.app.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration

@Database(
    entities = [
        LearnerEntity::class,
        LanguageEntity::class,
        BatchEntity::class,
        VocabEntity::class,
        ReviewStateEntity::class,
        SessionEntity::class,
    ],
    version = VoLabDatabase.VERSION,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class VoLabDatabase : RoomDatabase() {
    abstract fun learnerDao(): LearnerDao

    abstract fun languageDao(): LanguageDao

    abstract fun batchDao(): BatchDao

    abstract fun vocabDao(): VocabDao

    abstract fun reviewDao(): ReviewDao

    abstract fun sessionDao(): SessionDao

    companion object {
        const val VERSION = 1
        const val NAME = "volab.db"

        /**
         * All manual migrations. Add one per schema bump (and a test in MigrationTest).
         * Destructive fallback is intentionally NOT enabled: user data must never be dropped silently.
         */
        val MIGRATIONS: Array<Migration> = arrayOf()
    }
}
