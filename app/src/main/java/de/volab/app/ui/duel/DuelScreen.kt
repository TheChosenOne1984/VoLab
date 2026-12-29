package de.volab.app.ui.duel

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.volab.app.R
import de.volab.app.data.settings.DuelHistoryEntry
import de.volab.app.data.settings.DuelOutcome
import de.volab.app.domain.game.Sticker
import de.volab.app.ui.common.Avatar
import de.volab.app.ui.common.BigButton
import de.volab.app.ui.common.ConfirmDialog
import de.volab.app.ui.common.NoticeCard
import de.volab.app.ui.common.NoticeKind
import de.volab.app.ui.common.SectionTitle
import de.volab.app.ui.common.VoTopBar
import de.volab.app.ui.common.rememberParentHurdle
import de.volab.app.ui.parent.SwitchRow
import java.text.DateFormat
import java.util.Date

/** Android 17+: talking to other devices in the Wi-Fi needs the user's OK ("Geräte im lokalen Netzwerk"). */
const val LOCAL_NETWORK_PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"
private const val LOCAL_NETWORK_SDK = 37

fun localNetworkGranted(context: Context): Boolean = Build.VERSION.SDK_INT < LOCAL_NETWORK_SDK ||
    ContextCompat.checkSelfPermission(context, LOCAL_NETWORK_PERMISSION) == PackageManager.PERMISSION_GRANTED

fun openAppSettings(context: Context) = context.startActivity(
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
)

@Composable
fun DuelScreen(onClose: () -> Unit, viewModel: DuelViewModel = hiltViewModel()) {
    val screen by viewModel.screen.collectAsStateWithLifecycle()
    BackHandler(enabled = screen != DuelScreen.SESSION) { if (!viewModel.back()) onClose() }
    when (screen) {
        DuelScreen.LOBBY -> DuelLobby(viewModel, onClose)
        DuelScreen.SETUP -> DuelSetupScreen(viewModel)
        DuelScreen.JOIN -> DuelJoinScreen(viewModel)
        DuelScreen.SESSION -> DuelSessionScreen(viewModel)
    }
}

@Composable
private fun DuelLobby(viewModel: DuelViewModel, onClose: () -> Unit) {
    val context = LocalContext.current
    val hurdle = rememberParentHurdle()
    val learner by viewModel.learner.collectAsStateWithLifecycle()
    val languages by viewModel.languages.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val speak by viewModel.speak.collectAsStateWithLifecycle()
    var granted by remember { mutableStateOf(localNetworkGranted(context)) }
    var denied by rememberSaveable { mutableStateOf(false) }
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok
        denied = !ok
        if (ok) pending?.invoke()
        pending = null
    }

    fun withPermission(action: () -> Unit) {
        if (localNetworkGranted(context)) {
            action()
        } else {
            pending = action
            launcher.launch(LOCAL_NETWORK_PERMISSION)
        }
    }

    val hasWords = languages.any { it.vocabCount >= de.volab.app.duel.DuelContent.MIN_WORDS }
    Scaffold(topBar = { VoTopBar(title = stringResource(R.string.duel_title), onBack = onClose) }) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    learner?.let { Avatar(it.name, it.avatar, size = 56.dp, badge = Sticker.fromName(it.badge)) }
                    Spacer(Modifier.width(16.dp))
                    Text(stringResource(R.string.duel_lobby_intro), style = MaterialTheme.typography.titleMedium)
                }
            }
            item {
                NoticeCard(
                    title = stringResource(R.string.duel_privacy_title),
                    short = stringResource(R.string.duel_privacy_short, viewModel.deviceName),
                    details = stringResource(R.string.duel_privacy_details),
                    kind = NoticeKind.INFO,
                )
            }
            if (!granted) {
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(stringResource(R.string.duel_permission_title), style = MaterialTheme.typography.titleMedium)
                            Text(stringResource(if (denied) R.string.duel_permission_denied else R.string.duel_permission_text))
                            if (denied) {
                                OutlinedButton(onClick = {
                                    hurdle.guard { openAppSettings(context) }
                                }) { Text(stringResource(R.string.duel_permission_settings)) }
                            }
                        }
                    }
                }
            }
            item {
                BigButton(
                    text = stringResource(R.string.duel_create),
                    icon = Icons.Filled.Add,
                    enabled = hasWords,
                    onClick = { withPermission(viewModel::openSetup) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (!hasWords) {
                item { Text(stringResource(R.string.duel_create_no_words), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            item {
                BigButton(
                    text = stringResource(R.string.duel_join),
                    icon = Icons.Filled.Search,
                    onClick = { withPermission(viewModel::openJoin) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                SwitchRow(
                    title = stringResource(R.string.duel_speak),
                    desc = stringResource(R.string.duel_speak_desc),
                    checked = speak,
                    onChange = { viewModel.setSpeak(it) },
                )
            }
            if (history.isNotEmpty()) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SectionTitle(stringResource(R.string.duel_history), Modifier.weight(1f))
                        TextButton(onClick = { confirmClear = true }) { Text(stringResource(R.string.duel_history_clear)) }
                    }
                }
                items(history) { HistoryRow(it) }
            }
        }
    }
    if (confirmClear) {
        ConfirmDialog(
            title = stringResource(R.string.duel_history_clear),
            text = stringResource(R.string.duel_history_clear_text),
            confirmLabel = stringResource(R.string.action_delete),
            destructive = true,
            onConfirm = {
                viewModel.clearHistory()
                confirmClear = false
            },
            onDismiss = { confirmClear = false },
        )
    }
}

@Composable
private fun HistoryRow(entry: DuelHistoryEntry) {
    val date = remember(entry.at) { DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(entry.at)) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            Text(
                stringResource(R.string.duel_history_line, modeName(entry.mode), entry.opponent),
                style = MaterialTheme.typography.titleSmall,
            )
            val outcome = stringResource(
                when (entry.outcome) {
                    DuelOutcome.WON -> R.string.duel_outcome_won
                    DuelOutcome.LOST -> R.string.duel_outcome_lost
                    DuelOutcome.DRAW -> R.string.duel_outcome_draw
                    DuelOutcome.TEAM_WON -> R.string.duel_outcome_team_won
                    DuelOutcome.TEAM_LOST -> R.string.duel_outcome_team_lost
                },
            )
            Text(
                "$date · ${entry.myScore}:${entry.theirScore} · $outcome",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
