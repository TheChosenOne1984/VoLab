package de.volab.app.ui.share

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import de.volab.app.Features
import de.volab.app.R
import de.volab.app.share.ShareSender
import de.volab.app.ui.common.Avatar
import de.volab.app.ui.common.BigButton
import de.volab.app.ui.common.KidTouchTarget
import de.volab.app.ui.common.NoticeCard
import de.volab.app.ui.common.NoticeKind
import de.volab.app.ui.common.VoTopBar
import de.volab.app.ui.common.rememberParentHurdle
import de.volab.app.ui.duel.LOCAL_NETWORK_PERMISSION
import de.volab.app.ui.duel.localNetworkGranted
import de.volab.app.ui.duel.openAppSettings
import kotlinx.coroutines.delay

@Composable
fun ShareSendScreen(onClose: () -> Unit, viewModel: ShareSendViewModel = hiltViewModel()) {
    val step by viewModel.step.collectAsStateWithLifecycle()
    BackHandler(enabled = step != SendStep.CHOOSE) { viewModel.back() }
    val back = { if (step == SendStep.CHOOSE) onClose() else viewModel.back() }
    Scaffold(topBar = { VoTopBar(stringResource(R.string.share_send_title), onBack = back) }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (step) {
                SendStep.CHOOSE -> SendChoose(viewModel)
                SendStep.QR -> SendQr(viewModel)
                SendStep.WIFI -> SendWifi(viewModel)
            }
        }
    }
}

@Composable
private fun SendChoose(viewModel: ShareSendViewModel) {
    val context = LocalContext.current
    val hurdle = rememberParentHurdle()
    val batches by viewModel.batches.collectAsStateWithLifecycle()
    val selection by viewModel.selection.collectAsStateWithLifecycle()
    val notes by viewModel.withNotes.collectAsStateWithLifecycle()
    val summary by viewModel.summary.collectAsStateWithLifecycle()
    var denied by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        denied = !ok
        if (ok) viewModel.startWifi()
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(stringResource(R.string.share_send_intro), style = MaterialTheme.typography.bodyLarge)
        Text(stringResource(R.string.share_send_lists), style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            FilterChip(
                selected = selection.isEmpty(),
                onClick = { viewModel.toggle(null) },
                label = { Text(stringResource(R.string.share_send_all_lists)) },
            )
            batches.forEach { b ->
                FilterChip(
                    selected = b.id in selection,
                    onClick = { viewModel.toggle(b.id) },
                    label = { Text("${b.name} (${b.vocabCount})") },
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.share_send_notes), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.share_send_notes_hint), style = MaterialTheme.typography.bodyMedium)
            }
            Switch(checked = notes, onCheckedChange = viewModel::setWithNotes, modifier = Modifier.testTag("share_notes"))
        }
        val s = summary
        if (s == null) {
            CircularProgressIndicator()
        } else {
            Text(
                if (s.words == 0) {
                    stringResource(R.string.share_send_nothing)
                } else {
                    wordsInLists(s.words, s.lists)
                },
                style = MaterialTheme.typography.titleMedium,
            )
            if (s.tooMany) Text(stringResource(R.string.share_send_too_many), color = MaterialTheme.colorScheme.error)
            BigButton(
                stringResource(R.string.share_send_qr),
                onClick = { viewModel.showQr() },
                icon = Icons.Filled.QrCode2,
                enabled = s.canSend && s.qrCodes > 0,
                modifier = Modifier.fillMaxWidth(),
            )
            if (s.canSend) {
                Text(
                    if (s.qrCodes > 0) {
                        pluralStringResource(R.plurals.share_qr_count, s.qrCodes, s.qrCodes)
                    } else {
                        stringResource(R.string.share_qr_too_many)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (s.canSend && s.qrCodes > 0) ShareAsImages(viewModel)
            if (Features.WIFI_SHARE) {
                OutlinedButton(
                    onClick = {
                        if (localNetworkGranted(context)) viewModel.startWifi() else launcher.launch(LOCAL_NETWORK_PERMISSION)
                    },
                    enabled = s.canSend && !s.tooBigForWifi,
                    modifier = Modifier.fillMaxWidth().heightIn(min = KidTouchTarget),
                ) {
                    Icon(Icons.Filled.Wifi, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.share_send_wifi))
                }
                Text(stringResource(R.string.share_send_wifi_hint), style = MaterialTheme.typography.bodyMedium)
                if (s.canSend && s.tooBigForWifi) {
                    Text(stringResource(R.string.share_send_too_big_wifi), color = MaterialTheme.colorScheme.error)
                }
                if (denied) {
                    Text(stringResource(R.string.duel_permission_denied), color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = {
                        hurdle.guard { openAppSettings(context) }
                    }) { Text(stringResource(R.string.duel_permission_settings)) }
                }
            }
        }
    }
}

/**
 * "Als Bild teilen": the codes as pictures through the Android share sheet. The words then leave through the app the
 * user picks (mail, messenger), so a short notice with "Mehr" says so (Kai's rule for anything leaving the device).
 */
@Composable
private fun ShareAsImages(viewModel: ShareSendViewModel) {
    val context = LocalContext.current
    val hurdle = rememberParentHurdle()
    OutlinedButton(
        onClick = { hurdle.guard { viewModel.shareImages { context.startActivity(it) } } },
        modifier = Modifier.fillMaxWidth().heightIn(min = KidTouchTarget).testTag("share_images"),
    ) {
        Icon(Icons.Filled.Share, contentDescription = null)
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.share_image_button))
    }
    val failed by viewModel.imagesFailed.collectAsStateWithLifecycle()
    if (failed) Text(stringResource(R.string.share_image_failed), color = MaterialTheme.colorScheme.error)
    NoticeCard(
        title = stringResource(R.string.share_image_notice_title),
        short = stringResource(R.string.share_image_notice_short),
        details = stringResource(R.string.share_image_notice_details),
        kind = NoticeKind.CLOUD,
    )
}

/** A QR code as a crisp bitmap (one pixel per module; scaled up without smoothing). */
fun qrBitmap(text: String): ImageBitmap {
    val m = QRCodeWriter().encode(
        text,
        BarcodeFormat.QR_CODE,
        0,
        0,
        mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M, EncodeHintType.MARGIN to 4),
    )
    val pixels = IntArray(m.width * m.height) { i -> if (m.get(i % m.width, i / m.width)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
    return Bitmap.createBitmap(pixels, m.width, m.height, Bitmap.Config.ARGB_8888).asImageBitmap()
}

/** Largest side of a QR code on screen; big enough for any camera, small enough to fit next to the text. */
val QR_MAX_SIDE = 480.dp

/**
 * A QR code as a white square as wide as the space allows (at most [QR_MAX_SIDE]), sharp pixels. The square size is
 * set explicitly: the bitmap has one pixel per module, so leaving the height to the image would draw it tiny.
 */
@Composable
fun QrCodeImage(bitmap: ImageBitmap, description: String, modifier: Modifier = Modifier) {
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Image(
            bitmap = bitmap,
            contentDescription = null,
            filterQuality = FilterQuality.None,
            modifier = modifier
                .size(minOf(maxWidth, QR_MAX_SIDE))
                .background(Color.White)
                .semantics { contentDescription = description },
        )
    }
}

@Composable
private fun SendQr(viewModel: ShareSendViewModel) {
    val codes by viewModel.qrCodes.collectAsStateWithLifecycle()
    if (codes.isEmpty()) return
    // The other device needs time to scan every code: the display must not go dark meanwhile (audit L26).
    de.volab.app.ui.learn.KeepScreenOn(true)
    var index by rememberSaveable { mutableIntStateOf(0) }
    var auto by rememberSaveable { mutableStateOf(codes.size > 1) }
    LaunchedEffect(auto, index, codes) {
        if (auto && codes.size > 1) {
            delay(AUTO_ADVANCE_MS)
            index = (index + 1) % codes.size
        }
    }
    val i = index.coerceIn(0, codes.lastIndex)
    val bitmap = remember(codes[i]) { qrBitmap(codes[i]) }
    val label = stringResource(R.string.share_qr_part, i + 1, codes.size)
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.share_qr_how), textAlign = TextAlign.Center)
        QrCodeImage(bitmap, label, Modifier.testTag("share_qr"))
        if (codes.size > 1) {
            Text(label, style = MaterialTheme.typography.titleLarge)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                IconButton(onClick = {
                    auto = false
                    index = (i - 1 + codes.size) % codes.size
                }, modifier = Modifier.size(KidTouchTarget)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.share_qr_prev))
                }
                IconButton(onClick = { auto = !auto }, modifier = Modifier.size(KidTouchTarget)) {
                    Icon(
                        if (auto) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = stringResource(if (auto) R.string.share_qr_pause else R.string.share_qr_play),
                    )
                }
                IconButton(onClick = {
                    auto = false
                    index = (i + 1) % codes.size
                }, modifier = Modifier.size(KidTouchTarget)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = stringResource(R.string.share_qr_next))
                }
            }
        }
        Text(stringResource(R.string.share_qr_bright), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        ShareAsImages(viewModel)
    }
}

@Composable
private fun SendWifi(viewModel: ShareSendViewModel) {
    // Children join one after another; a frozen sender could not answer them.
    de.volab.app.ui.learn.KeepScreenOn(true)
    val receivers by viewModel.receivers.collectAsStateWithLifecycle()
    val problem by viewModel.problem.collectAsStateWithLifecycle()
    val waiting = receivers.count { it.status == ShareSender.Status.WAITING }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            NoticeCard(
                title = stringResource(R.string.share_wifi_privacy_title),
                short = stringResource(R.string.share_wifi_privacy_short, viewModel.deviceName),
                details = stringResource(R.string.share_wifi_privacy_details),
                kind = NoticeKind.INFO,
            )
        }
        problem?.let {
            item {
                Text(
                    stringResource(
                        if (it ==
                            ShareSender.Problem.PERMISSION
                        ) {
                            R.string.duel_permission_denied
                        } else {
                            R.string.share_wifi_failed
                        },
                    ),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(24.dp))
                Spacer(Modifier.width(12.dp))
                Text(stringResource(R.string.share_wifi_waiting), style = MaterialTheme.typography.bodyLarge)
            }
        }
        item {
            BigButton(
                pluralStringResource(R.plurals.share_send_all, waiting, waiting),
                onClick = { viewModel.sendAll() },
                enabled = waiting > 0,
                modifier = Modifier.fillMaxWidth().testTag("share_send_all"),
            )
        }
        items(receivers, key = { it.id }) { r ->
            Card(Modifier.fillMaxWidth()) {
                ListItem(
                    leadingContent = { Avatar(r.peer.deviceName, r.peer.avatarId, size = 40.dp, badge = r.peer.badge) },
                    headlineContent = { Text(r.peer.deviceName) },
                    supportingContent = {
                        Text(
                            stringResource(
                                when (r.status) {
                                    ShareSender.Status.WAITING -> R.string.share_status_waiting
                                    ShareSender.Status.SENT -> R.string.share_status_sent
                                    ShareSender.Status.SAVED -> R.string.share_status_saved
                                    ShareSender.Status.GONE -> R.string.share_status_gone
                                },
                            ),
                        )
                    },
                    trailingContent = {
                        if (r.status == ShareSender.Status.WAITING) {
                            TextButton(onClick = { viewModel.send(r.id) }) { Text(stringResource(R.string.share_send_one)) }
                        }
                    },
                )
            }
        }
    }
}

@Composable
fun wordsInLists(words: Int, lists: Int): String = stringResource(
    R.string.share_words_in_lists,
    pluralStringResource(R.plurals.share_words, words, words),
    pluralStringResource(R.plurals.share_lists, lists, lists),
)

private const val AUTO_ADVANCE_MS = 2_000L
