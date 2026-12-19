package de.volab.app.ui.importflow

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.MergeType
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Spellcheck
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.ViewColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.volab.app.R
import de.volab.app.data.db.BatchEntity
import de.volab.app.domain.ai.AiImportMode
import de.volab.app.domain.offline.ColumnKind
import de.volab.app.domain.offline.ColumnMapping
import de.volab.app.domain.offline.OfflineResult
import de.volab.app.ui.common.BigButton
import de.volab.app.ui.common.ErrorDetails
import de.volab.app.ui.common.KidTouchTarget
import de.volab.app.ui.common.Languages
import de.volab.app.ui.common.NoticeCard
import de.volab.app.ui.common.VoTopBar
import de.volab.app.ui.nav.ImportSource
import de.volab.app.ui.nav.NO_ID

@Composable
fun ImportScreen(onClose: () -> Unit, vm: ImportViewModel = hiltViewModel()) {
    val step by vm.step.collectAsStateWithLifecycle()
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null && vm.step.value == ImportStep.PickSource) onClose() else vm.onImagePicked(uri)
    }
    val csv = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) onClose() else vm.onCsvPicked(uri)
    }
    var launched by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!launched && step == ImportStep.PickSource) {
            launched = true
            when (vm.source) {
                ImportSource.GALLERY -> gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                ImportSource.CSV -> csv.launch(
                    arrayOf("text/csv", "text/comma-separated-values", "text/plain", "application/csv", "text/*"),
                )
                else -> Unit
            }
        }
    }
    val close = {
        vm.cancelWork()
        onClose()
    }
    BackHandler(onBack = close)

    Scaffold(topBar = { VoTopBar(stringResource(R.string.import_title), onBack = close) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            when (val s = step) {
                ImportStep.PickSource -> Progress(stringResource(R.string.import_waiting))
                ImportStep.Camera -> CameraCapture(
                    onPhoto = vm::onPhotoTaken,
                    onUnavailable = { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                )
                is ImportStep.Crop -> CropStep(s, vm)
                ImportStep.Redacting -> Progress(stringResource(R.string.import_redacting), stringResource(R.string.import_redacting_local))
                is ImportStep.Analyzing -> if (s.onDeviceAi) {
                    Progress(stringResource(R.string.import_analyzing_ai), stringResource(R.string.import_analyzing_local)) {
                        TextButton(onClick = vm::skipOnDeviceAi) { Text(stringResource(R.string.import_analyzing_skip)) }
                    }
                } else {
                    Progress(stringResource(R.string.import_analyzing), stringResource(R.string.import_analyzing_local))
                }
                is ImportStep.Preview -> PreviewStep(s, vm, onCancel = close)
                is ImportStep.Handoff -> HandoffStep(s, vm, onCancel = close)
                ImportStep.Sending -> Progress(stringResource(R.string.import_sending), stringResource(R.string.import_sending_hint))
                is ImportStep.Failed -> FailedStep(
                    s,
                    onRetry = vm::retry,
                    onClose = close,
                    onBackToForm = if (vm.source == ImportSource.SUGGEST) vm::backToSuggestForm else null,
                )
                is ImportStep.SuggestForm -> SuggestFormStep(s, vm)
                is ImportStep.Suggesting -> SuggestingStep(s)
                is ImportStep.Review -> ReviewStep(s, vm)
                is ImportStep.Saved -> SavedStep(s.count, onClose)
            }
        }
    }
}

@Composable
private fun Progress(text: String, sub: String? = null, action: @Composable () -> Unit = {}) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator()
        Text(text, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        if (sub != null) Text(sub, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        action()
    }
}

@Composable
private fun CropStep(s: ImportStep.Crop, vm: ImportViewModel) {
    var rect by remember(s.image) { mutableStateOf(CropRect()) }
    Column(Modifier.fillMaxSize()) {
        Text(
            stringResource(R.string.crop_hint),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(16.dp),
        )
        CropEditor(
            image = s.image,
            rect = rect,
            onRect = { rect = it },
            contentDescription = stringResource(R.string.crop_image_desc),
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp),
        )
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(onClick = vm::rotate, modifier = Modifier.heightIn(min = KidTouchTarget)) {
                Icon(Icons.Filled.RotateRight, contentDescription = null)
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.crop_rotate))
            }
            BigButton(
                stringResource(R.string.crop_confirm),
                onClick = {
                    val px = rect.toPixels(s.image)
                    vm.onCropped(px.left, px.top, px.right, px.bottom)
                },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun PreviewStep(p: ImportStep.Preview, vm: ImportViewModel, onCancel: () -> Unit) {
    var editing by rememberSaveable { mutableStateOf(false) }
    val image = remember(p.redaction, p.extraBoxes) { vm.finalPreviewImage(p) }
    val isImage = p.mode is AiImportMode.Image
    val viaApp by vm.viaApp.collectAsStateWithLifecycle()
    if (isImage && editing) {
        RedactionEditor(
            image = image,
            lines = remember(p.redaction, p.extraBoxes) { vm.tappableLines(p) },
            onBox = vm::addManualBox,
            canUndo = p.extraBoxes.isNotEmpty(),
            onUndo = vm::undoManualBox,
            onDone = { editing = false },
        )
        return
    }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.preview_redacted, p.redaction.faces, p.redaction.personalData),
                style = MaterialTheme.typography.bodyLarge,
            )
            NoticeCard(
                title = stringResource(R.string.preview_title),
                short = stringResource(if (isImage) R.string.preview_image_short else R.string.preview_text_short),
                details = stringResource(if (isImage) R.string.preview_image_more else R.string.preview_text_more),
            )
        }
        if (isImage) {
            Row(
                Modifier.padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(onClick = { editing = true }, modifier = Modifier.heightIn(min = KidTouchTarget)) {
                    Icon(Icons.Filled.Brush, contentDescription = null)
                    Text(stringResource(R.string.preview_draw), modifier = Modifier.padding(start = 8.dp))
                }
                if (p.extraBoxes.isNotEmpty()) {
                    IconButton(onClick = vm::undoManualBox, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = stringResource(R.string.preview_undo))
                    }
                }
            }
            RedactionPreview(
                image = image,
                contentDescription = stringResource(R.string.preview_image_desc),
                modifier = Modifier.weight(1f).fillMaxWidth().padding(8.dp),
            )
        } else {
            Text(
                stringResource(R.string.preview_lines_hint),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(horizontal = 8.dp)) {
                itemsIndexed(p.redaction.lines) { i, line ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Checkbox(checked = i !in p.excludedLines, onCheckedChange = { vm.toggleLine(i) })
                        Text(line.text, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = onCancel, modifier = Modifier.heightIn(min = KidTouchTarget)) {
                Text(stringResource(R.string.action_cancel))
            }
            BigButton(
                stringResource(if (viaApp) R.string.preview_to_app else R.string.preview_send),
                onClick = vm::send,
                icon = Icons.Filled.Send,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun FailedStep(s: ImportStep.Failed, onRetry: () -> Unit, onClose: () -> Unit, onBackToForm: (() -> Unit)? = null) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Filled.Error, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(64.dp))
        Text(
            stringResource(s.messageRes),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        ErrorDetails(s.detail)
        if (s.canRetry) BigButton(stringResource(R.string.action_retry), onClick = onRetry)
        if (onBackToForm != null) TextButton(onClick = onBackToForm) { Text(stringResource(R.string.suggest_change)) }
        TextButton(onClick = onClose) { Text(stringResource(R.string.action_close)) }
    }
}

@Composable
private fun SavedStep(count: Int, onClose: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(64.dp))
        Text(
            pluralStringResource(R.plurals.import_saved, count, count),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
        )
        BigButton(stringResource(R.string.action_done), onClick = onClose)
    }
}

@Composable
private fun ReviewStep(s: ImportStep.Review, vm: ImportViewModel) {
    val batches by vm.batches.collectAsStateWithLifecycle()
    val target by vm.targetBatch.collectAsStateWithLifecycle()
    val newName by vm.newBatchName.collectAsStateWithLifecycle()
    val lang = vm.languagePair()
    val included = s.rows.count { it.include && it.isValid }
    var editing by rememberSaveable { mutableStateOf<Int?>(null) }
    var columns by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Text(stringResource(R.string.review_title), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.review_hint), style = MaterialTheme.typography.bodyMedium)
            }
            if (s.tier == ImportTier.SUGGESTED) {
                item {
                    NoticeCard(
                        title = stringResource(R.string.suggest_check_title),
                        short = stringResource(R.string.suggest_check_short),
                        kind = de.volab.app.ui.common.NoticeKind.WARNING,
                    )
                    ReportButton(s, vm)
                }
            }
            s.tier?.let { tier ->
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(
                                when (tier) {
                                    ImportTier.OFFLINE -> R.string.review_tier_offline
                                    ImportTier.ON_DEVICE_AI -> R.string.review_tier_ondevice
                                    ImportTier.ONLINE -> R.string.review_tier_online
                                    ImportTier.SUGGESTED -> R.string.review_tier_suggested
                                },
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                        )
                        if (s.offline != null && s.offline.layout.columns.size >= 2) {
                            TextButton(onClick = { columns = true }) {
                                Icon(Icons.Filled.ViewColumn, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.review_columns))
                            }
                        }
                    }
                }
            }
            if (s.rows.any { it.lowConfidence }) {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = LowConfidenceColor)) {
                        Text(stringResource(R.string.review_low_confidence), modifier = Modifier.padding(12.dp), color = Color.Black)
                    }
                }
            }
            item {
                BatchPicker(batches, target, newName, onTarget = { vm.targetBatch.value = it }, onNewName = { vm.newBatchName.value = it })
            }
            if (s.swappedHint) {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.review_swapped_hint), modifier = Modifier.weight(1f))
                            TextButton(onClick = vm::swapColumns) { Text(stringResource(R.string.review_swap)) }
                        }
                    }
                }
            }
            val fixes = s.rows.count { it.hasSpellingHint }
            if (fixes > 0) {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Spellcheck, contentDescription = null)
                            Spacer(Modifier.size(8.dp))
                            Text(pluralStringResource(R.plurals.review_spelling_summary, fixes, fixes), modifier = Modifier.weight(1f))
                            TextButton(onClick = vm::applyAllFixes) { Text(stringResource(R.string.review_apply_all)) }
                        }
                    }
                }
            }
            item {
                TableHeader(
                    sourceLabel = lang?.let { Languages.displayName(it.sourceLocale) } ?: "",
                    targetLabel = lang?.let { Languages.displayName(it.targetLocale) } ?: "",
                    onSwap = vm::swapColumns,
                )
            }
            itemsIndexed(s.rows, key = { _, r -> r.key }) { _, row ->
                ReviewTableRow(row, onToggle = { vm.toggleInclude(row.key) }, onClick = { editing = row.key })
                HorizontalDivider()
            }
        }
        if (columns && s.offline != null) {
            ColumnsDialog(
                offline = s.offline,
                current = s.mapping,
                onApply = {
                    columns = false
                    vm.remapColumns(it)
                },
                onDismiss = { columns = false },
            )
        }
        val editRow = s.rows.firstOrNull { it.key == editing }
        if (editRow != null) {
            val index = s.rows.indexOf(editRow)
            RowEditDialog(
                row = editRow,
                sourceLabel = lang?.let { Languages.displayName(it.sourceLocale) } ?: "",
                targetLabel = lang?.let { Languages.displayName(it.targetLocale) } ?: "",
                canMerge = index < s.rows.lastIndex,
                onSave = {
                    vm.saveRow(it)
                    editing = null
                },
                onDelete = {
                    vm.deleteRow(editRow.key)
                    editing = null
                },
                onMerge = {
                    vm.mergeWithNext(editRow.key)
                    editing = null
                },
                onDismiss = { editing = null },
            )
        }
        Row(Modifier.fillMaxWidth().padding(16.dp)) {
            BigButton(
                pluralStringResource(R.plurals.review_save, included, included),
                onClick = vm::save,
                enabled = included > 0 && (target != NO_ID || newName.isNotBlank() || batches.isEmpty()),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun BatchPicker(batches: List<BatchEntity>, target: Long, newName: String, onTarget: (Long) -> Unit, onNewName: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.review_target_batch), style = MaterialTheme.typography.titleSmall)
        Column {
            OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth().heightIn(min = KidTouchTarget)) {
                Text(batches.firstOrNull { it.id == target }?.name ?: stringResource(R.string.review_new_batch))
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                batches.forEach { b ->
                    DropdownMenuItem(text = { Text(b.name) }, onClick = {
                        onTarget(b.id)
                        open = false
                    })
                }
                DropdownMenuItem(text = { Text(stringResource(R.string.review_new_batch)) }, onClick = {
                    onTarget(NO_ID)
                    open = false
                })
            }
        }
        if (target == NO_ID) {
            OutlinedTextField(
                value = newName,
                onValueChange = onNewName,
                label = { Text(stringResource(R.string.batch_name_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun TableHeader(sourceLabel: String, targetLabel: String, onSwap: () -> Unit) {
    // Same column weights as the rows, so the headers line up; the swap button floats on the right.
    androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.width(48.dp))
            Text(sourceLabel, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            Text(targetLabel, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f).padding(end = 48.dp))
        }
        IconButton(onClick = onSwap) {
            Icon(Icons.Filled.SwapHoriz, contentDescription = stringResource(R.string.review_swap))
        }
    }
    HorizontalDivider(thickness = 2.dp)
}

/** One compact table row: checkbox | source | target. Tap the row to edit it. */
@Composable
private fun ReviewTableRow(row: ReviewRow, onToggle: () -> Unit, onClick: () -> Unit) {
    val dim = !row.include
    val textColor = if (dim) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
    val editLabel = stringResource(R.string.review_edit_row)
    val unsure = stringResource(R.string.review_low_row)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .then(if (row.lowConfidence) Modifier.background(LowConfidenceColor.copy(alpha = 0.6f)) else Modifier)
            .semantics { if (row.lowConfidence) stateDescription = unsure }
            .clickable(onClickLabel = editLabel, onClick = onClick)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = row.include, onCheckedChange = { onToggle() })
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(row.source.ifBlank { "–" }, color = textColor, style = MaterialTheme.typography.bodyLarge)
            SpellingHint(row.sourceFix)
        }
        Column(Modifier.weight(1f).padding(end = 4.dp)) {
            Text(row.target.ifBlank { "–" }, color = textColor, style = MaterialTheme.typography.bodyLarge)
            SpellingHint(row.targetFix)
            if (row.alternatives.isNotBlank()) {
                Text(row.alternatives, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (row.duplicate) {
                Text(
                    stringResource(R.string.review_duplicate),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
        }
    }
}

@Composable
private fun SpellingHint(fix: String) {
    if (fix.isEmpty()) return
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            Icons.Filled.Spellcheck,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.tertiary,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(4.dp))
        Text(
            stringResource(R.string.review_spelling, fix),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.tertiary,
        )
    }
}

@Composable
private fun RowEditDialog(
    row: ReviewRow,
    sourceLabel: String,
    targetLabel: String,
    canMerge: Boolean,
    onSave: (ReviewRow) -> Unit,
    onDelete: () -> Unit,
    onMerge: () -> Unit,
    onDismiss: () -> Unit,
) {
    var draft by remember(row.key) { mutableStateOf(row) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.review_edit_row)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    draft.source,
                    { draft = draft.copy(source = it) },
                    label = { Text(sourceLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                FixSuggestion(draft.sourceFix) { draft = draft.copy(source = draft.sourceFix, sourceFix = "") }
                OutlinedTextField(
                    draft.target,
                    { draft = draft.copy(target = it) },
                    label = { Text(targetLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                FixSuggestion(draft.targetFix) { draft = draft.copy(target = draft.targetFix, targetFix = "") }
                OutlinedTextField(
                    draft.alternatives,
                    { draft = draft.copy(alternatives = it) },
                    label = { Text(stringResource(R.string.vocab_alternatives)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    draft.notes,
                    { draft = draft.copy(notes = it) },
                    label = { Text(stringResource(R.string.vocab_notes)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = draft.include, onCheckedChange = { draft = draft.copy(include = it) })
                    Text(stringResource(R.string.review_include))
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    if (canMerge) {
                        OutlinedButton(onClick = onMerge, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Filled.MergeType, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.review_merge_short))
                        }
                    }
                    OutlinedButton(onClick = onDelete, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Filled.Delete, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.action_delete))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(draft) }, enabled = draft.isValid) { Text(stringResource(R.string.action_done)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun FixSuggestion(fix: String, onApply: () -> Unit) {
    if (fix.isEmpty()) return
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
        Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Spellcheck, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.review_spelling, fix), modifier = Modifier.weight(1f))
            TextButton(onClick = onApply) { Text(stringResource(R.string.review_apply_fix)) }
        }
    }
}

/** Soft yellow: readable in light and dark theme because the text on it is forced dark. */
private val LowConfidenceColor = Color(0xFFFFF0A8)

/** Lets the user decide which detected column is the word and which the translation (Addendum 01 §3). */
@Composable
private fun ColumnsDialog(offline: OfflineResult, current: ColumnMapping?, onApply: (ColumnMapping) -> Unit, onDismiss: () -> Unit) {
    val text = offline.layout.textColumns
    var source by rememberSaveable { mutableStateOf(current?.source ?: text.getOrNull(0)?.index ?: -1) }
    var target by rememberSaveable { mutableStateOf(current?.target ?: text.getOrNull(1)?.index ?: -1) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.columns_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.columns_hint), style = MaterialTheme.typography.bodyMedium)
                offline.layout.columns.forEachIndexed { n, col ->
                    Column {
                        Text(stringResource(R.string.column_n, n + 1), style = MaterialTheme.typography.titleSmall)
                        Text(col.sample.ifEmpty { "–" }, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                        when (col.kind) {
                            ColumnKind.TEXT -> {
                                val roles = listOf(R.string.column_role_source, R.string.column_role_target, R.string.column_role_ignore)
                                val selected = when (col.index) {
                                    source -> 0
                                    target -> 1
                                    else -> 2
                                }
                                // Chips wrap at large font sizes; three segmented buttons cut "Übersetzung" in half.
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    roles.forEachIndexed { i, label ->
                                        FilterChip(
                                            selected = selected == i,
                                            onClick = {
                                                when (i) {
                                                    // Picking a role for a column takes it from the other one (swap).
                                                    0 -> {
                                                        if (target == col.index) target = source
                                                        source = col.index
                                                    }
                                                    1 -> {
                                                        if (source == col.index) source = target
                                                        target = col.index
                                                    }
                                                    else -> {
                                                        if (source == col.index) source = -1
                                                        if (target == col.index) target = -1
                                                    }
                                                }
                                            },
                                            label = { Text(stringResource(label)) },
                                            modifier = Modifier.semantics { role = Role.RadioButton },
                                        )
                                    }
                                }
                            }
                            ColumnKind.PHONETIC -> KindNote(R.string.column_kind_phonetic)
                            ColumnKind.EXAMPLE -> KindNote(R.string.column_kind_example)
                            ColumnKind.NUMBER -> KindNote(R.string.column_kind_number)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onApply(ColumnMapping(source, target)) },
                enabled = source >= 0 && target >= 0 && source != target,
            ) { Text(stringResource(R.string.action_done)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun KindNote(res: Int) {
    Text(stringResource(res), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
