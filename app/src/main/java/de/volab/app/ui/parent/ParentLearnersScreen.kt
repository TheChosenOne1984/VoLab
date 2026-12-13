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
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.People
import androidx.compose.material3.Card
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.volab.app.R
import de.volab.app.data.db.ImportPermission
import de.volab.app.data.db.LearnerEntity
import de.volab.app.data.repo.LibraryRepository
import de.volab.app.data.settings.PrivacyMode
import de.volab.app.data.settings.SettingsRepository
import de.volab.app.ui.common.Avatar
import de.volab.app.ui.common.ConfirmDialog
import de.volab.app.ui.common.EmptyState
import de.volab.app.ui.common.TextInputDialog
import de.volab.app.ui.common.VoTopBar
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ParentLearnersViewModel @Inject constructor(
    private val repo: LibraryRepository,
    settings: SettingsRepository,
) : ViewModel() {
    val learners: StateFlow<List<LearnerEntity>?> =
        repo.observeLearners().map<List<LearnerEntity>, List<LearnerEntity>?> { it }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val privacyMode: StateFlow<PrivacyMode> = settings.settings.map { it.privacyMode }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PrivacyMode.LOCAL_ONLY)

    fun add(name: String) = viewModelScope.launch { repo.addLearner(name) }

    fun rename(id: Long, name: String) = viewModelScope.launch { repo.renameLearner(id, name) }

    fun newAvatar(id: Long) = viewModelScope.launch { repo.newAvatar(id) }

    fun setPermission(id: Long, p: ImportPermission) = viewModelScope.launch { repo.setImportPermission(id, p) }

    fun delete(id: Long) = viewModelScope.launch { repo.deleteLearner(id) }
}

@Composable
fun ParentLearnersScreen(onBack: () -> Unit, vm: ParentLearnersViewModel = hiltViewModel()) {
    val learners by vm.learners.collectAsStateWithLifecycle()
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
            EmptyState(Icons.Filled.People, stringResource(R.string.learner_empty), Modifier.padding(padding))
            return@Scaffold
        }
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (privacy == PrivacyMode.LOCAL_ONLY) {
                item {
                    Text(
                        stringResource(R.string.learner_permission_global_off),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(list, key = { it.id }) { l ->
                LearnerCard(
                    learner = l,
                    onAvatar = { vm.newAvatar(l.id) },
                    onRename = { renaming = l },
                    onDelete = { deleting = l },
                    onPermission = { vm.setPermission(l.id, it) },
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
            text = stringResource(R.string.learner_delete_text),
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
private fun LearnerCard(
    learner: LearnerEntity,
    onAvatar: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onPermission: (ImportPermission) -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val changeAvatar = stringResource(R.string.learner_new_avatar)
                Avatar(
                    learner.name,
                    learner.avatar,
                    size = 56.dp,
                    modifier = Modifier.clickable(role = Role.Button, onClickLabel = changeAvatar, onClick = onAvatar),
                )
                Spacer(Modifier.width(16.dp))
                Text(learner.name, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                IconButton(onClick = onRename, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.action_rename))
                }
            }
            Spacer(Modifier.size(12.dp))
            Text(stringResource(R.string.learner_permission), style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.size(4.dp))
            val options = listOf(
                ImportPermission.OFF to R.string.permission_off,
                ImportPermission.TEXT_ONLY to R.string.permission_text,
                ImportPermission.IMAGE to R.string.permission_image,
            )
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                options.forEachIndexed { i, (p, label) ->
                    SegmentedButton(
                        selected = learner.importPermission == p,
                        onClick = { onPermission(p) },
                        shape = SegmentedButtonDefaults.itemShape(i, options.size),
                    ) { Text(stringResource(label)) }
                }
            }
            Text(
                stringResource(
                    when (learner.importPermission) {
                        ImportPermission.OFF -> R.string.permission_off_desc
                        ImportPermission.TEXT_ONLY -> R.string.permission_text_desc
                        ImportPermission.IMAGE -> R.string.permission_image_desc
                    },
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
            TextButton(onClick = onDelete, modifier = Modifier.align(Alignment.End)) {
                Text(stringResource(R.string.learner_delete), color = MaterialTheme.colorScheme.error)
            }
        }
    }
}
