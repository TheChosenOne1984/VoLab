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

    private companion object {
        const val DB = "migration-test"
        const val DB2 = "migration-test-2"
    }
}
