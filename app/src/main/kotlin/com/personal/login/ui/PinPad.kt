package com.personal.login.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun PinPad(
    pin: String,
    pinLength: Int = 6,
    enabled: Boolean = true,
    onDigit: (Char) -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(pinLength) { index ->
                val filled = index < pin.length
                val color = if (filled) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.outlineVariant
                }
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .background(if (filled) color else MaterialTheme.colorScheme.surface, CircleShape)
                        .border(width = 2.dp, color = color, shape = CircleShape),
                )
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        val rows = listOf(
            listOf('1', '2', '3'),
            listOf('4', '5', '6'),
            listOf('7', '8', '9'),
        )
        Column(
            modifier = Modifier.widthIn(max = 300.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            rows.forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    row.forEach { digit ->
                        FilledTonalButton(
                            onClick = { onDigit(digit) },
                            enabled = enabled && pin.length < pinLength,
                            modifier = Modifier
                                .weight(1f)
                                .height(56.dp),
                        ) {
                            Text(
                                text = digit.toString(),
                                style = MaterialTheme.typography.titleLarge,
                            )
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Button(
                    onClick = onClear,
                    enabled = enabled && pin.isNotEmpty(),
                    modifier = Modifier
                        .weight(1f)
                        .height(56.dp),
                ) {
                    Text(text = "C")
                }
                FilledTonalButton(
                    onClick = { onDigit('0') },
                    enabled = enabled && pin.length < pinLength,
                    modifier = Modifier
                        .weight(1f)
                        .height(56.dp),
                ) {
                    Text(
                        text = "0",
                        style = MaterialTheme.typography.titleLarge,
                    )
                }
                Button(
                    onClick = onBackspace,
                    enabled = enabled && pin.isNotEmpty(),
                    modifier = Modifier
                        .weight(1f)
                        .height(56.dp),
                ) {
                    Text(text = "⌫")
                }
            }
        }
    }
}
