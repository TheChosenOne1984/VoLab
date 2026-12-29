package de.volab.app.ui.duel

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.volab.app.R
import de.volab.app.duel.net.DiscoveryError
import de.volab.app.duel.net.MonoClock
import de.volab.app.duel.protocol.Protocol
import de.volab.app.ui.common.NoticeCard
import de.volab.app.ui.common.NoticeKind
import de.volab.app.ui.common.VoTopBar
import kotlinx.coroutines.delay

/** Ticks once a second: true once [since] is at least [ms] ago. */
@Composable
fun elapsedAtLeast(clock: MonoClock, since: Long, ms: Long): Boolean {
    var now by remember { mutableLongStateOf(clock.now()) }
    LaunchedEffect(since) {
        while (true) {
            now = clock.now()
            delay(1_000)
        }
    }
    return now - since >= ms
}

/** School Wi-Fis often keep devices apart ("client isolation"): suggest a phone hotspot. */
@Composable
fun IsolationHint() {
    NoticeCard(
        title = stringResource(R.string.duel_isolation_title),
        short = stringResource(R.string.duel_isolation_short),
        details = stringResource(R.string.duel_isolation_details),
        kind = NoticeKind.INFO,
    )
}

@Composable
fun DuelJoinScreen(viewModel: DuelViewModel) {
    val browse by viewModel.browse.collectAsStateWithLifecycle()
    val showHint = elapsedAtLeast(viewModel.clock, browse.since, DuelViewModel.ISOLATION_HINT_MS) && browse.hosts.isEmpty()
    // A frozen app sees no new games, and games that ended meanwhile would stay in the list (Kai, Dez. 2026).
    de.volab.app.ui.learn.KeepScreenOn(true)
    de.volab.app.ui.learn.OnReturnToForeground { viewModel.startBrowsing() }
    Scaffold(topBar = { VoTopBar(title = stringResource(R.string.duel_join), onBack = { viewModel.back() }) }) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (browse.error) {
                DiscoveryError.PERMISSION -> item {
                    Text(stringResource(R.string.duel_permission_denied), color = MaterialTheme.colorScheme.error)
                }
                DiscoveryError.FAILED -> item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.duel_search_failed), color = MaterialTheme.colorScheme.error)
                        OutlinedButton(onClick = viewModel::startBrowsing) { Text(stringResource(R.string.action_retry)) }
                    }
                }
                null -> item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                        Text(
                            stringResource(R.string.duel_searching),
                            Modifier.padding(start = 12.dp),
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                }
            }
            items(browse.hosts, key = { it.key }) { host ->
                val compatible = host.proto == Protocol.VERSION
                Card(
                    Modifier.fillMaxWidth().clickable(enabled = compatible, role = Role.Button, onClick = { viewModel.join(host) }),
                ) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Devices, contentDescription = null, Modifier.size(40.dp))
                        Column(Modifier.padding(start = 16.dp)) {
                            Text(host.deviceName, style = MaterialTheme.typography.titleLarge)
                            Text(
                                stringResource(if (compatible) R.string.duel_join_tap else R.string.duel_join_other_version),
                                color = if (compatible) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
            if (showHint) item { IsolationHint() }
        }
    }
}
