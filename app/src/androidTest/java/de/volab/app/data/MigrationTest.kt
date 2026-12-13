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

    private companion object {
        const val DB = "migration-test"
    }
}
