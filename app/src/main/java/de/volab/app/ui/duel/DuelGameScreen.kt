package de.volab.app.ui.duel

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.volab.app.R
import de.volab.app.duel.game.CardView
import de.volab.app.duel.game.DuelModeKind
import de.volab.app.duel.game.DuelView
import de.volab.app.duel.game.Feedback
import de.volab.app.duel.game.HOST
import de.volab.app.duel.game.QuestionView
import de.volab.app.duel.game.Reveal
import de.volab.app.duel.net.MonoClock
import de.volab.app.duel.session.Peer
import de.volab.app.ui.common.Avatar
import de.volab.app.ui.common.KidTouchTarget
import kotlinx.coroutines.delay

private val MineColor = Color(0xFF3A86FF)
private val TheirsColor = Color(0xFFFF8C42)

/** The game as this player sees it; all times in [view] are in [clock]. */
@Composable
fun DuelGame(
    view: DuelView,
    me: Peer,
    peer: Peer?,
    clock: MonoClock,
    onAnswer: (questionId: Int, text: String, reactionMs: Long) -> Unit,
    onFlip: (Int) -> Unit,
    onSpeak: (text: String, locale: String) -> Unit,
) {
    // Nobody touches the screen while waiting for the other player or listening (audit L26).
    de.volab.app.ui.learn.KeepScreenOn(true)
    var now by remember { mutableLongStateOf(clock.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = clock.now()
            delay(100)
        }
    }
    val peerName = peer?.deviceName.orEmpty()
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ScoreHeader(view, me, peer)
        ModeBar(view, now, peerName)
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            val q = view.question
            when {
                view.board != null -> MemoryBoard(view, now, onFlip)
                view.reveal != null -> RevealCard(view.reveal, view.me, peerName)
                q != null && now < q.startAt -> Countdown(q.startAt - now)
                // Scrolls with big fonts or in landscape instead of cutting off the answers (audit M12).
                q != null -> Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                    QuestionArea(view, q, now, clock, peerName, onAnswer, onSpeak)
                }
                view.waiting -> Text(stringResource(R.string.duel_wait_for, peerName), style = MaterialTheme.typography.titleLarge)
                else -> Text(stringResource(R.string.duel_preparing), style = MaterialTheme.typography.titleLarge)
            }
        }
    }
}

@Composable
private fun ScoreHeader(view: DuelView, me: Peer, peer: Peer?) {
    val mine = view.scores.getOrElse(view.me) { 0 }
    val theirs = view.scores.getOrElse(1 - view.me) { 0 }
    val scoreText = stringResource(R.string.duel_a11y_score, mine, peer?.deviceName.orEmpty(), theirs)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        PlayerBadge(me.deviceName, me.avatarId, stringResource(R.string.duel_you), active = view.turn == view.me, color = MineColor)
        Text(
            if (view.mode == DuelModeKind.COOP) "" else "$mine : $theirs",
            Modifier.weight(1f).semantics { contentDescription = scoreText },
            style = MaterialTheme.typography.displaySmall,
            textAlign = TextAlign.Center,
            fontWeight = FontWeight.Bold,
        )
        PlayerBadge(
            peer?.deviceName.orEmpty(),
            peer?.avatarId ?: 0,
            peer?.deviceName.orEmpty(),
            active = view.turn == 1 - view.me,
            color = TheirsColor,
        )
    }
}

@Composable
private fun PlayerBadge(name: String, avatar: Int, label: String, active: Boolean, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.size(width = 96.dp, height = 88.dp)) {
        Box(
            Modifier
                .size(60.dp)
                .background(if (active) color else Color.Transparent, CircleShape)
                .padding(4.dp),
        ) { Avatar(name, avatar, size = 52.dp) }
        Text(
            label,
            maxLines = 1,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
        )
    }
}

/** Mode-specific status: rope, race progress, team goal, question number, time left, whose turn. */
@Composable
private fun ModeBar(view: DuelView, now: Long, peerName: String) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        when (view.mode) {
            DuelModeKind.QUICK -> view.total?.let { total ->
                val n = (view.progress?.firstOrNull() ?: 0) + 1
                Text(stringResource(R.string.duel_question_of, n.coerceAtMost(total), total), style = MaterialTheme.typography.titleMedium)
            }
            DuelModeKind.TUG -> Rope(view)
            DuelModeKind.RACE -> {
                val total = view.total ?: 1
                ProgressLine(stringResource(R.string.duel_you), view.progress?.getOrNull(view.me) ?: 0, total, MineColor)
                ProgressLine(peerName, view.progress?.getOrNull(1 - view.me) ?: 0, total, TheirsColor)
            }
            DuelModeKind.COOP -> ProgressLine(stringResource(R.string.duel_team), view.team ?: 0, view.teamTarget ?: 1, MineColor)
            DuelModeKind.SUDDEN_DEATH, DuelModeKind.MEMORY -> view.turn?.let { turn ->
                Text(
                    if (turn == view.me) stringResource(R.string.duel_your_turn) else stringResource(R.string.duel_their_turn, peerName),
                    style = MaterialTheme.typography.titleLarge,
                    color = if (turn == view.me) MineColor else TheirsColor,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        view.endsAt?.let { end ->
            val left = ((end - now) / 1000).coerceAtLeast(0)
            Text(stringResource(R.string.duel_time_left, left / 60, left % 60), style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun ProgressLine(label: String, value: Int, total: Int, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.size(width = 96.dp, height = 24.dp), maxLines = 1)
        LinearProgressIndicator(
            progress = { (value.toFloat() / total.coerceAtLeast(1)).coerceIn(0f, 1f) },
            modifier = Modifier.weight(1f).height(12.dp),
            color = color,
        )
        Text("$value/$total", Modifier.padding(start = 8.dp))
    }
}

/** Tug of war: my side is always on the left. */
@Composable
private fun Rope(view: DuelView) {
    val steps = view.ropeSteps ?: 1
    val towardsMe = (view.rope ?: 0) * if (view.me == HOST) -1 else 1
    val fraction by animateFloatAsState((0.5f - towardsMe / (2f * steps)).coerceIn(0f, 1f), label = "rope")
    val ropeText = when {
        towardsMe > 0 -> pluralStringResource(R.plurals.duel_a11y_rope_mine, towardsMe, towardsMe)
        towardsMe < 0 -> pluralStringResource(R.plurals.duel_a11y_rope_theirs, -towardsMe, -towardsMe)
        else -> stringResource(R.string.duel_a11y_rope_middle)
    }
    BoxWithConstraints(Modifier.fillMaxWidth().height(40.dp).semantics { contentDescription = ropeText }) {
        Box(Modifier.align(Alignment.CenterStart).fillMaxWidth().height(8.dp).background(Color(0xFFB08968), RoundedCornerShape(4.dp)))
        Box(Modifier.align(Alignment.CenterStart).size(8.dp, 40.dp).background(MineColor))
        Box(Modifier.align(Alignment.CenterEnd).size(8.dp, 40.dp).background(TheirsColor))
        Box(
            Modifier
                .offset { IntOffset(((maxWidth - 32.dp) * fraction).roundToPx(), 4.dp.roundToPx()) }
                .size(32.dp)
                .background(Color(0xFFE63946), CircleShape),
        )
    }
}

@Composable
private fun Countdown(msLeft: Long) {
    Text(
        "${(msLeft + 999) / 1000}",
        fontSize = 96.sp,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.testTag("duel_countdown"),
    )
}

@Composable
private fun QuestionArea(
    view: DuelView,
    q: QuestionView,
    now: Long,
    clock: MonoClock,
    peerName: String,
    onAnswer: (Int, String, Long) -> Unit,
    onSpeak: (String, String) -> Unit,
) {
    // Reaction time is measured here, on this device: from when the question became visible to the answer.
    val shownAt = remember(q.id) { maxOf(q.startAt, clock.now()) }
    LaunchedEffect(q.id) { onSpeak(q.prompt, q.promptLocale) }
    val watching = view.turn != null && view.turn != view.me
    val locked = (view.lockedUntil ?: 0) > now
    var tried by rememberSaveable(q.id) { mutableStateOf(setOf<String>()) }
    var text by rememberSaveable(q.id) { mutableStateOf("") }

    fun submit(answer: String) {
        if (answer.isBlank()) return
        onAnswer(q.id, answer.trim(), clock.now() - shownAt)
        tried = tried + answer
        text = ""
    }

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        q.deadline?.let { deadline ->
            val total = (deadline - q.startAt).coerceAtLeast(1)
            LinearProgressIndicator(
                progress = { ((deadline - now).toFloat() / total).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(8.dp),
            )
        }
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
            Text(
                q.prompt,
                Modifier.fillMaxWidth().padding(24.dp).testTag("duel_prompt"),
                style = MaterialTheme.typography.headlineLarge,
                textAlign = TextAlign.Center,
            )
        }
        when {
            watching -> Text(stringResource(R.string.duel_watch, peerName), style = MaterialTheme.typography.titleMedium)
            view.waiting -> Text(stringResource(R.string.duel_wait_for, peerName), style = MaterialTheme.typography.titleMedium)
            locked -> Text(
                stringResource(R.string.duel_locked),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
        val enabled = !watching && !view.waiting && !locked
        val choices = q.choices
        if (choices != null) {
            choices.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { c ->
                        Button(
                            onClick = { submit(c) },
                            enabled = enabled && c !in tried,
                            modifier = Modifier.weight(1f).heightIn(min = 72.dp),
                            contentPadding = PaddingValues(8.dp),
                        ) { Text(c, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center) }
                    }
                }
            }
        } else if (!watching) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(100) },
                enabled = enabled,
                singleLine = true,
                label = { Text(stringResource(R.string.duel_type_answer)) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done, autoCorrectEnabled = false),
                keyboardActions = KeyboardActions(onDone = { if (enabled) submit(text) }),
                modifier = Modifier.fillMaxWidth().testTag("duel_input"),
                textStyle = MaterialTheme.typography.titleLarge,
            )
            Button(onClick = {
                submit(text)
            }, enabled = enabled && text.isNotBlank(), modifier = Modifier.fillMaxWidth().height(KidTouchTarget)) {
                Text(stringResource(R.string.duel_answer_ok), style = MaterialTheme.typography.titleLarge)
            }
        }
    }
}

@Composable
private fun RevealCard(reveal: Reveal, me: Int, peerName: String) {
    val byOther = reveal.byPlayer != null && reveal.byPlayer != me
    val (text, good) = when (reveal.feedback) {
        Feedback.CORRECT -> if (byOther) {
            stringResource(R.string.duel_fb_other_correct, peerName) to false
        } else {
            stringResource(R.string.duel_fb_correct) to
                true
        }
        Feedback.WRONG -> if (byOther) {
            stringResource(R.string.duel_fb_other_wrong, peerName) to true
        } else {
            stringResource(R.string.duel_fb_wrong) to
                false
        }
        Feedback.TIMEOUT -> if (byOther) {
            stringResource(R.string.duel_fb_other_timeout, peerName) to true
        } else {
            stringResource(R.string.duel_fb_timeout) to
                false
        }
        Feedback.OPPONENT_SCORED -> stringResource(R.string.duel_fb_other_faster, peerName) to false
        Feedback.NOBODY -> stringResource(R.string.duel_fb_nobody) to false
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text,
            style = MaterialTheme.typography.headlineMedium,
            color = if (good) Color(0xFF2A9D8F) else MaterialTheme.colorScheme.error,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Text("${reveal.prompt} → ${reveal.answer}", style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
    }
}

@Composable
private fun MemoryBoard(view: DuelView, now: Long, onFlip: (Int) -> Unit) {
    val board = view.board ?: return
    val startsAt = view.startsAt
    if (startsAt != null && now < startsAt) return Countdown(startsAt - now)
    val myTurn = view.turn == view.me
    val columns = if (board.size > 12) 4 else 3
    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        itemsIndexed(board) { i, card -> MemoryCard(card, view.me, enabled = myTurn && !card.faceUp) { onFlip(i) } }
    }
}

@Composable
private fun MemoryCard(card: CardView, me: Int, enabled: Boolean, onClick: () -> Unit) {
    val color = when (card.matchedBy) {
        null -> if (card.faceUp) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.primary
        me -> MineColor.copy(alpha = 0.35f)
        else -> TheirsColor.copy(alpha = 0.35f)
    }
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.aspectRatio(0.8f).testTag("duel_card"),
        shape = RoundedCornerShape(12.dp),
        contentPadding = PaddingValues(4.dp),
        border = BorderStroke(2.dp, if (card.matchedBy == null) MaterialTheme.colorScheme.outline else color),
        colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(containerColor = color, disabledContainerColor = color),
    ) {
        Text(
            card.text ?: "?",
            textAlign = TextAlign.Center,
            style = if (card.text == null) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.bodyLarge,
            color = if (card.text == null) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        )
    }
}
