package de.volab.app.ui.games

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.volab.app.R
import de.volab.app.ui.common.BigButton
import de.volab.app.ui.learn.SessionUi
import de.volab.app.ui.learn.SummaryContent
import de.volab.app.ui.nav.LearnSessionRoute

private val MatchedGreen = Color(0xFF23824A)

@Composable
fun MatchScreen(onClose: () -> Unit, onRepeat: (LearnSessionRoute) -> Unit, vm: MatchViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val board by vm.board.collectAsStateWithLifecycle()
    GameScaffold(stringResource(R.string.game_match), ui, onClose, onEnd = { vm.finish() }, onPracticeAnyway = { vm.practiceAnyway() }) {
        when (val s = ui) {
            is SessionUi.Summary -> SummaryContent(s, onRepeat = { vm.repeatMistakesRoute()?.let(onRepeat) }, onDone = onClose)
            else -> board?.let { Board(it, vm) }
        }
    }
}

@Composable
private fun Board(b: MatchBoard, vm: MatchViewModel) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LinearProgressIndicator(
            progress = { if (b.total == 0) 0f else b.matchedTotal.toFloat() / b.total },
            modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp),
        )
        Text(
            if (b.rounds > 1) stringResource(R.string.match_round, b.round, b.rounds) else stringResource(R.string.match_hint),
            style = MaterialTheme.typography.labelLarge,
        )
        Row(Modifier.fillMaxWidth().widthIn(max = 720.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                b.prompts.forEach { Cell(it, b, vm::tap) }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                b.answers.forEach { Cell(it, b, vm::tap) }
            }
        }
        if (b.roundDone) {
            Text(stringResource(R.string.match_round_done), style = MaterialTheme.typography.titleLarge, color = MatchedGreen)
            BigButton(
                stringResource(if (b.round < b.rounds) R.string.match_next_round else R.string.match_finish),
                onClick = vm::nextRound,
                modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp),
            )
        }
    }
}

@Composable
private fun Cell(cell: MatchCell, b: MatchBoard, onTap: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val isSelected = b.selected == cell.id
    val isWrong = cell.id in b.wrong
    val bg by animateColorAsState(
        when {
            cell.matched -> MatchedGreen.copy(alpha = 0.18f).compositeOver(colors.surface)
            isWrong -> colors.errorContainer
            isSelected -> colors.primaryContainer
            cell.isPrompt -> colors.surfaceContainerHigh
            else -> colors.secondaryContainer
        },
        label = "cellColor",
    )
    val alpha by animateFloatAsState(if (cell.matched) 0.55f else 1f, tween(300), label = "cellAlpha")
    // Shake on a wrong pair.
    val shake = remember { Animatable(0f) }
    LaunchedEffect(isWrong) {
        if (isWrong) {
            for (x in listOf(14f, -12f, 9f, -6f, 3f, 0f)) shake.animateTo(x, tween(45))
        }
    }
    val pop = remember { Animatable(1f) }
    LaunchedEffect(cell.matched) {
        if (cell.matched) {
            pop.animateTo(1.08f, tween(120))
            pop.animateTo(1f, tween(160))
        }
    }
    Surface(
        onClick = { onTap(cell.id) },
        enabled = !cell.matched,
        shape = MaterialTheme.shapes.large,
        color = bg,
        border = when {
            isSelected -> BorderStroke(3.dp, colors.primary)
            cell.matched -> BorderStroke(2.dp, MatchedGreen)
            else -> null
        },
        shadowElevation = if (cell.matched) 0.dp else 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .graphicsLayer {
                translationX = shake.value
                scaleX = pop.value
                scaleY = pop.value
                this.alpha = alpha
            }
            .semantics { selected = isSelected },
    ) {
        Box(Modifier.padding(horizontal = 10.dp, vertical = 12.dp), contentAlignment = Alignment.Center) {
            Text(cell.text, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, maxLines = 3)
            if (cell.matched) {
                Icon(
                    Icons.Filled.CheckCircle,
                    contentDescription = null,
                    tint = MatchedGreen,
                    modifier = Modifier.align(Alignment.TopEnd).graphicsLayer {
                        translationX = 8f
                        translationY = -8f
                    },
                )
            }
        }
    }
}
