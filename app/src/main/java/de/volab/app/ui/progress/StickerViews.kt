package de.volab.app.ui.progress

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Celebration
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.LocalFlorist
import androidx.compose.material.icons.filled.Park
import androidx.compose.material.icons.filled.Spa
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Stars
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import de.volab.app.R
import de.volab.app.domain.game.Sticker

/** Look of a sticker: icon, colour, name and what it takes. */
data class StickerLook(val icon: ImageVector, val color: Color, @StringRes val title: Int, @StringRes val desc: Int)

fun Sticker.look(): StickerLook = when (this) {
    Sticker.FIRST_ROUND -> StickerLook(
        Icons.Filled.Celebration,
        Color(0xFF7E57C2),
        R.string.sticker_first_round,
        R.string.sticker_first_round_desc,
    )
    Sticker.STARS_10 -> StickerLook(Icons.Filled.Star, Color(0xFFF2B53A), R.string.sticker_stars_10, R.string.sticker_stars_10_desc)
    Sticker.STARS_50 -> StickerLook(Icons.Filled.Stars, Color(0xFFE59400), R.string.sticker_stars_50, R.string.sticker_stars_50_desc)
    Sticker.STARS_200 -> StickerLook(
        Icons.Filled.AutoAwesome,
        Color(0xFFD17A00),
        R.string.sticker_stars_200,
        R.string.sticker_stars_200_desc,
    )
    Sticker.STREAK_3 -> StickerLook(
        Icons.Filled.LocalFireDepartment,
        Color(0xFFFF7043),
        R.string.sticker_streak_3,
        R.string.sticker_streak_3_desc,
    )
    Sticker.STREAK_7 -> StickerLook(Icons.Filled.Whatshot, Color(0xFFF4511E), R.string.sticker_streak_7, R.string.sticker_streak_7_desc)
    Sticker.STREAK_30 -> StickerLook(
        Icons.Filled.WorkspacePremium,
        Color(0xFFC62828),
        R.string.sticker_streak_30,
        R.string.sticker_streak_30_desc,
    )
    Sticker.DAYS_20 -> StickerLook(Icons.Filled.CalendarMonth, Color(0xFF5C6BC0), R.string.sticker_days_20, R.string.sticker_days_20_desc)
    Sticker.PERFECT -> StickerLook(Icons.Filled.Verified, Color(0xFF26A69A), R.string.sticker_perfect, R.string.sticker_perfect_desc)
    Sticker.PERFECT_10 -> StickerLook(
        Icons.Filled.EmojiEvents,
        Color(0xFF00897B),
        R.string.sticker_perfect_10,
        R.string.sticker_perfect_10_desc,
    )
    Sticker.FLOWER_1 -> StickerLook(Icons.Filled.LocalFlorist, Color(0xFFEC407A), R.string.sticker_flower_1, R.string.sticker_flower_1_desc)
    Sticker.FLOWER_25 -> StickerLook(Icons.Filled.Spa, Color(0xFF66BB6A), R.string.sticker_flower_25, R.string.sticker_flower_25_desc)
    Sticker.FLOWER_100 -> StickerLook(Icons.Filled.Park, Color(0xFF2E7D32), R.string.sticker_flower_100, R.string.sticker_flower_100_desc)
    Sticker.BLITZ_10 -> StickerLook(Icons.Filled.Bolt, Color(0xFF29B6F6), R.string.sticker_blitz_10, R.string.sticker_blitz_10_desc)
    Sticker.BLITZ_20 -> StickerLook(Icons.Filled.FlashOn, Color(0xFF0277BD), R.string.sticker_blitz_20, R.string.sticker_blitz_20_desc)
    Sticker.MATCH_FIRST -> StickerLook(
        Icons.Filled.Extension,
        Color(0xFF8D6E63),
        R.string.sticker_match_first,
        R.string.sticker_match_first_desc,
    )
    Sticker.SCRAMBLE_FIRST -> StickerLook(
        Icons.Filled.TextFields,
        Color(0xFFAB47BC),
        R.string.sticker_scramble_first,
        R.string.sticker_scramble_first_desc,
    )
}

/** Round badge; locked stickers are grey outlines. */
@Composable
fun StickerBadge(sticker: Sticker, unlocked: Boolean, size: Dp = 72.dp) {
    val look = sticker.look()
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = CircleShape,
        color = if (unlocked) look.color else colors.surfaceContainerHigh,
        border = BorderStroke(3.dp, if (unlocked) Color.White else colors.outlineVariant),
        shadowElevation = if (unlocked) 4.dp else 0.dp,
        modifier = Modifier.size(size),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                look.icon,
                contentDescription = null,
                tint = if (unlocked) Color.White else colors.outline,
                modifier = Modifier.size(size * 0.55f),
            )
        }
    }
}
