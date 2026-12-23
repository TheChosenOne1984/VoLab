package de.volab.app.ui.games

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.volab.app.R
import de.volab.app.ui.common.BigButton
import de.volab.app.ui.common.EmptyState
import de.volab.app.ui.common.KidTouchTarget
import de.volab.app.ui.learn.SessionUi
import de.volab.app.ui.nav.LearnSessionRoute
import de.volab.app.ui.progress.RewardBlock
import de.volab.app.ui.progress.StarGold

private val Right = Color(0xFF23824A)
private val Wrong = Color(0xFFC9302C)

@Composable
fun BlitzScreen(onClose: () -> Unit, onAgain: (LearnSessionRoute) -> Unit, vm: BlitzViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val state by vm.state.collectAsStateWithLifecycle()
    val result by vm.result.collectAsStateWithLifecycle()
    val tooFew by vm.tooFew.collectAsStateWithLifecycle()
    // Never run the clock while the app is not visible.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { vm.pause() }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { vm.onVisible() }
    if (tooFew) {
        GameScaffold(stringResource(R.string.game_blitz), SessionUi.Playing, onClose, onEnd = onClose, onPracticeAnyway = {}) {
            EmptyState(Icons.Filled.Bolt, stringResource(R.string.blitz_too_few))
        }
        return
    }
    GameScaffold(stringResource(R.string.game_blitz), ui, onClose, onEnd = { vm.finish() }, onPracticeAnyway = {}) {
        val r = result
        when {
            r != null -> BlitzSummary(r, onAgain = { onAgain(vm.route) }, onDone = onClose)
            state.countdown != null -> Countdown(state.countdown!!)
            else -> Playing(state, vm)
        }
    }
}

@Composable
private fun Countdown(n: Int) {
    val scale = remember(n) { Animatable(0.4f) }
    LaunchedEffect(n) { scale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy)) }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(R.string.blitz_ready), style = MaterialTheme.typography.headlineSmall)
            Text(
                if (n > 0) n.toString() else stringResource(R.string.blitz_go),
                fontSize = 96.sp,
                fontWeight = FontWeight.Black,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.graphicsLayer {
                    scaleX = scale.value
                    scaleY = scale.value
                },
            )
        }
    }
}

@Composable
private fun Playing(s: BlitzState, vm: BlitzViewModel) {
    val q = s.question ?: return
    val seconds = ((s.timeLeftMs + 999) / 1000).toInt()
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(Modifier.fillMaxWidth().widthIn(max = 720.dp), verticalAlignment = Alignment.CenterVertically) {
            val timeDesc = stringResource(R.string.blitz_time_left, seconds)
            Box(Modifier.size(64.dp).semantics { contentDescription = timeDesc }, contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    progress = { s.timeLeftMs.toFloat() / BlitzViewModel.DURATION_MS },
                    modifier = Modifier.fillMaxSize(),
                    color = if (seconds <= 10) Wrong else MaterialTheme.colorScheme.primary,
                    strokeWidth = 6.dp,
                )
                Text(seconds.toString(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.weight(1f))
            Icon(Icons.Filled.Bolt, contentDescription = null, tint = StarGold, modifier = Modifier.size(32.dp))
            Text(
                pluralStringResource(R.plurals.blitz_score, s.score, s.score),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            IconButton(onClick = vm::pause, modifier = Modifier.size(KidTouchTarget)) {
                Icon(Icons.Filled.Pause, contentDescription = stringResource(R.string.blitz_paused))
            }
        }
        if (s.paused) {
            Text(stringResource(R.string.blitz_paused), style = MaterialTheme.typography.headlineMedium)
            BigButton(stringResource(R.string.blitz_resume), onClick = vm::resume)
            return@Column
        }
        Card(
            Modifier.fillMaxWidth().widthIn(max = 720.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        ) {
            Text(
                q.item.prompt,
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp, horizontal = 16.dp),
            )
        }
        q.options.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth().widthIn(max = 720.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { opt -> Option(opt, q, Modifier.weight(1f)) { vm.choose(opt) } }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun Option(text: String, q: BlitzQuestion, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val target = when {
        !q.answered -> colors.surfaceContainerHigh
        q.isRight(text) -> Right
        text == q.chosen -> Wrong
        else -> colors.surfaceContainerHigh
    }
    val bg by animateColorAsState(target, label = "blitzOption")
    val onColor = if (q.answered && (q.isRight(text) || text == q.chosen)) Color.White else colors.onSurface
    Surface(
        onClick = onClick,
        enabled = !q.answered,
        shape = MaterialTheme.shapes.large,
        color = bg,
        contentColor = onColor,
        border = BorderStroke(1.dp, colors.outlineVariant),
        modifier = modifier.heightIn(min = 72.dp),
    ) {
        Box(Modifier.padding(12.dp), contentAlignment = Alignment.Center) {
            Text(text, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, color = onColor)
        }
    }
}

@Composable
private fun BlitzSummary(r: BlitzResult, onAgain: () -> Unit, onDone: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(stringResource(R.string.blitz_time_up), style = MaterialTheme.typography.headlineMedium)
        Text(
            pluralStringResource(R.plurals.blitz_score, r.score, r.score),
            fontSize = 48.sp,
            fontWeight = FontWeight.Black,
            color = MaterialTheme.colorScheme.primary,
        )
        if (r.newRecord) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.EmojiEvents, contentDescription = null, tint = StarGold, modifier = Modifier.size(36.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.blitz_new_record), style = MaterialTheme.typography.headlineSmall, color = StarGold)
            }
        } else if (r.previousBest > 0) {
            Text(stringResource(R.string.blitz_best, r.previousBest), style = MaterialTheme.typography.titleMedium)
        }
        r.reward?.let { RewardBlock(it) }
        if (r.missed.isNotEmpty()) {
            Card(Modifier.fillMaxWidth().widthIn(max = 600.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        pluralStringResource(R.plurals.summary_wrong, r.missed.size, r.missed.size),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    r.missed.take(MAX_MISSED_SHOWN).forEach {
                        Text("${it.prompt} – ${it.answer}", style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
        BigButton(stringResource(R.string.summary_play_again), onClick = onAgain, icon = Icons.Filled.Replay)
        FilledTonalButton(onClick = onDone, modifier = Modifier.heightIn(min = KidTouchTarget)) {
            Text(stringResource(R.string.action_done))
        }
    }
}

private const val MAX_MISSED_SHOWN = 12
