package de.volab.app.domain.backup

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test

class BackupMigratorTest {
    @Test
    fun `reads current version and ignores unknown fields`() {
        val f = BackupMigrator.read("""{"schemaVersion":1,"future":true,"learners":[{"name":"A","extra":1}]}""")
        assertThat(f.learners.single().name).isEqualTo("A")
    }

    @Test
    fun `rejects newer schema`() {
        val e = assertThrows(BackupError.TooNew::class.java) { BackupMigrator.read("""{"schemaVersion":99}""") }
        assertThat(e.version).isEqualTo(99)
    }

    @Test
    fun `rejects non backups`() {
        assertThrows(BackupError.NotABackup::class.java) { BackupMigrator.read("""{"hello":"world"}""") }
        assertThrows(BackupError.Corrupt::class.java) { BackupMigrator.read("not json") }
    }

    @Test
    fun `write then read is identity`() {
        val f =
            BackupFile(
                appVersion = "1",
                exportedAt = 5,
                learners = listOf(BackupLearner("A", languages = listOf(BackupLanguage("de", "en", "x")))),
            )
        assertThat(BackupMigrator.read(BackupMigrator.write(f))).isEqualTo(f)
    }

    @Test
    fun `schema 1 import permission becomes the new learner flags`() {
        val f = BackupMigrator.read(
            """{"schemaVersion":1,"learners":[{"name":"A","importPermission":"OFF"},{"name":"B","importPermission":"IMAGE"},{"name":"C"}]}""",
        )
        assertThat(f.schemaVersion).isEqualTo(CURRENT_SCHEMA)
        assertThat(f.learners.map { it.importEnabled }).containsExactly(true, true, true)
        assertThat(f.learners.map { it.onlineImportAllowed }).containsExactly(false, true, false).inOrder()
    }
}
