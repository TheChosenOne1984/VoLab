package de.volab.app.ui.progress

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.volab.app.R
import de.volab.app.ui.common.KidTouchTarget

/**
 * "?" in the top bar of the garden and the sticker album: a short text for children, and "Mehr" with the exact rules
 * for parents (what counts, intervals, star limits). Kai's pattern: short and simple first, details on request.
 */
@Composable
fun HelpButton(title: String, kid: String, more: String) {
    var open by rememberSaveable { mutableStateOf(false) }
    IconButton(onClick = { open = true }, modifier = Modifier.size(KidTouchTarget).testTag("help_open")) {
        Icon(Icons.AutoMirrored.Outlined.HelpOutline, contentDescription = stringResource(R.string.help_open))
    }
    if (open) HelpDialog(title, kid, more, onClose = { open = false })
}

@Composable
private fun HelpDialog(title: String, kid: String, more: String, onClose: () -> Unit) {
    var showMore by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(kid, style = MaterialTheme.typography.bodyLarge)
                TextButton(onClick = { showMore = !showMore }, modifier = Modifier.heightIn(min = 48.dp).testTag("help_more")) {
                    Text(stringResource(if (showMore) R.string.action_less else R.string.action_more))
                }
                if (showMore) {
                    Text(more, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.action_close)) } },
    )
}
