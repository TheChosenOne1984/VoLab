package de.volab.app.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import de.volab.app.Features
import de.volab.app.R
import de.volab.app.data.db.LanguageWithCount
import de.volab.app.data.db.LearnerEntity
import de.volab.app.data.repo.LibraryRepository
import de.volab.app.domain.game.Sticker
import de.volab.app.ui.common.Avatar
import de.volab.app.ui.common.ConfirmDialog
import de.volab.app.ui.common.EmptyState
import de.volab.app.ui.common.KidTouchTarget
import de.volab.app.ui.common.Languages
import de.volab.app.ui.common.TextInputDialog
import de.volab.app.ui.common.VoTopBar
import de.volab.app.ui.nav.LearnerRoute
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class LearnerViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repo: LibraryRepository,
    sync: de.volab.app.domain.sync.SyncScheduler,
) : ViewModel() {
    val learnerId = savedStateHandle.toRoute<LearnerRoute>().learnerId

    init {
        // Fetch what was learned on the other devices (only if this learner's sync is set up).
        sync.request(learnerId, delayMs = 0)
    }

    val learner: StateFlow<LearnerEntity?> =
        repo.observeLearner(learnerId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val languages: StateFlow<List<LanguageWithCount>?> =
        repo.observeLanguages(learnerId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun addLanguage(source: String, target: String, name: String, onCreated: (Long) -> Unit) = viewModelScope.launch {
        onCreated(repo.addLanguage(learnerId, source, target, name))
    }

    fun rename(language: LanguageWithCount, name: String) = viewModelScope.launch {
        repo.getLanguage(language.id)?.let { repo.updateLanguage(it.copy(displayName = name)) }
    }

    fun delete(language: LanguageWithCount) = viewModelScope.launch { repo.deleteLanguage(language.id) }
}

@Composable
fun LearnerScreen(
    onBack: () -> Unit,
    onLanguage: (Long) -> Unit,
    onStickers: (learnerId: Long) -> Unit,
    onDuel: (learnerId: Long) -> Unit = {},
    onReceive: (learnerId: Long) -> Unit = {},
    viewModel: LearnerViewModel = hiltViewModel(),
) {
    val learner by viewModel.learner.collectAsStateWithLifecycle()
    val languages by viewModel.languages.collectAsStateWithLifecycle()
    var showAdd by rememberSaveable { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<LanguageWithCount?>(null) }
    var deleting by remember { mutableStateOf<LanguageWithCount?>(null) }
    // Deleting a language takes all its lists and progress (with sync: on every device): grown-ups only.
    val deleteHurdle = de.volab.app.ui.common.rememberParentHurdle(
        R.string.hurdle_pin_text_delete,
        numberTextRes = R.string.hurdle_number_text_delete,
    )

    Scaffold(
        topBar = {
            VoTopBar(title = learner?.name.orEmpty(), onBack = onBack) {
                learner?.let { l ->
                    // Receiving words counts as an import: only when the parents allow imports for this child.
                    if (l.importEnabled) {
                        IconButton(onClick = { onReceive(l.id) }, modifier = Modifier.size(KidTouchTarget)) {
                            Icon(Icons.Filled.Download, contentDescription = stringResource(R.string.share_receive_open))
                        }
                    }
                    // Addendum 02: local duel (only if built in, see Features.DUEL).
                    if (Features.DUEL) {
                        IconButton(onClick = { onDuel(l.id) }, modifier = Modifier.size(KidTouchTarget)) {
                            Icon(Icons.Filled.SportsEsports, contentDescription = stringResource(R.string.duel_open))
                        }
                    }
                    IconButton(onClick = { onStickers(l.id) }, modifier = Modifier.size(KidTouchTarget)) {
                        Icon(
                            Icons.Filled.EmojiEvents,
                            contentDescription = stringResource(R.string.stickers_open),
                            tint = Color(0xFFF2B53A),
                        )
                    }
                }
            }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showAdd = true },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.language_add)) },
            )
        },
    ) { padding ->
        val list = languages ?: return@Scaffold
        if (list.isEmpty()) {
            EmptyState(Icons.Filled.Language, stringResource(R.string.language_empty), Modifier.padding(padding))
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                learner?.let { l ->
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Avatar(l.name, l.avatar, size = 56.dp, badge = Sticker.fromName(l.badge))
                            Spacer(Modifier.width(16.dp))
                            Text(stringResource(R.string.language_pick), style = MaterialTheme.typography.titleLarge)
                        }
                    }
                }
                items(list, key = { it.id }) { lang ->
                    LanguageCard(
                        language = lang,
                        onClick = { onLanguage(lang.id) },
                        onRename = { renaming = lang },
                        onDelete = { deleteHurdle.guard { deleting = lang } },
                    )
                }
            }
        }
    }

    if (showAdd) {
        AddLanguageDialog(
            onDismiss = { showAdd = false },
            onConfirm = { s, t, n ->
                showAdd = false
                viewModel.addLanguage(s, t, n, onLanguage)
            },
        )
    }
    renaming?.let { lang ->
        TextInputDialog(
            title = stringResource(R.string.language_rename),
            label = stringResource(R.string.label_name),
            initial = lang.displayName,
            onConfirm = {
                viewModel.rename(lang, it)
                renaming = null
            },
            onDismiss = { renaming = null },
        )
    }
    deleting?.let { lang ->
        ConfirmDialog(
            title = stringResource(R.string.language_delete_title, lang.displayName),
            text = pluralStringResource(R.plurals.delete_vocab_warning, lang.vocabCount, lang.vocabCount),
            confirmLabel = stringResource(R.string.action_delete),
            destructive = true,
            onConfirm = {
                viewModel.delete(lang)
                deleting = null
            },
            onDismiss = { deleting = null },
        )
    }
}

@Composable
private fun LanguageCard(language: LanguageWithCount, onClick: () -> Unit, onRename: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)) {
        Row(Modifier.padding(start = 20.dp, top = 12.dp, bottom = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(language.displayName, style = MaterialTheme.typography.titleLarge)
                Text(
                    pluralStringResource(R.plurals.vocab_count, language.vocabCount, language.vocabCount),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column {
                IconButton(onClick = { menu = true }, modifier = Modifier.size(KidTouchTarget)) {
                    Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.action_more_options))
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.action_rename)) }, onClick = {
                        menu = false
                        onRename()
                    })
                    DropdownMenuItem(text = { Text(stringResource(R.string.action_delete)) }, onClick = {
                        menu = false
                        onDelete()
                    })
                }
            }
        }
    }
}

@Composable
fun AddLanguageDialog(onDismiss: () -> Unit, onConfirm: (source: String, target: String, name: String) -> Unit) {
    var source by rememberSaveable { mutableStateOf("de") }
    var target by rememberSaveable { mutableStateOf("en") }
    var name by rememberSaveable { mutableStateOf<String?>(null) }
    val effectiveName = name ?: Languages.pairName(source, target)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.language_add)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                LanguagePicker(stringResource(R.string.language_source), source) { source = it }
                LanguagePicker(stringResource(R.string.language_target), target) { target = it }
                OutlinedTextField(
                    value = effectiveName,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.label_name)) },
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(source, target, effectiveName.ifBlank { Languages.pairName(source, target) }) },
                enabled = source != target,
            ) { Text(stringResource(R.string.action_create)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
fun LanguagePicker(label: String, selected: String, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedTextField(
            value = Languages.displayName(selected),
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { Icon(Icons.Filled.ArrowDropDown, contentDescription = null) },
            modifier = Modifier.fillMaxWidth(),
        )
        // Transparent overlay: a read-only text field does not report clicks itself.
        Box(
            Modifier
                .matchParentSize()
                .clickable(role = Role.DropdownList, onClickLabel = label) { expanded = true },
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            Languages.tags.sortedBy { Languages.displayName(it) }.forEach { tag ->
                DropdownMenuItem(text = { Text(Languages.displayName(tag)) }, onClick = {
                    onSelect(tag)
                    expanded = false
                })
            }
        }
    }
}
