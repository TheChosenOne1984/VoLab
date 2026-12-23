package de.volab.app.ui.parent

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.volab.app.R
import de.volab.app.data.repo.DataWiper
import de.volab.app.data.secure.PinCheck
import de.volab.app.data.secure.PinManager
import de.volab.app.data.settings.SettingsRepository
import de.volab.app.ui.common.Biometrics
import de.volab.app.ui.common.ConfirmDialog
import de.volab.app.ui.common.PinPad
import de.volab.app.ui.common.VoTopBar
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** [biometricInvalidated]: the device's fingerprints changed, biometric unlock was turned off (audit M3). */
data class GateUi(
    val busy: Boolean = false,
    val attemptsLeft: Int? = null,
    val lockedUntil: Long? = null,
    val biometricInvalidated: Boolean = false,
    val unreadable: Boolean = false,
)

@HiltViewModel
class ParentGateViewModel @Inject constructor(
    private val pinManager: PinManager,
    private val settings: SettingsRepository,
    private val wiper: DataWiper,
) : ViewModel() {
    val unlocked: StateFlow<Boolean> = pinManager.unlocked
    val hasPin: StateFlow<Boolean> = pinManager.hasPin
    val biometricEnabled: StateFlow<Boolean> = settings.settings.map { it.biometricEnabled }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val _ui = MutableStateFlow(GateUi())
    val ui: StateFlow<GateUi> = _ui.asStateFlow()

    init {
        viewModelScope.launch { _ui.value = _ui.value.copy(lockedUntil = pinManager.lockedUntil()) }
    }

    fun verify(pin: String, onWrong: () -> Unit) = viewModelScope.launch {
        _ui.value = _ui.value.copy(busy = true)
        when (val r = pinManager.verify(pin)) {
            PinCheck.Ok -> _ui.value = GateUi()
            is PinCheck.Wrong -> {
                _ui.value = GateUi(attemptsLeft = r.attemptsBeforeLock)
                onWrong()
            }
            is PinCheck.Locked -> {
                _ui.value = GateUi(lockedUntil = r.untilMillis)
                onWrong()
            }
            PinCheck.Unreadable -> {
                _ui.value = GateUi(unreadable = true)
                onWrong()
            }
        }
    }

    fun lockExpired() {
        _ui.value = _ui.value.copy(lockedUntil = null)
    }

    fun biometricSuccess() = pinManager.unlockWithBiometric()

    /** A fingerprint was added (or removed) on the device: off until a parent turns it on again with the PIN. */
    fun biometricInvalidated() {
        _ui.value = _ui.value.copy(biometricInvalidated = true)
        viewModelScope.launch { settings.setBiometricEnabled(false) }
    }

    fun resetEverything(onDone: () -> Unit) = viewModelScope.launch {
        wiper.wipeEverything()
        onDone()
    }

    fun lock() = pinManager.lock()
}

/** Shows [content] when Settings are open (no PIN set, or unlocked); otherwise the PIN screen. */
@Composable
fun ParentGate(onBack: () -> Unit, onResetDone: () -> Unit, content: @Composable () -> Unit) {
    val vm: ParentGateViewModel = hiltViewModel()
    val unlocked by vm.unlocked.collectAsStateWithLifecycle()
    val hasPin by vm.hasPin.collectAsStateWithLifecycle()
    when {
        !hasPin -> content()
        unlocked -> IdleLock(onIdle = vm::lock, content = content)
        else -> PinGateScreen(vm, onBack, onResetDone)
    }
}

/**
 * Locks Settings again after [IDLE_LOCK_MS] without a touch (audit L5): a parent area left open on the table does
 * not stay open. Touches are only watched, never consumed. (In the background the app locks after a minute anyway.)
 */
@Composable
private fun IdleLock(onIdle: () -> Unit, content: @Composable () -> Unit) {
    var lastTouch by remember { mutableLongStateOf(android.os.SystemClock.elapsedRealtime()) }
    LaunchedEffect(lastTouch) {
        delay(IDLE_LOCK_MS)
        onIdle()
    }
    Box(
        Modifier.fillMaxSize().pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    awaitPointerEvent(PointerEventPass.Initial)
                    lastTouch = android.os.SystemClock.elapsedRealtime()
                }
            }
        },
    ) { content() }
}

internal const val IDLE_LOCK_MS = 5 * 60_000L

@Composable
private fun PinGateScreen(vm: ParentGateViewModel, onBack: () -> Unit, onResetDone: () -> Unit) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val biometric by vm.biometricEnabled.collectAsStateWithLifecycle()
    // Not saveable: a PIN does not belong in the saved screen state (audit L6).
    var pin by remember { mutableStateOf("") }
    var confirmReset by rememberSaveable { mutableIntStateOf(0) }
    val context = LocalContext.current
    val canUseBiometric = biometric && Biometrics.isAvailable(context)
    val bioTitle = stringResource(R.string.parent_area)
    val bioNegative = stringResource(R.string.pin_use_pin)

    LaunchedEffect(canUseBiometric) {
        if (canUseBiometric) Biometrics.prompt(context, bioTitle, bioNegative, vm::biometricInvalidated) { vm.biometricSuccess() }
    }

    var now by androidx.compose.runtime.remember { mutableLongStateOf(System.currentTimeMillis()) }
    val lockedUntil = ui.lockedUntil
    LaunchedEffect(lockedUntil) {
        while (lockedUntil != null && System.currentTimeMillis() < lockedUntil) {
            now = System.currentTimeMillis()
            delay(1_000)
        }
        if (lockedUntil != null) vm.lockExpired()
    }
    val locked = lockedUntil != null && now < lockedUntil

    Scaffold(topBar = { VoTopBar(stringResource(R.string.parent_area), onBack = onBack) }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(R.string.pin_enter), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            val status = when {
                locked -> ((lockedUntil!! - now) / 1000).coerceAtLeast(1).toInt().let { pluralStringResource(R.plurals.pin_locked, it, it) }
                ui.unreadable -> stringResource(R.string.pin_unreadable)
                ui.attemptsLeft != null -> pluralStringResource(R.plurals.pin_wrong, ui.attemptsLeft!!, ui.attemptsLeft!!)
                else -> null
            }
            if (status != null) {
                Text(
                    status,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            PinPad(
                value = pin,
                onValueChange = { pin = it },
                onSubmit = { vm.verify(pin) { pin = "" } },
                enabled = !ui.busy && !locked,
            )
            if (canUseBiometric) {
                OutlinedButton(
                    onClick = { Biometrics.prompt(context, bioTitle, bioNegative, vm::biometricInvalidated) { vm.biometricSuccess() } },
                ) {
                    androidx.compose.material3.Icon(Icons.Filled.Fingerprint, contentDescription = null)
                    Spacer(Modifier.size(8.dp))
                    Text(stringResource(R.string.pin_use_biometric))
                }
            }
            if (ui.biometricInvalidated) {
                Text(
                    stringResource(R.string.bio_invalidated),
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("bio_invalidated"),
                )
            }
            TextButton(onClick = { confirmReset = 1 }) { Text(stringResource(R.string.pin_forgot)) }
        }
    }

    if (confirmReset == 1) {
        ConfirmDialog(
            title = stringResource(R.string.pin_reset_title),
            text = stringResource(R.string.pin_reset_text),
            confirmLabel = stringResource(R.string.action_continue),
            destructive = true,
            onConfirm = { confirmReset = 2 },
            onDismiss = { confirmReset = 0 },
        )
    } else if (confirmReset == 2) {
        ConfirmDialog(
            title = stringResource(R.string.pin_reset_title2),
            text = stringResource(R.string.pin_reset_text2),
            confirmLabel = stringResource(R.string.pin_reset_confirm),
            destructive = true,
            onConfirm = {
                confirmReset = 0
                vm.resetEverything(onResetDone)
            },
            onDismiss = { confirmReset = 0 },
        )
    }
}
