package de.volab.app.ui.learn

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Celebration
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFloatingActionButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.volab.app.R
import de.volab.app.data.settings.AnswerType
import de.volab.app.domain.LanguageSupport
import de.volab.app.domain.match.MatchQuality
import de.volab.app.ui.common.BigButton
import de.volab.app.ui.common.Centered
import de.volab.app.ui.common.EmptyState
import de.volab.app.ui.common.KidTouchTarget
import de.volab.app.ui.common.VoTopBar
import de.volab.app.ui.nav.LearnSessionRoute
import de.volab.app.ui.progress.RewardBlock

@Composable
fun LearnSessionScreen(
    onClose: () -> Unit,
    onRepeat: (LearnSessionRoute) -> Unit,
    onGetLanguagePack: (String) -> Unit = {},
    vm: LearnSessionViewModel = hiltViewModel(),
) {
    CompositionLocalProvider(LocalGetLanguagePack provides onGetLanguagePack) { LearnSessionContent(onClose, onRepeat, vm) }
}

/** Opens the parent area (behind its gate) to download the missing language pack. */
private val LocalGetLanguagePack = staticCompositionLocalOf<(String) -> Unit> { {} }

@Composable
private fun LearnSessionContent(onClose: () -> Unit, onRepeat: (LearnSessionRoute) -> Unit, vm: LearnSessionViewModel) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val inSession = ui is SessionUi.Card
    Scaffold(
        topBar = {
            VoTopBar(
                title = stringResource(R.string.learn_session_title),
                onBack = if (inSession) null else onClose,
                actions = {
                    if (inSession) {
                        TextButton(onClick = { vm.finish() }, modifier = Modifier.heightIn(min = KidTouchTarget)) {
                            Text(stringResource(R.string.learn_end))
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            when (val s = ui) {
                SessionUi.Loading -> Centered { CircularProgressIndicator() }
                SessionUi.Empty -> EmptyState(Icons.Filled.Close, stringResource(R.string.learn_empty))
                SessionUi.NothingDue -> EmptyState(Icons.Filled.Celebration, stringResource(R.string.learn_nothing_due)) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        BigButton(stringResource(R.string.learn_practice_anyway), onClick = vm::practiceAnyway)
                        TextButton(onClick = onClose) { Text(stringResource(R.string.action_done)) }
                    }
                }
                is SessionUi.Card -> CardContent(s.card, vm)
                SessionUi.Playing -> Unit
                is SessionUi.Summary -> SummaryContent(
                    s,
                    onRepeat = { vm.repeatMistakesRoute()?.let(onRepeat) },
                    onDone = onClose,
                )
            }
        }
    }
}

@Composable
private fun CardContent(card: CardUi, vm: LearnSessionViewModel) {
    if (card.answerType == AnswerType.FLASHCARD) {
        SwipeFlashcardContent(
            card,
            onReveal = vm::reveal,
            onGrade = { vm.gradeFlashcard(it) },
            onSpeakPrompt = vm::speakPrompt.takeIf { LanguageSupport.canSpeak(vm.promptLocale(card.item)) },
            onSpeakAnswer = vm::speakAnswer.takeIf { LanguageSupport.canSpeak(vm.answerLocale(card.item)) },
        )
        return
    }
    val progress = (card.index.toFloat() / card.total).coerceIn(0f, 1f)
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp))
        Text(
            stringResource(R.string.learn_progress, card.index + 1, card.total),
            style = MaterialTheme.typography.labelLarge,
        )
        Card(
            Modifier.fillMaxWidth().widthIn(max = 720.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        ) {
            Column(
                Modifier.fillMaxWidth().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    card.item.prompt,
                    style = MaterialTheme.typography.displaySmall,
                    textAlign = TextAlign.Center,
                    fontWeight = FontWeight.SemiBold,
                )
                if (LanguageSupport.canSpeak(vm.promptLocale(card.item))) {
                    IconButton(onClick = vm::speakPrompt, modifier = Modifier.size(KidTouchTarget)) {
                        Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = stringResource(R.string.learn_listen_prompt))
                    }
                }
                if (card.item.vocab.notes.isNotBlank() && card.phase != Phase.Asking) {
                    Text(card.item.vocab.notes, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        Column(Modifier.widthIn(max = 720.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            when (card.answerType) {
                AnswerType.FLASHCARD -> Unit // own layout above
                AnswerType.TYPED -> Typed(card, vm)
                AnswerType.MULTIPLE_CHOICE -> Choice(card, vm)
                AnswerType.SPEECH -> if (card.typedFallback) Typed(card, vm) else Speech(card, vm)
                AnswerType.LISTEN -> if (card.typedFallback) Typed(card, vm) else HandsFree(card, vm)
                AnswerType.SCRAMBLE -> ScrambleAnswer(card, vm)
                AnswerType.MATCH, AnswerType.BLITZ -> Unit // own screens
            }
        }
    }
}

@Composable
private fun AnswerReveal(card: CardUi, vm: LearnSessionViewModel) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(card.item.answer, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        if (LanguageSupport.canSpeak(vm.answerLocale(card.item))) {
            IconButton(onClick = vm::speakAnswer, modifier = Modifier.size(KidTouchTarget)) {
                Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = stringResource(R.string.learn_listen_answer))
            }
        }
    }
    val alts = card.item.acceptedAnswers.drop(1)
    if (alts.isNotEmpty()) Text(stringResource(R.string.vocab_also, alts.joinToString(", ")), style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun Typed(card: CardUi, vm: LearnSessionViewModel) {
    var text by rememberSaveable(card.index) { mutableStateOf("") }
    if (card.speech == SpeechUi.LocalUnavailable ||
        card.speech == SpeechUi.NoRecognizer ||
        card.speech is SpeechUi.LanguagePackMissing
    ) {
        SpeechMessage(card.speech)
    }
    if (card.phase == Phase.Asking) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text(stringResource(R.string.learn_type_answer)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { vm.submitTyped(text) }),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.size(12.dp))
        BigButton(stringResource(R.string.learn_check), onClick = {
            vm.submitTyped(text)
        }, enabled = text.isNotBlank(), modifier = Modifier.fillMaxWidth())
    } else {
        CheckedResult(card, vm)
    }
}

@Composable
private fun Choice(card: CardUi, vm: LearnSessionViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        card.options.forEach { option ->
            val isAnswer = card.item.acceptedAnswers.any { it.equals(option, ignoreCase = true) }
            val checked = card.phase is Phase.Checked
            val container = when {
                checked && isAnswer -> MaterialTheme.colorScheme.primaryContainer
                checked && option == card.chosen -> MaterialTheme.colorScheme.errorContainer
                else -> MaterialTheme.colorScheme.surfaceContainerHigh
            }
            Button(
                onClick = { vm.choose(option) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = container,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    disabledContainerColor = container,
                    disabledContentColor = MaterialTheme.colorScheme.onSurface,
                ),
                enabled = !checked,
            ) {
                if (checked && isAnswer) Icon(Icons.Filled.Check, contentDescription = stringResource(R.string.learn_correct_answer))
                if (checked &&
                    !isAnswer &&
                    option == card.chosen
                ) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.learn_your_answer))
                }
                Spacer(Modifier.size(8.dp))
                Text(option, style = MaterialTheme.typography.titleLarge)
            }
        }
        if (card.phase is Phase.Checked) {
            ResultLine(card.phase)
            BigButton(stringResource(R.string.action_continue), onClick = { vm.next() }, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun Speech(card: CardUi, vm: LearnSessionViewModel) {
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.permissionGranted() else vm.permissionDenied()
    }
    if (card.speech == SpeechUi.NeedsPermission) {
        androidx.compose.runtime.LaunchedEffect(card.index) { permission.launch(Manifest.permission.RECORD_AUDIO) }
    }
    if (card.phase is Phase.Checked) {
        if (card.lastHeardCloud) CloudBadge()
        CheckedResult(card, vm)
        return
    }
    val listening = card.speech is SpeechUi.Listening
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        LargeFloatingActionButton(onClick = { if (!listening) vm.listen() }) {
            if (listening) {
                CircularProgressIndicator()
            } else {
                Icon(
                    Icons.Filled.Mic,
                    contentDescription = stringResource(R.string.learn_speak),
                    modifier = Modifier.size(40.dp),
                )
            }
        }
        Text(
            stringResource(if (listening) R.string.learn_listening else R.string.learn_tap_to_speak),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        val sp = card.speech
        if (sp is SpeechUi.Listening && sp.cloud) CloudBadge()
        SpeechMessage(card.speech)
        OutlinedButton(onClick = vm::useTyping) {
            Icon(Icons.Filled.Keyboard, contentDescription = null)
            Spacer(Modifier.size(8.dp))
            Text(stringResource(R.string.learn_type_instead))
        }
    }
}

/** "Hören & sprechen": the app reads, listens and moves on by itself. */
@Composable
private fun HandsFree(card: CardUi, vm: LearnSessionViewModel) {
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.permissionGranted() else vm.permissionDenied()
    }
    if (card.speech == SpeechUi.NeedsPermission) {
        androidx.compose.runtime.LaunchedEffect(card.index) { permission.launch(Manifest.permission.RECORD_AUDIO) }
    }
    // Never keep talking/listening when the app is not visible.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { vm.pauseAuto() }

    val auto = card.auto
    // Nobody taps the screen in this mode, so keep it on while it runs. When paused, the normal timeout applies.
    KeepScreenOn(auto !is AutoStep.Paused)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        val phase = card.phase as? Phase.Checked
        when {
            phase != null -> {
                if (card.lastHeardCloud) CloudBadge()
                if (phase.given !=
                    null
                ) {
                    Text(stringResource(R.string.learn_you_said, phase.given), style = MaterialTheme.typography.bodyLarge)
                }
                ResultLine(phase)
                if (!phase.countsAsCorrect || phase.overridden) AnswerReveal(card, vm)
                if (!phase.countsAsCorrect) {
                    OutlinedButton(onClick = vm::overrideCorrect) { Text(stringResource(R.string.learn_count_correct)) }
                }
            }
            auto == AutoStep.Speaking -> AutoStatus(Icons.AutoMirrored.Filled.VolumeUp, stringResource(R.string.learn_auto_speaking))
            auto is AutoStep.Listening -> {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(96.dp)) {
                    CircularProgressIndicator(Modifier.fillMaxSize())
                    Icon(
                        Icons.Filled.Mic,
                        contentDescription = null,
                        modifier = Modifier.size(48.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                Text(
                    stringResource(R.string.learn_listening),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                if (auto.cloud) CloudBadge()
            }
            auto is AutoStep.Paused -> {
                AutoStatus(
                    Icons.Filled.Pause,
                    stringResource(if (auto.nothingHeard) R.string.learn_auto_nothing else R.string.learn_auto_paused),
                )
                SpeechMessage(card.speech)
            }
        }
        if (auto is AutoStep.Paused) {
            BigButton(
                stringResource(R.string.learn_auto_resume),
                onClick = vm::resumeAuto,
                icon = Icons.Filled.PlayArrow,
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            OutlinedButton(onClick = vm::pauseAuto, modifier = Modifier.heightIn(min = KidTouchTarget)) {
                Icon(Icons.Filled.Pause, contentDescription = null)
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.learn_auto_pause))
            }
        }
        if (phase == null) {
            TextButton(onClick = vm::useTyping) {
                Icon(Icons.Filled.Keyboard, contentDescription = null)
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.learn_type_instead))
            }
        }
    }
}

@Composable
private fun AutoStatus(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    Icon(icon, contentDescription = null, modifier = Modifier.size(72.dp), tint = MaterialTheme.colorScheme.primary)
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        textAlign = TextAlign.Center,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
private fun CloudBadge() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.Cloud, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.size(4.dp))
        Text(stringResource(R.string.learn_cloud_speech), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun SpeechMessage(speech: SpeechUi) {
    val res = when (speech) {
        SpeechUi.NothingHeard -> R.string.speech_nothing_heard
        SpeechUi.LocalUnavailable -> R.string.speech_local_unavailable
        is SpeechUi.LanguagePackMissing -> R.string.speech_pack_missing
        SpeechUi.NoRecognizer -> R.string.speech_no_recognizer
        is SpeechUi.Failed -> R.string.speech_failed
        else -> null
    } ?: return
    Text(
        stringResource(res),
        style = MaterialTheme.typography.bodyMedium,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
    )
    if (speech is SpeechUi.LanguagePackMissing) {
        val getPack = LocalGetLanguagePack.current
        OutlinedButton(
            onClick = { getPack(speech.tag) },
            modifier = Modifier.heightIn(min = KidTouchTarget).testTag("speech_get_pack"),
        ) {
            Icon(Icons.Filled.Lock, contentDescription = null)
            Spacer(Modifier.size(8.dp))
            Text(stringResource(R.string.speech_pack_get))
        }
    }
    if (speech is SpeechUi.Failed) {
        Text(
            stringResource(R.string.speech_failed_code, speech.code, speechErrorName(speech.code)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** Technical name of a SpeechRecognizer error, shown small so parents can look it up. */
internal fun speechErrorName(code: Int): String = when (code) {
    1 -> "NETWORK_TIMEOUT"
    2 -> "NETWORK"
    3 -> "AUDIO"
    4 -> "SERVER"
    5 -> "CLIENT"
    6 -> "SPEECH_TIMEOUT"
    7 -> "NO_MATCH"
    8 -> "RECOGNIZER_BUSY"
    9 -> "INSUFFICIENT_PERMISSIONS"
    10 -> "TOO_MANY_REQUESTS"
    11 -> "SERVER_DISCONNECTED"
    12 -> "LANGUAGE_NOT_SUPPORTED"
    13 -> "LANGUAGE_UNAVAILABLE"
    14 -> "CANNOT_CHECK_SUPPORT"
    15 -> "CANNOT_LISTEN_TO_DOWNLOAD_EVENTS"
    else -> "?"
}

@Composable
internal fun CheckedResult(card: CardUi, vm: LearnSessionViewModel) {
    val phase = card.phase as Phase.Checked
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (phase.given != null) Text(stringResource(R.string.learn_you_said, phase.given), style = MaterialTheme.typography.bodyLarge)
        ResultLine(phase)
        if (phase.quality != MatchQuality.EXACT || phase.overridden) AnswerReveal(card, vm)
        if (!phase.countsAsCorrect) {
            OutlinedButton(onClick = vm::overrideCorrect) { Text(stringResource(R.string.learn_count_correct)) }
        }
        if (card.answerType == AnswerType.SPEECH && !phase.countsAsCorrect && !card.typedFallback) {
            TextButton(onClick = vm::listen) {
                Icon(Icons.Filled.Replay, contentDescription = null)
                Spacer(Modifier.size(4.dp))
                Text(stringResource(R.string.action_retry))
            }
        }
        BigButton(stringResource(R.string.action_continue), onClick = { vm.next() }, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun ResultLine(phase: Phase.Checked) {
    val (res, color) = when {
        phase.overridden -> R.string.result_counted to MaterialTheme.colorScheme.primary
        phase.quality == MatchQuality.EXACT -> R.string.result_correct to MaterialTheme.colorScheme.primary
        phase.quality == MatchQuality.CLOSE -> R.string.result_close to MaterialTheme.colorScheme.secondary
        else -> R.string.result_wrong to MaterialTheme.colorScheme.error
    }
    Text(
        stringResource(res),
        style = MaterialTheme.typography.headlineSmall,
        color = color,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
internal fun SummaryContent(s: SessionUi.Summary, onRepeat: () -> Unit, onDone: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(stringResource(R.string.summary_title), style = MaterialTheme.typography.headlineMedium)
        if (s.reward != null) {
            RewardBlock(s.reward)
        } else {
            Icon(
                Icons.Filled.Celebration,
                contentDescription = null,
                modifier = Modifier.size(80.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
        Text(pluralStringResource(R.plurals.summary_correct, s.correct, s.correct), style = MaterialTheme.typography.titleLarge)
        if (s.wrong.isNotEmpty()) {
            Text(pluralStringResource(R.plurals.summary_wrong, s.wrong.size, s.wrong.size), style = MaterialTheme.typography.titleMedium)
            Card(Modifier.fillMaxWidth().widthIn(max = 600.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    s.wrong.forEach { Text("${it.prompt} – ${it.answer}", style = MaterialTheme.typography.bodyLarge) }
                }
            }
            BigButton(stringResource(R.string.summary_repeat), onClick = onRepeat, icon = Icons.Filled.Replay)
        }
        FilledTonalButton(onClick = onDone, modifier = Modifier.heightIn(min = KidTouchTarget)) {
            Text(stringResource(R.string.action_done))
        }
    }
}

/**
 * Keeps the display on while [enabled] and this composable is shown. Uses View.keepScreenOn: no permission needed.
 * Counted, so nested screens (the duel game inside the duel session) do not switch each other's hold off.
 */
@Composable
internal fun KeepScreenOn(enabled: Boolean) {
    val view = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.DisposableEffect(view, enabled) {
        if (enabled) ScreenOnHolds.acquire(view)
        onDispose { if (enabled) ScreenOnHolds.release(view) }
    }
}

/** Open holds per window view (main thread only). */
private object ScreenOnHolds {
    private val counts = java.util.WeakHashMap<android.view.View, Int>()

    fun acquire(view: android.view.View) {
        counts[view] = (counts[view] ?: 0) + 1
        view.keepScreenOn = true
    }

    fun release(view: android.view.View) {
        val left = (counts[view] ?: 1) - 1
        if (left > 0) {
            counts[view] = left
        } else {
            counts.remove(view)
            view.keepScreenOn = false
        }
    }
}

/**
 * Runs [action] when the app comes back to the foreground after it was in the background (screen off, other app).
 * Meanwhile the system may have frozen the app (Samsung freezes it about a minute after the screen goes off) and
 * discovery results are stale: searches restart with this.
 */
@Composable
internal fun OnReturnToForeground(action: () -> Unit) {
    var stopped by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_STOP) { stopped = true }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_START) {
        if (stopped) {
            stopped = false
            action()
        }
    }
}
