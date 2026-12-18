package de.volab.app.ui.library

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import de.volab.app.data.db.BatchWithCount
import de.volab.app.data.db.LanguageEntity
import de.volab.app.data.db.VocabEntity
import de.volab.app.data.repo.LibraryRepository
import de.volab.app.data.settings.AiKeyStore
import de.volab.app.data.settings.SettingsRepository
import de.volab.app.domain.ai.AiBlockReason
import de.volab.app.domain.ai.AiImportMode
import de.volab.app.domain.ai.ImportPolicy
import de.volab.app.tts.TtsAvailability
import de.volab.app.tts.TtsManager
import de.volab.app.ui.nav.LanguageRoute
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class LanguageViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repo: LibraryRepository,
    private val settings: SettingsRepository,
    aiKeys: AiKeyStore,
    private val tts: TtsManager,
    private val onDeviceLlm: de.volab.app.domain.offline.OnDeviceLlm,
) : ViewModel() {
    val languageId = savedStateHandle.toRoute<LanguageRoute>().languageId

    val language: StateFlow<LanguageEntity?> =
        repo.observeLanguage(languageId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val batches: StateFlow<List<BatchWithCount>?> =
        repo.observeBatches(languageId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val selectedBatchId = MutableStateFlow<Long?>(null)

    val selectedBatch: StateFlow<BatchWithCount?> = combine(batches, selectedBatchId) { list, id ->
        list?.firstOrNull { it.id == id }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val vocab: StateFlow<List<VocabEntity>?> = selectedBatchId
        .flatMapLatest { id -> if (id == null) flowOf(null) else repo.observeVocab(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Addendum 01: import can be hidden per learner (Settings → Learners). */
    val importEnabled: StateFlow<Boolean> = language.filterNotNull()
        .flatMapLatest { lang -> repo.observeLearner(lang.learnerId) }
        .map { it?.importEnabled ?: false }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    /** Last choice Offline / Online-KI of this learner (Addendum 01 §3: remembered per learner). */
    val lastImportOnline: StateFlow<Boolean> = language.filterNotNull()
        .flatMapLatest { lang -> repo.observeLearner(lang.learnerId) }
        .map { it?.lastImportOnline ?: false }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun rememberImportChoice(online: Boolean) = viewModelScope.launch {
        language.value?.let { repo.rememberImportChoice(it.learnerId, online) }
    }

    /** The AI built into the device can be used now (built in, switched on, model downloaded): "KI-Vorschläge" offline. */
    val onDeviceReady: StateFlow<Boolean> = settings.settings
        .map { s ->
            de.volab.app.Features.ON_DEVICE_AI &&
                s.onDeviceAi &&
                runCatching { onDeviceLlm.status() }.getOrNull() == de.volab.app.domain.offline.OnDeviceAiStatus.READY
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    /** Whether AI photo import is possible for this learner, and in which mode. */
    val aiMode: StateFlow<AiImportMode> = language.filterNotNull()
        .flatMapLatest { lang -> repo.observeLearner(lang.learnerId) }
        .filterNotNull()
        .combine(settings.settings) { learner, s -> learner to s }
        .combine(aiKeys.state) { (learner, s), keys ->
            ImportPolicy.effective(learner.onlineImportAllowed, s.privacyMode, s.aiConsentGiven, keys.ready)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AiImportMode.Blocked(AiBlockReason.PRIVACY_LOCAL_ONLY))

    private val _ttsHint = MutableStateFlow<TtsAvailability?>(null)

    /** Set when a word could not be spoken; the UI shows a hint with a link to the TTS settings. */
    val ttsHint: StateFlow<TtsAvailability?> = _ttsHint

    fun selectBatch(id: Long?) {
        selectedBatchId.value = id
    }

    fun addBatch(name: String) = viewModelScope.launch { selectedBatchId.value = repo.addBatch(languageId, name) }

    fun renameBatch(id: Long, name: String) = viewModelScope.launch { repo.renameBatch(id, name) }

    fun moveBatch(id: Long, delta: Int) = viewModelScope.launch { repo.moveBatch(id, delta) }

    fun deleteBatch(id: Long) = viewModelScope.launch {
        if (selectedBatchId.value == id) selectedBatchId.value = null
        repo.deleteBatch(id)
    }

    fun saveVocab(existing: VocabEntity?, batchId: Long, source: String, target: String, alternatives: List<String>, notes: String) =
        viewModelScope.launch {
            if (existing == null) {
                repo.addVocab(batchId, source, target, alternatives, notes)
            } else {
                repo.updateVocab(existing.copy(sourceText = source, targetText = target, altTargets = alternatives, notes = notes))
            }
        }

    fun deleteVocab(id: Long) = viewModelScope.launch { repo.deleteVocab(id) }

    fun speak(text: String, localeTag: String) = viewModelScope.launch {
        val rate = settings.settings.first().ttsRate
        if (!tts.speak(text, localeTag, rate)) {
            _ttsHint.value = tts.availability(localeTag).takeIf { it != TtsAvailability.READY }
                ?: TtsAvailability.MISSING_DATA
        }
    }

    fun dismissTtsHint() {
        _ttsHint.value = null
    }

    fun openTtsSettings(context: android.content.Context) {
        _ttsHint.value = null
        tts.openSystemTtsSettings(context)
    }

    val learnerIdFlow = language.filterNotNull().map { it.learnerId }
}
