package de.volab.app.ui.share

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import de.volab.app.data.db.LanguageEntity
import de.volab.app.data.db.VocabEntity
import de.volab.app.data.repo.LibraryRepository
import de.volab.app.domain.game.Sticker
import de.volab.app.duel.android.DuelEnvironment
import de.volab.app.duel.net.DiscoveryError
import de.volab.app.duel.net.DiscoveryException
import de.volab.app.duel.net.DuelHost
import de.volab.app.duel.net.MonoClock
import de.volab.app.duel.session.Peer
import de.volab.app.share.QrImageReader
import de.volab.app.share.QrScanner
import de.volab.app.share.QrTransfer
import de.volab.app.share.ShareImport
import de.volab.app.share.SharePackage
import de.volab.app.share.ShareReceiver
import de.volab.app.ui.common.Languages
import de.volab.app.ui.nav.ShareReceiveRoute
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ReceiveStep { CHOOSE, SCAN, WIFI_LIST, WIFI_WAIT, PREVIEW, DONE }

data class ShareBrowseUi(val hosts: List<DuelHost> = emptyList(), val since: Long = 0, val error: DiscoveryError? = null)

/** Where the received words can go: a language with the same two languages (either direction) or a new one. */
data class ReceivePreview(
    val pkg: SharePackage,
    /** Device name of the sender, or null for QR codes. */
    val from: String?,
    val targets: List<LanguageEntity>,
    /** Chosen language; null = create a new one. */
    val languageId: Long?,
    val newLanguageName: String,
    val plan: ShareImport.Plan,
)

data class ReceiveResult(val saved: Int, val duplicates: Int, val languageName: String, val languageId: Long)

/** Receiving words from another device (QR codes or Wi-Fi). Only offered when the learner may import. */
@HiltViewModel
class ShareReceiveViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val repo: LibraryRepository,
    private val env: DuelEnvironment,
    val scanner: QrScanner,
    private val imageReader: QrImageReader,
) : ViewModel() {
    private val learnerId = savedState.toRoute<ShareReceiveRoute>().learnerId
    val learner = repo.observeLearner(learnerId).stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val step = MutableStateFlow(ReceiveStep.CHOOSE)
    val clock: MonoClock get() = env.clock

    private val collector = QrTransfer.Collector()
    val scan = MutableStateFlow<QrTransfer.Collector.State>(QrTransfer.Collector.State.Empty)

    val browse = MutableStateFlow(ShareBrowseUi())
    private var browseJob: Job? = null
    private var receiver: ShareReceiver? = null
    val waiting = MutableStateFlow<ShareReceiver.State?>(null)
    val sender = MutableStateFlow<Peer?>(null)

    val preview = MutableStateFlow<ReceivePreview?>(null)
    val result = MutableStateFlow<ReceiveResult?>(null)

    /** Codes already read (from pictures or the camera) are kept, so the rest can come either way. */
    fun startScan() {
        if (scan.value is QrTransfer.Collector.State.Invalid) resetCodes()
        step.value = ReceiveStep.SCAN
    }

    private fun resetCodes() {
        collector.reset()
        scan.value = QrTransfer.Collector.State.Empty
    }

    /** Reading pictures right now. */
    val imagesBusy = MutableStateFlow(false)

    /** The picked pictures had no VoLab code. */
    val imagesEmpty = MutableStateFlow(false)

    /** QR codes received as pictures (e-mail, messenger): read on the device. */
    fun readImages(uris: List<android.net.Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            imagesBusy.value = true
            imagesEmpty.value = false
            if (scan.value is QrTransfer.Collector.State.Invalid) resetCodes()
            val codes = imageReader.read(uris).filter { QrTransfer.parse(it) != null }
            imagesBusy.value = false
            if (codes.isEmpty()) {
                imagesEmpty.value = true
                return@launch
            }
            codes.forEach { c ->
                val state = collector.add(c)
                scan.value = state
                if (state is QrTransfer.Collector.State.Done) {
                    showPreview(state.pkg, from = null)
                    return@launch
                }
            }
        }
    }

    /** Called for every code the camera reads (the same code many times a second). */
    fun onCode(code: String) {
        if (step.value != ReceiveStep.SCAN) return
        val state = collector.add(code)
        scan.value = state
        if (state is QrTransfer.Collector.State.Done) viewModelScope.launch { showPreview(state.pkg, from = null) }
    }

    fun rescan() {
        resetCodes()
        startScan()
    }

    fun startBrowse() {
        browseJob?.cancel()
        browse.value = ShareBrowseUi(since = env.clock.now())
        step.value = ReceiveStep.WIFI_LIST
        browseJob = viewModelScope.launch {
            env.discovery.browse()
                .catch { e -> browse.update { it.copy(error = (e as? DiscoveryException)?.error ?: DiscoveryError.FAILED) } }
                .collect { hosts ->
                    browse.update {
                        it.copy(hosts = hosts.filter { h -> h.kind == DuelHost.KIND_SHARE }.sortedBy { h -> h.deviceName.lowercase() })
                    }
                }
        }
    }

    fun join(host: DuelHost) {
        browseJob?.cancel()
        val r =
            ShareReceiver(
                viewModelScope,
                Peer(env.deviceName(), learner.value?.avatar ?: 0, Sticker.fromName(learner.value?.badge)),
                env.appVersion,
                env.connector,
                env.timing,
            )
        receiver = r
        step.value = ReceiveStep.WIFI_WAIT
        viewModelScope.launch { r.sender.collect { sender.value = it } }
        viewModelScope.launch {
            r.state.collect { s ->
                waiting.value = s
                if (s is ShareReceiver.State.Received && step.value == ReceiveStep.WIFI_WAIT) showPreview(s.pkg, r.sender.value?.deviceName)
            }
        }
        r.join(host)
    }

    private suspend fun showPreview(pkg: SharePackage, from: String?) {
        browseJob?.cancel()
        val pair = setOf(pkg.src, pkg.tgt)
        val targets = repo.getLanguages(learnerId).filter { setOf(it.sourceLocale, it.targetLocale) == pair }
        // Prefer a language in the same direction.
        val first = targets.firstOrNull { it.sourceLocale == pkg.src } ?: targets.firstOrNull()
        val name = pkg.lang.ifBlank { Languages.pairName(pkg.src, pkg.tgt) }
        preview.value = ReceivePreview(pkg, from, targets, first?.id, name, plan(pkg, first))
        step.value = ReceiveStep.PREVIEW
    }

    private suspend fun plan(pkg: SharePackage, language: LanguageEntity?): ShareImport.Plan {
        if (language == null) return ShareImport.plan(pkg, swapped = false, existingWords = emptyList(), existingBatches = emptyMap())
        val swapped = language.sourceLocale != pkg.src && pkg.src != pkg.tgt
        val existing = repo.getVocabForLanguage(language.id).map { it.sourceText to it.targetText }
        val batches = repo.getBatches(language.id).associate { it.id to it.name }
        return ShareImport.plan(pkg, swapped, existing, batches)
    }

    fun chooseLanguage(id: Long?) = viewModelScope.launch {
        val p = preview.value ?: return@launch
        preview.value = p.copy(languageId = id, plan = plan(p.pkg, p.targets.firstOrNull { it.id == id }))
    }

    private var saveJob: Job? = null

    /** Once: a double tap must not save the words twice (audit M8). */
    fun save() {
        if (saveJob?.isActive == true) return
        saveJob = viewModelScope.launch { saveOnce() }
    }

    private suspend fun saveOnce() {
        val p = preview.value ?: return
        val langId = p.languageId ?: repo.addLanguage(learnerId, p.pkg.src, p.pkg.tgt, p.newLanguageName)
        val language = repo.getLanguage(langId) ?: return
        // Plan again against the database as it is now.
        val plan = plan(p.pkg, language)
        plan.lists.forEach { list ->
            val batchId = list.existingBatchId ?: repo.addBatch(langId, list.name)
            repo.addVocabList(
                list.words.map {
                    VocabEntity(batchId = batchId, sourceText = it.s, targetText = it.t, altTargets = it.a, notes = it.n, createdAt = 0)
                },
            )
        }
        receiver?.finish(saved = true)
        receiver = null
        resetCodes()
        result.value = ReceiveResult(plan.newWords, plan.duplicates, language.displayName, langId)
        step.value = ReceiveStep.DONE
    }

    fun discard() {
        resetCodes()
        receiver?.finish(saved = false)
        receiver = null
        preview.value = null
        step.value = ReceiveStep.CHOOSE
    }

    /** Back inside the screen; returns false when the screen should close. */
    fun back(): Boolean {
        when (step.value) {
            ReceiveStep.CHOOSE, ReceiveStep.DONE -> return false
            ReceiveStep.PREVIEW -> discard()
            ReceiveStep.WIFI_WAIT -> {
                receiver?.finish(saved = false)
                receiver = null
                startBrowse()
            }
            else -> {
                browseJob?.cancel()
                step.value = ReceiveStep.CHOOSE
            }
        }
        return true
    }

    override fun onCleared() {
        receiver?.finish(saved = false)
    }
}
