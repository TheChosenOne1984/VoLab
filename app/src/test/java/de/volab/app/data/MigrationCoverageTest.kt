package de.volab.app.data

import com.google.common.truth.Truth.assertThat
import de.volab.app.data.db.VoLabDatabase
import org.junit.Test

/** Fast check; the full schema/migration test is instrumented (androidTest/MigrationTest). */
class MigrationCoverageTest {
    @Test
    fun `every version step has a migration`() {
        val covered = VoLabDatabase.MIGRATIONS.map { it.startVersion to it.endVersion }.toSet()
        (1 until VoLabDatabase.VERSION).forEach { v -> assertThat(covered).contains(v to v + 1) }
    }
}
