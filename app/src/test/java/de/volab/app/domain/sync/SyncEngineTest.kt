package de.volab.app.domain.sync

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
import de.volab.app.data.repo.ReviewRepository
import de.volab.app.data.secure.SecretCipher
import de.volab.app.data.secure.SecretStore
import de.volab.app.domain.game.Sticker
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

/**
 * In-memory WebDAV server shared by the simulated devices. Counts uploads. With [lockedRoot] set it behaves like
 * IServ: nothing may be made directly at that address, it only has the subfolders "Home" and "Groups".
 */
class FakeWebDavServer {
    val files = ConcurrentHashMap<String, Pair<ByteArray, String>>()
    var password = "secret"
    var puts = 0
    var offline = false
    var lockedRoot: String? = null

    /** Addresses that are web pages (login), not WebDAV. */
    val webPages = HashSet<String>()

    /** Addresses that answer like WebDAV to a probe without a password. */
    val davRoots = HashSet<String>()
    val probed = ArrayList<String>()
    private var version = 0

    val factory = object : WebDavFactory {
        override fun create(url: String, user: String, password: String, folder: String) = object : WebDav {
            private val base = url.trimEnd('/') + "/"
            private val dir = base + folder

            private fun check() {
                if (offline) throw SyncError.Network()
                if (base in webPages) throw SyncError.NotWebDav()
                if (password != this@FakeWebDavServer.password) throw SyncError.Auth()
            }

            private fun path(name: String) = "$dir/$name"

            override suspend fun list(): List<RemoteFile> {
                check()
                if (files.keys.none { it == "$dir/" }) throw SyncError.NotFound()
                return files.filterKeys { it.startsWith("$dir/") && it != "$dir/" }
                    .map { (k, v) -> RemoteFile(k.removePrefix("$dir/"), v.second) }
            }

            override suspend fun get(name: String): ByteArray {
                check()
                return files[path(name)]?.first ?: throw SyncError.NotFound()
            }

            override suspend fun put(name: String, bytes: ByteArray) {
                check()
                puts++
                files[path(name)] = bytes to "\"${++version}\""
            }

            override suspend fun makeFolder() {
                check()
                // IServ-like root: "already there" (405) is what a real server may say; nothing is made.
                if (base == lockedRoot) return
                files.putIfAbsent("$dir/", ByteArray(0) to "")
            }

            override suspend fun delete(name: String) {
                check()
                files.remove(path(name))
            }

            override suspend fun subfolders(): List<String> {
                check()
                return if (base == lockedRoot) listOf("Home", "Groups") else emptyList()
            }
        }

        override suspend fun findWebDav(urls: List<String>): List<String> {
            probed += urls
            return urls.filter { it in davRoots }
        }
    }
}

@RunWith(AndroidJUnit4::class)
class SyncEngineTest {
    @get:Rule val tmp = TemporaryFolder()

    private val server = FakeWebDavServer()
    private val devices = ArrayList<Device>()

    private val cipher = object : SecretCipher {
        override fun encrypt(plain: ByteArray, associatedData: ByteArray) = plain.reversedArray()

        override fun decrypt(cipher: ByteArray, associatedData: ByteArray) = cipher.reversedArray()

        override fun destroyKey() = Unit
    }

    /** Device clocks share one timeline (each tick later than the one before), like real time. */
    private object Time : Clock {
        var t = 1_000_000L

        override fun now() = t++
    }

    inner class Device(name: String) {
        val db: VoLabDatabase = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            VoLabDatabase::class.java,
        )
            .allowMainThreadQueries().build()
        val prefs = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("sync_$name", Context.MODE_PRIVATE)
            .also { it.edit().clear().commit() }
        val secrets = SecretStore(prefs, cipher)
        val engine = SyncEngine(db, SyncStore(db), secrets, server.factory, ShadowStore(tmp.newFolder(name)), Time)
        val lib = LibraryRepository(db, Time)
        val reviews = ReviewRepository(db, Time)

        suspend fun learner() = db.learnerDao().getAll().single()

        suspend fun words(): List<String> = db.learnerDao().getAll().flatMap { l ->
            db.languageDao().getForLearner(l.id).flatMap { lang -> db.vocabDao().getForLanguage(lang.id) }
        }.map { "${it.sourceText}=${it.targetText}" }.sorted()

        suspend fun sync() = engine.sync(learner().id).getOrThrow()
    }

    private fun device(name: String) = Device(name).also { devices += it }

    @After
    fun tearDown() = devices.forEach { it.db.close() }

    private val url = "https://cloud.example/dav/"

    /** Anna on device A with one language, one lesson and two words; sync set up. Returns A and the recovery code. */
    private suspend fun setUpA(): Pair<Device, String> {
        val a = device("A")
        val anna = a.lib.addLearner("Anna", avatar = 3)
        a.lib.setOnlineImportAllowed(anna, true)
        val lang = a.lib.addLanguage(anna, "de", "en", "Englisch")
        val unit = a.lib.addBatch(lang, "Unit 1")
        a.lib.addVocab(unit, "Hund", "dog")
        a.lib.addVocab(unit, "Katze", "cat")
        val code = a.engine.createNew(anna, url, "anna", "secret").getOrThrow()
        return a to code
    }

    private suspend fun join(a: Device, name: String): Device {
        val b = device(name)
        b.engine.joinNew(a.engine.target(a.learner().id)!!).getOrThrow()
        return b
    }

    @Test
    fun `a second device gets the learner, and changes travel both ways`() = runBlocking {
        val (a, _) = setUpA()
        val b = join(a, "B")
        assertThat(b.learner().name).isEqualTo("Anna")
        assertThat(b.learner().avatar).isEqualTo(3)
        assertThat(b.words()).containsExactly("Hund=dog", "Katze=cat")
        // Per-device switches stay on their device.
        assertThat(b.learner().onlineImportAllowed).isFalse()

        val unit = b.db.batchDao().getForLanguage(b.db.languageDao().getForLearner(b.learner().id).single().id).single()
        b.lib.addVocab(unit.id, "Maus", "mouse")
        b.lib.renameLearner(b.learner().id, "Anna B.")
        b.sync()
        a.sync()
        assertThat(a.words()).containsExactly("Hund=dog", "Katze=cat", "Maus=mouse")
        assertThat(a.learner().name).isEqualTo("Anna B.")
        assertThat(a.learner().onlineImportAllowed).isTrue()
    }

    @Test
    fun `the badge on the avatar travels, and taking it off too`() = runBlocking {
        val (a, _) = setUpA()
        val b = join(a, "B")
        assertThat(b.learner().badge).isNull()
        a.lib.setBadge(a.learner().id, Sticker.STREAK_3)
        a.sync()
        b.sync()
        assertThat(b.learner().badge).isEqualTo("STREAK_3")
        b.lib.setBadge(b.learner().id, null)
        b.sync()
        a.sync()
        assertThat(a.learner().badge).isNull()
    }

    @Test
    fun `deleting wins over a concurrent edit, edits of different fields both stay`() = runBlocking {
        val (a, _) = setUpA()
        val b = join(a, "B")
        val dogA = a.db.vocabDao().getForLanguage(a.db.languageDao().getForLearner(a.learner().id).single().id).first {
            it.sourceText ==
                "Hund"
        }
        val catB = b.db.vocabDao().getForLanguage(b.db.languageDao().getForLearner(b.learner().id).single().id).first {
            it.sourceText ==
                "Katze"
        }
        val catA = a.db.vocabDao().getForLanguage(a.db.languageDao().getForLearner(a.learner().id).single().id).first {
            it.sourceText ==
                "Katze"
        }
        val dogB = b.db.vocabDao().getForLanguage(b.db.languageDao().getForLearner(b.learner().id).single().id).first {
            it.sourceText ==
                "Hund"
        }

        a.lib.deleteVocab(dogA.id)
        b.lib.updateVocab(dogB.copy(targetText = "doggy"))
        a.lib.updateVocab(catA.copy(notes = "Haustier"))
        b.lib.updateVocab(catB.copy(targetText = "kitty"))
        a.sync()
        b.sync()
        a.sync()
        assertThat(a.words()).containsExactly("Katze=kitty")
        assertThat(b.words()).containsExactly("Katze=kitty")
        assertThat(
            a.db.vocabDao().getForLanguage(a.db.languageDao().getForLearner(a.learner().id).single().id).single().notes,
        ).isEqualTo("Haustier")
    }

    @Test
    fun `the latest review wins and sessions add up`() = runBlocking {
        val (a, _) = setUpA()
        val b = join(a, "B")
        suspend fun Device.dogId() = db.vocabDao().getForLanguage(db.languageDao().getForLearner(learner().id).single().id).first {
            it.sourceText ==
                "Hund"
        }.id
        a.reviews.save(ReviewStateEntity(a.dogId(), Direction.SRC_TO_TGT, 2.5, 1, 100, 1, 0, 4))
        a.reviews.startSession(a.learner().id, "learn", 1).let { a.reviews.finishSession(it, a.learner().id, "learn", 1, 5, 3, 0) }
        b.reviews.save(ReviewStateEntity(b.dogId(), Direction.SRC_TO_TGT, 2.6, 6, 600, 2, 0, 5))
        b.reviews.startSession(b.learner().id, "learn", 2).let { b.reviews.finishSession(it, b.learner().id, "learn", 2, 6, 1, 1) }
        // A round still running (or left halfway) is not synced and not deleted by the sync (audit L21).
        val running = a.reviews.startSession(a.learner().id, "learn", 3)
        a.sync()
        b.sync()
        a.sync()
        for (d in listOf(a, b)) {
            val state = d.db.reviewDao().getForLearner(d.learner().id).single()
            assertThat(state.intervalDays).isEqualTo(6)
            assertThat(d.db.sessionDao().getForLearner(d.learner().id).filter { it.endedAt != null }).hasSize(2)
        }
        assertThat(b.db.sessionDao().getForLearner(b.learner().id)).hasSize(2)
        assertThat(a.db.sessionDao().get(running)).isNotNull()
    }

    @Test
    fun `joining with a learner already on the device merges instead of duplicating`() = runBlocking {
        val (a, code) = setUpA()
        val b = device("B")
        val anna = b.lib.addLearner("Anna")
        val lang = b.lib.addLanguage(anna, "de", "en", "Englisch")
        val unit = b.lib.addBatch(lang, "unit 1 ")
        b.lib.addVocab(unit, "hund", "Dog")
        b.lib.addVocab(unit, "Vogel", "bird")
        val parts = RecoveryCode.parse(code)!!
        b.engine.joinExisting(anna, SyncTarget(url, "anna", "secret", parts.folder, parts.key)).getOrThrow()
        a.sync()
        assertThat(a.db.languageDao().getForLearner(a.learner().id)).hasSize(1)
        assertThat(a.db.batchDao().getForLanguage(a.db.languageDao().getForLearner(a.learner().id).single().id)).hasSize(1)
        assertThat(a.words()).hasSize(3)
        assertThat(b.words()).isEqualTo(a.words())
    }

    @Test
    fun `three devices end up the same`() = runBlocking {
        val (a, _) = setUpA()
        val b = join(a, "B")
        val c = join(a, "C")
        for ((i, d) in listOf(a, b, c).withIndex()) {
            val unit = d.db.batchDao().getForLanguage(d.db.languageDao().getForLearner(d.learner().id).single().id).single()
            d.lib.addVocab(unit.id, "Wort$i", "word$i")
        }
        repeat(2) { listOf(a, b, c).forEach { it.sync() } }
        assertThat(a.words()).hasSize(5)
        assertThat(b.words()).isEqualTo(a.words())
        assertThat(c.words()).isEqualTo(a.words())
    }

    @Test
    fun `nothing changed, nothing uploaded`() = runBlocking {
        val (a, _) = setUpA()
        a.sync()
        val before = server.puts
        a.sync()
        assertThat(server.puts).isEqualTo(before)
    }

    @Test
    fun `wrong key, wrong password and no network give clear errors and save nothing`() = runBlocking {
        val (a, _) = setUpA()
        val target = a.engine.target(a.learner().id)!!
        val b = device("B")
        assertThat(b.engine.joinNew(target.copy(key = SyncFiles.newKey())).exceptionOrNull()).isInstanceOf(SyncError.WrongKey::class.java)
        assertThat(b.engine.joinNew(target.copy(password = "nope")).exceptionOrNull()).isInstanceOf(SyncError.Auth::class.java)
        assertThat(b.engine.joinNew(target.copy(folder = "VoLab-AAAAAAAA")).exceptionOrNull()).isInstanceOf(SyncError.NotFound::class.java)
        assertThat(
            b.engine.joinNew(target.copy(url = "http://cloud.example/")).exceptionOrNull(),
        ).isInstanceOf(SyncError.Address::class.java)
        assertThat(b.db.learnerDao().getAll()).isEmpty()
        assertThat(b.secrets.syncSecretLearners()).isEmpty()

        server.offline = true
        assertThat(a.engine.sync(a.learner().id).exceptionOrNull()).isInstanceOf(SyncError.Network::class.java)
        assertThat(a.db.syncDao().account(a.learner().id)!!.lastError).isEqualTo("network")
        server.offline = false
        a.sync()
        assertThat(a.db.syncDao().account(a.learner().id)!!.lastError).isNull()
    }

    @Test
    fun `the same learner cannot be brought to a device twice`() = runBlocking {
        val (a, _) = setUpA()
        val b = join(a, "B")
        assertThat(b.engine.joinNew(a.engine.target(a.learner().id)!!).exceptionOrNull()).isInstanceOf(SyncError.AlreadyHere::class.java)
        assertThat(b.db.learnerDao().getAll()).hasSize(1)
    }

    @Test
    fun `uploaded files hold no login, key or per-device data`() = runBlocking {
        val (a, _) = setUpA()
        val target = a.engine.target(a.learner().id)!!
        val file = server.files.entries.single { it.key.endsWith(SyncFiles.EXT) }
        val plain = SyncFiles.decode(target.key, file.key.substringAfterLast('/'), file.value.first)
        val json = kotlinx.serialization.json.Json.encodeToString(SyncFiles.Payload.serializer(), plain)
        assertThat(json).contains("Hund")
        assertThat(json).doesNotContain("secret")
        assertThat(json).doesNotContain("onlineImport")
        assertThat(json).doesNotContain("importEnabled")
        assertThat(json).doesNotContain(java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(target.key))
        assertThat(String(file.value.first, Charsets.ISO_8859_1)).doesNotContain("Hund")
    }

    @Test
    fun `stop removes login, key and shadow, keeps the data and this device's file for the others`() = runBlocking {
        val (a, _) = setUpA()
        val b = join(a, "B")
        val bFile = b.db.syncDao().account(b.learner().id)!!.deviceFile
        assertThat(server.files.keys.any { it.endsWith(bFile) }).isTrue()
        b.engine.stop(b.learner().id)
        // The file stays: the other devices may not have fetched its latest changes yet (audit M6).
        assertThat(server.files.keys.any { it.endsWith(bFile) }).isTrue()
        assertThat(b.db.syncDao().accounts()).isEmpty()
        assertThat(b.secrets.syncSecretLearners()).isEmpty()
        assertThat(b.words()).hasSize(2)
        // A keeps working with its own file.
        a.sync()
        assertThat(a.words()).hasSize(2)
    }

    @Test
    fun `stop hands over the last changes first, and changes nothing when that fails`() = runBlocking {
        val (a, _) = setUpA()
        val b = join(a, "B")
        val unit = b.db.batchDao().getForLanguage(b.db.languageDao().getForLearner(b.learner().id).single().id).single()
        b.lib.addVocab(unit.id, "Maus", "mouse")
        server.offline = true
        assertThat(b.engine.stop(b.learner().id)).isEqualTo(SyncEngine.StopResult.NOT_SYNCED)
        assertThat(b.db.syncDao().accounts()).hasSize(1)
        server.offline = false
        assertThat(b.engine.stop(b.learner().id)).isEqualTo(SyncEngine.StopResult.STOPPED)
        a.sync()
        assertThat(a.words()).contains("Maus=mouse")
    }

    @Test
    fun `stop anyway when offline - stopped, data kept`() = runBlocking {
        val (a, _) = setUpA()
        val b = join(a, "B")
        server.offline = true
        assertThat(b.engine.stop(b.learner().id, force = true)).isEqualTo(SyncEngine.StopResult.STOPPED)
        assertThat(b.db.syncDao().accounts()).isEmpty()
        assertThat(b.words()).hasSize(2)
    }

    @Test
    fun `deleted learner leaves no secrets behind after cleanup`() = runBlocking {
        val (a, _) = setUpA()
        a.lib.deleteLearner(a.learner().id)
        assertThat(a.secrets.syncSecretLearners()).isNotEmpty()
        a.engine.purgeOrphans()
        assertThat(a.secrets.syncSecretLearners()).isEmpty()
    }

    @Test
    fun `restored backup, then restore sync with the recovery code - no duplicates, hint gone`(): Unit = runBlocking {
        val (a, code) = setUpA()
        val backup = de.volab.app.domain.backup.BackupService(a.db, Time).snapshot()
        val b = device("B")
        de.volab.app.domain.backup.BackupService(b.db, Time).import(backup, de.volab.app.domain.backup.ImportStrategy.REPLACE)
        val anna = b.learner()
        val hint = b.db.syncDao().hint(anna.id)!!
        val parts = RecoveryCode.parse(code)!!
        assertThat(parts.folder).isEqualTo(hint.folder)
        b.engine.joinExisting(anna.id, SyncTarget(hint.url, hint.user, "secret", parts.folder, parts.key)).getOrThrow()
        assertThat(b.db.syncDao().hint(anna.id)).isNull()
        assertThat(b.words()).containsExactly("Hund=dog", "Katze=cat")
        a.sync()
        assertThat(a.words()).containsExactly("Hund=dog", "Katze=cat")
    }

    @Test
    fun `a failed restore keeps the hint`(): Unit = runBlocking {
        val (a, code) = setUpA()
        val b = device("B")
        de.volab.app.domain.backup.BackupService(b.db, Time).import(
            de.volab.app.domain.backup.BackupService(a.db, Time).snapshot(),
            de.volab.app.domain.backup.ImportStrategy.REPLACE,
        )
        val anna = b.learner()
        val parts = RecoveryCode.parse(code)!!
        assertThat(b.engine.joinExisting(anna.id, SyncTarget(url, "anna", "wrong", parts.folder, parts.key)).isFailure).isTrue()
        assertThat(b.db.syncDao().hint(anna.id)).isNotNull()
    }

    @Test
    fun `IServ-like root - subfolders are suggested, the chosen one works`(): Unit = runBlocking {
        server.lockedRoot = "https://iserv.example/"
        val a = device("A")
        val anna = a.lib.addLearner("Anna")
        val e = a.engine.createNew(anna, "https://iserv.example", "anna", "secret").exceptionOrNull()
        assertThat(e).isInstanceOf(SyncError.ChooseFolder::class.java)
        assertThat(
            (e as SyncError.ChooseFolder).urls,
        ).containsExactly("https://iserv.example/Home/", "https://iserv.example/Groups/").inOrder()
        assertThat(e.found).isFalse()
        assertThat(a.db.syncDao().accounts()).isEmpty()
        a.engine.createNew(anna, "https://iserv.example/Home/", "anna", "secret").getOrThrow()
        assertThat(server.files.keys.any { it.startsWith("https://iserv.example/Home/VoLab-") && it.endsWith(SyncFiles.EXT) }).isTrue()
    }

    @Test
    fun `login page instead of WebDAV - a WebDAV address nearby is found, the chosen one works`(): Unit = runBlocking {
        server.webPages += "https://schule.example/iserv/"
        server.davRoots += "https://webdav.schule.example/"
        server.lockedRoot = "https://webdav.schule.example/"
        val a = device("A")
        val anna = a.lib.addLearner("Anna")
        val e = a.engine.createNew(anna, "https://schule.example/iserv/", "anna", "secret").exceptionOrNull()
        assertThat(e).isInstanceOf(SyncError.ChooseFolder::class.java)
        assertThat((e as SyncError.ChooseFolder).found).isTrue()
        assertThat(e.urls).containsExactly("https://webdav.schule.example/")
        // The root itself is locked (IServ): its subfolders come next.
        val next = a.engine.createNew(anna, e.urls.single(), "anna", "secret").exceptionOrNull() as SyncError.ChooseFolder
        assertThat(next.urls).contains("https://webdav.schule.example/Home/")
        a.engine.createNew(anna, "https://webdav.schule.example/Home/", "anna", "secret").getOrThrow()
        assertThat(a.db.syncDao().accounts()).hasSize(1)
    }

    @Test
    fun `wrong password - nothing is guessed`(): Unit = runBlocking {
        server.davRoots += "https://webdav.cloud.example/"
        val a = device("A")
        val anna = a.lib.addLearner("Anna")
        val e = a.engine.createNew(anna, "https://cloud.example/dav/", "anna", "wrong").exceptionOrNull()
        assertThat(e).isInstanceOf(SyncError.Auth::class.java)
        assertThat(server.probed).isEmpty()
    }

    @Test
    fun `no WebDAV found - the original error stays`(): Unit = runBlocking {
        server.webPages += "https://schule.example/"
        val a = device("A")
        val anna = a.lib.addLearner("Anna")
        val e = a.engine.createNew(anna, "https://schule.example/", "anna", "secret").exceptionOrNull()
        assertThat(e).isInstanceOf(SyncError.NotWebDav::class.java)
        assertThat(server.probed).contains("https://webdav.schule.example/")
    }
}
