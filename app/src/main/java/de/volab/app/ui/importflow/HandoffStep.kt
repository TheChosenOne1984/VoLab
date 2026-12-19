package de.volab.app.ui.importflow

import android.content.ActivityNotFoundException
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import de.volab.app.R
import de.volab.app.data.secure.PinCheck
import de.volab.app.domain.ai.AiApps
import de.volab.app.ui.common.BigButton
import de.volab.app.ui.common.NoticeCard
import de.volab.app.ui.common.PinPad

/**
 * "Own AI app": 1) a parent unlocks with the PIN, 2) picks an installed AI app, which receives the redacted
 * photo (or text) and the instruction, 3) the AI's answer is pasted back and goes to the normal review.
 */
@Composable
internal fun HandoffStep(h: ImportStep.Handoff, vm: ImportViewModel, onCancel: () -> Unit) {
    val context = LocalContext.current
    var askPin by rememberSaveable { mutableStateOf(false) }
    var pickApp by rememberSaveable { mutableStateOf(false) }
    var answer by rememberSaveable { mutableStateOf("") }
    val apps = remember(h.isImage) { AiAppShare.installed(context, h.isImage) }
    val promptLabel = stringResource(R.string.handoff_prompt_label)
    val copiedToast = stringResource(R.string.handoff_copied_toast)
    var copiedAgain by rememberSaveable { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        NoticeCard(
            title = stringResource(R.string.handoff_title),
            short = stringResource(
                when {
                    vm.source == de.volab.app.ui.nav.ImportSource.SUGGEST -> R.string.handoff_short_topic
                    h.isImage -> R.string.handoff_short_image
                    else -> R.string.handoff_short_text
                },
            ),
            details = stringResource(R.string.handoff_more, AiApps.names),
        )

        // Step 1: hand over (parents only).
        Text(stringResource(R.string.handoff_step1), style = MaterialTheme.typography.titleMedium)
        if (apps.isEmpty()) {
            Text(
                stringResource(R.string.handoff_no_app, AiApps.names),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        } else {
            BigButton(
                stringResource(R.string.handoff_open),
                onClick = { if (h.unlocked) pickApp = true else askPin = true },
                icon = if (h.unlocked) Icons.AutoMirrored.Filled.OpenInNew else Icons.Filled.Lock,
                modifier = Modifier.fillMaxWidth(),
            )
            ClipboardCard(
                shared = h.shared,
                onCopyAgain = {
                    AiAppShare.copyPrompt(context, promptLabel, vm.handoffPrompt)
                    copiedAgain = true
                },
                copiedAgain = copiedAgain,
            )
            if (!h.unlocked) {
                Text(
                    stringResource(R.string.handoff_parent_only),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Step 2: paste the answer.
        Text(stringResource(R.string.handoff_step2), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.handoff_step2_hint), style = MaterialTheme.typography.bodyMedium)
        OutlinedButton(
            onClick = { AiAppShare.pasteText(context)?.let { answer = it } },
            modifier = Modifier.heightIn(min = 48.dp),
        ) {
            Icon(Icons.Filled.ContentPaste, contentDescription = null)
            Spacer(Modifier.size(8.dp))
            Text(stringResource(R.string.handoff_paste))
        }
        OutlinedTextField(
            value = answer,
            onValueChange = { answer = it },
            label = { Text(stringResource(R.string.handoff_answer_label)) },
            minLines = 3,
            maxLines = 8,
            modifier = Modifier.fillMaxWidth(),
        )
        h.errorRes?.let {
            Text(
                stringResource(it),
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onCancel) { Text(stringResource(R.string.action_cancel)) }
            BigButton(
                stringResource(R.string.action_continue),
                onClick = { vm.submitAnswer(answer) },
                enabled = answer.isNotBlank(),
                modifier = Modifier.weight(1f),
            )
        }
    }

    if (askPin) {
        ParentPinDialog(
            onVerify = vm::verifyParentPin,
            onUnlocked = {
                askPin = false
                pickApp = true
            },
            onDismiss = { askPin = false },
        )
    }
    if (pickApp) {
        AlertDialog(
            onDismissRequest = { pickApp = false },
            title = { Text(stringResource(R.string.handoff_pick_app)) },
            text = {
                Column {
                    apps.forEach { app ->
                        Row(
                            Modifier.fillMaxWidth()
                                .selectable(selected = false, role = Role.Button) {
                                    pickApp = false
                                    AiAppShare.copyPrompt(context, promptLabel, vm.handoffPrompt)
                                    try {
                                        context.startActivity(AiAppShare.intent(context, app, vm.handoffPrompt, vm.handoffImage))
                                        // Shown on top of the AI app: most apps take only the picture (Kai's test).
                                        Toast.makeText(context, copiedToast, Toast.LENGTH_LONG).show()
                                        vm.markShared()
                                    } catch (e: ActivityNotFoundException) {
                                        // App was removed in the meantime: nothing was shared.
                                    }
                                }
                                .heightIn(min = 56.dp)
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            app.icon?.let { Image(it.toBitmap(96, 96).asImageBitmap(), contentDescription = null, Modifier.size(40.dp)) }
                            Spacer(Modifier.size(16.dp))
                            Text(app.label, style = MaterialTheme.typography.titleMedium)
                        }
                    }
                    Spacer(Modifier.size(8.dp))
                    Text(stringResource(R.string.handoff_clipboard_hint), style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { pickApp = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

/** Kai: the instruction did not arrive in the AI app, only the photo. Make the clipboard step impossible to miss. */
@Composable
private fun ClipboardCard(shared: Boolean, copiedAgain: Boolean, onCopyAgain: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.ContentPaste, contentDescription = null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
                Spacer(Modifier.size(8.dp))
                Text(
                    stringResource(R.string.handoff_clip_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                )
            }
            Text(
                stringResource(R.string.handoff_clip_steps),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
            )
            // Only after the parent handed over: the instruction can contain the recognised text.
            if (shared) {
                OutlinedButton(onClick = onCopyAgain, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = null)
                    Spacer(Modifier.size(8.dp))
                    Text(stringResource(R.string.handoff_copy_again))
                }
                if (copiedAgain) {
                    Text(
                        stringResource(R.string.handoff_copied_again),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }
        }
    }
}

@Composable
internal fun ParentPinDialog(
    onVerify: (String, (PinCheck) -> Unit) -> Unit,
    onUnlocked: () -> Unit,
    onDismiss: () -> Unit,
    textRes: Int = R.string.handoff_pin_text,
) {
    var pin by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<PinCheck?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.handoff_pin_title)) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (val m = message) {
                    is PinCheck.Wrong -> Text(
                        pluralStringResource(R.plurals.pin_wrong, m.attemptsBeforeLock, m.attemptsBeforeLock),
                        color = MaterialTheme.colorScheme.error,
                    )
                    is PinCheck.Locked -> {
                        val secs = ((m.untilMillis - System.currentTimeMillis()) / 1000).toInt().coerceAtLeast(1)
                        Text(pluralStringResource(R.plurals.pin_locked, secs, secs), color = MaterialTheme.colorScheme.error)
                    }
                    else -> Text(stringResource(textRes))
                }
                PinPad(
                    value = pin,
                    onValueChange = { pin = it },
                    onSubmit = {
                        onVerify(pin) { result ->
                            pin = ""
                            if (result == PinCheck.Ok) onUnlocked() else message = result
                        }
                    },
                )
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
