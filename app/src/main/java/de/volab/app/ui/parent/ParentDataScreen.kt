package de.volab.app.ui.parent

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import de.volab.app.R
import de.volab.app.data.db.LearnerEntity
import de.volab.app.data.repo.DataWiper
import de.volab.app.data.repo.LibraryRepository
import de.volab.app.domain.backup.BackupError
import de.volab.app.domain.backup.BackupFile
import de.volab.app.domain.backup.BackupService
import de.volab.app.domain.backup.ImportStrategy
import de.volab.app.domain.backup.summary
import de.volab.app.ui.common.ConfirmDialog
import de.volab.app.ui.common.NoticeCard
import de.volab.app.ui.common.NoticeKind
import de.volab.app.ui.common.SectionTitle
import de.volab.app.ui.common.VoTopBar
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface DataStatus {
    data object Idle : DataStatus

    data object Busy : DataStatus

    data class Message(val text: String) : DataStatus
}

@HiltViewModel
class ParentDataViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    library: LibraryRepository,
    private val backup: BackupService,
    private val wiper: DataWiper,
    private val saved: SavedStateHandle,
) : ViewModel() {
    val learners: StateFlow<List<LearnerEntity>> = library.observeLearners().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _status = MutableStateFlow<DataStatus>(DataStatus.Idle)
    val status: StateFlow<DataStatus> = _status

    /** Backup read from a file, waiting for the merge/replace decision. */
    private val _pending = MutableStateFlow<BackupFile?>(null)
    val pending: StateFlow<BackupFile?> = _pending

    /**
     * Which learner the file picker exports. Kept in the saved state: Android may end the app while the picker is
     * open, and the export must not turn into "everyone" afterwards (audit L12).
     */
    var exportLearnerId: Long?
        get() = saved.get<Long>(EXPORT_KEY)
        set(value) {
            saved[EXPORT_KEY] = value
        }

    fun export(uri: Uri?) {
        if (uri == null) return
        val learnerId = exportLearnerId
        viewModelScope.launch {
            _status.value = DataStatus.Busy
            _status.value = runCatching {
                val file = backup.snapshot(learnerId)
                context.contentResolver.openOutputStream(uri)!!.use { backup.writeZip(file, it) }
                file.summary()
            }.fold(
                onSuccess = { DataStatus.Message(context.resources.getQuantityString(R.plurals.data_export_done, it.vocab, it.vocab)) },
                onFailure = { DataStatus.Message(context.getString(R.string.data_export_failed)) },
            )
        }
    }

    fun read(uri: Uri?) {
        if (uri == null) return
        viewModelScope.launch {
            _status.value = DataStatus.Busy
            runCatching { context.contentResolver.openInputStream(uri)!!.use { backup.readZip(it) } }
                .onSuccess {
                    _pending.value = it
                    _status.value = DataStatus.Idle
                }
                .onFailure { e ->
                    _status.value = DataStatus.Message(
                        context.getString(
                            when (e) {
                                is BackupError.TooNew -> R.string.data_import_too_new
                                is BackupError.NotABackup -> R.string.data_import_not_backup
                                else -> R.string.data_import_corrupt
                            },
                        ),
                    )
                }
        }
    }

    fun applyImport(strategy: ImportStrategy) {
        val file = _pending.value ?: return
        _pending.value = null
        viewModelScope.launch {
            _status.value = DataStatus.Busy
            _status.value = runCatching { backup.import(file, strategy) }.fold(
                onSuccess = { DataStatus.Message(context.getString(R.string.data_import_done, it.vocabAdded, it.vocabSkipped)) },
                onFailure = { DataStatus.Message(context.getString(R.string.data_import_corrupt)) },
            )
        }
    }

    fun cancelImport() {
        _pending.value = null
    }

    fun wipe(onDone: () -> Unit) = viewModelScope.launch {
        wiper.wipeEverything()
        onDone()
    }

    fun fileName(learner: LearnerEntity?): String {
        val date = LocalDate.now()
        val who = learner?.name?.replace(Regex("[^\\p{L}\\p{Nd}]"), "") ?: context.getString(R.string.data_file_all)
        return "VoLab-$who-$date.zip"
    }

    private companion object {
        const val EXPORT_KEY = "export_learner_id"
    }
}

@Composable
fun ParentDataScreen(onBack: () -> Unit, onWiped: () -> Unit, vm: ParentDataViewModel = hiltViewModel()) {
    val learners by vm.learners.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
    val pending by vm.pending.collectAsStateWithLifecycle()
    var wipeStep by rememberSaveable { mutableIntStateOf(0) }
    var confirmReplace by rememberSaveable { mutableStateOf(false) }

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { vm.export(it) }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { vm.read(it) }

    Scaffold(topBar = { VoTopBar(stringResource(R.string.parent_data), onBack = onBack) }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (val s = status) {
                DataStatus.Busy -> CircularProgressIndicator()
                is DataStatus.Message -> Text(
                    s.text,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.semantics {
                        liveRegion =
                            LiveRegionMode.Polite
                    },
                )
                DataStatus.Idle -> Unit
            }
            SectionTitle(stringResource(R.string.data_export_title), Modifier.padding(0.dp))
            NoticeCard(
                title = stringResource(R.string.data_export_notice_title),
                short = stringResource(R.string.data_export_notice),
                details = stringResource(R.string.data_export_notice_more),
                kind = NoticeKind.INFO,
            )
            Button(
                onClick = {
                    vm.exportLearnerId = null
                    exporter.launch(vm.fileName(null))
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                enabled = learners.isNotEmpty(),
            ) { Text(stringResource(R.string.data_export_all)) }
            learners.forEach { l ->
                OutlinedButton(
                    onClick = {
                        vm.exportLearnerId = l.id
                        exporter.launch(vm.fileName(l))
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                ) { Text(stringResource(R.string.data_export_one, l.name)) }
            }
            HorizontalDivider()
            SectionTitle(stringResource(R.string.data_import_title), Modifier.padding(0.dp))
            Text(stringResource(R.string.data_import_hint), style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(
                onClick = { importer.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            ) { Text(stringResource(R.string.data_import_pick)) }
            HorizontalDivider()
            SectionTitle(stringResource(R.string.data_delete_title), Modifier.padding(0.dp))
            Text(stringResource(R.string.data_delete_hint), style = MaterialTheme.typography.bodyMedium)
            if (de.volab.app.Features.SYNC) {
                Text(stringResource(R.string.data_delete_sync_hint), style = MaterialTheme.typography.bodyMedium)
            }
            OutlinedButton(onClick = { wipeStep = 1 }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                Text(stringResource(R.string.data_delete_all), color = MaterialTheme.colorScheme.error)
            }
        }
    }

    pending?.let { file ->
        val sum = file.summary()
        AlertDialog(
            onDismissRequest = vm::cancelImport,
            title = { Text(stringResource(R.string.data_import_preview_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.data_import_preview, sum.learners, sum.languages, sum.batches, sum.vocab))
                    Text(file.learners.joinToString(", ") { it.name }, style = MaterialTheme.typography.bodyMedium)
                    Text(stringResource(R.string.data_import_merge_desc), style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.data_import_replace_desc), style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(onClick = { vm.applyImport(ImportStrategy.MERGE) }) { Text(stringResource(R.string.data_import_merge)) }
            },
            dismissButton = {
                Column {
                    TextButton(onClick = { confirmReplace = true }) {
                        Text(stringResource(R.string.data_import_replace), color = MaterialTheme.colorScheme.error)
                    }
                    TextButton(onClick = vm::cancelImport) { Text(stringResource(R.string.action_cancel)) }
                }
            },
        )
    }
    if (confirmReplace) {
        ConfirmDialog(
            title = stringResource(R.string.data_import_replace),
            text = stringResource(R.string.data_import_replace_confirm),
            confirmLabel = stringResource(R.string.data_import_replace),
            destructive = true,
            onConfirm = {
                confirmReplace = false
                vm.applyImport(ImportStrategy.REPLACE)
            },
            onDismiss = { confirmReplace = false },
        )
    }
    if (wipeStep == 1) {
        ConfirmDialog(
            title = stringResource(R.string.data_delete_all),
            text = stringResource(R.string.data_delete_confirm1),
            confirmLabel = stringResource(R.string.action_continue),
            destructive = true,
            onConfirm = { wipeStep = 2 },
            onDismiss = { wipeStep = 0 },
        )
    } else if (wipeStep == 2) {
        ConfirmDialog(
            title = stringResource(R.string.data_delete_all),
            text = stringResource(R.string.data_delete_confirm2),
            confirmLabel = stringResource(R.string.data_delete_final),
            destructive = true,
            onConfirm = {
                wipeStep = 0
                vm.wipe(onWiped)
            },
            onDismiss = { wipeStep = 0 },
        )
    }
}
