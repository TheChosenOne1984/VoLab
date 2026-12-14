package de.volab.app.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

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
        const val VERSION = 2
        const val NAME = "volab.db"

        /**
         * All manual migrations. Add one per schema bump (and a test in MigrationTest).
         * Destructive fallback is intentionally NOT enabled: user data must never be dropped silently.
         */
        val MIGRATIONS: Array<Migration> = arrayOf(MIGRATION_1_2)
    }
}

/**
 * Addendum 01: `importPermission (OFF | TEXT_ONLY | IMAGE)` becomes `importEnabled` + `onlineImportAllowed`.
 * Import was never blocked offline (CSV always worked), so every learner keeps import on; online stays allowed for
 * whoever had any AI permission before. Text vs. image is decided by the global privacy mode alone from now on.
 * SQLite before 3.35 cannot drop columns, so the table is rebuilt (foreign keys are not enforced during migrations;
 * MigrationTest checks that languages survive).
 */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `learner_new` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, " +
                "`avatar` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `importEnabled` INTEGER NOT NULL, " +
                "`onlineImportAllowed` INTEGER NOT NULL, `lastImportOnline` INTEGER NOT NULL)",
        )
        db.execSQL(
            "INSERT INTO learner_new (id, name, avatar, createdAt, importEnabled, onlineImportAllowed, lastImportOnline) " +
                "SELECT id, name, avatar, createdAt, 1, CASE WHEN importPermission = 'OFF' THEN 0 ELSE 1 END, 0 FROM learner",
        )
        db.execSQL("DROP TABLE learner")
        db.execSQL("ALTER TABLE learner_new RENAME TO learner")
    }
}
