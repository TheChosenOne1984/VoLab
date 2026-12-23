package de.volab.app.ui.parent

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.volab.app.R
import de.volab.app.data.secure.PinManager
import de.volab.app.data.settings.SettingsRepository
import de.volab.app.ui.common.BigButton
import de.volab.app.ui.common.Biometrics
import de.volab.app.ui.common.ConfirmDialog
import de.volab.app.ui.common.NoticeCard
import de.volab.app.ui.common.NoticeKind
import de.volab.app.ui.common.VoTopBar
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class ParentSecurityViewModel @Inject constructor(private val pinManager: PinManager, private val settings: SettingsRepository) :
    ViewModel() {
    val biometricEnabled: StateFlow<Boolean> =
        settings.settings.map { it.biometricEnabled }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun setPin(pin: String, onDone: () -> Unit) = viewModelScope.launch {
        pinManager.setPin(pin)
        onDone()
    }

    val hasPin: StateFlow<Boolean> = pinManager.hasPin

    fun removePin() = viewModelScope.launch { pinManager.removePin() }

    fun setBiometric(on: Boolean) = viewModelScope.launch { settings.setBiometricEnabled(on) }

    fun lock() = pinManager.lock()
}

@Composable
fun ParentSecurityScreen(onBack: () -> Unit, onLocked: () -> Unit, vm: ParentSecurityViewModel = hiltViewModel()) {
    val bio by vm.biometricEnabled.collectAsStateWithLifecycle()
    val hasPin by vm.hasPin.collectAsStateWithLifecycle()
    var confirmRemove by rememberSaveable { mutableStateOf(false) }
    var changing by rememberSaveable { mutableStateOf(false) }
    var changed by rememberSaveable { mutableStateOf(false) }
    var confirmBio by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val bioTitle = stringResource(R.string.bio_title)
    val bioNegative = stringResource(R.string.action_cancel)
    val bioAvailable = Biometrics.isAvailable(context)

    if (changing) {
        PinSetupFlow(
            title = stringResource(if (hasPin) R.string.pin_change else R.string.pin_set),
            onBack = { changing = false },
            onPinChosen = { pin ->
                vm.setPin(pin) {
                    changing = false
                    changed = true
                }
            },
        )
        return
    }
    Scaffold(topBar = { VoTopBar(stringResource(R.string.parent_security), onBack = onBack) }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (!hasPin) {
                // Addendum 01: the PIN is optional. Explain what it is for, without pressure.
                NoticeCard(
                    title = stringResource(R.string.pin_none_title),
                    short = stringResource(R.string.pin_none_short),
                    kind = NoticeKind.INFO,
                )
                BigButton(stringResource(R.string.pin_set), onClick = { changing = true }, modifier = Modifier.fillMaxWidth())
                return@Column
            }
            OutlinedButton(onClick = { changing = true }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.pin_change)) }
            if (changed) Text(stringResource(R.string.pin_changed), color = MaterialTheme.colorScheme.primary)
            OutlinedButton(onClick = {
                confirmRemove = true
            }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.pin_remove)) }
            HorizontalDivider()
            if (bioAvailable) {
                SwitchRow(
                    title = stringResource(R.string.bio_title),
                    desc = stringResource(R.string.bio_desc),
                    checked = bio,
                    onChange = { on -> if (on) confirmBio = true else vm.setBiometric(false) },
                )
            } else {
                Text(stringResource(R.string.bio_unavailable), style = MaterialTheme.typography.bodyMedium)
            }
            HorizontalDivider()
            NoticeCard(
                title = stringResource(R.string.pin_forget_title),
                short = stringResource(R.string.pin_forget_short),
                kind = NoticeKind.WARNING,
            )
            OutlinedButton(
                onClick = {
                    vm.lock()
                    onLocked()
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.parent_lock_now)) }
        }
    }
    if (confirmRemove) {
        ConfirmDialog(
            title = stringResource(R.string.pin_remove_title),
            text = stringResource(R.string.pin_remove_text),
            confirmLabel = stringResource(R.string.pin_remove),
            destructive = true,
            onConfirm = {
                confirmRemove = false
                changed = false
                vm.removePin()
            },
            onDismiss = { confirmRemove = false },
        )
    }
    if (confirmBio) {
        ConfirmDialog(
            title = stringResource(R.string.bio_title),
            text = stringResource(R.string.bio_warning),
            confirmLabel = stringResource(R.string.bio_enable),
            onConfirm = {
                confirmBio = false
                Biometrics.enroll(context, bioTitle, bioNegative) {
                    vm.setBiometric(true)
                }
            },
            onDismiss = { confirmBio = false },
        )
    }
}

/** Two-step PIN entry (enter + repeat) with the "forgetting = data loss" warning. */
@Composable
fun PinSetupFlow(title: String, onBack: (() -> Unit)?, onPinChosen: (String) -> Unit) {
    // Not saveable: a PIN does not belong in the saved screen state (audit L6).
    var first by remember { mutableStateOf<String?>(null) }
    var pin by remember { mutableStateOf("") }
    var mismatch by rememberSaveable { mutableStateOf(false) }
    Scaffold(topBar = { VoTopBar(title, onBack = onBack) }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            NoticeCard(
                title = stringResource(R.string.pin_warning_title),
                short = stringResource(R.string.pin_warning_short),
                kind = NoticeKind.WARNING,
            )
            Text(
                stringResource(if (first == null) R.string.pin_choose else R.string.pin_repeat),
                style = MaterialTheme.typography.titleLarge,
            )
            if (mismatch) Text(stringResource(R.string.pin_mismatch), color = MaterialTheme.colorScheme.error)
            de.volab.app.ui.common.PinPad(
                value = pin,
                onValueChange = {
                    pin = it
                    mismatch = false
                },
                onSubmit = {
                    val f = first
                    if (f == null) {
                        first = pin
                        pin = ""
                    } else if (f == pin) {
                        onPinChosen(pin)
                    } else {
                        mismatch = true
                        first = null
                        pin = ""
                    }
                },
            )
            Text(
                stringResource(R.string.pin_rules, PinManager.MIN_LENGTH, PinManager.MAX_LENGTH),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
