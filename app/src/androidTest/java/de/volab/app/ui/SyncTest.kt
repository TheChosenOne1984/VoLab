package de.volab.app.ui

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.HiltAndroidTest
import de.volab.app.R
import de.volab.app.TestQr
import de.volab.app.TestWebDav
import de.volab.app.data.db.VoLabDatabase
import de.volab.app.data.repo.LibraryRepository
import de.volab.app.data.repo.SystemClock
import de.volab.app.data.secure.PinManager
import de.volab.app.data.secure.SecretCipher
import de.volab.app.data.secure.SecretStore
import de.volab.app.domain.sync.ShadowStore
import de.volab.app.domain.sync.SyncEngine
import de.volab.app.domain.sync.SyncInvite
import de.volab.app.domain.sync.SyncStore
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test

/** Setting up sync for a learner and bringing a learner to a second device, against an in-memory WebDAV. */
@HiltAndroidTest
class SyncTest : UiTestBase() {
    @Inject lateinit var library: LibraryRepository

    @Inject lateinit var db: VoLabDatabase

    @Inject lateinit var pins: PinManager

    @Before
    fun seed(): Unit = runBlocking {
        TestWebDav.reset()
        pins.setPin("2580")
        pins.lock()
    }

    private fun openLearners() {
        launch()
        compose.clickByDescription(str(R.string.parent_area))
        enterPin("2580")
        compose.clickByDescription(str(R.string.pin_confirm))
        clickText(str(R.string.parent_learners))
    }

    @Test
    fun setUpNew_showsRecoveryCode_thenStatus() {
        val id = runBlocking {
            val anna = library.addLearner("Anna")
            val lang = library.addLanguage(anna, "de", "en", "Englisch")
            library.addVocab(library.addBatch(lang, "Unit 1"), "Hund", "dog")
            anna
        }
        openLearners()
        compose.waitUntilExists(str(R.string.sync_card_off))
        compose.onNodeWithTag("sync_open_$id").performScrollTo().performClick()
        compose.waitUntilExists(str(R.string.sync_notice_title))
        compose.onNodeWithTag("sync_new").performScrollTo().performClick()
        // Plain http in the home network: allowed, with a clear warning under the field (audit S1).
        compose.onNodeWithTag("sync_url").performTextReplacement("http://192.168.178.20/dav/")
        compose.onNodeWithTag("sync_url_http_warning", useUnmergedTree = true).assertExists()
        assertThat(android.security.NetworkSecurityPolicy.getInstance().isCleartextTrafficPermitted("192.168.178.20")).isTrue()
        compose.onNodeWithTag("sync_url").performTextReplacement("https://cloud.example/dav/")
        compose.onNodeWithTag("sync_url_http_warning", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag("sync_user").performTextInput("anna")
        compose.onNodeWithTag("sync_password").performTextInput(TestWebDav.PASSWORD)
        compose.onNodeWithTag("sync_connect").performScrollTo().performClick()
        compose.waitUntilExists(str(R.string.sync_code_text))
        compose.onNodeWithTag("sync_code_copy").performScrollTo().performClick()
        compose.waitUntilExists(str(R.string.sync_code_copied))
        val shown = compose.onNodeWithTag("sync_code_text").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        var clip: ClipData? = null
        instrumentation.runOnMainSync { clip = instrumentation.targetContext.getSystemService(ClipboardManager::class.java).primaryClip }
        assertThat(clip!!.getItemAt(0).text.toString()).isEqualTo(shown)
        assertThat(clip!!.description.extras.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE)).isTrue()
        compose.onNodeWithTag("sync_code_done").performScrollTo().performClick()
        compose.waitUntilExists(str(R.string.sync_card_on))
        compose.waitUntilExists(str(R.string.sync_now))
        assertThat(TestWebDav.files.keys.count { it.endsWith(".vls") }).isEqualTo(1)
        runBlocking { assertThat(db.syncDao().account(id)!!.lastError).isNull() }
    }

    @Test
    fun getLearnerFromOtherDevice_withPairingCode() {
        // "The other device": its own database and engine, with Anna and two words, sync set up.
        val other = Room.inMemoryDatabaseBuilder(context, VoLabDatabase::class.java).build()
        val cipher = object : SecretCipher {
            override fun encrypt(plain: ByteArray, associatedData: ByteArray) = plain

            override fun decrypt(cipher: ByteArray, associatedData: ByteArray) = cipher

            override fun destroyKey() = Unit
        }
        val prefs = context.getSharedPreferences("sync_test_other", Context.MODE_PRIVATE).also { it.edit().clear().commit() }
        val engine = SyncEngine(
            other,
            SyncStore(other),
            SecretStore(prefs, cipher),
            TestWebDav.factory,
            ShadowStore(context.cacheDir.resolve("sync-test-other").also { it.deleteRecursively() }),
            SystemClock(),
        )
        val invite = runBlocking {
            val lib = LibraryRepository(other, SystemClock())
            val anna = lib.addLearner("Anna")
            val unit = lib.addBatch(lib.addLanguage(anna, "de", "en", "Englisch"), "Unit 1")
            lib.addVocab(unit, "Hund", "dog")
            lib.addVocab(unit, "Katze", "cat")
            engine.createNew(anna, "https://cloud.example/dav/", "anna", TestWebDav.PASSWORD).getOrThrow()
            SyncInvite.encode(engine.target(anna)!!.invite())
        }
        other.close()
        // This device already has someone (else the app would start with the first-run setup).
        runBlocking { library.addLearner("Ben") }

        openLearners()
        compose.onNodeWithTag("sync_get_learner").performClick()
        compose.onNodeWithTag("sync_scan").performScrollTo().performClick()
        TestQr.codes.trySend("VLKEY1:not-a-sync-code")
        compose.waitUntilExists(str(R.string.sync_scan_not_code))
        TestQr.codes.trySend(invite)
        compose.waitUntilExists(str(R.string.sync_found_text, "cloud.example", "anna"))
        compose.onNodeWithTag("sync_connect").performScrollTo().performClick()
        compose.waitUntilExists(str(R.string.sync_joined, "Anna"))
        runBlocking {
            val anna = db.learnerDao().getAll().single { it.name == "Anna" }
            val words = db.languageDao().getForLearner(anna.id).flatMap { db.vocabDao().getForLanguage(it.id) }.map { it.sourceText }
            assertThat(words).containsExactly("Hund", "Katze")
            assertThat(db.syncDao().account(anna.id)).isNotNull()
        }
        assertThat(TestWebDav.files.keys.count { it.endsWith(".vls") }).isEqualTo(2)
    }

    /** After restoring a backup: address and user are filled in, only password and recovery code are needed. */
    @Test
    fun restoreAfterBackup_prefillsAddressAndUser() {
        val other = Room.inMemoryDatabaseBuilder(context, VoLabDatabase::class.java).build()
        val cipher = object : SecretCipher {
            override fun encrypt(plain: ByteArray, associatedData: ByteArray) = plain

            override fun decrypt(cipher: ByteArray, associatedData: ByteArray) = cipher

            override fun destroyKey() = Unit
        }
        val prefs = context.getSharedPreferences("sync_test_other2", Context.MODE_PRIVATE).also { it.edit().clear().commit() }
        val engine = SyncEngine(
            other,
            SyncStore(other),
            SecretStore(prefs, cipher),
            TestWebDav.factory,
            ShadowStore(context.cacheDir.resolve("sync-test-other2").also { it.deleteRecursively() }),
            SystemClock(),
        )
        val code = runBlocking {
            val lib = LibraryRepository(other, SystemClock())
            val anna = lib.addLearner("Anna")
            lib.addVocab(lib.addBatch(lib.addLanguage(anna, "de", "en", "Englisch"), "Unit 1"), "Hund", "dog")
            engine.createNew(anna, "https://cloud.example/dav/", "anna", TestWebDav.PASSWORD).getOrThrow()
        }
        other.close()
        val folder = de.volab.app.domain.sync.RecoveryCode.parse(code)!!.folder
        val id = runBlocking {
            val anna = library.addLearner("Anna")
            db.syncDao().upsertHint(de.volab.app.data.db.SyncHintEntity(anna, "https://cloud.example/dav/", "anna", folder))
            anna
        }

        openLearners()
        compose.waitUntilExists(str(R.string.sync_card_restore))
        compose.onNodeWithTag("sync_open_$id").performScrollTo().performClick()
        compose.onNodeWithTag("sync_restore").performScrollTo().performClick()
        compose.onNodeWithTag("sync_url").assertTextContains("https://cloud.example/dav/")
        compose.onNodeWithTag("sync_user").assertTextContains("anna")
        compose.onNodeWithTag("sync_password").performTextInput(TestWebDav.PASSWORD)
        compose.onNodeWithTag("sync_code").performTextInput(code)
        compose.onNodeWithTag("sync_connect").performScrollTo().performClick()
        compose.waitUntilExists(str(R.string.sync_now))
        runBlocking {
            assertThat(db.syncDao().hint(id)).isNull()
            val words = db.languageDao().getForLearner(id).flatMap { db.vocabDao().getForLanguage(it.id) }.map { it.sourceText }
            assertThat(words).containsExactly("Hund")
        }
    }

    @Test
    fun loginPageAddress_suggestsFoundWebDav_whichConnects() {
        TestWebDav.loginPages += "https://schule.example/iserv/"
        TestWebDav.davRoots += "https://webdav.schule.example/"
        val id = runBlocking { library.addLearner("Anna") }
        openLearners()
        compose.waitUntilExists(str(R.string.sync_card_off))
        compose.onNodeWithTag("sync_open_$id").performScrollTo().performClick()
        compose.waitUntilExists(str(R.string.sync_notice_title))
        compose.onNodeWithTag("sync_new").performScrollTo().performClick()
        compose.onNodeWithTag("sync_url").performTextReplacement("https://schule.example/iserv/")
        compose.onNodeWithTag("sync_user").performTextInput("anna")
        compose.onNodeWithTag("sync_password").performTextInput(TestWebDav.PASSWORD)
        compose.onNodeWithTag("sync_connect").performScrollTo().performClick()
        compose.waitUntilExists(str(R.string.sync_err_found_webdav))
        compose.onNodeWithTag("sync_found_0").performScrollTo().assertTextContains(str(R.string.sync_use_address, "webdav.schule.example"))
        compose.onNodeWithTag("sync_found_0").performClick()
        compose.onNodeWithTag("sync_url").assertTextContains("https://webdav.schule.example/")
        compose.onNodeWithTag("sync_connect").performScrollTo().performClick()
        compose.waitUntilExists(str(R.string.sync_code_text))
        runBlocking { assertThat(db.syncDao().account(id)!!.url).isEqualTo("https://webdav.schule.example/") }
    }
}
