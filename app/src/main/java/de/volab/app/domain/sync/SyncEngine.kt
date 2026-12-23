package de.volab.app.domain.sync

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import de.volab.app.data.db.SyncAccountEntity
import de.volab.app.data.db.VoLabDatabase
import de.volab.app.data.repo.Clock
import de.volab.app.data.secure.SecretStore
import de.volab.app.domain.ai.BaseUrlPolicy
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * The state this device merged last time, per learner ("shadow"), in app storage (filesDir/sync). Comparing the
 * database with it shows what changed here since. Not part of backups; deleted with "delete all data".
 */
class ShadowStore(private val dir: File) {
    @Inject constructor(@ApplicationContext context: Context) : this(context.filesDir.resolve(DIR))

    @Serializable
    private data class Saved(val learner: String, val state: SyncState)

    private val json = Json { ignoreUnknownKeys = true }

    fun read(learnerId: Long, learnerUid: String): SyncState = runCatching {
        val saved = json.decodeFromString(Saved.serializer(), file(learnerId).readText())
        if (saved.learner == learnerUid) saved.state else SyncState()
    }.getOrDefault(SyncState())

    fun write(learnerId: Long, learnerUid: String, state: SyncState) {
        dir.mkdirs()
        val tmp = File(dir, "$learnerId.tmp")
        tmp.writeText(json.encodeToString(Saved.serializer(), Saved(learnerUid, state)))
        if (!tmp.renameTo(file(learnerId))) {
            file(learnerId).delete()
            tmp.renameTo(file(learnerId))
        }
    }

    fun delete(learnerId: Long) {
        file(learnerId).delete()
    }

    fun learnerIds(): Set<Long> = dir.listFiles().orEmpty().mapNotNull { it.name.removeSuffix(".json").toLongOrNull() }.toSet()

    private fun file(learnerId: Long) = File(dir, "$learnerId.json")

    companion object {
        const val DIR = "sync"
    }
}

/** Where a learner's sync space is, plus its secrets: what a pairing QR code or the recovery code carries. */
data class SyncTarget(val url: String, val user: String, val password: String, val folder: String, val key: ByteArray) {
    override fun toString() = "SyncTarget($url, $folder)"

    fun invite() = SyncInvite.of(url, user, password, folder, key)

    companion object {
        fun of(invite: SyncInvite) = SyncTarget(invite.u, invite.n, invite.p, invite.f, invite.key)
    }
}

/**
 * Per-learner sync over WebDAV, end-to-end encrypted. One run: read local changes, download the other devices'
 * files that changed, merge ([SyncState.merge]), upload this device's file, write the result to the database.
 * Runs for one learner never overlap.
 */
@Singleton
class SyncEngine @Inject constructor(
    private val db: VoLabDatabase,
    private val store: SyncStore,
    private val secrets: SecretStore,
    private val webDavs: WebDavFactory,
    private val shadows: ShadowStore,
    private val clock: Clock,
) {
    private val locks = ConcurrentHashMap<Long, Mutex>()
    private val json = Json { ignoreUnknownKeys = true }
    private val seenSerializer = MapSerializer(String.serializer(), String.serializer())

    private val _running = MutableStateFlow<Set<Long>>(emptySet())

    /** Learners whose sync is running right now (for a progress indicator). */
    val running: StateFlow<Set<Long>> = _running.asStateFlow()

    /** Syncs one learner; does nothing if it has no sync. The outcome is also stored in its [SyncAccountEntity]. */
    suspend fun sync(learnerId: Long): Result<Unit> = withLock(learnerId) { syncLocked(learnerId) }

    // --- setting up -----------------------------------------------------------------------------------------------

    /**
     * Starts a new sync space for a learner that has none: makes the folder, uploads the learner's data. Returns
     * the recovery code. Nothing is saved if the server cannot be reached or refuses the login.
     */
    suspend fun createNew(learnerId: Long, url: String, user: String, password: String): Result<String> = withLock(learnerId) {
        attempt {
            checkAddress(url)
            val folderId = SyncFiles.newFolderId()
            val target = SyncTarget(url.trim(), user.trim(), password, SyncFiles.folderName(folderId), SyncFiles.newKey())
            val dav = webDavs.create(target.url, target.user, target.password, target.folder)
            withSuggestions(target.url, target.user, dav) {
                dav.makeFolder()
                // Some servers answer "already there" (405) where nothing may be made: check that it exists.
                dav.list()
            }
            saveAccount(learnerId, target)
            syncLocked(learnerId).onFailure { forget(learnerId) }.getOrThrow()
            db.syncDao().deleteHint(learnerId)
            RecoveryCode.encode(folderId, target.key)
        }
    }

    /** Connects a learner that is already on this device to an existing sync space (data from both is merged). */
    suspend fun joinExisting(learnerId: Long, target: SyncTarget): Result<Unit> = withLock(learnerId) {
        attempt {
            checkAddress(target.url)
            val (remote, remoteUid) = download(target)
            val learner = db.learnerDao().get(learnerId) ?: throw SyncError.NotFound()
            if (learner.uid != remoteUid && store.learnerUidExists(remoteUid)) throw SyncError.AlreadyHere()
            store.adopt(learnerId, remote, remoteUid)
            saveAccount(learnerId, target)
            // The download worked, so address, login and key are right; the learner already carries the space's ids.
            // If the first merge fails (network gone in between), the account stays with its error and the next sync
            // finishes the job, instead of leaving adopted ids without an account (audit L17).
            syncLocked(learnerId)
            db.syncDao().deleteHint(learnerId)
        }
    }

    /** Brings a learner from a sync space to this device as a new learner. Returns its id. */
    suspend fun joinNew(target: SyncTarget): Result<Long> = attempt {
        checkAddress(target.url)
        val (remote, remoteUid) = download(target)
        if (store.learnerUidExists(remoteUid)) throw SyncError.AlreadyHere()
        val learnerId = store.createLearner(remote, remoteUid, clock.now())
        withLock(learnerId) {
            saveAccount(learnerId, target)
            syncLocked(learnerId)
        }.onFailure {
            forget(learnerId)
            db.learnerDao().delete(learnerId)
        }.getOrThrow()
        learnerId
    }

    enum class StopResult {
        STOPPED,

        /** Nothing changed: the last sync failed, changes since then would not reach the other devices. */
        NOT_SYNCED,
    }

    /**
     * Ends the sync on this device: the learner and its data stay here, login and key are removed. A last sync
     * first; if that fails, nothing is changed unless [force]. This device's file stays on the server (encrypted):
     * every device writes only its own file, so deleting it would take changes with it that the other devices have
     * not fetched yet (audit M6). They merge it on their next sync; merging it again later changes nothing.
     */
    suspend fun stop(learnerId: Long, force: Boolean = false): StopResult = withLock(learnerId) {
        if (db.syncDao().account(learnerId) == null) return@withLock StopResult.STOPPED
        if (!force && syncLocked(learnerId).isFailure) return@withLock StopResult.NOT_SYNCED
        forget(learnerId)
        StopResult.STOPPED
    }

    /** Removes everything about a learner's sync from this device (also used when the learner is deleted). */
    suspend fun forget(learnerId: Long) {
        db.syncDao().delete(learnerId)
        secrets.setSyncSecret(learnerId, SecretStore.SYNC_PASSWORD, null)
        secrets.setSyncSecret(learnerId, SecretStore.SYNC_KEY, null)
        withContext(Dispatchers.IO) { shadows.delete(learnerId) }
    }

    /** Removes login, key and shadow of learners that were deleted (their sync account went with them). */
    suspend fun purgeOrphans() {
        val accounts = db.syncDao().accounts().map { it.learnerId }.toSet()
        val stale = secrets.syncSecretLearners() + withContext(Dispatchers.IO) { shadows.learnerIds() } - accounts
        for (id in stale) withLock(id) { if (db.syncDao().account(id) == null) forget(id) }
    }

    /** What another device needs to join: for the pairing QR code. Null if the sync is not set up. */
    suspend fun target(learnerId: Long): SyncTarget? = db.syncDao().account(learnerId)?.let { target(it) }

    /** The recovery code of a learner's sync space, or null. */
    suspend fun recoveryCode(learnerId: Long): String? {
        val t = target(learnerId) ?: return null
        val folderId = RecoveryCode.folderId(t.folder) ?: return null
        return RecoveryCode.encode(folderId, t.key)
    }

    // --------------------------------------------------------------------------------------------------------------

    private suspend fun target(account: SyncAccountEntity): SyncTarget? {
        val password = secrets.syncSecret(account.learnerId, SecretStore.SYNC_PASSWORD) ?: return null
        val key = secrets.syncSecret(account.learnerId, SecretStore.SYNC_KEY)?.takeIf { it.size == 32 } ?: return null
        return SyncTarget(account.url, account.user, String(password, Charsets.UTF_8), account.folder, key)
    }

    private suspend fun saveAccount(learnerId: Long, target: SyncTarget) {
        secrets.setSyncSecret(learnerId, SecretStore.SYNC_PASSWORD, target.password.toByteArray(Charsets.UTF_8))
        secrets.setSyncSecret(learnerId, SecretStore.SYNC_KEY, target.key)
        withContext(Dispatchers.IO) { shadows.delete(learnerId) }
        db.syncDao().upsert(SyncAccountEntity(learnerId, target.url, target.user, target.folder, SyncFiles.newDeviceFile()))
    }

    /** All files of a sync space merged, and whose learner they are. Fails if none can be read with the key. */
    private suspend fun download(target: SyncTarget): Pair<SyncState, String> {
        val dav = webDavs.create(target.url, target.user, target.password, target.folder)
        val files = withSuggestions(target.url, target.user, dav) { dav.list() }.filter { SyncFiles.isDeviceFile(it.name) }
        if (files.isEmpty()) throw SyncError.Empty()
        var state = SyncState()
        val learners = HashMap<String, Int>()
        var lastError: SyncError? = null
        for (f in files) {
            val payload = try {
                SyncFiles.decode(target.key, f.name, dav.get(f.name))
            } catch (e: SyncError) {
                if (e !is SyncError.WrongKey && e !is SyncError.Format) throw e
                lastError = e
                continue
            }
            learners.merge(payload.learner, 1, Int::plus)
            state = state.merge(payload.state)
        }
        // Normally all files belong to one learner; if not, the one most devices have.
        val learnerUid = learners.maxByOrNull { it.value }?.key ?: throw (lastError ?: SyncError.Empty())
        return state to learnerUid
    }

    private suspend fun syncLocked(learnerId: Long): Result<Unit> {
        val account = db.syncDao().account(learnerId) ?: return Result.success(Unit)
        _running.update { it + learnerId }
        try {
            return syncRun(learnerId, account)
        } finally {
            _running.update { it - learnerId }
        }
    }

    private suspend fun syncRun(learnerId: Long, start: SyncAccountEntity): Result<Unit> {
        var account = start
        val result = attempt {
            val target = target(account) ?: throw SyncError.Setup()
            val dav = webDavs.create(target.url, target.user, target.password, target.folder)
            val device = account.deviceFile.removeSuffix(SyncFiles.EXT)
            var tries = 0
            while (true) {
                tries++
                val local = store.read(learnerId) ?: throw SyncError.NotFound()
                val shadow = withContext(Dispatchers.IO) { shadows.read(learnerId, local.learnerUid) }
                val keep = SyncCodec.foreign(shadow.live(local.learnerUid))
                val mine = SyncState.withLocal(shadow, local.learnerUid, local.rows, device, clock.now(), keep)
                val files = try {
                    dav.list()
                } catch (_: SyncError.NotFound) {
                    // The folder is gone (deleted on the server): make it again and upload everything.
                    dav.makeFolder()
                    emptyList()
                }
                val seen = runCatching { json.decodeFromString(seenSerializer, account.seen) }.getOrDefault(emptyMap())
                val newSeen = HashMap<String, String>()
                var merged = mine
                var unreadable = false
                for (f in files) {
                    if (f.name == account.deviceFile || !SyncFiles.isDeviceFile(f.name)) continue
                    if (f.etag != null && seen[f.name] == f.etag) {
                        newSeen[f.name] = f.etag
                        continue
                    }
                    val payload = try {
                        SyncFiles.decode(target.key, f.name, dav.get(f.name))
                    } catch (e: SyncError) {
                        if (e is SyncError.WrongKey || e is SyncError.Format) {
                            unreadable = true
                            continue
                        }
                        throw e
                    }
                    if (payload.learner != local.learnerUid) continue
                    merged = merged.merge(payload.state)
                    f.etag?.let { newSeen[f.name] = it }
                }
                val ownListed = files.any { it.name == account.deviceFile }
                if (merged != shadow || !ownListed) {
                    dav.put(
                        account.deviceFile,
                        SyncFiles.encode(target.key, account.deviceFile, SyncFiles.Payload(learner = local.learnerUid, state = merged)),
                    )
                }
                if (!store.materialize(local, merged)) {
                    // Something was learned or edited meanwhile: once more with the new data.
                    if (tries < MAX_TRIES) continue
                    throw SyncError.Busy()
                }
                withContext(Dispatchers.IO) { shadows.write(learnerId, local.learnerUid, merged) }
                account = (db.syncDao().account(learnerId) ?: return@attempt).copy(
                    lastSyncAt = clock.now(),
                    lastError = if (unreadable) SyncError.WrongKey().code else null,
                    seen = json.encodeToString(seenSerializer, newSeen),
                )
                db.syncDao().upsert(account)
                return@attempt
            }
        }
        result.exceptionOrNull()?.let { e ->
            db.syncDao().account(learnerId)?.let {
                db.syncDao().upsert(
                    it.copy(
                        lastError =
                        (e as? SyncError)?.code ?: SyncError.Network().code,
                    ),
                )
            }
        }
        return result
    }

    /**
     * Runs [block]; if the folder cannot be made or found at the address, but the address has subfolders (IServ:
     * "Home", "Groups") or a WebDAV address is found nearby (IServ: webdav.schule.de instead of schule.de/iserv), fails
     * with [SyncError.ChooseFolder] so the user can pick one.
     */
    private suspend fun <T> withSuggestions(url: String, user: String, dav: WebDav, block: suspend () -> T): T = try {
        block()
    } catch (e: SyncError) {
        throw suggestionsFor(url, user, dav, e) ?: e
    }

    /** Subfolders of the address if it has any, else WebDAV addresses found nearby; null if there is nothing to offer. */
    private suspend fun suggestionsFor(url: String, user: String, dav: WebDav, e: SyncError): SyncError? {
        if (e is SyncError.NotFound || e is SyncError.Server) {
            val folders = try {
                dav.subfolders()
            } catch (_: SyncError) {
                emptyList()
            }
            if (folders.isNotEmpty()) return SyncError.ChooseFolder(folders.map { url.trimEnd('/') + "/" + it + "/" })
        }
        if (e !is SyncError.NotWebDav && e !is SyncError.NotFound && e !is SyncError.Server && e !is SyncError.Network) return null
        val found = try {
            webDavs.findWebDav(WebDavDiscovery.candidates(url, user))
        } catch (_: SyncError) {
            emptyList()
        }
        return if (found.isEmpty()) null else SyncError.ChooseFolder(found.take(MAX_FOUND), found = true)
    }

    private fun checkAddress(url: String) {
        if (!BaseUrlPolicy.isAllowed(url)) throw SyncError.Address()
    }

    private suspend fun <T> withLock(learnerId: Long, block: suspend () -> T): T =
        locks.getOrPut(learnerId) { Mutex() }.withLock { block() }

    /** Runs [block]; network problems become [SyncError.Network], other unexpected errors [SyncError.Format]. */
    private suspend fun <T> attempt(block: suspend () -> T): Result<T> = try {
        Result.success(withContext(Dispatchers.IO) { block() })
    } catch (e: CancellationException) {
        throw e
    } catch (e: SyncError) {
        Result.failure(e)
    } catch (_: IOException) {
        Result.failure(SyncError.Network())
    } catch (_: Exception) {
        Result.failure(SyncError.Format())
    }

    private companion object {
        const val MAX_TRIES = 3
        const val MAX_FOUND = 3
    }
}

/**
 * When to sync: a few seconds after something happened (learner opened, session finished, app sent to the
 * background), so several triggers in a row become one run. Runs only for learners with a sync set up; without
 * network nothing happens except a stored "no connection" for the status screen.
 */
@Singleton
class SyncScheduler @Inject constructor(private val engine: SyncEngine, private val db: VoLabDatabase) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val pending = ConcurrentHashMap<Long, Job>()

    fun request(learnerId: Long, delayMs: Long = DEBOUNCE_MS) {
        pending.remove(learnerId)?.cancel()
        pending[learnerId] = scope.launch {
            delay(delayMs)
            // From here on a new request does not cancel this run; it waits for it (per-learner lock).
            pending.remove(learnerId, coroutineContext.job)
            if (db.syncDao().account(learnerId) != null) engine.sync(learnerId)
        }
    }

    fun requestAll() {
        scope.launch {
            engine.purgeOrphans()
            db.syncDao().accounts().forEach { request(it.learnerId, 0) }
        }
    }

    private companion object {
        const val DEBOUNCE_MS = 2_000L
    }
}
