package de.volab.app.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.volab.app.R
import de.volab.app.data.secure.PinManager

/** Numeric keypad with big buttons and masked dots. Avoids the soft keyboard. */
@Composable
fun PinPad(
    value: String,
    onValueChange: (String) -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    maxLength: Int = PinManager.MAX_LENGTH,
) {
    val dotsDescription = pluralStringResource(R.plurals.pin_entered_digits, value.length, value.length)
    Column(modifier.widthIn(max = 360.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            Modifier.semantics { contentDescription = dotsDescription },
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            repeat(maxOf(PinManager.MIN_LENGTH, value.length)) { i ->
                val filled = i < value.length
                Box(
                    Modifier.size(18.dp).clip(CircleShape)
                        .background(if (filled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface)
                        .border(2.dp, MaterialTheme.colorScheme.primary, CircleShape),
                )
            }
        }
        Spacer(Modifier.size(24.dp))
        val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"))
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                row.forEach { d -> Digit(d, enabled) { if (value.length < maxLength) onValueChange(value + d) } }
            }
            Spacer(Modifier.size(12.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = { onValueChange(value.dropLast(1)) },
                enabled = enabled && value.isNotEmpty(),
                modifier = Modifier.size(72.dp),
            ) { Icon(Icons.AutoMirrored.Filled.Backspace, contentDescription = stringResource(R.string.pin_delete_digit)) }
            Digit("0", enabled) { if (value.length < maxLength) onValueChange(value + "0") }
            IconButton(
                onClick = onSubmit,
                enabled = enabled && PinManager.isValidPin(value),
                modifier = Modifier.size(72.dp),
            ) { Icon(Icons.Filled.Check, contentDescription = stringResource(R.string.pin_confirm)) }
        }
    }
}

@Composable
private fun Digit(d: String, enabled: Boolean, onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(72.dp), shape = CircleShape) {
        Text(d, style = MaterialTheme.typography.headlineSmall)
    }
}
