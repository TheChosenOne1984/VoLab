package de.volab.app.ui.parent

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.volab.app.R
import de.volab.app.data.repo.LibraryRepository
import de.volab.app.data.settings.AppSettings
import de.volab.app.data.settings.PrivacyMode
import de.volab.app.data.settings.SettingsRepository
import de.volab.app.domain.LanguageSupport
import de.volab.app.speech.AnswerListener
import de.volab.app.speech.OnDeviceStatus
import de.volab.app.tts.TtsManager
import de.volab.app.ui.common.ConfirmDialog
import de.volab.app.ui.common.NoticeCard
import de.volab.app.ui.common.NoticeKind
import de.volab.app.ui.common.SectionTitle
import de.volab.app.ui.common.VoTopBar
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class ParentSettingsViewModel @Inject constructor(
    private val repo: SettingsRepository,
    private val tts: TtsManager,
    private val speech: AnswerListener,
    private val library: LibraryRepository,
) : ViewModel() {
    val settings: StateFlow<AppSettings?> = repo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _speechStatus = MutableStateFlow<List<Pair<String, OnDeviceStatus>>>(emptyList())

    /** On-device recognition status per language in use. */
    val speechStatus: StateFlow<List<Pair<String, OnDeviceStatus>>> = _speechStatus

    fun refreshSpeechStatus() = viewModelScope.launch {
        val tags = library.observeAllLocales().first().map { it.substringBefore('-').lowercase() }.distinct().sorted()
            .filter { LanguageSupport.canRecognize(it) } // no language pack exists for Latin
        _speechStatus.value = tags.map { it to speech.onDeviceStatus(it) }
    }

    /** Started by a parent: asks the system to download the on-device language pack. */
    fun downloadLanguagePack(tag: String) = viewModelScope.launch {
        speech.downloadLanguagePack(tag)
        delay(1_500)
        refreshSpeechStatus()
    }

    fun setMode(mode: PrivacyMode) = viewModelScope.launch { repo.setPrivacyMode(mode) }

    fun setCloudSpeech(allowed: Boolean) = viewModelScope.launch { repo.setCloudSpeechAllowed(allowed) }

    fun setTtsRate(rate: Float) = viewModelScope.launch { repo.setTtsRate(rate) }

    fun setAutoPlay(on: Boolean) = viewModelScope.launch { repo.setTtsAutoPlay(on) }

    fun setIgnoreArticles(on: Boolean) = viewModelScope.launch { repo.setIgnoreArticles(on) }

    fun setSessionSize(size: Int) = viewModelScope.launch { repo.setSessionSize(size) }

    fun previewTts(text: String, rate: Float) = viewModelScope.launch {
        tts.speak(text, de.volab.app.ui.common.AppLanguage.uiLocale.toLanguageTag(), rate)
    }
}

@Composable
fun ParentPrivacyScreen(
    onBack: () -> Unit,
    packTag: String? = null,
    backLocks: Boolean = false,
    vm: ParentSettingsViewModel = hiltViewModel(),
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val speechStatus by vm.speechStatus.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refreshSpeechStatus() }
    // From a session's hint the system back must lock again too, not only the arrow.
    BackHandler(enabled = backLocks, onBack = onBack)
    // Opened from the hint "language pack missing": a grown-up passed the gate, so start the download once.
    val wanted = packTag?.substringBefore('-')?.lowercase()
    var started by rememberSaveable { mutableStateOf(false) }
    val speechSection = remember { BringIntoViewRequester() }
    LaunchedEffect(wanted, speechStatus) {
        val st = speechStatus.firstOrNull { it.first == wanted }?.second ?: return@LaunchedEffect
        if (!started) {
            started = true
            if (st == OnDeviceStatus.DOWNLOADABLE) vm.downloadLanguagePack(wanted!!)
            speechSection.bringIntoView()
        }
    }
    val s = settings ?: return
    var confirmCloud by rememberSaveable { mutableStateOf(false) }
    Scaffold(topBar = { VoTopBar(stringResource(R.string.parent_privacy), onBack = onBack) }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            NoticeCard(
                title = stringResource(R.string.privacy_overview_title),
                short = stringResource(R.string.privacy_overview_short),
                details = stringResource(R.string.privacy_overview_more),
                kind = NoticeKind.INFO,
            )
            if (s.aiConsentGiven) {
                ModeSection(s.privacyMode, vm::setMode)
            } else {
                Text(stringResource(R.string.privacy_ai_needs_consent), style = MaterialTheme.typography.bodyMedium)
            }
            HorizontalDivider()
            SectionTitle(stringResource(R.string.speech_title), Modifier.padding(0.dp))
            NoticeCard(
                title = stringResource(R.string.speech_cloud_title),
                short = stringResource(R.string.speech_cloud_short),
                details = stringResource(R.string.speech_cloud_more),
            )
            SwitchRow(
                title = stringResource(R.string.speech_cloud_switch),
                desc = stringResource(R.string.speech_cloud_switch_desc),
                checked = s.cloudSpeechAllowed,
                onChange = { on -> if (on) confirmCloud = true else vm.setCloudSpeech(false) },
            )
            OnDeviceSpeechSection(speechStatus, vm::downloadLanguagePack, Modifier.bringIntoViewRequester(speechSection))
            HorizontalDivider()
            NoticeCard(
                title = stringResource(R.string.mlkit_title),
                short = stringResource(R.string.mlkit_short),
                details = stringResource(R.string.mlkit_more),
            )
        }
    }
    if (confirmCloud) {
        ConfirmDialog(
            title = stringResource(R.string.speech_cloud_confirm_title),
            text = stringResource(R.string.speech_cloud_confirm_text),
            confirmLabel = stringResource(R.string.speech_cloud_confirm),
            onConfirm = {
                vm.setCloudSpeech(true)
                confirmCloud = false
            },
            onDismiss = { confirmCloud = false },
        )
    }
}

@Composable
private fun OnDeviceSpeechSection(
    status: List<Pair<String, OnDeviceStatus>>,
    onDownload: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (status.isEmpty()) return
    val uiLocale = LocalConfiguration.current.locales[0]
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.speech_local_title), style = MaterialTheme.typography.titleSmall)
        Text(stringResource(R.string.speech_local_desc), style = MaterialTheme.typography.bodySmall)
        status.forEach { (tag, st) ->
            val name = java.util.Locale.forLanguageTag(tag).getDisplayLanguage(uiLocale)
                .replaceFirstChar { it.uppercase() }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.bodyLarge)
                    Text(stringResource(st.label()), style = MaterialTheme.typography.bodySmall)
                }
                if (st == OnDeviceStatus.DOWNLOADABLE) {
                    OutlinedButton(onClick = { onDownload(tag) }) { Text(stringResource(R.string.speech_local_download)) }
                }
            }
        }
    }
}

private fun OnDeviceStatus.label() = when (this) {
    OnDeviceStatus.INSTALLED -> R.string.speech_local_installed
    OnDeviceStatus.DOWNLOADING -> R.string.speech_local_downloading
    OnDeviceStatus.DOWNLOADABLE -> R.string.speech_local_downloadable
    OnDeviceStatus.UNSUPPORTED -> R.string.speech_local_unsupported
    OnDeviceStatus.NO_SERVICE -> R.string.speech_local_no_service
    OnDeviceStatus.UNKNOWN -> R.string.speech_local_unknown
}

@Composable
fun ParentLearningScreen(onBack: () -> Unit, vm: ParentSettingsViewModel = hiltViewModel()) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val s = settings ?: return
    var rate by rememberSaveable(s.ttsRate) { mutableFloatStateOf(s.ttsRate) }
    var size by rememberSaveable(s.sessionSize) { mutableFloatStateOf(s.sessionSize.toFloat()) }
    val sample = stringResource(R.string.tts_sample)
    Scaffold(topBar = { VoTopBar(stringResource(R.string.parent_learning), onBack = onBack) }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(R.string.tts_rate, (rate * 100).roundToInt()), style = MaterialTheme.typography.titleMedium)
            Slider(
                value = rate,
                onValueChange = { rate = it },
                valueRange = 0.5f..1.5f,
                steps = 9,
                onValueChangeFinished = {
                    vm.setTtsRate(rate)
                    vm.previewTts(sample, rate)
                },
            )
            SwitchRow(stringResource(R.string.tts_autoplay), stringResource(R.string.tts_autoplay_desc), s.ttsAutoPlay, vm::setAutoPlay)
            HorizontalDivider()
            SwitchRow(
                stringResource(R.string.learn_ignore_articles),
                stringResource(R.string.learn_ignore_articles_desc),
                s.ignoreArticles,
                vm::setIgnoreArticles,
            )
            HorizontalDivider()
            Text(stringResource(R.string.learn_session_size, size.roundToInt()), style = MaterialTheme.typography.titleMedium)
            Slider(
                value = size,
                onValueChange = { size = it },
                valueRange = 5f..50f,
                steps = 8,
                onValueChangeFinished = { vm.setSessionSize(size.roundToInt()) },
            )
            Text(
                stringResource(R.string.learn_session_size_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun SwitchRow(title: String, desc: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    // The whole row toggles: bigger touch target, and TalkBack reads title, description and state as one item.
    Row(
        Modifier.fillMaxWidth().toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(desc, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}
