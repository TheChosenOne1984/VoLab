package de.volab.app.ui.progress

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.LocalFlorist
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.volab.app.R
import de.volab.app.ui.learn.RewardUi
import kotlinx.coroutines.delay

val StarGold = Color(0xFFF2B53A)

/** Stars popping in one after another. */
@Composable
fun StarRow(stars: Int, max: Int = 3) {
    val desc = pluralStringResource(R.plurals.reward_stars, stars, stars)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.semantics { contentDescription = desc }) {
        repeat(max) { i ->
            val scale = remember { Animatable(0f) }
            LaunchedEffect(Unit) {
                delay(250L * i)
                scale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow))
            }
            val on = i < stars
            Icon(
                if (on) Icons.Filled.Star else Icons.Outlined.StarOutline,
                contentDescription = null,
                tint = if (on) StarGold else MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.size(if (i == 1) 72.dp else 56.dp).graphicsLayer {
                    scaleX = scale.value
                    scaleY = scale.value
                },
            )
        }
    }
}

/** Everything a finished round gives: stars, growth, streak, new stickers. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RewardBlock(reward: RewardUi) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        StarRow(reward.stars)
        if (reward.grown > 0) {
            InfoLine(Icons.Filled.LocalFlorist, Color(0xFF43A047), pluralStringResource(R.plurals.reward_grown, reward.grown, reward.grown))
        }
        if (reward.streak >= 2) {
            InfoLine(
                Icons.Filled.LocalFireDepartment,
                Color(0xFFFF7043),
                pluralStringResource(R.plurals.reward_streak, reward.streak, reward.streak),
            )
        }
        if (reward.newStickers.isNotEmpty()) {
            Text(
                pluralStringResource(R.plurals.reward_new_stickers, reward.newStickers.size),
                style = MaterialTheme.typography.titleMedium,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                reward.newStickers.forEach { s ->
                    val scale = remember { Animatable(0.3f) }
                    LaunchedEffect(Unit) {
                        delay(900)
                        scale.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = Spring.StiffnessLow))
                    }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.widthIn(max = 120.dp).graphicsLayer {
                            scaleX = scale.value
                            scaleY = scale.value
                        },
                    ) {
                        StickerBadge(s, unlocked = true)
                        Text(stringResource(s.look().title), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoLine(icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = tint)
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.titleMedium)
    }
}
