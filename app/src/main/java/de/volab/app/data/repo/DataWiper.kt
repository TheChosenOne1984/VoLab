package de.volab.app.data.repo

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import de.volab.app.data.db.VoLabDatabase
import de.volab.app.data.secure.PinManager
import de.volab.app.data.secure.SecretStore
import de.volab.app.data.settings.SettingsRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Deletes everything the app stores. Used by "delete all data" and by the PIN reset. */
@Singleton
class DataWiper @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: VoLabDatabase,
    private val settings: SettingsRepository,
    private val secrets: SecretStore,
    private val pinManager: PinManager,
) {
    suspend fun wipeEverything() = withContext(Dispatchers.IO) {
        db.clearAllTables()
        settings.clear()
        secrets.wipe()
        de.volab.app.ui.common.Biometrics.deleteKey()
        context.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
        context.filesDir.resolve(IMPORT_DIR).deleteRecursively()
        context.filesDir.resolve(de.volab.app.domain.sync.ShadowStore.DIR).deleteRecursively()
        pinManager.lock()
    }

    companion object {
        const val IMPORT_DIR = "import"
    }
}
