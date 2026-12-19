package de.volab.app.ui.parent

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.volab.app.R
import de.volab.app.data.settings.AiKeyStore
import de.volab.app.data.settings.AiProfile
import de.volab.app.data.settings.SettingsRepository
import de.volab.app.domain.ai.KeyTransfer
import de.volab.app.share.QrScanner
import de.volab.app.ui.common.NoticeCard
import de.volab.app.ui.common.NoticeKind
import de.volab.app.ui.common.VoTopBar
import de.volab.app.ui.share.qrBitmap
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Blocks screenshots, screen recording and the preview in "recent apps" while this screen is shown. */
@Composable
fun SecureScreen() {
    val activity = LocalContext.current.findActivity() ?: return
    DisposableEffect(activity) {
        activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun AiProfile.serviceLabel(): String = stringResource(
    when (this) {
        AiProfile.OPENROUTER -> R.string.provider_preset_openrouter
        AiProfile.EUROUTER -> R.string.provider_preset_eurouter
        AiProfile.OPENAI -> R.string.provider_preset_openai
        AiProfile.CUSTOM -> R.string.provider_preset_custom
        AiProfile.APP -> R.string.provider_preset_app
    },
)

/**
 * Parent's phone: paste a key, show it as one QR code for [KeyTransfer.SHOW_SECONDS]. The key is kept only in
 * memory (`remember`, not `rememberSaveable`, so it never lands in the saved state) and is dropped when time runs
 * out, when the code was scanned ("Fertig"), when the app goes to the background and when the screen closes.
 * This screen never reads a saved key, so "the saved key is never exported" still holds.
 */
@Composable
fun KeyGiveScreen(onBack: () -> Unit) {
    SecureScreen()
    var profile by remember { mutableStateOf(KeyTransfer.profiles.first()) }
    var key by remember { mutableStateOf("") }
    var code by remember { mutableStateOf<String?>(null) }
    var left by remember { mutableIntStateOf(0) }

    fun clear() {
        key = ""
        code = null
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { clear() }
    LaunchedEffect(code) {
        if (code == null) return@LaunchedEffect
        for (s in KeyTransfer.SHOW_SECONDS downTo 1) {
            left = s
            delay(1_000)
        }
        clear()
    }

    Scaffold(topBar = { VoTopBar(stringResource(R.string.key_give_title), onBack = onBack) }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val shown = code
            if (shown == null) {
                Text(stringResource(R.string.key_give_intro), style = MaterialTheme.typography.bodyLarge)
                NoticeCard(
                    title = stringResource(R.string.key_give_notice_title),
                    short = stringResource(R.string.key_give_notice_short),
                    details = stringResource(R.string.key_give_notice_more),
                    kind = NoticeKind.INFO,
                )
                LimitTip()
                Text(stringResource(R.string.key_give_service), style = MaterialTheme.typography.titleMedium)
                Column(Modifier.selectableGroup()) {
                    KeyTransfer.profiles.forEach { p ->
                        Row(
                            Modifier.fillMaxWidth().selectable(selected = p == profile, role = Role.RadioButton) { profile = p }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = p == profile, onClick = null)
                            Spacer(Modifier.size(12.dp))
                            Text(p.serviceLabel(), style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
                OutlinedTextField(
                    value = key,
                    onValueChange = { key = it.trim() },
                    label = { Text(stringResource(R.string.key_label)) },
                    singleLine = true,
                    isError = key.isNotEmpty() && !KeyTransfer.isValidKey(key),
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                    modifier = Modifier.fillMaxWidth().testTag("key_give_field"),
                )
                Button(
                    onClick = { code = KeyTransfer.encode(profile, key) },
                    enabled = KeyTransfer.isValidKey(key),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.key_give_show)) }
            } else {
                Text(
                    stringResource(R.string.key_give_scan_now, profile.serviceLabel()),
                    style = MaterialTheme.typography.titleMedium,
                )
                val bitmap = remember(shown) { qrBitmap(shown) }
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Image(
                        bitmap = bitmap,
                        contentDescription = stringResource(R.string.key_give_qr_desc),
                        filterQuality = FilterQuality.None,
                        modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth().background(Color.White).testTag("key_qr"),
                    )
                }
                Text(stringResource(R.string.key_give_compare, KeyTransfer.mask(key)), style = MaterialTheme.typography.bodyMedium)
                LinearProgressIndicator(progress = { left / KeyTransfer.SHOW_SECONDS.toFloat() }, modifier = Modifier.fillMaxWidth())
                Text(stringResource(R.string.key_give_seconds, left), style = MaterialTheme.typography.bodySmall)
                Button(onClick = {
                    clear()
                    onBack()
                }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.key_give_done)) }
                TextButton(onClick = ::clear) { Text(stringResource(R.string.action_cancel)) }
            }
        }
    }
}

/** Tip shown wherever a key is set up: one key per device, with a spending limit. */
@Composable
fun LimitTip() {
    NoticeCard(
        title = stringResource(R.string.key_limit_title),
        short = stringResource(R.string.key_limit_short),
        kind = NoticeKind.INFO,
    )
}

sealed interface KeyScanState {
    data object Scanning : KeyScanState

    /** A word code (or anything else) was scanned. */
    data object NotAKey : KeyScanState

    data class Found(val profile: AiProfile, val masked: String) : KeyScanState

    data class Saved(val profile: AiProfile) : KeyScanState
}

/** Child's device: scan the code, show which service and the key's start and end, then save it there. */
@HiltViewModel
class KeyReceiveViewModel @Inject constructor(
    val scanner: QrScanner,
    private val keys: AiKeyStore,
    private val settings: SettingsRepository,
) : ViewModel() {
    private val _state = MutableStateFlow<KeyScanState>(KeyScanState.Scanning)
    val state: StateFlow<KeyScanState> = _state

    /** Only in memory, only until saved or discarded. */
    private var pending: KeyTransfer.Parsed? = null

    fun onCode(text: String) {
        if (_state.value !is KeyScanState.Scanning && _state.value !is KeyScanState.NotAKey) return
        val parsed = KeyTransfer.parse(text)
        if (parsed == null) {
            _state.value = KeyScanState.NotAKey
            return
        }
        pending = parsed
        _state.value = KeyScanState.Found(parsed.profile, KeyTransfer.mask(parsed.key))
    }

    /** Saves the key for its service and makes that service the active one. */
    fun save() = viewModelScope.launch {
        val p = pending ?: return@launch
        keys.setKey(p.profile, p.key)
        settings.setAiProfile(p.profile)
        pending = null
        _state.value = KeyScanState.Saved(p.profile)
    }

    fun discard() {
        pending = null
        _state.value = KeyScanState.Scanning
    }

    override fun onCleared() {
        pending = null
    }
}

@Composable
fun KeyReceiveScreen(onBack: () -> Unit, vm: KeyReceiveViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    Scaffold(topBar = { VoTopBar(stringResource(R.string.key_receive_title), onBack = onBack) }) { padding ->
        when (val s = state) {
            KeyScanState.Scanning, KeyScanState.NotAKey -> Box(Modifier.fillMaxSize().padding(padding)) {
                vm.scanner.Scanner(onCode = vm::onCode, modifier = Modifier.fillMaxSize())
                Card(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(16.dp)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.key_receive_point))
                        if (s == KeyScanState.NotAKey) {
                            Text(stringResource(R.string.key_receive_not_key), color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
            is KeyScanState.Found -> Column(
                Modifier.fillMaxSize().padding(padding).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(stringResource(R.string.key_receive_found, s.profile.serviceLabel()), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.key_receive_compare, s.masked), style = MaterialTheme.typography.bodyLarge)
                Text(stringResource(R.string.key_receive_replaces), style = MaterialTheme.typography.bodyMedium)
                Button(onClick = vm::save, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.key_save)) }
                OutlinedButton(onClick = vm::discard, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.share_scan_again))
                }
            }
            is KeyScanState.Saved -> Column(
                Modifier.fillMaxSize().padding(padding).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            ) {
                Icon(
                    Icons.Filled.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(64.dp),
                )
                Text(stringResource(R.string.key_receive_saved, s.profile.serviceLabel()), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.key_receive_test_hint), style = MaterialTheme.typography.bodyMedium)
                Button(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.key_give_done)) }
            }
        }
    }
}
