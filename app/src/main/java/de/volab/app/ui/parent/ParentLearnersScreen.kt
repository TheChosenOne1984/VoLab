package de.volab.app.ui.parent

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.SyncProblem
import androidx.compose.material3.Card
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.volab.app.Features
import de.volab.app.R
import de.volab.app.data.db.LearnerEntity
import de.volab.app.data.db.VoLabDatabase
import de.volab.app.data.repo.LibraryRepository
import de.volab.app.data.settings.PrivacyMode
import de.volab.app.data.settings.SettingsRepository
import de.volab.app.domain.game.Sticker
import de.volab.app.domain.sync.SyncEngine
import de.volab.app.ui.common.Avatar
import de.volab.app.ui.common.ConfirmDialog
import de.volab.app.ui.common.EmptyState
import de.volab.app.ui.common.TextInputDialog
import de.volab.app.ui.common.VoTopBar
import de.volab.app.ui.nav.NO_ID
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class ParentLearnersViewModel @Inject constructor(
    private val repo: LibraryRepository,
    private val settings: SettingsRepository,
    private val sync: SyncEngine,
    db: VoLabDatabase,
) : ViewModel() {
    val learners: StateFlow<List<LearnerEntity>?> =
        repo.observeLearners().map<List<LearnerEntity>, List<LearnerEntity>?> { it }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val privacyMode: StateFlow<PrivacyMode> = settings.settings.map { it.privacyMode }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PrivacyMode.LOCAL_ONLY)

    fun add(name: String) = viewModelScope.launch { repo.addLearner(name) }

    fun rename(id: Long, name: String) = viewModelScope.launch { repo.renameLearner(id, name) }

    fun newAvatar(id: Long) = viewModelScope.launch { repo.newAvatar(id) }

    fun setImportEnabled(id: Long, on: Boolean) = viewModelScope.launch { repo.setImportEnabled(id, on) }

    fun setOnlineAllowed(id: Long, on: Boolean) = viewModelScope.launch { repo.setOnlineImportAllowed(id, on) }

    /**
     * Sync state per learner: absent = off, [SYNC_RESTORE] = was synced before a restored backup, otherwise its last
     * error code or "" when fine.
     */
    val syncStatus: StateFlow<Map<Long, String>> = combine(db.syncDao().observeAccounts(), db.syncDao().observeHintLearners()) {
            accounts,
            hints,
        ->
        hints.associateWith { SYNC_RESTORE } + accounts.associate { it.learnerId to it.lastError.orEmpty() }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** Deleting a learner only ends its sync on this device; the other devices keep their data. */
    fun delete(id: Long) = viewModelScope.launch {
        sync.forget(id)
        repo.deleteLearner(id)
        // The duel list names the learner too (audit L22).
        settings.clearDuelHistory(id)
    }
}

@Composable
fun ParentLearnersScreen(onBack: () -> Unit, onSync: (Long) -> Unit, vm: ParentLearnersViewModel = hiltViewModel()) {
    val learners by vm.learners.collectAsStateWithLifecycle()
    val syncStatus by vm.syncStatus.collectAsStateWithLifecycle()
    val privacy by vm.privacyMode.collectAsStateWithLifecycle()
    var adding by rememberSaveable { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<LearnerEntity?>(null) }
    var deleting by remember { mutableStateOf<LearnerEntity?>(null) }
    Scaffold(
        topBar = { VoTopBar(stringResource(R.string.parent_learners), onBack = onBack) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { adding = true },
                icon = { Icon(Icons.Filled.PersonAdd, contentDescription = null) },
                text = { Text(stringResource(R.string.learner_add)) },
            )
        },
    ) { padding ->
        val list = learners ?: return@Scaffold
        if (list.isEmpty()) {
            Column(Modifier.fillMaxSize().padding(padding)) {
                if (Features.SYNC) GetFromOtherDevice { onSync(NO_ID) }
                EmptyState(Icons.Filled.People, stringResource(R.string.learner_empty), Modifier.weight(1f))
            }
            return@Scaffold
        }
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (Features.ONLINE_AI && privacy == PrivacyMode.LOCAL_ONLY) {
                item {
                    Text(
                        stringResource(R.string.learner_permission_global_off),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (Features.SYNC) item { GetFromOtherDevice { onSync(NO_ID) } }
            items(list, key = { it.id }) { l ->
                LearnerCard(
                    learner = l,
                    syncStatus = syncStatus[l.id],
                    onSync = { onSync(l.id) },
                    onAvatar = { vm.newAvatar(l.id) },
                    onRename = { renaming = l },
                    onDelete = { deleting = l },
                    onImportEnabled = { vm.setImportEnabled(l.id, it) },
                    onOnlineAllowed = { vm.setOnlineAllowed(l.id, it) },
                )
            }
        }
    }
    if (adding) {
        TextInputDialog(
            title = stringResource(R.string.learner_add),
            label = stringResource(R.string.label_name),
            confirmLabel = stringResource(R.string.action_create),
            onConfirm = {
                vm.add(it)
                adding = false
            },
            onDismiss = { adding = false },
        )
    }
    renaming?.let { l ->
        TextInputDialog(
            title = stringResource(R.string.action_rename),
            label = stringResource(R.string.label_name),
            initial = l.name,
            onConfirm = {
                vm.rename(l.id, it)
                renaming = null
            },
            onDismiss = { renaming = null },
        )
    }
    deleting?.let { l ->
        ConfirmDialog(
            title = stringResource(R.string.learner_delete_title, l.name),
            text = stringResource(R.string.learner_delete_text) +
                // Synced: the other devices and the storage keep their copy; say so (audit M5).
                if (l.id in syncStatus) "\n\n" + stringResource(R.string.learner_delete_synced) else "",
            confirmLabel = stringResource(R.string.action_delete),
            destructive = true,
            onConfirm = {
                vm.delete(l.id)
                deleting = null
            },
            onDismiss = { deleting = null },
        )
    }
}

@Composable
private fun GetFromOtherDevice(onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("sync_get_learner")) {
        Icon(Icons.Filled.Sync, contentDescription = null)
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.sync_get_learner))
    }
}

@Composable
private fun LearnerCard(
    learner: LearnerEntity,
    syncStatus: String?,
    onSync: () -> Unit,
    onAvatar: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onImportEnabled: (Boolean) -> Unit,
    onOnlineAllowed: (Boolean) -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val changeAvatar = stringResource(R.string.learner_new_avatar)
                Avatar(
                    learner.name,
                    learner.avatar,
                    size = 56.dp,
                    badge = Sticker.fromName(learner.badge),
                    modifier = Modifier.clickable(role = Role.Button, onClickLabel = changeAvatar, onClick = onAvatar),
                )
                Spacer(Modifier.width(16.dp))
                Text(learner.name, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                IconButton(onClick = onRename, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.action_rename))
                }
            }
            Spacer(Modifier.size(12.dp))
            SwitchRow(
                title = stringResource(R.string.learner_import_enabled),
                desc = stringResource(R.string.learner_import_enabled_desc),
                checked = learner.importEnabled,
                onChange = onImportEnabled,
            )
            // Offline flavor: there is no online AI to allow.
            if (Features.ONLINE_AI) {
                Spacer(Modifier.size(8.dp))
                SwitchRow(
                    title = stringResource(R.string.learner_online_allowed),
                    desc = stringResource(R.string.learner_online_allowed_desc),
                    checked = learner.onlineImportAllowed,
                    onChange = onOnlineAllowed,
                )
            }
            if (Features.SYNC) {
                Spacer(Modifier.size(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val fine = syncStatus.isNullOrEmpty() || syncStatus == SYNC_RESTORE
                    Icon(
                        if (fine) Icons.Filled.Sync else Icons.Filled.SyncProblem,
                        contentDescription = null,
                        tint = if (fine) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(
                            when {
                                syncStatus == null -> R.string.sync_card_off
                                syncStatus == SYNC_RESTORE -> R.string.sync_card_restore
                                syncStatus.isEmpty() -> R.string.sync_card_on
                                else -> R.string.sync_card_error
                            },
                        ),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onSync, modifier = Modifier.testTag("sync_open_${learner.id}")) {
                        Text(
                            stringResource(
                                when (syncStatus) {
                                    null -> R.string.sync_card_set_up
                                    SYNC_RESTORE -> R.string.sync_connect
                                    else -> R.string.sync_card_manage
                                },
                            ),
                        )
                    }
                }
            }
            TextButton(onClick = onDelete, modifier = Modifier.align(Alignment.End)) {
                Text(stringResource(R.string.learner_delete), color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

/** Status of a learner that was synced before a backup was restored (see sync_hint). */
private const val SYNC_RESTORE = "?restore"
