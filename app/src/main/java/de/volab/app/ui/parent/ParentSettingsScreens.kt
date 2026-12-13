package de.volab.app.ui.parent

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.volab.app.R
import de.volab.app.data.settings.AppSettings
import de.volab.app.data.settings.PrivacyMode
import de.volab.app.data.settings.SettingsRepository
import de.volab.app.tts.TtsManager
import de.volab.app.ui.common.ConfirmDialog
import de.volab.app.ui.common.NoticeCard
import de.volab.app.ui.common.NoticeKind
import de.volab.app.ui.common.SectionTitle
import de.volab.app.ui.common.VoTopBar
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class ParentSettingsViewModel @Inject constructor(private val repo: SettingsRepository, private val tts: TtsManager) : ViewModel() {
    val settings: StateFlow<AppSettings?> = repo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun setMode(mode: PrivacyMode) = viewModelScope.launch { repo.setPrivacyMode(mode) }

    fun setCloudSpeech(allowed: Boolean) = viewModelScope.launch { repo.setCloudSpeechAllowed(allowed) }

    fun setTtsRate(rate: Float) = viewModelScope.launch { repo.setTtsRate(rate) }

    fun setAutoPlay(on: Boolean) = viewModelScope.launch { repo.setTtsAutoPlay(on) }

    fun setIgnoreArticles(on: Boolean) = viewModelScope.launch { repo.setIgnoreArticles(on) }

    fun setSessionSize(size: Int) = viewModelScope.launch { repo.setSessionSize(size) }

    fun previewTts(text: String, rate: Float) = viewModelScope.launch {
        tts.speak(text, java.util.Locale.getDefault().toLanguageTag(), rate)
    }
}

@Composable
fun ParentPrivacyScreen(onBack: () -> Unit, vm: ParentSettingsViewModel = hiltViewModel()) {
    val settings by vm.settings.collectAsStateWithLifecycle()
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
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(desc, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
