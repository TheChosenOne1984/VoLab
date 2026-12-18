package de.volab.app.ui.progress

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Cake
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Celebration
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.EventRepeat
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.FilterVintage
import androidx.compose.material.icons.filled.Fireplace
import androidx.compose.material.icons.filled.Flare
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Forest
import androidx.compose.material.icons.filled.Grass
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Landscape
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.LocalFlorist
import androidx.compose.material.icons.filled.ManageSearch
import androidx.compose.material.icons.filled.MilitaryTech
import androidx.compose.material.icons.filled.Park
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Rocket
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.SortByAlpha
import androidx.compose.material.icons.filled.Spa
import androidx.compose.material.icons.filled.Speed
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import de.volab.app.R
import de.volab.app.domain.game.Sticker
import de.volab.app.domain.game.StickerKind

/** Look of a sticker: icon, colour and name. What it takes comes from its family and goal ([stickerGoalText]). */
data class StickerLook(val icon: ImageVector, val color: Color, @StringRes val title: Int)

fun Sticker.look(): StickerLook = when (this) {
    Sticker.FIRST_ROUND -> StickerLook(Icons.Filled.Celebration, Color(0xFF7E57C2), R.string.sticker_first_round)
    Sticker.ROUNDS_25 -> StickerLook(Icons.Filled.DirectionsRun, Color(0xFF6A4FB3), R.string.sticker_rounds_25)
    Sticker.ROUNDS_100 -> StickerLook(Icons.Filled.MilitaryTech, Color(0xFF5E35B1), R.string.sticker_rounds_100)
    Sticker.ROUNDS_250 -> StickerLook(Icons.Filled.RocketLaunch, Color(0xFF4527A0), R.string.sticker_rounds_250)
    Sticker.STARS_25 -> StickerLook(Icons.Filled.Star, Color(0xFFF2B53A), R.string.sticker_stars_25)
    Sticker.STARS_100 -> StickerLook(Icons.Filled.Stars, Color(0xFFE59400), R.string.sticker_stars_100)
    Sticker.STARS_300 -> StickerLook(Icons.Filled.AutoAwesome, Color(0xFFD17A00), R.string.sticker_stars_300)
    Sticker.STARS_750 -> StickerLook(Icons.Filled.Flare, Color(0xFFC25E00), R.string.sticker_stars_750)
    Sticker.STARS_1500 -> StickerLook(Icons.Filled.Public, Color(0xFF9E4A00), R.string.sticker_stars_1500)
    Sticker.STREAK_3 -> StickerLook(Icons.Filled.LocalFireDepartment, Color(0xFFFF7043), R.string.sticker_streak_3)
    Sticker.STREAK_7 -> StickerLook(Icons.Filled.Whatshot, Color(0xFFF4511E), R.string.sticker_streak_7)
    Sticker.STREAK_14 -> StickerLook(Icons.Filled.Fireplace, Color(0xFFE64A19), R.string.sticker_streak_14)
    Sticker.STREAK_30 -> StickerLook(Icons.Filled.WorkspacePremium, Color(0xFFC62828), R.string.sticker_streak_30)
    Sticker.STREAK_100 -> StickerLook(Icons.Filled.Rocket, Color(0xFFAD1457), R.string.sticker_streak_100)
    Sticker.STREAK_365 -> StickerLook(Icons.Filled.Cake, Color(0xFF880E4F), R.string.sticker_streak_365)
    Sticker.DAYS_10 -> StickerLook(Icons.Filled.CalendarMonth, Color(0xFF5C6BC0), R.string.sticker_days_10)
    Sticker.DAYS_30 -> StickerLook(Icons.Filled.EventAvailable, Color(0xFF3F51B5), R.string.sticker_days_30)
    Sticker.DAYS_100 -> StickerLook(Icons.Filled.EventRepeat, Color(0xFF303F9F), R.string.sticker_days_100)
    Sticker.DAYS_200 -> StickerLook(Icons.Filled.School, Color(0xFF283593), R.string.sticker_days_200)
    Sticker.DAYS_365 -> StickerLook(Icons.Filled.Landscape, Color(0xFF1A237E), R.string.sticker_days_365)
    Sticker.PERFECT -> StickerLook(Icons.Filled.Verified, Color(0xFF26A69A), R.string.sticker_perfect)
    Sticker.PERFECT_10 -> StickerLook(Icons.Filled.EmojiEvents, Color(0xFF00897B), R.string.sticker_perfect_10)
    Sticker.PERFECT_50 -> StickerLook(Icons.Filled.Diamond, Color(0xFF00695C), R.string.sticker_perfect_50)
    Sticker.FLOWER_1 -> StickerLook(Icons.Filled.LocalFlorist, Color(0xFFEC407A), R.string.sticker_flower_1)
    Sticker.FLOWER_10 -> StickerLook(Icons.Filled.FilterVintage, Color(0xFFD81B60), R.string.sticker_flower_10)
    Sticker.FLOWER_25 -> StickerLook(Icons.Filled.Spa, Color(0xFF66BB6A), R.string.sticker_flower_25)
    Sticker.FLOWER_100 -> StickerLook(Icons.Filled.Park, Color(0xFF43A047), R.string.sticker_flower_100)
    Sticker.FLOWER_250 -> StickerLook(Icons.Filled.Grass, Color(0xFF2E7D32), R.string.sticker_flower_250)
    Sticker.FLOWER_500 -> StickerLook(Icons.Filled.Forest, Color(0xFF1B5E20), R.string.sticker_flower_500)
    Sticker.CORRECT_100 -> StickerLook(Icons.Filled.CheckCircle, Color(0xFF8BC34A), R.string.sticker_correct_100)
    Sticker.CORRECT_500 -> StickerLook(Icons.Filled.Lightbulb, Color(0xFF7CB342), R.string.sticker_correct_500)
    Sticker.CORRECT_1000 -> StickerLook(Icons.Filled.Psychology, Color(0xFF689F38), R.string.sticker_correct_1000)
    Sticker.CORRECT_2500 -> StickerLook(Icons.Filled.AutoStories, Color(0xFF558B2F), R.string.sticker_correct_2500)
    Sticker.CORRECT_5000 -> StickerLook(Icons.Filled.Insights, Color(0xFF33691E), R.string.sticker_correct_5000)
    Sticker.CORRECT_10000 -> StickerLook(Icons.Filled.Diamond, Color(0xFF1B3A0E), R.string.sticker_correct_10000)
    Sticker.BLITZ_10 -> StickerLook(Icons.Filled.Bolt, Color(0xFF29B6F6), R.string.sticker_blitz_10)
    Sticker.BLITZ_20 -> StickerLook(Icons.Filled.FlashOn, Color(0xFF0288D1), R.string.sticker_blitz_20)
    Sticker.BLITZ_30 -> StickerLook(Icons.Filled.Speed, Color(0xFF01579B), R.string.sticker_blitz_30)
    Sticker.MATCH_FIRST -> StickerLook(Icons.Filled.Extension, Color(0xFF8D6E63), R.string.sticker_match_first)
    Sticker.MATCH_10 -> StickerLook(Icons.Filled.ManageSearch, Color(0xFF6D4C41), R.string.sticker_match_10)
    Sticker.MATCH_50 -> StickerLook(Icons.Filled.Dashboard, Color(0xFF4E342E), R.string.sticker_match_50)
    Sticker.SCRAMBLE_FIRST -> StickerLook(Icons.Filled.TextFields, Color(0xFFAB47BC), R.string.sticker_scramble_first)
    Sticker.SCRAMBLE_10 -> StickerLook(Icons.Filled.SortByAlpha, Color(0xFF8E24AA), R.string.sticker_scramble_10)
    Sticker.SCRAMBLE_50 -> StickerLook(Icons.Filled.AutoFixHigh, Color(0xFF6A1B9A), R.string.sticker_scramble_50)
}

/** "Sammle 100 Sterne." – one plural per family, with the goal as number. */
@Composable
fun stickerGoalText(sticker: Sticker): String {
    val res = when (sticker.kind) {
        StickerKind.ROUNDS -> R.plurals.sticker_goal_rounds
        StickerKind.STARS -> R.plurals.sticker_goal_stars
        StickerKind.STREAK -> R.plurals.sticker_goal_streak
        StickerKind.DAYS -> R.plurals.sticker_goal_days
        StickerKind.PERFECT -> R.plurals.sticker_goal_perfect
        StickerKind.FLOWERS -> R.plurals.sticker_goal_flowers
        StickerKind.CORRECT -> R.plurals.sticker_goal_correct
        StickerKind.BLITZ -> R.plurals.sticker_goal_blitz
        StickerKind.MATCH -> R.plurals.sticker_goal_match
        StickerKind.SCRAMBLE -> R.plurals.sticker_goal_scramble
    }
    return pluralStringResource(res, sticker.goal, sticker.goal)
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
