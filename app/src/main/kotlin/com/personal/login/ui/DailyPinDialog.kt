package com.personal.login.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.personal.login.core.DailyPin
import com.personal.login.data.KeystoreSecretStore
import java.time.LocalDate

@Composable
fun DailyPinDialog(
    title: String,
    secretStore: KeystoreSecretStore,
    onVerified: () -> Unit,
    onDismiss: () -> Unit,
) {
    var enteredPin by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = title) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "Masukkan PIN harian 6 angka untuk melanjutkan.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (errorText != null) {
                    Text(
                        text = errorText!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                PinPad(
                    pin = enteredPin,
                    pinLength = DailyPin.PIN_LENGTH,
                    onDigit = { digit ->
                        errorText = null
                        if (enteredPin.length < DailyPin.PIN_LENGTH) {
                            val updated = enteredPin + digit
                            if (updated.length < DailyPin.PIN_LENGTH) {
                                enteredPin = updated
                            } else {
                                val valid = runCatching {
                                    val seed = secretStore.getDailySeed() ?: return@runCatching false
                                    DailyPin.verify(seed, LocalDate.now().toString(), updated)
                                }.getOrDefault(false)
                                if (valid) {
                                    enteredPin = ""
                                    onVerified()
                                } else {
                                    enteredPin = ""
                                    errorText = "PIN harian tidak cocok."
                                }
                            }
                        }
                    },
                    onBackspace = {
                        if (enteredPin.isNotEmpty()) enteredPin = enteredPin.dropLast(1)
                    },
                    onClear = {
                        enteredPin = ""
                        errorText = null
                    },
                )
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "Batal")
            }
        },
    )
}
