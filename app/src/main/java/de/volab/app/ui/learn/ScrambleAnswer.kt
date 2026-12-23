package de.volab.app.ui.learn

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import de.volab.app.R
import de.volab.app.domain.game.Scramble
import de.volab.app.ui.common.KidTouchTarget
import kotlinx.coroutines.delay

private val TileColor = Color(0xFFFFE3A3)
private val TileText = Color(0xFF3A2A00)

/** Buchstabensalat: tap the letter tiles in the right order. Tap a placed letter to take it back. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ScrambleAnswer(card: CardUi, vm: LearnSessionViewModel) {
    if (card.phase != Phase.Asking) {
        CheckedResult(card, vm)
        return
    }
    val answer = card.item.answer
    val tiles = card.tiles
    // Saveable: turning the device keeps the letters already placed (audit L25).
    var placed by rememberSaveable(card.index) { mutableStateOf(listOf<Int>()) }
    var usedHint by rememberSaveable(card.index) { mutableStateOf(false) }
    val letterCount = tiles.size
    val slot: Dp = if (letterCount > 12) 30.dp else 40.dp

    LaunchedEffect(placed) {
        if (Scramble.complete(answer, placed)) {
            delay(350) // let the last letter land
            vm.submitScramble(Scramble.display(answer, tiles, placed), usedHint)
        }
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(stringResource(R.string.scramble_hint), style = MaterialTheme.typography.bodyMedium)
        // Slots: one per letter, gaps where the answer has spaces.
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            var letter = 0
            answer.trim().forEach { c ->
                if (c.isWhitespace()) {
                    Spacer(Modifier.width(slot / 2))
                } else {
                    val pos = letter++
                    val tile = placed.getOrNull(pos)
                    Slot(tile?.let { tiles[it] }, slot) { if (tile != null) placed = placed.filterIndexed { i, _ -> i != pos } }
                }
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            tiles.forEachIndexed { i, ch ->
                val free = i !in placed
                Box(Modifier.size(52.dp)) {
                    androidx.compose.animation.AnimatedVisibility(
                        free,
                        enter = scaleIn(spring(dampingRatio = Spring.DampingRatioMediumBouncy)),
                    ) {
                        LetterTile(ch) { if (!Scramble.complete(answer, placed)) placed = placed + i }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(
                onClick = {
                    usedHint = true
                    placed = Scramble.hint(answer, tiles, placed)
                },
                modifier = Modifier.heightIn(min = KidTouchTarget),
            ) {
                Icon(Icons.Filled.Lightbulb, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.scramble_help))
            }
            TextButton(onClick = {
                placed = placed.dropLast(1)
            }, enabled = placed.isNotEmpty(), modifier = Modifier.heightIn(min = KidTouchTarget)) {
                Icon(Icons.AutoMirrored.Filled.Backspace, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.scramble_undo))
            }
        }
    }
}

@Composable
private fun Slot(letter: Char?, width: Dp, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        enabled = letter != null,
        shape = MaterialTheme.shapes.small,
        color = if (letter != null) TileColor else colors.surfaceContainerHigh,
        border = BorderStroke(2.dp, if (letter != null) Color(0xFFE0A030) else colors.outlineVariant),
        modifier = Modifier.width(width).height(48.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(letter?.toString().orEmpty(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = TileText)
        }
    }
}

@Composable
private fun LetterTile(letter: Char, onClick: () -> Unit) {
    val desc = stringResource(R.string.scramble_tile_desc, letter.toString())
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = TileColor,
        shadowElevation = 3.dp,
        border = BorderStroke(2.dp, Color(0xFFE0A030)),
        modifier = Modifier.size(52.dp).semantics { contentDescription = desc },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(letter.toString(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = TileText)
        }
    }
}
