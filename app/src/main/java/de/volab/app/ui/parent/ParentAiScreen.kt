package de.volab.app.ui.parent

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.volab.app.R
import de.volab.app.data.secure.SecretStore
import de.volab.app.data.settings.AiService
import de.volab.app.data.settings.AppSettings
import de.volab.app.data.settings.PrivacyMode
import de.volab.app.data.settings.ProviderConfig
import de.volab.app.data.settings.SettingsRepository
import de.volab.app.domain.ai.BaseUrlPolicy
import de.volab.app.domain.ai.VocabExtractor
import de.volab.app.ui.common.ConfirmDialog
import de.volab.app.ui.common.ErrorDetails
import de.volab.app.ui.common.NoticeCard
import de.volab.app.ui.common.NoticeKind
import de.volab.app.ui.common.SectionTitle
import de.volab.app.ui.common.VoTopBar
import de.volab.app.ui.common.messageRes
import de.volab.app.ui.common.technicalDetail
import java.net.URI
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface TestState {
    data object Idle : TestState

    data object Running : TestState

    data object Ok : TestState

    data class Failed(val messageRes: Int, val detail: String? = null) : TestState
}

@HiltViewModel
class ParentAiViewModel @Inject constructor(
    private val settingsRepo: SettingsRepository,
    private val secrets: SecretStore,
    private val extractor: VocabExtractor,
) : ViewModel() {
    val settings: StateFlow<AppSettings?> = settingsRepo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val hasKey: StateFlow<Boolean> = secrets.hasApiKey

    private val _test = MutableStateFlow<TestState>(TestState.Idle)
    val test: StateFlow<TestState> = _test

    fun giveConsent() = viewModelScope.launch {
        settingsRepo.setAiConsent(true)
        // Sensible default after consent: text only (the most private cloud mode).
        if (settingsRepo.current().privacyMode == PrivacyMode.LOCAL_ONLY) settingsRepo.setPrivacyMode(PrivacyMode.TEXT_ONLY)
    }

    fun turnOff(deleteKey: Boolean) = viewModelScope.launch {
        settingsRepo.setAiConsent(false)
        settingsRepo.setPrivacyMode(PrivacyMode.LOCAL_ONLY)
        if (deleteKey) secrets.setApiKey(null)
    }

    fun setMode(mode: PrivacyMode) = viewModelScope.launch { settingsRepo.setPrivacyMode(mode) }

    fun saveProvider(config: ProviderConfig) = viewModelScope.launch {
        settingsRepo.setProvider(config)
        _test.value = TestState.Idle
    }

    fun saveKey(key: String) = viewModelScope.launch {
        secrets.setApiKey(key)
        _test.value = TestState.Idle
    }

    fun deleteKey() = viewModelScope.launch { secrets.setApiKey(null) }

    fun runTest() = viewModelScope.launch {
        _test.value = TestState.Running
        _test.value = extractor.testConnection().fold(
            onSuccess = { TestState.Ok },
            onFailure = { TestState.Failed(it.messageRes(), it.technicalDetail()) },
        )
    }
}

private enum class Preset(val url: String, val model: String) {
    OPENROUTER(ProviderConfig.DEFAULT_BASE_URL, ProviderConfig.DEFAULT_MODEL),
    EUROUTER(ProviderConfig.EUROUTER_BASE_URL, ProviderConfig.EUROUTER_MODEL),
    OPENAI("https://api.openai.com/v1", "gpt-5-mini"),
    CUSTOM("http://192.168.0.10:11434/v1", "llama3.2-vision"),
}

@Composable
fun ParentAiScreen(onBack: () -> Unit, vm: ParentAiViewModel = hiltViewModel()) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val hasKey by vm.hasKey.collectAsStateWithLifecycle()
    val test by vm.test.collectAsStateWithLifecycle()
    val s = settings ?: return
    var confirmOff by rememberSaveable { mutableStateOf(false) }

    Scaffold(topBar = { VoTopBar(stringResource(R.string.parent_ai), onBack = onBack) }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (!s.aiConsentGiven) {
                ConsentSection(onConsent = vm::giveConsent)
            } else {
                ModeSection(s.privacyMode, vm::setMode)
                HorizontalDivider()
                ProviderSection(s.provider, onSave = vm::saveProvider)
                HorizontalDivider()
                KeySection(s.provider, hasKey, onSave = vm::saveKey, onDelete = vm::deleteKey)
                HorizontalDivider()
                TestSection(test, enabled = hasKey || !s.provider.isRouter, onTest = vm::runTest)
                HorizontalDivider()
                OutlinedButton(onClick = { confirmOff = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.ai_turn_off))
                }
            }
        }
    }
    if (confirmOff) {
        ConfirmDialog(
            title = stringResource(R.string.ai_turn_off),
            text = stringResource(R.string.ai_turn_off_text),
            confirmLabel = stringResource(R.string.ai_turn_off_confirm),
            onConfirm = {
                vm.turnOff(deleteKey = true)
                confirmOff = false
            },
            onDismiss = { confirmOff = false },
        )
    }
}

@Composable
private fun ConsentSection(onConsent: () -> Unit) {
    Text(stringResource(R.string.ai_consent_title), style = MaterialTheme.typography.headlineSmall)
    NoticeCard(
        title = stringResource(R.string.ai_consent_card_title),
        short = stringResource(R.string.ai_consent_short),
        details = stringResource(R.string.ai_consent_details),
    )
    NoticeCard(
        title = stringResource(R.string.ai_local_first_title),
        short = stringResource(R.string.ai_local_first_short),
        kind = NoticeKind.INFO,
    )
    Button(onClick = onConsent, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.ai_consent_accept)) }
}

@Composable
fun ModeSection(mode: PrivacyMode, onMode: (PrivacyMode) -> Unit) {
    SectionTitle(stringResource(R.string.privacy_mode_title), Modifier.padding(horizontal = 0.dp))
    ModeOption(PrivacyMode.LOCAL_ONLY, mode, R.string.privacy_mode_local, R.string.privacy_mode_local_desc, onMode)
    ModeOption(PrivacyMode.TEXT_ONLY, mode, R.string.privacy_mode_text, R.string.privacy_mode_text_desc, onMode)
    ModeOption(PrivacyMode.IMAGES_ALLOWED, mode, R.string.privacy_mode_image, R.string.privacy_mode_image_desc, onMode)
    Text(
        stringResource(R.string.privacy_mode_learner_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun ModeOption(value: PrivacyMode, selected: PrivacyMode, title: Int, desc: Int, onMode: (PrivacyMode) -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected = value == selected, role = Role.RadioButton) {
            onMode(value)
        }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = value == selected, onClick = null)
        Spacer(Modifier.size(12.dp))
        Column {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(desc), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ProviderSection(config: ProviderConfig, onSave: (ProviderConfig) -> Unit) {
    var url by rememberSaveable(config.baseUrl) { mutableStateOf(config.baseUrl) }
    var model by rememberSaveable(config.model) { mutableStateOf(config.model) }
    var strict by rememberSaveable(config.strictProviderPrivacy) { mutableStateOf(config.strictProviderPrivacy) }
    val verdict = BaseUrlPolicy.check(url)
    val draft = ProviderConfig(url.trim().trimEnd('/'), model.trim(), strict)
    val host = runCatching { URI(url.trim()).host }.getOrNull() ?: url
    val uri = LocalUriHandler.current

    SectionTitle(stringResource(R.string.provider_title), Modifier.padding(0.dp))
    NoticeCard(
        title = stringResource(R.string.provider_where_title),
        short = when (draft.service) {
            AiService.OPENROUTER -> stringResource(R.string.provider_where_openrouter, model)
            AiService.EUROUTER -> stringResource(R.string.provider_where_eurouter, model)
            AiService.OTHER -> stringResource(R.string.provider_where_other, host)
        },
        details = stringResource(
            when (draft.service) {
                AiService.OPENROUTER -> R.string.provider_where_openrouter_more
                AiService.EUROUTER -> R.string.provider_where_eurouter_more
                AiService.OTHER -> R.string.provider_where_other_more
            },
        ),
    )
    val legal = when (draft.service) {
        AiService.OPENROUTER -> "https://openrouter.ai/terms" to "https://openrouter.ai/privacy"
        AiService.EUROUTER -> "https://www.eurouter.ai/terms" to "https://www.eurouter.ai/privacy"
        AiService.OTHER -> null
    }
    if (legal != null) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = { uri.openUri(legal.first) }) { Text(stringResource(R.string.provider_terms)) }
            TextButton(onClick = { uri.openUri(legal.second) }) { Text(stringResource(R.string.provider_privacy)) }
        }
    }
    val isOpenAi = url.contains("api.openai.com")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Preset.entries.forEach { p ->
            FilterChip(
                selected = when (p) {
                    Preset.OPENROUTER -> draft.service == AiService.OPENROUTER
                    Preset.EUROUTER -> draft.service == AiService.EUROUTER
                    Preset.OPENAI -> isOpenAi
                    Preset.CUSTOM -> draft.service == AiService.OTHER && !isOpenAi
                },
                onClick = {
                    url = p.url
                    model = p.model
                },
                label = {
                    Text(
                        stringResource(
                            when (p) {
                                Preset.OPENROUTER -> R.string.provider_preset_openrouter
                                Preset.EUROUTER -> R.string.provider_preset_eurouter
                                Preset.OPENAI -> R.string.provider_preset_openai
                                Preset.CUSTOM -> R.string.provider_preset_custom
                            },
                        ),
                    )
                },
            )
        }
    }
    OutlinedTextField(
        value = url,
        onValueChange = { url = it },
        label = { Text(stringResource(R.string.provider_url)) },
        singleLine = true,
        isError = !BaseUrlPolicy.isAllowed(url),
        supportingText = {
            when (verdict) {
                BaseUrlPolicy.Verdict.OK_LOCAL_HTTP -> Text(stringResource(R.string.provider_url_local_http))
                BaseUrlPolicy.Verdict.HTTP_NOT_LOCAL -> Text(stringResource(R.string.provider_url_need_https))
                BaseUrlPolicy.Verdict.INVALID -> Text(stringResource(R.string.provider_url_invalid))
                else -> Unit
            }
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = model,
        onValueChange = { model = it },
        label = { Text(stringResource(R.string.provider_model)) },
        supportingText = { Text(stringResource(R.string.provider_model_hint)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    if (draft.isRouter) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.provider_strict), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.provider_strict_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = strict, onCheckedChange = { strict = it })
        }
    }
    Button(
        onClick = { onSave(draft) },
        enabled = BaseUrlPolicy.isAllowed(url) && model.isNotBlank() && draft != config,
    ) { Text(stringResource(R.string.action_save)) }
}

@Composable
private fun KeySection(config: ProviderConfig, hasKey: Boolean, onSave: (String) -> Unit, onDelete: () -> Unit) {
    var key by rememberSaveable { mutableStateOf("") }
    var replacing by rememberSaveable { mutableStateOf(false) }
    SectionTitle(stringResource(R.string.key_title), Modifier.padding(0.dp))
    NoticeCard(
        title = stringResource(R.string.key_notice_title),
        short = stringResource(
            when (config.service) {
                AiService.OPENROUTER -> R.string.key_notice_openrouter
                AiService.EUROUTER -> R.string.key_notice_eurouter
                AiService.OTHER -> R.string.key_notice_other
            },
        ),
        details = stringResource(R.string.key_notice_more),
    )
    if (hasKey && !replacing) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.size(8.dp))
            Text(stringResource(R.string.key_saved), modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { replacing = true }) { Text(stringResource(R.string.key_replace)) }
            TextButton(onClick = onDelete) { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) }
        }
    } else {
        OutlinedTextField(
            value = key,
            onValueChange = { key = it.trim() },
            label = { Text(stringResource(R.string.key_label)) },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    onSave(key)
                    key = ""
                    replacing = false
                },
                enabled = key.length >= 8,
            ) { Text(stringResource(R.string.key_save)) }
            if (replacing) TextButton(onClick = { replacing = false }) { Text(stringResource(R.string.action_cancel)) }
        }
    }
}

@Composable
private fun TestSection(state: TestState, enabled: Boolean, onTest: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedButton(onClick = onTest, enabled = enabled && state != TestState.Running) { Text(stringResource(R.string.provider_test)) }
        when (state) {
            TestState.Running -> CircularProgressIndicator(Modifier.size(24.dp))
            else -> Unit
        }
    }
    val (text, ok) = when (state) {
        TestState.Ok -> stringResource(R.string.provider_test_ok) to true
        is TestState.Failed -> stringResource(state.messageRes) to false
        else -> null to true
    }
    if (text != null) {
        Row(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (ok) Icons.Filled.CheckCircle else Icons.Filled.Error,
                contentDescription = null,
                tint = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            )
            Spacer(Modifier.size(8.dp))
            Text(text, modifier = Modifier.widthIn(max = 600.dp))
        }
        if (state is TestState.Failed) ErrorDetails(state.detail)
    }
    Text(
        stringResource(R.string.provider_test_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
