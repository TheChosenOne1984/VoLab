package de.volab.app.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.volab.app.R
import de.volab.app.data.secure.PinCheck
import de.volab.app.data.secure.PinManager
import javax.inject.Inject
import kotlinx.coroutines.launch

/** Source of the numbers for the grown-up check (random in the app, fixed in tests). */
fun interface HurdleNumbers {
    fun next(): Int
}

/**
 * Families policy: everything that leaves the app (browser, mail, other apps, the share sheet, system settings) goes
 * through a grown-up check first. With a PIN that is the PIN, unless Settings are unlocked right now. Without a PIN
 * (it is optional) a number written in words has to be typed in digits – easy for adults, a hurdle for young
 * children; the dialog says that a PIN protects better.
 */
@HiltViewModel
class ParentHurdleViewModel @Inject constructor(private val pins: PinManager, private val numbers: HurdleNumbers) : ViewModel() {
    val hasPin: Boolean get() = pins.hasPin.value

    /** Nothing to ask: a PIN is set and Settings are unlocked right now. */
    val isOpen: Boolean get() = pins.hasPin.value && pins.unlocked.value

    fun nextNumber(): Int = numbers.next().coerceIn(NumberWords.MIN, NumberWords.MAX)

    /** Checks the PIN for one action only: locked Settings stay locked afterwards, unlocked ones stay open. */
    fun verify(pin: String, onResult: (PinCheck) -> Unit) = viewModelScope.launch {
        val wasOpen = pins.unlocked.value
        val result = pins.verify(pin)
        if (!wasOpen) pins.lock()
        onResult(result)
    }
}

@Stable
class ParentHurdle internal constructor(private val start: (() -> Unit) -> Unit) {
    /** Runs [action] right away when nothing needs to be asked, otherwise after the check was passed. */
    fun guard(action: () -> Unit) = start(action)
}

/**
 * The check for one screen. [pinTextRes] says what the PIN is for (e.g. "opens your email app"); the number check
 * uses a general text. [always]: ask even when Settings are unlocked right now – for showing secrets (audit M4: the
 * pairing QR code holds the WebDAV password and the key, often the school login), so a parent area left open is not
 * enough to photograph them.
 */
@Composable
fun rememberParentHurdle(
    pinTextRes: Int = R.string.hurdle_pin_text,
    always: Boolean = false,
    numberTextRes: Int = R.string.hurdle_number_text,
    vm: ParentHurdleViewModel = hiltViewModel(),
): ParentHurdle {
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    val hurdle = remember(vm, always) { ParentHurdle { action -> if (vm.isOpen && !always) action() else pending = action } }
    pending?.let { action ->
        val passed = {
            pending = null
            action()
        }
        if (vm.hasPin) {
            ParentPinDialog(onVerify = vm::verify, onUnlocked = passed, onDismiss = { pending = null }, textRes = pinTextRes)
        } else {
            NumberCheckDialog(next = vm::nextNumber, onPassed = passed, onDismiss = { pending = null }, textRes = numberTextRes)
        }
    }
    return hurdle
}

@Composable
fun ParentPinDialog(
    onVerify: (String, (PinCheck) -> Unit) -> Unit,
    onUnlocked: () -> Unit,
    onDismiss: () -> Unit,
    textRes: Int = R.string.hurdle_pin_text,
) {
    var pin by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<PinCheck?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.handoff_pin_title)) },
        text = {
            // Scrolls: with large text or in landscape the keypad does not fit otherwise (audit M12).
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when (val m = message) {
                    is PinCheck.Wrong -> Text(
                        pluralStringResource(R.plurals.pin_wrong, m.attemptsBeforeLock, m.attemptsBeforeLock),
                        color = MaterialTheme.colorScheme.error,
                    )
                    is PinCheck.Locked -> {
                        val secs = ((m.untilMillis - System.currentTimeMillis()) / 1000).toInt().coerceAtLeast(1)
                        Text(pluralStringResource(R.plurals.pin_locked, secs, secs), color = MaterialTheme.colorScheme.error)
                    }
                    PinCheck.Unreadable -> Text(stringResource(R.string.pin_unreadable), color = MaterialTheme.colorScheme.error)
                    else -> Text(stringResource(textRes))
                }
                PinPad(
                    value = pin,
                    onValueChange = { pin = it },
                    onSubmit = {
                        onVerify(pin) { result ->
                            pin = ""
                            if (result == PinCheck.Ok) onUnlocked() else message = result
                        }
                    },
                )
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun NumberCheckDialog(next: () -> Int, onPassed: () -> Unit, onDismiss: () -> Unit, textRes: Int = R.string.hurdle_number_text) {
    var number by remember { mutableIntStateOf(next()) }
    var answer by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    // The language the app shows (resolved resources), not the first system locale: they can differ (audit L28).
    val language = java.util.Locale.forLanguageTag(stringResource(R.string.app_language_tag)).language
    val submit = {
        if (answer.filter { it.isDigit() }.toIntOrNull() == number) {
            onPassed()
        } else {
            wrong = true
            answer = ""
            number = next()
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.hurdle_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(textRes))
                Text(
                    NumberWords.of(number, language),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.testTag("hurdle_words"),
                )
                OutlinedTextField(
                    value = answer,
                    onValueChange = { v -> answer = v.filter { it.isDigit() }.take(3) },
                    label = { Text(stringResource(R.string.hurdle_number_label)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (answer.isNotEmpty()) submit() }),
                    modifier = Modifier.fillMaxWidth().testTag("hurdle_answer"),
                )
                if (wrong) {
                    Text(
                        stringResource(R.string.hurdle_number_wrong),
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                Text(
                    stringResource(R.string.hurdle_pin_tip),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = submit, enabled = answer.isNotEmpty(), modifier = Modifier.testTag("hurdle_ok")) {
                Text(stringResource(R.string.action_continue))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
