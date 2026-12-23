package de.volab.app.ui.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.volab.app.R
import de.volab.app.data.repo.LibraryRepository
import de.volab.app.data.secure.PinManager
import de.volab.app.data.settings.SettingsRepository
import de.volab.app.ui.common.BigButton
import de.volab.app.ui.common.Biometrics
import de.volab.app.ui.common.NoticeCard
import de.volab.app.ui.common.NoticeKind
import de.volab.app.ui.common.VoTopBar
import de.volab.app.ui.parent.PinSetupFlow
import javax.inject.Inject
import kotlinx.coroutines.launch

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val pinManager: PinManager,
    private val settings: SettingsRepository,
    private val library: LibraryRepository,
) : ViewModel() {
    fun setPin(pin: String, onDone: () -> Unit) = viewModelScope.launch {
        pinManager.setPin(pin)
        onDone()
    }

    fun enableBiometric() = viewModelScope.launch { settings.setBiometricEnabled(true) }

    fun addLearner(name: String?) = viewModelScope.launch {
        if (!name.isNullOrBlank()) library.addLearner(name)
        // From here on the app is usable: if Android ends it during the optional PIN steps, the next start must not
        // run the setup again and add the learner a second time (audit L27).
        settings.setOnboardingDone()
    }

    fun finish(onDone: () -> Unit) = viewModelScope.launch {
        settings.setOnboardingDone()
        pinManager.lock()
        onDone()
    }
}

/** Addendum 01: no PIN prompt on first run. A short, skippable hint offers one after the first learner. */
private enum class Step { WELCOME, LEARNER, PIN_HINT, PIN, BIOMETRIC }

@Composable
fun OnboardingScreen(onFinished: () -> Unit, vm: OnboardingViewModel = hiltViewModel()) {
    var step by rememberSaveable { mutableStateOf(Step.WELCOME) }
    val context = LocalContext.current
    val bioTitle = stringResource(R.string.bio_title)
    val bioNegative = stringResource(R.string.action_cancel)
    when (step) {
        Step.WELCOME -> Welcome { step = Step.LEARNER }
        Step.LEARNER -> FirstLearner { name ->
            vm.addLearner(name)
            step = Step.PIN_HINT
        }
        Step.PIN_HINT -> PinHint(onSetPin = { step = Step.PIN }, onSkip = { vm.finish(onFinished) })
        Step.PIN -> PinSetupFlow(
            title = stringResource(R.string.onboarding_pin_title),
            onBack = { step = Step.PIN_HINT },
            onPinChosen = { pin ->
                vm.setPin(pin) { if (Biometrics.isAvailable(context)) step = Step.BIOMETRIC else vm.finish(onFinished) }
            },
        )
        Step.BIOMETRIC -> BiometricStep(
            onEnable = {
                Biometrics.enroll(context, bioTitle, bioNegative) {
                    vm.enableBiometric()
                    vm.finish(onFinished)
                }
            },
            onSkip = { vm.finish(onFinished) },
        )
    }
}

@Composable
private fun Welcome(onNext: () -> Unit) {
    Scaffold { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Spacer(Modifier.size(24.dp))
            // The welcome text below already says "VoLab", so the picture is decorative.
            androidx.compose.foundation.Image(
                androidx.compose.ui.res.painterResource(R.drawable.volab_logo_text),
                contentDescription = null,
                modifier = Modifier.height(220.dp),
            )
            Text(stringResource(R.string.onboarding_welcome), style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
            Text(stringResource(R.string.onboarding_intro), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            NoticeCard(
                title = stringResource(R.string.onboarding_privacy_title),
                short = stringResource(R.string.onboarding_privacy_short),
                details = stringResource(R.string.onboarding_privacy_more),
                kind = NoticeKind.INFO,
                modifier = Modifier.widthIn(max = 600.dp),
            )
            BigButton(stringResource(R.string.onboarding_start), onClick = onNext)
        }
    }
}

@Composable
private fun PinHint(onSetPin: () -> Unit, onSkip: () -> Unit) {
    Scaffold(topBar = { VoTopBar(stringResource(R.string.onboarding_pin_hint_title), onBack = null) }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(72.dp), tint = MaterialTheme.colorScheme.primary)
            Text(stringResource(R.string.onboarding_pin_hint), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            BigButton(stringResource(R.string.onboarding_pin_hint_skip), onClick = onSkip)
            TextButton(onClick = onSetPin) { Text(stringResource(R.string.pin_set)) }
        }
    }
}

@Composable
private fun BiometricStep(onEnable: () -> Unit, onSkip: () -> Unit) {
    Scaffold(topBar = { VoTopBar(stringResource(R.string.bio_title), onBack = null) }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Icon(
                Icons.Filled.Fingerprint,
                contentDescription = null,
                modifier = Modifier.size(80.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Text(stringResource(R.string.bio_offer), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            NoticeCard(
                title = stringResource(R.string.bio_warning_title),
                short = stringResource(R.string.bio_warning),
                kind = NoticeKind.WARNING,
            )
            BigButton(stringResource(R.string.bio_enable), onClick = onEnable, icon = Icons.Filled.Fingerprint)
            TextButton(onClick = onSkip) { Text(stringResource(R.string.action_skip)) }
        }
    }
}

@Composable
private fun FirstLearner(onDone: (String?) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    Scaffold(topBar = { VoTopBar(stringResource(R.string.onboarding_learner_title), onBack = null) }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Text(stringResource(R.string.onboarding_learner_text), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.label_name)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                modifier = Modifier.fillMaxWidth().widthIn(max = 480.dp),
            )
            Text(
                stringResource(R.string.onboarding_learner_privacy),
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
            )
            BigButton(stringResource(R.string.action_continue), onClick = { onDone(name) }, enabled = name.isNotBlank())
            TextButton(onClick = { onDone(null) }) { Text(stringResource(R.string.action_later)) }
        }
    }
}
