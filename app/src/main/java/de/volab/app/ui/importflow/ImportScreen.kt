package de.volab.app.ui.importflow

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.MergeType
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.volab.app.R
import de.volab.app.data.db.BatchEntity
import de.volab.app.domain.ai.AiImportMode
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
                is ImportStep.Preview -> PreviewStep(s, vm, onCancel = close)
                ImportStep.Sending -> Progress(stringResource(R.string.import_sending), stringResource(R.string.import_sending_hint))
                is ImportStep.Failed -> FailedStep(s, onRetry = vm::retry, onClose = close)
                is ImportStep.Review -> ReviewStep(s, vm)
                is ImportStep.Saved -> SavedStep(s.count, onClose)
            }
        }
    }
}

@Composable
private fun Progress(text: String, sub: String? = null) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator()
        Text(text, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        if (sub != null) Text(sub, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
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
    var drawMode by rememberSaveable { mutableStateOf(false) }
    val image = remember(p.redaction, p.extraBoxes) { vm.finalPreviewImage(p) }
    val isImage = p.mode is AiImportMode.Image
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
                FilterChip(
                    selected = drawMode,
                    onClick = { drawMode = !drawMode },
                    label = { Text(stringResource(R.string.preview_draw)) },
                    leadingIcon = { Icon(Icons.Filled.Brush, contentDescription = null) },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
                if (p.extraBoxes.isNotEmpty()) {
                    IconButton(onClick = vm::undoManualBox, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = stringResource(R.string.preview_undo))
                    }
                }
            }
            RedactionPreview(
                image = image,
                drawMode = drawMode,
                onBox = vm::addManualBox,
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
            BigButton(stringResource(R.string.preview_send), onClick = vm::send, icon = Icons.Filled.Send, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun FailedStep(s: ImportStep.Failed, onRetry: () -> Unit, onClose: () -> Unit) {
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
    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(stringResource(R.string.review_title), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.review_hint), style = MaterialTheme.typography.bodyMedium)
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
            item {
                OutlinedButton(onClick = vm::swapColumns) {
                    Icon(Icons.Filled.SwapHoriz, contentDescription = null)
                    Spacer(Modifier.size(8.dp))
                    Text(stringResource(R.string.review_swap))
                }
            }
            itemsIndexed(s.rows, key = { _, r -> r.key }) { i, row ->
                ReviewRowCard(
                    row = row,
                    sourceLabel = lang?.let { Languages.displayName(it.sourceLocale) } ?: "",
                    targetLabel = lang?.let { Languages.displayName(it.targetLocale) } ?: "",
                    canMerge = i < s.rows.lastIndex,
                    onChange = vm::editRow,
                    onDelete = { vm.deleteRow(row.key) },
                    onMerge = { vm.mergeWithNext(row.key) },
                )
            }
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
private fun ReviewRowCard(
    row: ReviewRow,
    sourceLabel: String,
    targetLabel: String,
    canMerge: Boolean,
    onChange: (ReviewRow) -> Unit,
    onDelete: () -> Unit,
    onMerge: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (row.include) {
                MaterialTheme.colorScheme.surfaceContainerHigh
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
        ),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = row.include, onCheckedChange = { onChange(row.copy(include = it)) })
                Text(
                    if (row.duplicate) stringResource(R.string.review_duplicate) else stringResource(R.string.review_include),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (row.duplicate) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                if (canMerge) {
                    IconButton(onClick = onMerge, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Filled.MergeType, contentDescription = stringResource(R.string.review_merge))
                    }
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.action_delete))
                }
            }
            OutlinedTextField(row.source, {
                onChange(row.copy(source = it))
            }, label = { Text(sourceLabel) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(row.target, {
                onChange(row.copy(target = it))
            }, label = { Text(targetLabel) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(
                row.alternatives,
                { onChange(row.copy(alternatives = it)) },
                label = { Text(stringResource(R.string.vocab_alternatives)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            if (row.notes.isNotBlank()) {
                OutlinedTextField(row.notes, {
                    onChange(row.copy(notes = it))
                }, label = { Text(stringResource(R.string.vocab_notes)) }, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}
