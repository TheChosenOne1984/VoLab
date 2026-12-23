package de.volab.app.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LocalFlorist
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.adaptive.layout.AnimatedPane
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffoldRole
import androidx.compose.material3.adaptive.navigation.NavigableListDetailPaneScaffold
import androidx.compose.material3.adaptive.navigation.rememberListDetailPaneScaffoldNavigator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.volab.app.R
import de.volab.app.data.db.BatchWithCount
import de.volab.app.data.db.LanguageEntity
import de.volab.app.data.db.VocabEntity
import de.volab.app.domain.LanguageSupport
import de.volab.app.domain.ai.AiBlockReason
import de.volab.app.domain.ai.AiImportMode
import de.volab.app.tts.TtsAvailability
import de.volab.app.ui.common.BigButton
import de.volab.app.ui.common.ConfirmDialog
import de.volab.app.ui.common.EmptyState
import de.volab.app.ui.common.KidTouchTarget
import de.volab.app.ui.common.TextInputDialog
import de.volab.app.ui.common.VoTopBar
import de.volab.app.ui.common.rememberParentHurdle
import de.volab.app.ui.nav.ImportSource
import de.volab.app.ui.nav.NO_ID
import kotlinx.coroutines.launch

@Composable
fun LanguageScreen(
    onBack: () -> Unit,
    onGarden: (languageId: Long) -> Unit,
    onLearn: (languageId: Long, batchId: Long) -> Unit,
    onImport: (languageId: Long, batchId: Long, source: ImportSource, online: Boolean) -> Unit,
    onShare: (languageId: Long) -> Unit = {},
    viewModel: LanguageViewModel = hiltViewModel(),
) {
    val language by viewModel.language.collectAsStateWithLifecycle()
    val batches by viewModel.batches.collectAsStateWithLifecycle()
    val selected by viewModel.selectedBatch.collectAsStateWithLifecycle()
    val vocab by viewModel.vocab.collectAsStateWithLifecycle()
    val aiMode by viewModel.aiMode.collectAsStateWithLifecycle()
    val importEnabled by viewModel.importEnabled.collectAsStateWithLifecycle()
    val lastOnline by viewModel.lastImportOnline.collectAsStateWithLifecycle()
    val ttsHint by viewModel.ttsHint.collectAsStateWithLifecycle()
    val navigator = rememberListDetailPaneScaffoldNavigator<Long>()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val hurdle = rememberParentHurdle()

    val contentKey = navigator.currentDestination?.contentKey
    LaunchedEffect(contentKey) { viewModel.selectBatch(contentKey) }

    val gone by viewModel.gone.collectAsStateWithLifecycle()
    LaunchedEffect(gone) { if (gone) onBack() }
    val lang = language ?: return
    var showImport by rememberSaveable { mutableStateOf(false) }

    NavigableListDetailPaneScaffold(
        navigator = navigator,
        listPane = {
            AnimatedPane {
                BatchListPane(
                    language = lang,
                    batches = batches,
                    selectedId = selected?.id,
                    onBack = onBack,
                    onGarden = { onGarden(lang.id) },
                    onShare = if (batches.orEmpty().any { it.vocabCount > 0 }) ({ onShare(lang.id) }) else null,
                    onLearnAll = { onLearn(lang.id, NO_ID) },
                    onImport = if (importEnabled) ({ showImport = true }) else null,
                    onSelect = { id -> scope.launch { navigator.navigateTo(ListDetailPaneScaffoldRole.Detail, id) } },
                    onAdd = viewModel::addBatch,
                    onRename = viewModel::renameBatch,
                    onMove = viewModel::moveBatch,
                    onDelete = viewModel::deleteBatch,
                )
            }
        },
        detailPane = {
            AnimatedPane {
                val batch = selected
                if (batch == null) {
                    EmptyState(Icons.AutoMirrored.Filled.MenuBook, stringResource(R.string.batch_pick))
                } else {
                    VocabPane(
                        language = lang,
                        batch = batch,
                        vocab = vocab,
                        showBack = navigator.canNavigateBack(),
                        onBack = { scope.launch { navigator.navigateBack() } },
                        onLearn = { onLearn(lang.id, batch.id) },
                        onSave = viewModel::saveVocab,
                        onDelete = viewModel::deleteVocab,
                        onSpeak = viewModel::speak,
                    )
                }
            }
        },
    )

    if (showImport) {
        ImportChooserDialog(
            aiMode = aiMode,
            lastOnline = lastOnline,
            onDismiss = { showImport = false },
            onChoose = { source, online ->
                showImport = false
                if (source != ImportSource.CSV) viewModel.rememberImportChoice(online)
                onImport(lang.id, selected?.id ?: NO_ID, source, online)
            },
        )
    }
    ttsHint?.let { availability ->
        AlertDialog(
            onDismissRequest = viewModel::dismissTtsHint,
            title = { Text(stringResource(R.string.tts_missing_title)) },
            text = {
                Text(
                    stringResource(
                        if (availability == TtsAvailability.NO_ENGINE) R.string.tts_no_engine else R.string.tts_missing_text,
                    ),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    hurdle.guard { viewModel.openTtsSettings(context) }
                }) { Text(stringResource(R.string.tts_open_settings)) }
            },
            dismissButton = { TextButton(onClick = viewModel::dismissTtsHint) { Text(stringResource(R.string.action_close)) } },
        )
    }
}

@Composable
private fun BatchListPane(
    language: LanguageEntity,
    batches: List<BatchWithCount>?,
    selectedId: Long?,
    onBack: () -> Unit,
    onGarden: () -> Unit,
    onShare: (() -> Unit)?,
    onLearnAll: () -> Unit,
    onImport: (() -> Unit)?,
    onSelect: (Long) -> Unit,
    onAdd: (String) -> Unit,
    onRename: (Long, String) -> Unit,
    onMove: (Long, Int) -> Unit,
    onDelete: (Long) -> Unit,
) {
    var showAdd by rememberSaveable { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<BatchWithCount?>(null) }
    var deleting by remember { mutableStateOf<BatchWithCount?>(null) }
    // Deleting a list takes its words and progress (with sync: on every device): grown-ups only. Single words stay free.
    val deleteHurdle = de.volab.app.ui.common.rememberParentHurdle(
        R.string.hurdle_pin_text_delete,
        numberTextRes = R.string.hurdle_number_text_delete,
    )
    Scaffold(
        topBar = {
            VoTopBar(language.displayName, onBack = onBack) {
                if (onShare != null) {
                    IconButton(onClick = onShare, modifier = Modifier.size(KidTouchTarget)) {
                        Icon(Icons.Filled.Share, contentDescription = stringResource(R.string.share_send_open))
                    }
                }
                IconButton(onClick = onGarden, modifier = Modifier.size(KidTouchTarget)) {
                    Icon(Icons.Filled.LocalFlorist, contentDescription = stringResource(R.string.garden_open), tint = Color(0xFF43A047))
                }
            }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showAdd = true },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.batch_add)) },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    BigButton(
                        stringResource(R.string.learn_all),
                        onClick = onLearnAll,
                        icon = Icons.Filled.School,
                        enabled = batches.orEmpty().any { it.vocabCount > 0 },
                        modifier = Modifier.weight(1f),
                    )
                    if (onImport != null) {
                        OutlinedButton(onClick = onImport, modifier = Modifier.heightIn(min = KidTouchTarget)) {
                            Icon(Icons.Filled.UploadFile, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.import_title))
                        }
                    }
                }
            }
            val list = batches.orEmpty()
            if (batches != null && list.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.batch_empty),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(vertical = 24.dp),
                    )
                }
            }
            items(list, key = { it.id }) { batch ->
                BatchCard(
                    batch = batch,
                    selected = batch.id == selectedId,
                    isFirst = batch == list.first(),
                    isLast = batch == list.last(),
                    onClick = { onSelect(batch.id) },
                    onRename = { renaming = batch },
                    onMove = { onMove(batch.id, it) },
                    onDelete = { deleteHurdle.guard { deleting = batch } },
                )
            }
        }
    }
    if (showAdd) {
        TextInputDialog(
            title = stringResource(R.string.batch_add),
            label = stringResource(R.string.batch_name_hint),
            confirmLabel = stringResource(R.string.action_create),
            onConfirm = {
                onAdd(it)
                showAdd = false
            },
            onDismiss = { showAdd = false },
        )
    }
    renaming?.let { b ->
        TextInputDialog(
            title = stringResource(R.string.batch_rename),
            label = stringResource(R.string.label_name),
            initial = b.name,
            onConfirm = {
                onRename(b.id, it)
                renaming = null
            },
            onDismiss = { renaming = null },
        )
    }
    deleting?.let { b ->
        ConfirmDialog(
            title = stringResource(R.string.batch_delete_title, b.name),
            text = pluralStringResource(R.plurals.delete_vocab_warning, b.vocabCount, b.vocabCount),
            confirmLabel = stringResource(R.string.action_delete),
            destructive = true,
            onConfirm = {
                onDelete(b.id)
                deleting = null
            },
            onDismiss = { deleting = null },
        )
    }
}

@Composable
private fun BatchCard(
    batch: BatchWithCount,
    selected: Boolean,
    isFirst: Boolean,
    isLast: Boolean,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onMove: (Int) -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Card(
        modifier = Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
    ) {
        Row(Modifier.padding(start = 20.dp, top = 12.dp, bottom = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(batch.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    pluralStringResource(R.plurals.vocab_count, batch.vocabCount, batch.vocabCount),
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
                    if (!isFirst) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.action_move_up)) }, onClick = {
                            menu = false
                            onMove(-1)
                        })
                    }
                    if (!isLast) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.action_move_down)) }, onClick = {
                            menu = false
                            onMove(1)
                        })
                    }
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
private fun VocabPane(
    language: LanguageEntity,
    batch: BatchWithCount,
    vocab: List<VocabEntity>?,
    showBack: Boolean,
    onBack: () -> Unit,
    onLearn: () -> Unit,
    onSave: (VocabEntity?, Long, String, String, List<String>, String) -> Unit,
    onDelete: (Long) -> Unit,
    onSpeak: (String, String) -> Unit,
) {
    var editing by remember { mutableStateOf<VocabEntity?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<VocabEntity?>(null) }
    Scaffold(
        topBar = { VoTopBar(batch.name, onBack = if (showBack) onBack else null) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { adding = true },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.vocab_add)) },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(bottom = 96.dp),
        ) {
            item {
                BigButton(
                    stringResource(R.string.learn_batch),
                    onClick = onLearn,
                    icon = Icons.Filled.PlayArrow,
                    enabled = !vocab.isNullOrEmpty(),
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                )
            }
            if (vocab != null && vocab.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.vocab_empty),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
            items(vocab.orEmpty(), key = { it.id }) { v ->
                ListItem(
                    headlineContent = { Text(v.sourceText, style = MaterialTheme.typography.titleMedium) },
                    supportingContent = {
                        Column {
                            Text(v.targetText, style = MaterialTheme.typography.bodyLarge)
                            if (v.altTargets.isNotEmpty()) {
                                Text(
                                    stringResource(R.string.vocab_also, v.altTargets.joinToString(", ")),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            if (v.notes.isNotBlank()) Text(v.notes, style = MaterialTheme.typography.bodySmall)
                        }
                    },
                    trailingContent = {
                        Row {
                            if (LanguageSupport.canSpeak(language.targetLocale)) {
                                IconButton(onClick = {
                                    onSpeak(v.targetText, language.targetLocale)
                                }, modifier = Modifier.size(KidTouchTarget)) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.VolumeUp,
                                        contentDescription = stringResource(R.string.action_speak_word, v.targetText),
                                    )
                                }
                            }
                            VocabMenu(onEdit = { editing = v }, onDelete = { deleting = v })
                        }
                    },
                    modifier = Modifier.clickable { editing = v },
                )
                HorizontalDivider()
            }
        }
    }
    if (adding || editing != null) {
        VocabEditDialog(
            initial = editing,
            sourceLabel = de.volab.app.ui.common.Languages.displayName(language.sourceLocale),
            targetLabel = de.volab.app.ui.common.Languages.displayName(language.targetLocale),
            onDismiss = {
                adding = false
                editing = null
            },
            onSave = { s, t, alts, notes ->
                onSave(editing, batch.id, s, t, alts, notes)
                if (editing != null) {
                    editing = null
                    adding = false
                }
                // When adding, the dialog stays open for the next word (fast manual entry).
            },
            keepOpenAfterSave = editing == null,
        )
    }
    deleting?.let { v ->
        ConfirmDialog(
            title = stringResource(R.string.vocab_delete_title),
            text = "${v.sourceText} – ${v.targetText}",
            confirmLabel = stringResource(R.string.action_delete),
            destructive = true,
            onConfirm = {
                onDelete(v.id)
                deleting = null
            },
            onDismiss = { deleting = null },
        )
    }
}

@Composable
private fun VocabMenu(onEdit: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Column {
        IconButton(onClick = { menu = true }, modifier = Modifier.size(KidTouchTarget)) {
            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.action_more_options))
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text(stringResource(R.string.action_edit)) }, onClick = {
                menu = false
                onEdit()
            })
            DropdownMenuItem(text = { Text(stringResource(R.string.action_delete)) }, onClick = {
                menu = false
                onDelete()
            })
        }
    }
}

@Composable
fun VocabEditDialog(
    initial: VocabEntity?,
    sourceLabel: String,
    targetLabel: String,
    onDismiss: () -> Unit,
    onSave: (source: String, target: String, alternatives: List<String>, notes: String) -> Unit,
    keepOpenAfterSave: Boolean = false,
) {
    var source by rememberSaveable(initial?.id) { mutableStateOf(initial?.sourceText.orEmpty()) }
    var target by rememberSaveable(initial?.id) { mutableStateOf(initial?.targetText.orEmpty()) }
    var alts by rememberSaveable(initial?.id) { mutableStateOf(initial?.altTargets?.joinToString(", ").orEmpty()) }
    var notes by rememberSaveable(initial?.id) { mutableStateOf(initial?.notes.orEmpty()) }
    var savedCount by rememberSaveable { mutableIntStateOf(0) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (initial == null) R.string.vocab_add else R.string.vocab_edit)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val caps = KeyboardOptions(capitalization = KeyboardCapitalization.None)
                OutlinedTextField(source, { source = it }, label = { Text(sourceLabel) }, singleLine = true, keyboardOptions = caps)
                OutlinedTextField(target, { target = it }, label = { Text(targetLabel) }, singleLine = true, keyboardOptions = caps)
                OutlinedTextField(
                    alts,
                    { alts = it },
                    label = { Text(stringResource(R.string.vocab_alternatives)) },
                    supportingText = { Text(stringResource(R.string.vocab_alternatives_hint)) },
                    singleLine = true,
                    keyboardOptions = caps,
                )
                OutlinedTextField(notes, { notes = it }, label = { Text(stringResource(R.string.vocab_notes)) })
                if (savedCount > 0) {
                    Text(
                        pluralStringResource(R.plurals.vocab_saved_count, savedCount, savedCount),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = source.isNotBlank() && target.isNotBlank(),
                onClick = {
                    onSave(source, target, alts.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }, notes)
                    if (keepOpenAfterSave) {
                        source = ""
                        target = ""
                        alts = ""
                        notes = ""
                        savedCount++
                    }
                },
            ) { Text(stringResource(if (keepOpenAfterSave) R.string.action_save_next else R.string.action_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(if (keepOpenAfterSave && savedCount > 0) R.string.action_done else R.string.action_cancel))
            }
        },
    )
}

/**
 * Addendum 01: photo import always works offline. "Online-KI (genauer)" is offered only when it is set up and
 * allowed for this learner; the last choice is remembered per learner.
 */
@Composable
private fun ImportChooserDialog(
    aiMode: AiImportMode,
    lastOnline: Boolean,
    onDismiss: () -> Unit,
    onChoose: (ImportSource, Boolean) -> Unit,
) {
    val onlinePossible = aiMode !is AiImportMode.Blocked
    var online by rememberSaveable { mutableStateOf(lastOnline && onlinePossible) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.import_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (onlinePossible) {
                    val options = listOf(R.string.import_mode_offline, R.string.import_mode_online)
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        options.forEachIndexed { i, label ->
                            SegmentedButton(
                                selected = online == (i == 1),
                                onClick = { online = i == 1 },
                                shape = SegmentedButtonDefaults.itemShape(i, options.size),
                            ) { Text(stringResource(label)) }
                        }
                    }
                }
                Text(
                    stringResource(
                        when {
                            !online -> R.string.import_offline_short
                            aiMode is AiImportMode.Image -> R.string.ai_mode_image_short
                            else -> R.string.ai_mode_text_short
                        },
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                ImportOption(Icons.Filled.CameraAlt, stringResource(R.string.import_camera), true) { onChoose(ImportSource.CAMERA, online) }
                ImportOption(Icons.Filled.Image, stringResource(R.string.import_gallery), true) { onChoose(ImportSource.GALLERY, online) }
                // Online AI is half set up: say what is missing, without pushing. "All local" (the default) stays quiet.
                val missing = (aiMode as? AiImportMode.Blocked)?.reason?.let {
                    when (it) {
                        AiBlockReason.LEARNER_OFF -> R.string.ai_blocked_learner
                        AiBlockReason.NO_CONSENT -> R.string.ai_blocked_consent
                        AiBlockReason.NO_API_KEY -> R.string.ai_blocked_key
                        AiBlockReason.PRIVACY_LOCAL_ONLY -> null
                    }
                }
                if (missing != null) {
                    Text(
                        stringResource(missing),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                // "KI-Vorschläge": only with the online AI (or an AI app), never offline.
                val suggestPossible = online && onlinePossible
                if (onlinePossible) {
                    HorizontalDivider()
                    ImportOption(Icons.Filled.AutoAwesome, stringResource(R.string.suggest_option), suggestPossible) {
                        onChoose(ImportSource.SUGGEST, online)
                    }
                    if (!suggestPossible) {
                        Text(
                            stringResource(R.string.suggest_option_needs_online),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                HorizontalDivider()
                ImportOption(Icons.Filled.Description, stringResource(R.string.import_csv), true) { onChoose(ImportSource.CSV, false) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun ImportOption(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, enabled: Boolean, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = KidTouchTarget)) {
        Icon(icon, contentDescription = null)
        Spacer(Modifier.width(12.dp))
        Text(text, modifier = Modifier.weight(1f))
    }
}
