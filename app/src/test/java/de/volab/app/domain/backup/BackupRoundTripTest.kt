package de.volab.app.domain.backup

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import de.volab.app.data.db.Direction
import de.volab.app.data.db.ReviewStateEntity
import de.volab.app.data.db.VoLabDatabase
import de.volab.app.data.repo.Clock
import de.volab.app.data.repo.LibraryRepository
import de.volab.app.domain.game.Sticker
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BackupRoundTripTest {
    private val clock = object : Clock {
        var t = 1_000L

        override fun now() = t++
    }
    private lateinit var source: VoLabDatabase
    private lateinit var target: VoLabDatabase

    private fun db() = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), VoLabDatabase::class.java)
        .allowMainThreadQueries().build()

    @Before
    fun setUp() {
        source = db()
        target = db()
    }

    @After
    fun tearDown() {
        source.close()
        target.close()
    }

    private suspend fun seed(): Long {
        val repo = LibraryRepository(source, clock)
        val anna = repo.addLearner("Anna", avatar = 42)
        repo.setOnlineImportAllowed(anna, true)
        repo.setBadge(anna, Sticker.STARS_100)
        val en = repo.addLanguage(anna, "de", "en", "Deutsch → Englisch")
        val unit1 = repo.addBatch(en, "Unit 1")
        val unit2 = repo.addBatch(en, "Unit; \"2\"")
        val dog = repo.addVocab(unit1, "Hund", "dog", listOf("hound"), "Plural: Hunde")
        repo.addVocab(unit1, "Katze", "cat")
        repo.addVocab(unit2, "sagen", "to say")
        source.reviewDao().upsert(ReviewStateEntity(dog, Direction.SRC_TO_TGT, 2.36, 6, 99_999, 2, 1, 3))
        val ben = repo.addLearner("Ben")
        repo.addLanguage(ben, "de", "fr", "Französisch")
        return anna
    }

    private suspend fun zipBytes(service: BackupService, learnerId: Long? = null): ByteArray =
        ByteArrayOutputStream().also { service.writeZip(service.snapshot(learnerId), it) }.toByteArray()

    @Test
    fun `export then import reproduces everything including progress`() = runTest {
        seed()
        val bytes = zipBytes(BackupService(source, clock))
        val read = BackupService(target, clock).readZip(ByteArrayInputStream(bytes))
        assertThat(read.schemaVersion).isEqualTo(CURRENT_SCHEMA)
        val report = BackupService(target, clock).import(read, ImportStrategy.REPLACE)
        assertThat(report.vocabAdded).isEqualTo(3)

        val again = BackupService(target, clock).snapshot()
        val original = BackupService(source, clock).snapshot()
        assertThat(again.copy(exportedAt = 0)).isEqualTo(original.copy(exportedAt = 0))
        val dog = again.learners.first().languages.first().batches.first().vocab.first()
        assertThat(dog.reviews.single().ease).isEqualTo(2.36)
        assertThat(dog.alternatives).containsExactly("hound")
        assertThat(target.learnerDao().getAll().first { it.name == "Anna" }.badge).isEqualTo("STARS_100")
    }

    @Test
    fun `zip contains data json and one csv per batch, never secrets`() = runTest {
        seed()
        val entries = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(zipBytes(BackupService(source, clock)))).use { z ->
            var e = z.nextEntry
            while (e != null) {
                entries[e.name] = z.readBytes().toString(Charsets.UTF_8)
                e = z.nextEntry
            }
        }
        assertThat(entries.keys.filter { it.endsWith(".csv") }).hasSize(2)
        assertThat(entries.keys).contains("data.json")
        val all = entries.values.joinToString()
        listOf("apiKey", "api_key", "pin").forEach { assertThat(all.lowercase()).doesNotContain(it.lowercase()) }
        assertThat(entries.entries.first { it.key.contains("Unit 1") }.value).contains("Hund;dog;hound;Plural: Hunde")
    }

    @Test
    fun `single learner export`() = runTest {
        val anna = seed()
        val file = BackupService(source, clock).snapshot(anna)
        assertThat(file.learners.map { it.name }).containsExactly("Anna")
    }

    @Test
    fun `merge adds only new words and keeps existing ones`() = runTest {
        seed()
        val file = BackupService(source, clock).snapshot()
        val svc = BackupService(source, clock)
        val report = svc.import(file, ImportStrategy.MERGE)
        assertThat(report.vocabAdded).isEqualTo(0)
        assertThat(report.vocabSkipped).isEqualTo(3)
        assertThat(source.learnerDao().getAll()).hasSize(2)

        val extended = file.copy(
            learners = file.learners.map { l ->
                l.copy(
                    languages = l.languages.map { lang ->
                        lang.copy(
                            batches =
                            lang.batches + BackupBatch("Unit 3", vocab = listOf(BackupVocab("neu", "new"))),
                        )
                    },
                )
            },
        )
        // One new word per language (Anna and Ben each have one language).
        assertThat(svc.import(extended, ImportStrategy.MERGE).vocabAdded).isEqualTo(2)
        assertThat(source.learnerDao().getAll()).hasSize(2)
    }

    @Test
    fun `sync address, user and folder travel along, never password or key, and become a hint`() = runTest {
        val anna = seed()
        source.syncDao().upsert(
            de.volab.app.data.db.SyncAccountEntity(anna, "https://cloud.example/dav/", "anna", "VoLab-ABCDEFGH", "abcdefghijklmnop.vls"),
        )
        val bytes = zipBytes(BackupService(source, clock))
        val json = ZipInputStream(ByteArrayInputStream(bytes)).use { z ->
            generateSequence { z.nextEntry }.first { it.name == "data.json" }.let { z.readBytes().toString(Charsets.UTF_8) }
        }
        assertThat(json).contains("\"folder\": \"VoLab-ABCDEFGH\"")
        assertThat(json).doesNotContain("abcdefghijklmnop")
        assertThat(json.lowercase()).doesNotContain("password")

        val svc = BackupService(target, clock)
        svc.import(svc.readZip(ByteArrayInputStream(bytes)), ImportStrategy.REPLACE)
        val restored = target.learnerDao().getAll().single { it.name == "Anna" }
        val hint = target.syncDao().hint(restored.id)!!
        assertThat(hint.url).isEqualTo("https://cloud.example/dav/")
        assertThat(hint.user).isEqualTo("anna")
        assertThat(hint.folder).isEqualTo("VoLab-ABCDEFGH")
        assertThat(target.syncDao().account(restored.id)).isNull()
        val ben = target.learnerDao().getAll().single { it.name == "Ben" }
        assertThat(target.syncDao().hint(ben.id)).isNull()
        // Exported again from the restored device: the hint is kept.
        assertThat(BackupService(target, clock).snapshot(restored.id).learners.single().sync!!.folder).isEqualTo("VoLab-ABCDEFGH")
    }

    @Test
    fun `implausible sync entries in a backup are ignored`() = runTest {
        val file = BackupFile(
            learners = listOf(
                BackupLearner("A", sync = BackupSync("http://evil.example/", "a", "VoLab-ABCDEFGH")),
                BackupLearner("B", sync = BackupSync("https://ok.example/", "b", "../../etc")),
            ),
        )
        BackupService(target, clock).import(file, ImportStrategy.REPLACE)
        target.learnerDao().getAll().forEach { assertThat(target.syncDao().hint(it.id)).isNull() }
    }
}
