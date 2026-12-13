package de.volab.app.ui.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.School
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

    fun finish(learnerName: String?, onDone: () -> Unit) = viewModelScope.launch {
        if (!learnerName.isNullOrBlank()) library.addLearner(learnerName)
        pinManager.lock()
        onDone()
    }
}

private enum class Step { WELCOME, PIN, BIOMETRIC, LEARNER }

@Composable
fun OnboardingScreen(onFinished: () -> Unit, vm: OnboardingViewModel = hiltViewModel()) {
    var step by rememberSaveable { mutableStateOf(Step.WELCOME) }
    val context = LocalContext.current
    val bioTitle = stringResource(R.string.bio_title)
    val bioNegative = stringResource(R.string.action_cancel)
    when (step) {
        Step.WELCOME -> Welcome { step = Step.PIN }
        Step.PIN -> PinSetupFlow(
            title = stringResource(R.string.onboarding_pin_title),
            onBack = { step = Step.WELCOME },
            onPinChosen = { pin ->
                vm.setPin(pin) { step = if (Biometrics.isAvailable(context)) Step.BIOMETRIC else Step.LEARNER }
            },
        )
        Step.BIOMETRIC -> BiometricStep(
            onEnable = {
                Biometrics.prompt(context, bioTitle, bioNegative) {
                    vm.enableBiometric()
                    step = Step.LEARNER
                }
            },
            onSkip = { step = Step.LEARNER },
        )
        Step.LEARNER -> FirstLearner { name -> vm.finish(name, onFinished) }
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
            Icon(Icons.Filled.School, contentDescription = null, modifier = Modifier.size(96.dp), tint = MaterialTheme.colorScheme.primary)
            Text(stringResource(R.string.onboarding_welcome), style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
            Text(stringResource(R.string.onboarding_intro), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            NoticeCard(
                title = stringResource(R.string.onboarding_privacy_title),
                short = stringResource(R.string.onboarding_privacy_short),
                details = stringResource(R.string.onboarding_privacy_more),
                kind = NoticeKind.INFO,
                modifier = Modifier.widthIn(max = 600.dp),
            )
            Text(stringResource(R.string.onboarding_parent_hint), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            BigButton(stringResource(R.string.onboarding_start), onClick = onNext)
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
