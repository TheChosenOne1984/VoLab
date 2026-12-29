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
        SyncAccountEntity::class,
        SyncHintEntity::class,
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

    abstract fun syncDao(): SyncDao

    companion object {
        const val VERSION = 5
        const val NAME = "volab.db"

        /**
         * All manual migrations. Add one per schema bump (and a test in MigrationTest).
         * Destructive fallback is intentionally NOT enabled: user data must never be dropped silently.
         */
        val MIGRATIONS: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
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

/**
 * Sync: every synced table gets a `uid` (same on all devices; random for existing rows) and `updatedAt` (0 = changed
 * before sync existed), review states only `updatedAt`. New table `sync_account` (one WebDAV connection per learner).
 * Adding columns keeps all data; nothing is rebuilt.
 */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        for (table in listOf("learner", "language", "batch", "vocab", "session")) {
            db.execSQL("ALTER TABLE `$table` ADD COLUMN `uid` TEXT NOT NULL DEFAULT ''")
            db.execSQL("UPDATE `$table` SET uid = lower(hex(randomblob(16)))")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_${table}_uid` ON `$table` (`uid`)")
            db.execSQL("ALTER TABLE `$table` ADD COLUMN `updatedAt` INTEGER NOT NULL DEFAULT 0")
        }
        db.execSQL("ALTER TABLE `review_state` ADD COLUMN `updatedAt` INTEGER NOT NULL DEFAULT 0")
        db.execSQL(SYNC_ACCOUNT_SQL)
    }
}

private const val SYNC_ACCOUNT_SQL =
    "CREATE TABLE IF NOT EXISTS `sync_account` (`learnerId` INTEGER NOT NULL, `url` TEXT NOT NULL, `user` TEXT NOT NULL, " +
        "`folder` TEXT NOT NULL, `deviceFile` TEXT NOT NULL, `lastSyncAt` INTEGER, `lastError` TEXT, `seen` TEXT NOT NULL, " +
        "PRIMARY KEY(`learnerId`), FOREIGN KEY(`learnerId`) REFERENCES `learner`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"

/** Sync hint from a restored backup (address, user, folder of a learner's sync; no secrets). */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `sync_hint` (`learnerId` INTEGER NOT NULL, `url` TEXT NOT NULL, `user` TEXT NOT NULL, " +
                "`folder` TEXT NOT NULL, PRIMARY KEY(`learnerId`), FOREIGN KEY(`learnerId`) REFERENCES `learner`(`id`) " +
                "ON UPDATE NO ACTION ON DELETE CASCADE )",
        )
    }
}

/** The sticker a child wears on the avatar (Kai, Dez. 2026). One new column, empty for everyone; nothing is rebuilt. */
val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `learner` ADD COLUMN `badge` TEXT")
    }
}
