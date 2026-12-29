package de.volab.app.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.volab.app.domain.game.Sticker
import de.volab.app.ui.progress.look
import kotlin.random.Random

private val Backgrounds = listOf(
    Color(0xFF1F6B5B),
    Color(0xFF3F5AA8),
    Color(0xFF8E3B8C),
    Color(0xFFB4442D),
    Color(0xFF6B5B1F),
    Color(0xFF2B6E8F),
    Color(0xFF5A4FB0),
    Color(0xFF7D3C3C),
)

/**
 * Avatar: random pattern (from [seed]) behind the large first letter of [name]. Decorative only.
 * [badge]: a sticker the child chose to wear, drawn small at the bottom right (Kai, Dez. 2026).
 */
@Composable
fun Avatar(name: String, seed: Int, modifier: Modifier = Modifier, size: Dp = 72.dp, badge: Sticker? = null) {
    val spec = remember(seed) {
        val r = Random(seed)
        Triple(Backgrounds[r.nextInt(Backgrounds.size)], r.nextInt(4), r.nextLong())
    }
    Box(modifier.size(size)) {
        Box(
            modifier = Modifier.size(size).clip(CircleShape).clearAndSetSemantics { },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(size)) {
                drawRect(spec.first)
                drawPattern(spec.second, Random(spec.third))
            }
            Text(
                text = name.trim().firstOrNull()?.uppercase() ?: "?",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = (size.value * 0.5f).sp,
            )
        }
        badge?.let { AvatarBadge(it, size, Modifier.align(Alignment.BottomEnd)) }
    }
}

/** The worn sticker: its colour and icon in a small circle with a white ring, a bit outside the avatar's edge. */
@Composable
private fun AvatarBadge(sticker: Sticker, avatarSize: Dp, modifier: Modifier) {
    val look = sticker.look()
    val badgeSize = avatarSize * BADGE_PART
    Box(
        modifier = modifier
            .offset(x = avatarSize * 0.04f, y = avatarSize * 0.04f)
            .size(badgeSize)
            .clip(CircleShape)
            .background(Color.White)
            .padding((badgeSize * 0.08f).coerceAtLeast(1.5.dp))
            .clip(CircleShape)
            .background(look.color)
            .clearAndSetSemantics { testTag = "avatar_badge_${sticker.name}" },
        contentAlignment = Alignment.Center,
    ) {
        Icon(look.icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(badgeSize * 0.6f))
    }
}

private const val BADGE_PART = 0.4f

private fun DrawScope.drawPattern(kind: Int, r: Random) {
    val overlay = Color.White.copy(alpha = 0.18f)
    val w = size.width
    val h = size.height
    when (kind) {
        0 -> repeat(14) {
            // dots
            drawCircle(overlay, radius = w * (0.04f + r.nextFloat() * 0.08f), center = Offset(r.nextFloat() * w, r.nextFloat() * h))
        }
        1 -> { // stripes
            val step = w / (4 + r.nextInt(4))
            var x = -h
            while (x < w + h) {
                drawLine(overlay, Offset(x, 0f), Offset(x + h, h), strokeWidth = step / 3)
                x += step
            }
        }
        2 -> repeat(4) { i ->
            // waves
            val path = Path()
            val y0 = h * (0.15f + i * 0.25f)
            path.moveTo(0f, y0)
            val amp = h * (0.05f + r.nextFloat() * 0.06f)
            for (k in 0..8) path.quadraticTo(w * (k + 0.5f) / 8, y0 + if (k % 2 == 0) amp else -amp, w * (k + 1) / 8, y0)
            drawPath(path, overlay, style = Stroke(width = w * 0.05f))
        }
        else -> repeat(8) {
            // triangles
            val cx = r.nextFloat() * w
            val cy = r.nextFloat() * h
            val s = w * (0.08f + r.nextFloat() * 0.12f)
            val path = Path().apply {
                moveTo(cx, cy - s)
                lineTo(cx + s, cy + s)
                lineTo(cx - s, cy + s)
                close()
            }
            drawPath(path, overlay)
        }
    }
}
