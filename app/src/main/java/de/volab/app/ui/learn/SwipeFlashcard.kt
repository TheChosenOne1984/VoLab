package de.volab.app.ui.learn

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.volab.app.R
import de.volab.app.domain.srs.Grade
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

const val FLASHCARD_TAG = "flashcard"

private val KnewIt = Color(0xFF23824A)
private val Again = Color(0xFFC9302C)
private val Almost = Color(0xFFF2B53A)

/**
 * Flashcard with gestures: tap or swipe sideways to turn it over. While swiping, the card turns under the
 * finger (3D flip) and on release either completes the turn or springs back. Once turned, swipe right =
 * "Ja!" (knew it), swipe left = "Nein" (again). The card tilts and tints while dragged and flies off when let go
 * far enough; otherwise it springs back. The grade buttons stay as a visible, accessible alternative
 * ("Fast" is only a button).
 */
@Composable
fun SwipeFlashcardContent(
    card: CardUi,
    onReveal: () -> Unit,
    onGrade: (Grade) -> Unit,
    /** Null: this language is never read aloud (Latin), no speaker button. */
    onSpeakPrompt: (() -> Unit)?,
    onSpeakAnswer: (() -> Unit)?,
) {
    val revealed = card.phase != Phase.Asking
    val remaining = card.total - card.index - 1
    Column(
        Modifier.fillMaxSize().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LinearProgressIndicator(
            progress = { (card.index.toFloat() / card.total).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp),
        )
        Text(stringResource(R.string.learn_progress, card.index + 1, card.total), style = MaterialTheme.typography.labelLarge)

        // key: every card gets fresh gesture/flip state.
        androidx.compose.runtime.key(card.index) {
            val scope = rememberCoroutineScope()
            val dragX = remember { Animatable(0f) }
            val enter = remember { Animatable(0.92f) }
            var widthPx by remember { mutableFloatStateOf(1f) }
            var flying by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { enter.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy)) }
            // Turn angle in degrees: 0 = front, ±180 = back. Follows the finger while turning by swipe.
            val flipAnim = remember { Animatable(0f) }
            var flipSign by remember { mutableFloatStateOf(1f) }
            val velocity = remember { VelocityTracker() }
            LaunchedEffect(revealed) {
                if (revealed && abs(flipAnim.value) < 180f) {
                    flipAnim.animateTo(flipSign * 180f, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow))
                }
            }
            val flip = abs(flipAnim.value)

            fun flyOff(grade: Grade) {
                if (flying) return
                flying = true
                scope.launch {
                    val target = if (grade == Grade.AGAIN) -widthPx * 1.4f else widthPx * 1.4f
                    dragX.animateTo(target, tween(220))
                    onGrade(grade)
                }
            }

            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().widthIn(max = 560.dp), contentAlignment = Alignment.Center) {
                widthPx = constraints.maxWidth.toFloat()
                val threshold = widthPx * 0.28f

                // The cards still to come, as a little stack behind.
                if (remaining >= 2) StackCard(offsetDp = 16, scale = 0.90f)
                if (remaining >= 1) StackCard(offsetDp = 8, scale = 0.95f)

                val density = LocalDensity.current.density
                val knewLabel = stringResource(R.string.grade_good)
                val againLabel = stringResource(R.string.grade_again)
                val revealLabel = stringResource(R.string.learn_reveal)
                Surface(
                    shape = MaterialTheme.shapes.extraLarge,
                    color = if (flip > 90f) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.primaryContainer,
                    shadowElevation = 6.dp,
                    border = when {
                        revealed && dragX.value > 0 -> BorderStroke(4.dp, KnewIt.copy(alpha = (dragX.value / threshold).coerceIn(0f, 1f)))
                        revealed && dragX.value < 0 -> BorderStroke(4.dp, Again.copy(alpha = (-dragX.value / threshold).coerceIn(0f, 1f)))
                        else -> null
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = 20.dp)
                        .testTag(FLASHCARD_TAG)
                        .semantics {
                            customActions = if (revealed) {
                                listOf(
                                    CustomAccessibilityAction(knewLabel) { true.also { flyOff(Grade.GOOD) } },
                                    CustomAccessibilityAction(againLabel) { true.also { flyOff(Grade.AGAIN) } },
                                )
                            } else {
                                listOf(CustomAccessibilityAction(revealLabel) { true.also { onReveal() } })
                            }
                        }
                        .clickable(enabled = !revealed, onClickLabel = revealLabel) { onReveal() }
                        .pointerInput(revealed) {
                            if (!revealed) {
                                detectTurnGesture(widthPx, velocity, flipAnim, scope, onSign = { flipSign = it }, onReveal = onReveal)
                                return@pointerInput
                            }
                            detectHorizontalDragGestures(
                                onHorizontalDrag = { change, amount ->
                                    change.consume()
                                    if (!flying) scope.launch { dragX.snapTo(dragX.value + amount) }
                                },
                                onDragEnd = {
                                    val x = dragX.value
                                    when {
                                        flying -> Unit
                                        revealed && x > threshold -> flyOff(Grade.GOOD)
                                        revealed && x < -threshold -> flyOff(Grade.AGAIN)
                                        else -> scope.launch { dragX.animateTo(0f, spring(dampingRatio = Spring.DampingRatioMediumBouncy)) }
                                    }
                                },
                                onDragCancel = { if (!flying) scope.launch { dragX.animateTo(0f, spring()) } },
                            )
                        }
                        // Transform last: touch input above works in screen direction, not mirrored by the flip.
                        .graphicsLayer {
                            translationX = dragX.value
                            rotationZ = dragX.value / widthPx * 12f
                            rotationY = flipAnim.value
                            cameraDistance = 32f * density
                            scaleX = enter.value
                            scaleY = enter.value
                        },
                ) {
                    Box(Modifier.fillMaxSize()) {
                        if (flip <= 90f) {
                            CardFront(card, onSpeakPrompt)
                        } else {
                            // Counter-rotate so the back is not mirrored.
                            Box(Modifier.fillMaxSize().graphicsLayer { rotationY = 180f }) {
                                CardBack(card, onSpeakPrompt, onSpeakAnswer)
                                SwipeStamp(dragX.value, threshold)
                            }
                        }
                    }
                }
            }
            // Same result as swiping, with the same fly-off. "Fast" exists only as a button.
            FlashcardButtons(revealed, onReveal = onReveal, onGrade = { g -> if (g == Grade.HARD) onGrade(g) else flyOff(g) })
        }
    }
}

/**
 * Front side: a sideways swipe turns the card directly (a full swipe over ~60 % of the width = half a turn).
 * On release it completes the turn past 70° or on a quick flick, otherwise it springs back.
 */
private suspend fun PointerInputScope.detectTurnGesture(
    widthPx: Float,
    velocity: VelocityTracker,
    angle: Animatable<Float, *>,
    scope: CoroutineScope,
    onSign: (Float) -> Unit,
    onReveal: () -> Unit,
) {
    val degreesPerPx = 180f / (widthPx * 0.6f)
    detectHorizontalDragGestures(
        onDragStart = { velocity.resetTracking() },
        onHorizontalDrag = { change, amount ->
            change.consume()
            velocity.addPosition(change.uptimeMillis, change.position)
            val next = (angle.value + amount * degreesPerPx).coerceIn(-180f, 180f)
            scope.launch { angle.snapTo(next) }
        },
        onDragEnd = {
            val v = velocity.calculateVelocity().x
            val a = angle.value
            val flick = abs(v) > 1200f && (a == 0f || kotlin.math.sign(v) == kotlin.math.sign(a))
            if (abs(a) > 70f || flick) {
                onSign(if (a != 0f) kotlin.math.sign(a) else kotlin.math.sign(v))
                onReveal()
            } else {
                scope.launch { angle.animateTo(0f, spring(dampingRatio = Spring.DampingRatioMediumBouncy)) }
            }
        },
        onDragCancel = { scope.launch { angle.animateTo(0f, spring()) } },
    )
}

@Composable
private fun StackCard(offsetDp: Int, scale: Float) {
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        shadowElevation = 2.dp,
        modifier = Modifier
            .fillMaxSize()
            .padding(bottom = 20.dp)
            .graphicsLayer {
                // Shrink towards the bottom edge, then push down: the edge peeks out below the top card.
                transformOrigin = TransformOrigin(0.5f, 1f)
                translationY = offsetDp.dp.toPx()
                scaleX = scale
                scaleY = scale
            },
    ) {}
}

@Composable
private fun CardFront(card: CardUi, onSpeakPrompt: (() -> Unit)?) {
    CenteredScroll {
        Text(
            card.item.prompt,
            style = MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        if (onSpeakPrompt != null) {
            IconButton(onClick = onSpeakPrompt, modifier = Modifier.size(56.dp)) {
                Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = stringResource(R.string.learn_listen_prompt))
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            stringResource(R.string.flashcard_turn_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f),
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun CardBack(card: CardUi, onSpeakPrompt: (() -> Unit)?, onSpeakAnswer: (() -> Unit)?) {
    CenteredScroll {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(card.item.prompt, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            if (onSpeakPrompt != null) {
                IconButton(onClick = onSpeakPrompt) {
                    Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = stringResource(R.string.learn_listen_prompt))
                }
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 12.dp).widthIn(max = 160.dp))
        Text(
            card.item.answer,
            style = MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        if (onSpeakAnswer != null) {
            IconButton(onClick = onSpeakAnswer, modifier = Modifier.size(56.dp)) {
                Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = stringResource(R.string.learn_listen_answer))
            }
        }
        val alts = card.item.acceptedAnswers.drop(1)
        if (alts.isNotEmpty()) {
            Text(
                stringResource(R.string.vocab_also, alts.joinToString(", ")),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
        }
        if (card.item.vocab.notes.isNotBlank()) {
            Text(card.item.vocab.notes, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(16.dp))
        Text(
            stringResource(R.string.flashcard_swipe_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.7f),
            textAlign = TextAlign.Center,
        )
    }
}

/** Centred content that can still scroll when it does not fit (large font sizes). */
@Composable
private fun CenteredScroll(content: @Composable ColumnScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            content = content,
        )
    }
}

/** "Ja!" / "Nein" stamp that fades in while the card is dragged. */
@Composable
private fun SwipeStamp(x: Float, threshold: Float) {
    if (x == 0f) return
    val knew = x > 0
    val a = (abs(x) / threshold).coerceIn(0f, 1f)
    Box(Modifier.fillMaxSize().padding(20.dp), contentAlignment = if (knew) Alignment.TopStart else Alignment.TopEnd) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = (if (knew) KnewIt else Again).copy(alpha = 0.9f),
            contentColor = Color.White,
            modifier = Modifier.alpha(a).graphicsLayer { rotationZ = if (knew) -12f else 12f },
        ) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(if (knew) Icons.Filled.Check else Icons.Filled.Replay, contentDescription = null)
                Spacer(Modifier.size(6.dp))
                Text(
                    stringResource(if (knew) R.string.grade_good else R.string.grade_again),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun FlashcardButtons(revealed: Boolean, onReveal: () -> Unit, onGrade: (Grade) -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp).heightIn(min = 64.dp),
    ) {
        if (!revealed) {
            Button(onClick = onReveal, modifier = Modifier.weight(1f).heightIn(min = 64.dp)) {
                Text(stringResource(R.string.learn_reveal), style = MaterialTheme.typography.titleMedium)
            }
        } else {
            GradeBtn(stringResource(R.string.grade_again), Again, Modifier.weight(1f)) { onGrade(Grade.AGAIN) }
            GradeBtn(stringResource(R.string.grade_hard), Almost, Modifier.weight(1f), textColor = Color(0xFF3A2A00)) {
                onGrade(Grade.HARD)
            }
            GradeBtn(stringResource(R.string.grade_good), KnewIt, Modifier.weight(1f)) { onGrade(Grade.GOOD) }
        }
    }
}

@Composable
private fun GradeBtn(text: String, color: Color, modifier: Modifier, textColor: Color = Color.White, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 64.dp),
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = textColor),
    ) { Text(text, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center) }
}
