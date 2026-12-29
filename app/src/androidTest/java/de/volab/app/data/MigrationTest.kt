package de.volab.app.data

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import de.volab.app.data.db.VoLabDatabase
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Validates the exported Room schemas. When the schema version is bumped, add a test that creates
 * the old version, inserts data, runs the migration and checks the data (see docs/DECISIONS.md).
 */
@RunWith(AndroidJUnit4::class)
class MigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), VoLabDatabase::class.java)

    @Test
    fun currentSchemaCanBeCreatedAndOpenedWithAllMigrations() {
        helper.createDatabase(DB, 1).apply {
            execSQL("INSERT INTO learner (id, name, avatar, createdAt, importPermission) VALUES (1, 'Anna', 3, 0, 'OFF')")
            close()
        }
        val db = helper.runMigrationsAndValidate(DB, VoLabDatabase.VERSION, true, *VoLabDatabase.MIGRATIONS)
        db.query("SELECT name FROM learner").use {
            it.moveToFirst()
            assertThat(it.getString(0)).isEqualTo("Anna")
        }
    }

    /** Addendum 01: importPermission → importEnabled + onlineImportAllowed; languages (FK to learner) must survive. */
    @Test
    fun migrate1To2_mapsImportPermission_andKeepsLanguages() {
        helper.createDatabase(DB2, 1).apply {
            execSQL("INSERT INTO learner (id, name, avatar, createdAt, importPermission) VALUES (1, 'Anna', 3, 0, 'OFF')")
            execSQL("INSERT INTO learner (id, name, avatar, createdAt, importPermission) VALUES (2, 'Ben', 4, 0, 'TEXT_ONLY')")
            execSQL("INSERT INTO learner (id, name, avatar, createdAt, importPermission) VALUES (3, 'Cleo', 5, 0, 'IMAGE')")
            execSQL("INSERT INTO language (id, learnerId, sourceLocale, targetLocale, displayName) VALUES (1, 1, 'de', 'en', 'Englisch')")
            close()
        }
        val db = helper.runMigrationsAndValidate(DB2, 2, true, VoLabDatabase.MIGRATIONS[0])
        db.query("SELECT name, importEnabled, onlineImportAllowed, lastImportOnline FROM learner ORDER BY id").use {
            val rows = generateSequence {
                if (it.moveToNext()) listOf(it.getString(0), it.getInt(1), it.getInt(2), it.getInt(3)) else null
            }.toList()
            assertThat(rows).containsExactly(
                listOf("Anna", 1, 0, 0),
                listOf("Ben", 1, 1, 0),
                listOf("Cleo", 1, 1, 0),
            ).inOrder()
        }
        db.query("SELECT COUNT(*) FROM language").use {
            it.moveToFirst()
            assertThat(it.getInt(0)).isEqualTo(1)
        }
    }

    /** Sync: every synced row gets its own random uid, review states and rows a change time of 0; data stays. */
    @Test
    fun migrate2To3_givesUniqueUids_andKeepsData() {
        helper.createDatabase(DB3, 2).apply {
            execSQL(
                "INSERT INTO learner (id, name, avatar, createdAt, importEnabled, onlineImportAllowed, lastImportOnline) VALUES (1, 'Anna', 3, 0, 1, 0, 0)",
            )
            execSQL(
                "INSERT INTO learner (id, name, avatar, createdAt, importEnabled, onlineImportAllowed, lastImportOnline) VALUES (2, 'Ben', 4, 0, 1, 1, 0)",
            )
            execSQL("INSERT INTO language (id, learnerId, sourceLocale, targetLocale, displayName) VALUES (1, 1, 'de', 'en', 'Englisch')")
            execSQL("INSERT INTO batch (id, languageId, name, createdAt, sortIndex) VALUES (1, 1, 'Unit 1', 0, 0)")
            execSQL(
                "INSERT INTO vocab (id, batchId, sourceText, targetText, altTargets, notes, createdAt) VALUES (1, 1, 'Hund', 'dog', '[]', '', 0)",
            )
            execSQL(
                "INSERT INTO vocab (id, batchId, sourceText, targetText, altTargets, notes, createdAt) VALUES (2, 1, 'Katze', 'cat', '[]', '', 0)",
            )
            execSQL(
                "INSERT INTO review_state (vocabId, direction, ease, intervalDays, dueAt, reps, lapses, lastResult) " +
                    "VALUES (1, 'SRC_TO_TGT', 2.5, 3, 100, 2, 0, 4)",
            )
            execSQL("INSERT INTO session (id, learnerId, mode, startedAt, endedAt, correct, wrong) VALUES (1, 1, 'learn', 5, 6, 3, 1)")
            close()
        }
        val db = helper.runMigrationsAndValidate(DB3, 3, true, VoLabDatabase.MIGRATIONS[1])
        val uids = ArrayList<String>()
        for (table in listOf("learner", "language", "batch", "vocab", "session")) {
            db.query("SELECT uid, updatedAt FROM $table").use {
                while (it.moveToNext()) {
                    assertThat(it.getString(0)).matches("[0-9a-f]{32}")
                    assertThat(it.getLong(1)).isEqualTo(0)
                    uids += it.getString(0)
                }
            }
        }
        assertThat(uids).hasSize(7)
        assertThat(uids.toSet()).hasSize(7)
        db.query("SELECT intervalDays, updatedAt FROM review_state").use {
            it.moveToFirst()
            assertThat(it.getInt(0)).isEqualTo(3)
            assertThat(it.getLong(1)).isEqualTo(0)
        }
        db.query("SELECT COUNT(*) FROM sync_account").use {
            it.moveToFirst()
            assertThat(it.getInt(0)).isEqualTo(0)
        }
    }

    /** A table for the sync hint from restored backups; nothing else changes. */
    @Test
    fun migrate3To4_addsSyncHint() {
        helper.createDatabase(DB4, 3).apply {
            execSQL(
                "INSERT INTO learner (id, name, avatar, createdAt, importEnabled, onlineImportAllowed, lastImportOnline, uid, updatedAt) VALUES (1, 'Anna', 3, 0, 1, 0, 0, 'u1', 0)",
            )
            close()
        }
        val db = helper.runMigrationsAndValidate(DB4, 4, true, VoLabDatabase.MIGRATIONS[2])
        db.execSQL("INSERT INTO sync_hint (learnerId, url, user, folder) VALUES (1, 'https://x/', 'anna', 'VoLab-ABCDEFGH')")
        db.query("SELECT uid FROM learner").use {
            it.moveToFirst()
            assertThat(it.getString(0)).isEqualTo("u1")
        }
    }

    /** The sticker on the avatar: a new empty column, the learner stays as it was. */
    @Test
    fun migrate4To5_addsAnEmptyBadge() {
        helper.createDatabase(DB5, 4).apply {
            execSQL(
                "INSERT INTO learner (id, name, avatar, createdAt, importEnabled, onlineImportAllowed, lastImportOnline, uid, updatedAt) VALUES (1, 'Anna', 3, 0, 1, 0, 0, 'u1', 7)",
            )
            close()
        }
        val db = helper.runMigrationsAndValidate(DB5, 5, true, VoLabDatabase.MIGRATIONS[3])
        db.query("SELECT name, avatar, updatedAt, badge FROM learner").use {
            it.moveToFirst()
            assertThat(it.getString(0)).isEqualTo("Anna")
            assertThat(it.getInt(1)).isEqualTo(3)
            assertThat(it.getLong(2)).isEqualTo(7)
            assertThat(it.isNull(3)).isTrue()
        }
    }

    private companion object {
        const val DB5 = "migration-test-5"
        const val DB4 = "migration-test-4"
        const val DB = "migration-test"
        const val DB2 = "migration-test-2"
        const val DB3 = "migration-test-3"
    }
}
