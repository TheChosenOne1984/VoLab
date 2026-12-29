package de.volab.app.ui.duel

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.volab.app.R
import de.volab.app.domain.game.Sticker
import de.volab.app.duel.DuelContent
import de.volab.app.duel.game.DuelModeKind
import de.volab.app.duel.game.DuelResult
import de.volab.app.duel.game.GUEST
import de.volab.app.duel.game.HOST
import de.volab.app.duel.session.DuelSession
import de.volab.app.duel.session.EndReason
import de.volab.app.duel.session.Peer
import de.volab.app.duel.session.SessionState
import de.volab.app.ui.common.Avatar
import de.volab.app.ui.common.BigButton
import de.volab.app.ui.common.ConfirmDialog
import de.volab.app.ui.common.VoTopBar
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun DuelSessionScreen(viewModel: DuelViewModel) {
    val session by viewModel.session.collectAsStateWithLifecycle()
    val s = session ?: return
    val state by s.state.collectAsStateWithLifecycle()
    val peer by s.peer.collectAsStateWithLifecycle()
    val reconnectUntil by s.reconnectUntil.collectAsStateWithLifecycle()
    val learner by viewModel.learner.collectAsStateWithLifecycle()
    val me = Peer(viewModel.deviceName, learner?.avatar ?: 0, Sticker.fromName(learner?.badge))
    var confirmLeave by remember { mutableStateOf(false) }
    val inGame = state is SessionState.Playing || state is SessionState.Preparing
    // Waiting for a player, for the host's answer, for a rematch: if the display goes dark, the system freezes the
    // app after a while (Samsung after about a minute) and the other device can no longer reach it (Kai, Dez. 2026).
    de.volab.app.ui.learn.KeepScreenOn(true)
    BackHandler { if (inGame) confirmLeave = true else viewModel.close() }

    Scaffold(
        topBar = {
            VoTopBar(
                title = (state as? SessionState.Playing)?.view?.mode?.let { modeName(it) } ?: stringResource(R.string.duel_title),
                onBack = { if (inGame) confirmLeave = true else viewModel.close() },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (val st = state) {
                SessionState.Waiting -> if (s.isHost) {
                    HostWaiting(
                        viewModel,
                    )
                } else {
                    Waiting(stringResource(R.string.duel_asking, peer?.deviceName.orEmpty()))
                }
                is SessionState.JoinRequest -> HostWaiting(viewModel)
                SessionState.Preparing -> Waiting(stringResource(R.string.duel_preparing))
                is SessionState.Playing -> DuelGame(
                    view = st.view,
                    me = me,
                    peer = peer,
                    clock = s.clock,
                    onAnswer = viewModel::answer,
                    onFlip = viewModel::flip,
                    onSpeak = viewModel::speakIfOn,
                )
                is SessionState.Over -> DuelResultView(viewModel, s, st.result, me, peer, st.peerGone)
                is SessionState.Ended -> Ended(st.reason, peer, viewModel::close)
            }
            reconnectUntil?.let { until -> ReconnectOverlay(s, until, peer, viewModel) }
        }
    }

    (state as? SessionState.JoinRequest)?.let { req ->
        AlertDialog(
            onDismissRequest = {},
            icon = { Avatar(req.peer.deviceName, req.peer.avatarId, size = 64.dp, badge = req.peer.badge) },
            title = { Text(stringResource(R.string.duel_request_title, req.peer.deviceName)) },
            text = { Text(stringResource(R.string.duel_request_text)) },
            confirmButton = { TextButton(onClick = { viewModel.accept() }) { Text(stringResource(R.string.duel_request_accept)) } },
            dismissButton = { TextButton(onClick = { viewModel.decline() }) { Text(stringResource(R.string.duel_request_decline)) } },
        )
    }
    if (confirmLeave) {
        ConfirmDialog(
            title = stringResource(R.string.duel_leave_title),
            text = stringResource(R.string.duel_leave_text),
            confirmLabel = stringResource(R.string.duel_leave),
            destructive = true,
            onConfirm = {
                confirmLeave = false
                viewModel.close()
            },
            onDismiss = { confirmLeave = false },
        )
    }
}

@Composable
private fun Waiting(text: String, content: @Composable () -> Unit = {}) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        CircularProgressIndicator()
        Text(text, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        content()
    }
}

@Composable
private fun HostWaiting(viewModel: DuelViewModel) {
    val since = remember { viewModel.clock.now() }
    val hint = elapsedAtLeast(viewModel.clock, since, DuelViewModel.ISOLATION_HINT_MS)
    Waiting(stringResource(R.string.duel_waiting_guest)) {
        Text(stringResource(R.string.duel_waiting_name, viewModel.deviceName), textAlign = TextAlign.Center)
        if (hint) IsolationHint()
        OutlinedButton(onClick = viewModel::close) { Text(stringResource(R.string.action_cancel)) }
    }
}

@Composable
private fun Ended(reason: EndReason, peer: Peer?, onClose: () -> Unit) {
    val name = peer?.deviceName.orEmpty()
    val text = when (reason) {
        EndReason.SELF_LEFT -> stringResource(R.string.duel_end_self)
        EndReason.PEER_LEFT -> stringResource(R.string.duel_end_peer_left, name)
        EndReason.LOST -> stringResource(R.string.duel_end_lost)
        EndReason.VERSION -> stringResource(R.string.duel_end_version)
        EndReason.DECLINED -> stringResource(R.string.duel_end_declined, name)
        EndReason.BUSY -> stringResource(R.string.duel_end_busy)
        EndReason.PROTOCOL -> stringResource(R.string.duel_end_protocol)
        EndReason.NETWORK -> stringResource(R.string.duel_end_network)
        EndReason.PERMISSION -> stringResource(R.string.duel_permission_denied)
        EndReason.NOT_LOCAL -> stringResource(R.string.duel_end_not_local)
    }
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
    ) {
        Text(text, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        if (reason == EndReason.NETWORK || reason == EndReason.LOST) IsolationHint()
        BigButton(stringResource(R.string.action_back), onClick = onClose)
    }
}

/** Connection lost: the game is paused; the guest tries again by itself for 30 seconds. */
@Composable
private fun ReconnectOverlay(session: DuelSession, until: Long, peer: Peer?, viewModel: DuelViewModel) {
    var left by remember { mutableLongStateOf(0L) }
    LaunchedEffect(until) {
        while (true) {
            left = ((until - session.clock.now()) / 1000).coerceAtLeast(0)
            delay(250)
        }
    }
    AlertDialog(
        onDismissRequest = {},
        title = { Text(stringResource(R.string.duel_reconnect_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator()
                Text(stringResource(R.string.duel_reconnect_text, peer?.deviceName.orEmpty(), left.toInt()))
            }
        },
        confirmButton = {
            if (!session.isHost) TextButton(onClick = { viewModel.retryNow() }) { Text(stringResource(R.string.duel_reconnect_retry)) }
        },
        dismissButton = { TextButton(onClick = { viewModel.close() }) { Text(stringResource(R.string.duel_reconnect_end)) } },
    )
}

@Composable
private fun DuelResultView(viewModel: DuelViewModel, session: DuelSession, result: DuelResult, me: Peer, peer: Peer?, peerGone: Boolean) {
    val mine = if (session.isHost) HOST else GUEST
    val game by session.game.collectAsStateWithLifecycle()
    val peerName = peer?.deviceName.orEmpty()
    val learner by viewModel.learner.collectAsStateWithLifecycle()
    val headline = when (DuelContent.outcome(result, mine)) {
        de.volab.app.data.settings.DuelOutcome.WON -> stringResource(R.string.duel_result_won)
        de.volab.app.data.settings.DuelOutcome.LOST -> stringResource(R.string.duel_result_lost, peerName)
        de.volab.app.data.settings.DuelOutcome.DRAW -> stringResource(R.string.duel_result_draw)
        de.volab.app.data.settings.DuelOutcome.TEAM_WON -> stringResource(R.string.duel_result_team_won)
        de.volab.app.data.settings.DuelOutcome.TEAM_LOST -> stringResource(R.string.duel_result_team_lost)
    }
    val missed = game?.let { DuelContent.missedWords(result, mine, it.vocab) }.orEmpty()
    var saving by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf<SaveResult?>(null) }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item { Text(headline, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center) }
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Avatar(me.deviceName, me.avatarId, size = 56.dp, badge = me.badge)
                Text(
                    "${result.players[mine].score} : ${result.players[1 - mine].score}",
                    style = MaterialTheme.typography.displaySmall,
                )
                peer?.let { Avatar(it.deviceName, it.avatarId, size = 56.dp, badge = it.badge) }
            }
        }
        item { StatsCard(result, mine, peerName) }
        if (missed.isNotEmpty()) {
            item { Text(stringResource(R.string.duel_result_missed), style = MaterialTheme.typography.titleMedium) }
            items(missed) { v -> Text("${v.source} → ${v.target}", style = MaterialTheme.typography.bodyLarge) }
        }
        saved?.let { r ->
            item {
                Text(
                    pluralStringResource(R.plurals.duel_saved, r.saved, r.saved) +
                        if (r.duplicates >
                            0
                        ) {
                            " " + pluralStringResource(R.plurals.duel_saved_duplicates, r.duplicates, r.duplicates)
                        } else {
                            ""
                        },
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                )
            }
        }
        if (peerGone) {
            item {
                Text(
                    stringResource(R.string.duel_end_peer_left, peerName),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("duel_peer_gone"),
                )
            }
        }
        if (session.isHost && !peerGone) {
            item { BigButton(stringResource(R.string.duel_rematch), onClick = viewModel::rematch, modifier = Modifier.fillMaxWidth()) }
            item {
                OutlinedButton(onClick = viewModel::newGame, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.duel_new_game))
                }
            }
        } else if (!session.isHost) {
            if (!peerGone) item { Text(stringResource(R.string.duel_result_guest_wait, peerName), textAlign = TextAlign.Center) }
            // Saving the game's words is an import: only where the parents allow imports for this child.
            if (saved == null && learner?.importEnabled == true) {
                item {
                    BigButton(stringResource(R.string.duel_save_words), onClick = { saving = true }, modifier = Modifier.fillMaxWidth())
                }
            }
        }
        item {
            OutlinedButton(onClick = viewModel::close, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.duel_leave)) }
        }
    }
    if (saving) {
        SaveWordsDialog(viewModel, peerName, onDone = {
            saving = false
            saved = it
        })
    }
}

@Composable
private fun StatsCard(result: DuelResult, mine: Int, peerName: String) {
    val coop = result.mode == DuelModeKind.COOP
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            StatRow("", stringResource(R.string.duel_you), peerName, bold = true)
            HorizontalDivider()
            StatRow(stringResource(R.string.duel_stat_correct), "${result.players[mine].correct}", "${result.players[1 - mine].correct}")
            if (result.mode != DuelModeKind.MEMORY) {
                StatRow(stringResource(R.string.duel_stat_wrong), "${result.players[mine].wrong}", "${result.players[1 - mine].wrong}")
                StatRow(
                    stringResource(R.string.duel_stat_speed),
                    seconds(result.players[mine].meanReactionMs),
                    seconds(
                        result.players[
                            1 -
                                mine,
                        ].meanReactionMs,
                    ),
                )
            }
            if (coop) {
                Text(
                    stringResource(R.string.duel_stat_team, result.players.sumOf { it.correct }),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
    }
}

private fun seconds(ms: Long): String = if (ms <=
    0
) {
    "–"
} else {
    String.format(de.volab.app.ui.common.AppLanguage.uiLocale, "%.1f s", ms / 1000.0)
}

@Composable
private fun StatRow(label: String, mine: String, theirs: String, bold: Boolean = false) {
    val weight = if (bold) FontWeight.Bold else FontWeight.Normal
    Row(Modifier.fillMaxWidth()) {
        Text(label, Modifier.weight(1.4f))
        Text(mine, Modifier.weight(1f), fontWeight = weight, textAlign = TextAlign.End, maxLines = 1)
        Text(theirs, Modifier.weight(1f), fontWeight = weight, textAlign = TextAlign.End, maxLines = 1)
    }
}

/** Guest: save the words of this game into one of the learner's lists (or a new one). Duplicates are skipped. */
@Composable
private fun SaveWordsDialog(viewModel: DuelViewModel, peerName: String, onDone: (SaveResult?) -> Unit) {
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var targets by remember { mutableStateOf<SaveTargets?>(null) }
    LaunchedEffect(Unit) { targets = viewModel.saveTargets() }
    val t = targets ?: return
    var languageId by remember { mutableStateOf(t.languages.firstOrNull()?.id) }
    var batchId by remember { mutableStateOf<Long?>(null) }
    val defaultName = stringResource(R.string.duel_save_batch_default, peerName)
    var batchName by remember { mutableStateOf(defaultName) }
    AlertDialog(
        onDismissRequest = { onDone(null) },
        title = { Text(stringResource(R.string.duel_save_words)) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                item { Text(stringResource(R.string.duel_save_language), style = MaterialTheme.typography.titleSmall) }
                items(t.languages, key = { it.id }) { lang ->
                    Choice(lang.displayName, languageId == lang.id) {
                        languageId = lang.id
                        batchId = null
                    }
                }
                item {
                    Choice(stringResource(R.string.duel_save_new_language, t.newLanguageName), languageId == null) {
                        languageId = null
                        batchId = null
                    }
                }
                item {
                    Text(
                        stringResource(R.string.duel_save_list),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                item { Choice(stringResource(R.string.duel_save_new_list), batchId == null) { batchId = null } }
                if (batchId == null) {
                    item {
                        OutlinedTextField(
                            value = batchName,
                            onValueChange = { batchName = it },
                            label = { Text(stringResource(R.string.label_name)) },
                            singleLine = true,
                        )
                    }
                }
                items(languageId?.let { t.batches[it] }.orEmpty(), key = { "b${it.id}" }) { b ->
                    Choice(b.name, batchId == b.id) { batchId = b.id }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    saving = true
                    scope.launch { onDone(viewModel.saveWords(languageId, batchId, batchName)) }
                },
                // Once: a double tap must not save the words twice (audit M8).
                enabled = !saving,
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = { TextButton(onClick = { onDone(null) }) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun Choice(text: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = onClick).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null, modifier = Modifier.size(40.dp))
        Text(text)
    }
}
