package de.volab.app.ui.games

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Celebration
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.volab.app.R
import de.volab.app.ui.common.BigButton
import de.volab.app.ui.common.Centered
import de.volab.app.ui.common.EmptyState
import de.volab.app.ui.common.KidTouchTarget
import de.volab.app.ui.common.VoTopBar
import de.volab.app.ui.learn.SessionUi

/** Frame for the games: title bar with "Beenden", loading / empty / nothing-due states, then [content]. */
@Composable
fun GameScaffold(
    title: String,
    ui: SessionUi,
    onClose: () -> Unit,
    onEnd: () -> Unit,
    onPracticeAnyway: () -> Unit,
    content: @Composable () -> Unit,
) {
    val playing = ui is SessionUi.Playing
    Scaffold(
        topBar = {
            VoTopBar(
                title = title,
                onBack = if (playing) null else onClose,
                actions = {
                    if (playing) {
                        TextButton(onClick = onEnd, modifier = Modifier.heightIn(min = KidTouchTarget)) {
                            Text(stringResource(R.string.learn_end))
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            when (ui) {
                SessionUi.Loading -> Centered { CircularProgressIndicator() }
                SessionUi.Empty -> EmptyState(Icons.Filled.Close, stringResource(R.string.learn_empty))
                SessionUi.NothingDue -> EmptyState(Icons.Filled.Celebration, stringResource(R.string.learn_nothing_due)) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        BigButton(stringResource(R.string.learn_practice_anyway), onClick = onPracticeAnyway)
                        TextButton(onClick = onClose) { Text(stringResource(R.string.action_done)) }
                    }
                }
                else -> content()
            }
        }
    }
}
