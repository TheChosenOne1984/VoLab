package de.volab.app.ui.share

import android.content.Context
import android.content.Intent
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import de.volab.app.R
import de.volab.app.data.db.BatchWithCount
import de.volab.app.data.repo.LibraryRepository
import de.volab.app.domain.game.Sticker
import de.volab.app.duel.android.DuelEnvironment
import de.volab.app.duel.protocol.FrameCodec
import de.volab.app.duel.protocol.Protocol
import de.volab.app.duel.protocol.ShareData
import de.volab.app.duel.session.Peer
import de.volab.app.share.QrImages
import de.volab.app.share.QrTransfer
import de.volab.app.share.ShareList
import de.volab.app.share.SharePackage
import de.volab.app.share.ShareSender
import de.volab.app.share.ShareWord
import de.volab.app.ui.nav.ShareSendRoute
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class SendStep { CHOOSE, QR, WIFI }

/** What the current choice would send. [qrCodes] 0 = too much for QR codes. */
/** [tooBigForWifi]: fits the word limit but not one Wi-Fi message (very long notes; audit L16). */
data class SendSummary(val words: Int, val lists: Int, val qrCodes: Int, val tooMany: Boolean, val tooBigForWifi: Boolean = false) {
    val canSend: Boolean get() = words > 0 && !tooMany
}

/**
 * Sending words (Kai's wish after Addendum 02): as a series of QR codes (fully offline, works in every build) or over
 * the Wi-Fi to many devices at once (a teacher and a class). Only words and list names are passed on.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ShareSendViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val repo: LibraryRepository,
    private val env: DuelEnvironment,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    private val languageId = savedState.toRoute<ShareSendRoute>().languageId

    val language = repo.observeLanguage(languageId).stateIn(viewModelScope, SharingStarted.Eagerly, null)
    private val learner = language.filterNotNull().flatMapLatest { repo.observeLearner(it.learnerId) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val batches: StateFlow<List<BatchWithCount>> = repo.observeBatches(languageId)
        .map { list -> list.filter { it.vocabCount > 0 } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Chosen lists; empty = all lists. */
    val selection = MutableStateFlow<Set<Long>>(emptySet())

    /** Notes are personal more often than not: off unless chosen. */
    val withNotes = MutableStateFlow(false)
    val step = MutableStateFlow(SendStep.CHOOSE)

    val summary: StateFlow<SendSummary?> = combine(selection, withNotes, batches) { _, _, _ -> Unit }
        .mapLatest {
            val pkg = buildPackage()
            when {
                pkg == null -> SendSummary(0, 0, 0, false)
                pkg.wordCount > SharePackage.MAX_WORDS -> SendSummary(pkg.wordCount, pkg.lists.size, 0, true)
                else -> SendSummary(
                    pkg.wordCount,
                    pkg.lists.size,
                    QrTransfer.partsNeeded(pkg),
                    false,
                    tooBigForWifi = FrameCodec.encode(ShareData(pkg)).size > Protocol.MAX_FRAME_BYTES,
                )
            }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val qrCodes = MutableStateFlow<List<String>>(emptyList())

    /** The pictures for "share as picture" could not be written (disk full). */
    val imagesFailed = MutableStateFlow(false)

    private var sender: ShareSender? = null
    val receivers = MutableStateFlow<List<ShareSender.Receiver>>(emptyList())
    val problem = MutableStateFlow<ShareSender.Problem?>(null)
    val deviceName: String get() = env.deviceName()

    fun toggle(batchId: Long?) {
        selection.value = when {
            batchId == null -> emptySet()
            batchId in selection.value -> selection.value - batchId
            else -> selection.value + batchId
        }
    }

    fun setWithNotes(on: Boolean) {
        withNotes.value = on
    }

    fun showQr() = viewModelScope.launch {
        val pkg = buildPackage() ?: return@launch
        qrCodes.value = runCatching { QrTransfer.encode(pkg) }.getOrNull() ?: return@launch
        step.value = SendStep.QR
    }

    /**
     * The QR codes as pictures for the share sheet (e-mail, messenger, …). [onReady] gets the chooser intent; the
     * user picks the app, VoLab sends nothing itself.
     */
    fun shareImages(onReady: (Intent) -> Unit) = viewModelScope.launch {
        imagesFailed.value = false
        val pkg = buildPackage() ?: return@launch
        val codes = runCatching { QrTransfer.encode(pkg) }.getOrNull() ?: return@launch
        // A full disk must not crash the app (audit L13).
        val files = withContext(Dispatchers.Default) {
            runCatching {
                QrImages.write(context, codes) { i, n -> context.getString(R.string.share_image_caption, i, n) }
            }.getOrNull()
        }
        if (files == null) {
            imagesFailed.value = true
            return@launch
        }
        val words = context.resources.getQuantityString(R.plurals.share_words, pkg.wordCount, pkg.wordCount)
        val lists = pkg.lists.joinToString(", ") { it.name }
        onReady(
            QrImages.shareIntent(
                context,
                files,
                subject = context.getString(R.string.share_image_subject, pkg.lang),
                text = context.getString(R.string.share_image_text, pkg.lang, lists, words),
                chooserTitle = context.getString(R.string.share_image_chooser),
            ),
        )
    }

    fun startWifi() = viewModelScope.launch {
        val pkg = buildPackage()?.takeIf { it.wordCount <= SharePackage.MAX_WORDS } ?: return@launch
        stopWifi()
        val s =
            ShareSender(
                viewModelScope,
                Peer(env.deviceName(), learner.value?.avatar ?: 0, Sticker.fromName(learner.value?.badge)),
                env.appVersion,
                env.discovery,
                pkg,
                env.timing,
            )
        sender = s
        launch { s.receivers.collect { receivers.value = it } }
        launch { s.problem.collect { problem.value = it } }
        s.start()
        step.value = SendStep.WIFI
    }

    fun send(id: Int) = sender?.send(id)

    fun sendAll() = sender?.sendAll()

    fun back() {
        stopWifi()
        step.value = SendStep.CHOOSE
    }

    private fun stopWifi() {
        sender?.stop()
        sender = null
        receivers.value = emptyList()
        problem.value = null
    }

    override fun onCleared() {
        sender?.stop()
    }

    private suspend fun buildPackage(): SharePackage? {
        val lang = repo.getLanguage(languageId) ?: return null
        val all = repo.getBatches(languageId).sortedBy { it.sortIndex }
        val chosen = selection.value.let { sel -> if (sel.isEmpty()) all else all.filter { it.id in sel } }
        val vocab = repo.getVocabForBatches(chosen.map { it.id }).groupBy { it.batchId }
        val notes = withNotes.value
        val lists = chosen.mapNotNull { b ->
            val words = vocab[b.id].orEmpty().map { v ->
                ShareWord(v.sourceText, v.targetText, v.altTargets, if (notes) v.notes.take(SharePackage.MAX_NOTE) else "")
            }
            if (words.isEmpty()) null else ShareList(b.name.take(SharePackage.MAX_NAME), words)
        }
        if (lists.isEmpty()) return null
        return SharePackage(
            src = lang.sourceLocale,
            tgt = lang.targetLocale,
            lang = lang.displayName.take(SharePackage.MAX_NAME),
            lists = lists,
        )
    }
}
