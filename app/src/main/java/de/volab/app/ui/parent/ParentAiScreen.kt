package de.volab.app.ui.parent

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.KeyOff
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import de.volab.app.Features
import de.volab.app.R
import de.volab.app.data.settings.AiKeyStore
import de.volab.app.data.settings.AiProfile
import de.volab.app.data.settings.AiService
import de.volab.app.data.settings.PrivacyMode
import de.volab.app.data.settings.ProviderConfig
import de.volab.app.data.settings.SettingsRepository
import de.volab.app.domain.ai.AiApps
import de.volab.app.domain.ai.BaseUrlPolicy
import de.volab.app.domain.ai.KeyTransfer
import de.volab.app.domain.ai.VocabExtractor
import de.volab.app.domain.offline.OnDeviceAiStatus
import de.volab.app.domain.offline.OnDeviceLlm
import de.volab.app.ui.common.ConfirmDialog
import de.volab.app.ui.common.ErrorDetails
import de.volab.app.ui.common.NoticeCard
import de.volab.app.ui.common.NoticeKind
import de.volab.app.ui.common.SectionTitle
import de.volab.app.ui.common.VoTopBar
import de.volab.app.ui.common.messageRes
import de.volab.app.ui.common.rememberParentHurdle
import de.volab.app.ui.common.technicalDetail
import java.net.URI
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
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
    private val keys: AiKeyStore,
    private val extractor: VocabExtractor,
    private val onDevice: OnDeviceLlm,
) : ViewModel() {
    val state: StateFlow<AiKeyStore.State?> = keys.state.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Tier 2: null while checking (or switched off in this build). */
    private val _onDeviceStatus = MutableStateFlow<OnDeviceAiStatus?>(null)
    val onDeviceStatus: StateFlow<OnDeviceAiStatus?> = _onDeviceStatus

    /** Download progress 0..1, or null when unknown / not downloading. */
    private val _onDeviceProgress = MutableStateFlow<Float?>(null)
    val onDeviceProgress: StateFlow<Float?> = _onDeviceProgress

    val onDeviceEnabled: StateFlow<Boolean> = settingsRepo.settings.map { it.onDeviceAi }
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    init {
        if (Features.ON_DEVICE_AI) viewModelScope.launch { _onDeviceStatus.value = onDevice.status() }
    }

    fun setOnDeviceEnabled(enabled: Boolean) = viewModelScope.launch { settingsRepo.setOnDeviceAi(enabled) }

    /** Android (AICore) fetches the model; VoLab sends nothing itself. */
    fun downloadOnDeviceModel() = viewModelScope.launch {
        _onDeviceStatus.value = OnDeviceAiStatus.DOWNLOADING
        runCatching { onDevice.download().collect { _onDeviceProgress.value = it } }
        _onDeviceProgress.value = null
        _onDeviceStatus.value = onDevice.status()
    }

    private val _test = MutableStateFlow<TestState>(TestState.Idle)
    val test: StateFlow<TestState> = _test

    fun giveConsent() = viewModelScope.launch {
        settingsRepo.setAiConsent(true)
        // Sensible default after consent: text only (the most private cloud mode).
        if (settingsRepo.current().privacyMode == PrivacyMode.LOCAL_ONLY) settingsRepo.setPrivacyMode(PrivacyMode.TEXT_ONLY)
    }

    fun turnOff(deleteKeys: Boolean) = viewModelScope.launch {
        settingsRepo.setAiConsent(false)
        settingsRepo.setPrivacyMode(PrivacyMode.LOCAL_ONLY)
        if (deleteKeys) keys.deleteAll()
    }

    fun setMode(mode: PrivacyMode) = viewModelScope.launch { settingsRepo.setPrivacyMode(mode) }

    /** Takes effect at once: the photo import uses this service from now on. */
    fun select(profile: AiProfile) = viewModelScope.launch {
        settingsRepo.setAiProfile(profile)
        _test.value = TestState.Idle
    }

    fun saveConfig(profile: AiProfile, config: ProviderConfig) = viewModelScope.launch {
        settingsRepo.setProfileConfig(profile, config)
        _test.value = TestState.Idle
    }

    fun saveKey(profile: AiProfile, key: String) = viewModelScope.launch {
        keys.setKey(profile, key)
        _test.value = TestState.Idle
    }

    fun deleteKey(profile: AiProfile) = viewModelScope.launch {
        keys.setKey(profile, null)
        _test.value = TestState.Idle
    }

    fun runTest() = viewModelScope.launch {
        _test.value = TestState.Running
        _test.value = extractor.testConnection().fold(
            onSuccess = { TestState.Ok },
            onFailure = { TestState.Failed(it.messageRes(), it.technicalDetail()) },
        )
    }
}

@Composable
fun ParentAiScreen(
    onBack: () -> Unit,
    onGiveKey: () -> Unit = {},
    onReceiveKey: () -> Unit = {},
    vm: ParentAiViewModel = hiltViewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val test by vm.test.collectAsStateWithLifecycle()
    val onDeviceStatus by vm.onDeviceStatus.collectAsStateWithLifecycle()
    val onDeviceProgress by vm.onDeviceProgress.collectAsStateWithLifecycle()
    val onDeviceEnabled by vm.onDeviceEnabled.collectAsStateWithLifecycle()
    val st = state ?: return
    val s = st.settings
    var confirmOff by rememberSaveable { mutableStateOf(false) }

    Scaffold(topBar = { VoTopBar(stringResource(R.string.parent_ai), onBack = onBack) }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (Features.ON_DEVICE_AI) {
                OnDeviceAiCard(
                    status = onDeviceStatus,
                    progress = onDeviceProgress,
                    enabled = onDeviceEnabled,
                    onEnabled = vm::setOnDeviceEnabled,
                    onDownload = vm::downloadOnDeviceModel,
                )
                HorizontalDivider()
                Text(stringResource(R.string.ai_online_heading), style = MaterialTheme.typography.titleLarge)
            }
            if (!s.aiConsentGiven) {
                ConsentSection(onConsent = vm::giveConsent)
            } else {
                ModeSection(s.privacyMode, vm::setMode)
                HorizontalDivider()
                ServiceSection(st, onSelect = vm::select)
                // Fresh input state per service.
                androidx.compose.runtime.key(st.active) {
                    val profile = st.active
                    if (profile == AiProfile.APP) {
                        AppServiceCard()
                    } else {
                        ServiceCard(
                            profile = profile,
                            config = s.provider,
                            hasKey = profile in st.withKey,
                            test = test,
                            onSaveKey = { vm.saveKey(profile, it) },
                            onReceiveKey = onReceiveKey,
                            onDeleteKey = { vm.deleteKey(profile) },
                            onTest = vm::runTest,
                            onSaveConfig = { vm.saveConfig(profile, it) },
                        )
                    }
                }
                HorizontalDivider()
                OutlinedButton(onClick = { confirmOff = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.ai_turn_off))
                }
            }
            if (Features.ONLINE_AI) {
                HorizontalDivider()
                KeyTransferSection(onGive = onGiveKey)
            }
        }
    }
    if (confirmOff) {
        ConfirmDialog(
            title = stringResource(R.string.ai_turn_off),
            text = stringResource(R.string.ai_turn_off_text),
            confirmLabel = stringResource(R.string.ai_turn_off_confirm),
            onConfirm = {
                vm.turnOff(deleteKeys = true)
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
        // Without online AI in this build (`offline` flavor) only the hand-over to an AI app exists.
        short = stringResource(if (Features.ONLINE_AI) R.string.ai_consent_short else R.string.ai_consent_short_app),
        details = stringResource(if (Features.ONLINE_AI) R.string.ai_consent_details else R.string.ai_consent_details_app),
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
private fun AiProfile.label(): String = serviceLabel()

private fun AiProfile.descRes() = when (this) {
    AiProfile.OPENROUTER -> R.string.ai_service_desc_openrouter
    AiProfile.EUROUTER -> R.string.ai_service_desc_eurouter
    AiProfile.OPENAI -> R.string.ai_service_desc_openai
    AiProfile.CUSTOM -> R.string.ai_service_desc_custom
    AiProfile.APP -> R.string.ai_service_desc_app
}

/** Choose the service the photo import uses: one tap, saved at once. Shows which services already have a key. */
@Composable
private fun ServiceSection(state: AiKeyStore.State, onSelect: (AiProfile) -> Unit) {
    SectionTitle(stringResource(R.string.provider_title), Modifier.padding(0.dp))
    Text(
        stringResource(R.string.ai_service_hint),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Column(Modifier.selectableGroup()) {
        AiProfile.entries.filter { Features.ONLINE_AI || !it.usesApi }.forEach { p ->
            val selected = p == state.active
            Row(
                Modifier.fillMaxWidth()
                    .selectable(selected = selected, role = Role.RadioButton) { onSelect(p) }
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = selected, onClick = null)
                Spacer(Modifier.size(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(p.label(), style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(p.descRes()),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.size(8.dp))
                KeyStatus(hasKey = p in state.withKey, required = p.keyRequired, usesApi = p.usesApi)
            }
        }
    }
}

@Composable
private fun KeyStatus(hasKey: Boolean, required: Boolean, usesApi: Boolean) {
    val color = if (hasKey) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    val text = when {
        hasKey -> R.string.ai_service_key_ok
        required -> R.string.ai_service_key_missing
        !usesApi -> R.string.ai_service_key_none
        else -> R.string.ai_service_key_optional
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (hasKey) Icons.Filled.Key else Icons.Filled.KeyOff,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.size(4.dp))
        Text(stringResource(text), style = MaterialTheme.typography.labelMedium, color = color)
    }
}

/** "Own AI app": no key or test; explains the hand-over and shows which AI apps are installed. */
@Composable
private fun AppServiceCard() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val installed = remember { de.volab.app.ui.importflow.AiAppShare.installed(context, image = true) }
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                stringResource(R.string.ai_service_settings_title, AiProfile.APP.label()),
                style = MaterialTheme.typography.titleLarge,
            )
            NoticeCard(
                title = stringResource(R.string.provider_where_title),
                short = stringResource(R.string.provider_where_app),
                details = stringResource(R.string.handoff_more, AiApps.names),
            )
            Text(
                if (installed.isEmpty()) {
                    stringResource(R.string.ai_app_none_installed, AiApps.names)
                } else {
                    stringResource(R.string.ai_app_installed, installed.joinToString(", ") { it.label })
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (installed.isEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

/** Everything about the selected service: where data goes, its key, the test and its settings. */
@Composable
private fun ServiceCard(
    profile: AiProfile,
    config: ProviderConfig,
    hasKey: Boolean,
    test: TestState,
    onSaveKey: (String) -> Unit,
    onReceiveKey: () -> Unit,
    onDeleteKey: () -> Unit,
    onTest: () -> Unit,
    onSaveConfig: (ProviderConfig) -> Unit,
) {
    val uri = LocalUriHandler.current
    val hurdle = rememberParentHurdle()
    val host = runCatching { URI(config.baseUrl).host }.getOrNull() ?: config.baseUrl
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.ai_service_settings_title, profile.label()), style = MaterialTheme.typography.titleLarge)
            NoticeCard(
                title = stringResource(R.string.provider_where_title),
                short = when (config.service) {
                    AiService.OPENROUTER -> stringResource(R.string.provider_where_openrouter, config.model)
                    AiService.EUROUTER -> stringResource(R.string.provider_where_eurouter, config.model)
                    AiService.OTHER -> stringResource(R.string.provider_where_other, host)
                },
                details = stringResource(
                    when (config.service) {
                        AiService.OPENROUTER -> R.string.provider_where_openrouter_more
                        AiService.EUROUTER -> R.string.provider_where_eurouter_more
                        AiService.OTHER -> R.string.provider_where_other_more
                    },
                ),
            )
            val legal = when (config.service) {
                AiService.OPENROUTER -> "https://openrouter.ai/terms" to "https://openrouter.ai/privacy"
                AiService.EUROUTER -> "https://www.eurouter.ai/terms" to "https://www.eurouter.ai/privacy"
                AiService.OTHER -> null
            }
            if (legal != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { hurdle.guard { uri.openUri(legal.first) } }) { Text(stringResource(R.string.provider_terms)) }
                    TextButton(onClick = { hurdle.guard { uri.openUri(legal.second) } }) { Text(stringResource(R.string.provider_privacy)) }
                }
            }
            HorizontalDivider()
            KeySection(profile, config, hasKey, onSave = onSaveKey, onDelete = onDeleteKey, onReceive = onReceiveKey)
            HorizontalDivider()
            TestSection(test, enabled = hasKey || !profile.keyRequired, onTest = onTest)
            HorizontalDivider()
            AdvancedSection(profile, config, onSaveConfig)
        }
    }
}

@Composable
private fun KeySection(
    profile: AiProfile,
    config: ProviderConfig,
    hasKey: Boolean,
    onSave: (String) -> Unit,
    onDelete: () -> Unit,
    onReceive: () -> Unit,
) {
    var key by rememberSaveable { mutableStateOf("") }
    var replacing by rememberSaveable { mutableStateOf(false) }
    Text(stringResource(R.string.key_title_for, profile.label()), style = MaterialTheme.typography.titleMedium)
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
        if (!hasKey && profile.keyRequired) {
            Text(
                stringResource(R.string.ai_service_missing_key, profile.label()),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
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
        if (profile in KeyTransfer.profiles) {
            OutlinedButton(onClick = onReceive, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.QrCodeScanner, contentDescription = null)
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.key_receive_button))
            }
        }
    }
    if (profile in KeyTransfer.profiles) LimitTip()
}

/** Pass a key from phone to phone by QR code, so nobody types it on a child's device. */
@Composable
private fun KeyTransferSection(onGive: () -> Unit) {
    SectionTitle(stringResource(R.string.key_transfer_title), Modifier.padding(0.dp))
    Text(
        stringResource(R.string.key_transfer_text),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    OutlinedButton(onClick = onGive, modifier = Modifier.fillMaxWidth()) {
        Icon(Icons.Filled.QrCode, contentDescription = null)
        Spacer(Modifier.size(8.dp))
        Text(stringResource(R.string.key_give_button))
    }
}

/**
 * Model (and the address for an own server). Collapsed by default because the presets work as they are.
 * The privacy switch stays visible and is saved at once; model and address with their own button.
 */
@Composable
private fun AdvancedSection(profile: AiProfile, config: ProviderConfig, onSave: (ProviderConfig) -> Unit) {
    var open by rememberSaveable { mutableStateOf(profile.urlEditable) }
    var url by rememberSaveable(config.baseUrl) { mutableStateOf(config.baseUrl) }
    var model by rememberSaveable(config.model) { mutableStateOf(config.model) }
    val verdict = BaseUrlPolicy.check(url)
    val draft = config.copy(baseUrl = if (profile.urlEditable) url.trim().trimEnd('/') else config.baseUrl, model = model.trim())

    if (config.isRouter) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.provider_strict), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.provider_strict_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = config.strictProviderPrivacy, onCheckedChange = { onSave(config.copy(strictProviderPrivacy = it)) })
        }
    }
    TextButton(onClick = { open = !open }) {
        Icon(if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, contentDescription = null)
        Spacer(Modifier.size(8.dp))
        Text(stringResource(if (profile.urlEditable) R.string.ai_service_advanced_custom else R.string.ai_service_advanced))
    }
    if (!open) return
    if (profile.urlEditable) {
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
    }
    OutlinedTextField(
        value = model,
        onValueChange = { model = it },
        label = { Text(stringResource(R.string.provider_model)) },
        supportingText = { Text(stringResource(R.string.provider_model_hint)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    val changed = draft.baseUrl != config.baseUrl || draft.model != config.model
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Button(
            onClick = { onSave(draft) },
            enabled = changed && BaseUrlPolicy.isAllowed(draft.baseUrl) && draft.model.isNotBlank(),
        ) { Text(stringResource(R.string.ai_service_save_model)) }
        if (draft.model != profile.defaultModel || (profile.urlEditable && draft.baseUrl != profile.defaultUrl)) {
            TextButton(onClick = {
                model = profile.defaultModel
                if (profile.urlEditable) url = profile.defaultUrl
            }) { Text(stringResource(R.string.ai_service_reset)) }
        }
    }
    if (changed) {
        Text(
            stringResource(R.string.ai_service_unsaved),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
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

/**
 * Tier 2: the AI built into some phones (Gemini Nano). Local like the rest of the offline import, so no consent screen;
 * only an on/off switch and, if Android has not fetched the model yet, a download button.
 */
@Composable
private fun OnDeviceAiCard(
    status: OnDeviceAiStatus?,
    progress: Float?,
    enabled: Boolean,
    onEnabled: (Boolean) -> Unit,
    onDownload: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.ondevice_title), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.ondevice_text), style = MaterialTheme.typography.bodyMedium)
        when (status) {
            null -> LinearProgressIndicator(Modifier.fillMaxWidth())
            OnDeviceAiStatus.UNSUPPORTED -> Text(
                stringResource(R.string.ondevice_unsupported),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            else -> {
                SwitchRow(stringResource(R.string.ondevice_switch), stringResource(R.string.ondevice_switch_desc), enabled, onEnabled)
                when (status) {
                    OnDeviceAiStatus.READY -> Text(stringResource(R.string.ondevice_ready), style = MaterialTheme.typography.bodyMedium)
                    OnDeviceAiStatus.DOWNLOADING -> {
                        Text(stringResource(R.string.ondevice_downloading), style = MaterialTheme.typography.bodyMedium)
                        if (progress != null) {
                            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                        } else {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                        }
                    }
                    else -> {
                        Text(stringResource(R.string.ondevice_downloadable), style = MaterialTheme.typography.bodyMedium)
                        OutlinedButton(onClick = onDownload, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.ondevice_download))
                        }
                    }
                }
            }
        }
    }
}
