package de.volab.app.ui.share

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.volab.app.Features
import de.volab.app.R
import de.volab.app.share.QrTransfer
import de.volab.app.share.ShareReceiver
import de.volab.app.ui.common.BigButton
import de.volab.app.ui.common.KidTouchTarget
import de.volab.app.ui.common.NoticeCard
import de.volab.app.ui.common.NoticeKind
import de.volab.app.ui.common.VoTopBar
import de.volab.app.ui.common.rememberParentHurdle
import de.volab.app.ui.duel.IsolationHint
import de.volab.app.ui.duel.LOCAL_NETWORK_PERMISSION
import de.volab.app.ui.duel.elapsedAtLeast
import de.volab.app.ui.duel.localNetworkGranted
import de.volab.app.ui.duel.openAppSettings

@Composable
fun ShareReceiveScreen(onClose: () -> Unit, onOpenLanguage: (Long) -> Unit, viewModel: ShareReceiveViewModel = hiltViewModel()) {
    val step by viewModel.step.collectAsStateWithLifecycle()
    BackHandler { if (!viewModel.back()) onClose() }
    Scaffold(topBar = {
        VoTopBar(stringResource(R.string.share_receive_title), onBack = { if (!viewModel.back()) onClose() })
    }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (step) {
                ReceiveStep.CHOOSE -> ReceiveChoose(viewModel)
                ReceiveStep.SCAN -> ReceiveScan(viewModel)
                ReceiveStep.WIFI_LIST -> ReceiveWifiList(viewModel)
                ReceiveStep.WIFI_WAIT -> ReceiveWifiWait(viewModel)
                ReceiveStep.PREVIEW -> ReceivePreviewPane(viewModel)
                ReceiveStep.DONE -> ReceiveDone(viewModel, onClose, onOpenLanguage)
            }
        }
    }
}

@Composable
private fun ReceiveChoose(viewModel: ShareReceiveViewModel) {
    val context = LocalContext.current
    val hurdle = rememberParentHurdle()
    var denied by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        denied = !ok
        if (ok) viewModel.startBrowse()
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(stringResource(R.string.share_receive_intro), style = MaterialTheme.typography.bodyLarge)
        BigButton(
            stringResource(R.string.share_receive_scan),
            onClick = viewModel::startScan,
            icon = Icons.Filled.QrCodeScanner,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(stringResource(R.string.share_receive_scan_hint), style = MaterialTheme.typography.bodyMedium)
        FromImages(viewModel)
        if (Features.WIFI_SHARE) {
            OutlinedButton(
                onClick = { if (localNetworkGranted(context)) viewModel.startBrowse() else launcher.launch(LOCAL_NETWORK_PERMISSION) },
                modifier = Modifier.fillMaxWidth().heightIn(min = KidTouchTarget),
            ) {
                Icon(Icons.Filled.Wifi, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.share_receive_wifi))
            }
            Text(stringResource(R.string.share_receive_wifi_hint), style = MaterialTheme.typography.bodyMedium)
            if (denied) {
                Text(stringResource(R.string.duel_permission_denied), color = MaterialTheme.colorScheme.error)
                TextButton(onClick = {
                    hurdle.guard { openAppSettings(context) }
                }) { Text(stringResource(R.string.duel_permission_settings)) }
            }
        }
    }
}

/** Codes that came as pictures (e-mail, messenger): pick them, they are read on the device. */
@Composable
private fun FromImages(viewModel: ShareReceiveViewModel) {
    val busy by viewModel.imagesBusy.collectAsStateWithLifecycle()
    val empty by viewModel.imagesEmpty.collectAsStateWithLifecycle()
    val state by viewModel.scan.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(QrTransfer.MAX_PARTS)) {
        viewModel.readImages(it)
    }
    OutlinedButton(
        onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
        enabled = !busy,
        modifier = Modifier.fillMaxWidth().heightIn(min = KidTouchTarget),
    ) {
        Icon(Icons.Filled.Image, contentDescription = null)
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.share_receive_images))
    }
    Text(stringResource(R.string.share_receive_images_hint), style = MaterialTheme.typography.bodyMedium)
    when {
        busy -> CircularProgressIndicator(Modifier.size(32.dp))
        empty -> Text(stringResource(R.string.share_images_none), color = MaterialTheme.colorScheme.error)
    }
    when (val s = state) {
        is QrTransfer.Collector.State.Progress -> Text(
            stringResource(R.string.share_scan_progress, s.have, s.total) + ". " +
                stringResource(R.string.share_scan_missing, s.missing.joinToString(", ")) + " " +
                stringResource(R.string.share_images_more),
            style = MaterialTheme.typography.titleMedium,
        )
        QrTransfer.Collector.State.Invalid -> Text(stringResource(R.string.share_scan_invalid), color = MaterialTheme.colorScheme.error)
        else -> Unit
    }
}

@Composable
private fun ReceiveScan(viewModel: ShareReceiveViewModel) {
    val state by viewModel.scan.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize()) {
        viewModel.scanner.Scanner(onCode = viewModel::onCode, modifier = Modifier.fillMaxSize())
        Card(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(16.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (val s = state) {
                    QrTransfer.Collector.State.Empty -> Text(stringResource(R.string.share_scan_point))
                    is QrTransfer.Collector.State.Progress -> {
                        Text(stringResource(R.string.share_scan_progress, s.have, s.total), style = MaterialTheme.typography.titleMedium)
                        LinearProgressIndicator(progress = { s.have.toFloat() / s.total }, modifier = Modifier.fillMaxWidth())
                        if (s.missing.size <= MAX_MISSING_SHOWN) {
                            Text(stringResource(R.string.share_scan_missing, s.missing.joinToString(", ")))
                        }
                    }
                    is QrTransfer.Collector.State.Done -> CircularProgressIndicator()
                    QrTransfer.Collector.State.Invalid -> {
                        Text(stringResource(R.string.share_scan_invalid), color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = viewModel::rescan) { Text(stringResource(R.string.share_scan_again)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReceiveWifiList(viewModel: ShareReceiveViewModel) {
    val browse by viewModel.browse.collectAsStateWithLifecycle()
    val showHint = elapsedAtLeast(viewModel.clock, browse.since, ISOLATION_HINT_MS) && browse.hosts.isEmpty()
    // Like the duel search: no frozen app, no stale list after the screen was off.
    de.volab.app.ui.learn.KeepScreenOn(true)
    de.volab.app.ui.learn.OnReturnToForeground { viewModel.startBrowse() }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(24.dp))
                Spacer(Modifier.width(12.dp))
                Text(stringResource(R.string.share_receive_searching), style = MaterialTheme.typography.bodyLarge)
            }
        }
        if (browse.error != null) {
            item { Text(stringResource(R.string.share_wifi_failed), color = MaterialTheme.colorScheme.error) }
        }
        items(browse.hosts, key = { it.key }) { h ->
            Card(onClick = { viewModel.join(h) }, modifier = Modifier.fillMaxWidth().testTag("share_host")) {
                ListItem(
                    leadingContent = { Icon(Icons.Filled.Wifi, contentDescription = null) },
                    headlineContent = { Text(h.deviceName) },
                    supportingContent = {
                        Text(
                            listOfNotNull(
                                h.title.ifBlank { null },
                                if (h.words > 0) pluralStringResource(R.plurals.share_words, h.words, h.words) else null,
                            ).joinToString(" · "),
                        )
                    },
                )
            }
        }
        if (showHint) item { IsolationHint() }
    }
}

@Composable
private fun ReceiveWifiWait(viewModel: ShareReceiveViewModel) {
    de.volab.app.ui.learn.KeepScreenOn(true)
    val state by viewModel.waiting.collectAsStateWithLifecycle()
    val sender by viewModel.sender.collectAsStateWithLifecycle()
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        when (val s = state) {
            is ShareReceiver.State.Failed -> {
                Text(
                    stringResource(
                        when (s.reason) {
                            ShareReceiver.Reason.VERSION -> R.string.share_fail_version
                            ShareReceiver.Reason.BUSY -> R.string.share_fail_busy
                            ShareReceiver.Reason.LEFT -> R.string.share_fail_left
                            ShareReceiver.Reason.INVALID -> R.string.share_scan_invalid
                            else -> R.string.share_wifi_failed
                        },
                    ),
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.error,
                )
                BigButton(stringResource(R.string.share_search_again), onClick = { viewModel.back() })
            }
            else -> {
                CircularProgressIndicator()
                Text(
                    stringResource(R.string.share_receive_wait, sender?.deviceName.orEmpty()),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }
    }
}

@Composable
private fun ReceivePreviewPane(viewModel: ShareReceiveViewModel) {
    val p by viewModel.preview.collectAsStateWithLifecycle()
    val preview = p ?: return
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            if (preview.from != null) {
                stringResource(R.string.share_preview_from, preview.from)
            } else {
                stringResource(R.string.share_preview_qr)
            },
            style = MaterialTheme.typography.titleLarge,
        )
        Text(
            wordsInLists(preview.pkg.wordCount, preview.pkg.lists.size),
            style = MaterialTheme.typography.titleMedium,
        )
        preview.pkg.lists.forEach { l ->
            Text("• ${l.name}: ${pluralStringResource(R.plurals.share_words, l.words.size, l.words.size)}")
        }
        Text(stringResource(R.string.share_preview_language), style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            preview.targets.forEach { l ->
                FilterChip(
                    selected = preview.languageId == l.id,
                    onClick = { viewModel.chooseLanguage(l.id) },
                    label = { Text(l.displayName) },
                )
            }
            FilterChip(
                selected = preview.languageId == null,
                onClick = { viewModel.chooseLanguage(null) },
                label = { Text(stringResource(R.string.duel_save_new_language, preview.newLanguageName)) },
            )
        }
        Text(
            pluralStringResource(R.plurals.share_preview_new, preview.plan.newWords, preview.plan.newWords) +
                if (preview.plan.duplicates > 0) {
                    " " + pluralStringResource(R.plurals.share_preview_dupes, preview.plan.duplicates, preview.plan.duplicates)
                } else {
                    ""
                },
        )
        if (preview.plan.lists.any { it.existingBatchId != null }) {
            Text(stringResource(R.string.share_preview_merge), style = MaterialTheme.typography.bodyMedium)
        }
        NoticeCard(
            title = stringResource(R.string.share_preview_check_title),
            short = stringResource(R.string.share_preview_check),
            kind = NoticeKind.INFO,
        )
        BigButton(
            stringResource(R.string.duel_save_words),
            onClick = { viewModel.save() },
            enabled = preview.plan.newWords > 0,
            modifier = Modifier.fillMaxWidth().testTag("share_save"),
        )
        OutlinedButton(onClick = viewModel::discard, modifier = Modifier.fillMaxWidth().heightIn(min = KidTouchTarget)) {
            Text(stringResource(R.string.share_discard))
        }
    }
}

@Composable
private fun ReceiveDone(viewModel: ShareReceiveViewModel, onClose: () -> Unit, onOpenLanguage: (Long) -> Unit) {
    val r by viewModel.result.collectAsStateWithLifecycle()
    val result = r ?: return
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Text(
            pluralStringResource(R.plurals.share_done, result.saved, result.saved, result.languageName),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
        )
        BigButton(stringResource(R.string.share_open_language), onClick = { onOpenLanguage(result.languageId) })
        TextButton(onClick = onClose) { Text(stringResource(R.string.action_close)) }
    }
}

private const val MAX_MISSING_SHOWN = 8
private const val ISOLATION_HINT_MS = 10_000L
