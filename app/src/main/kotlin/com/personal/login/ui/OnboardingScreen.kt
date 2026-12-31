package com.personal.login.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.personal.login.core.MasterPin
import com.personal.login.data.KeystoreSecretStore
import com.personal.login.system.PermissionChecker
import com.personal.login.system.PermissionStatus

@Composable
fun OnboardingScreen(
    secretStore: KeystoreSecretStore,
    onCompleted: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasMasterPin by remember { mutableStateOf(secretStore.hasMasterPin()) }
    var firstPin by remember { mutableStateOf<String?>(null) }
    var currentPin by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf<String?>(null) }
    var permissionStatus by remember { mutableStateOf(PermissionChecker.checkStatus(context)) }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                permissionStatus = PermissionChecker.checkStatus(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = "Siapkan Log-In",
                style = MaterialTheme.typography.headlineSmall,
            )

            if (!hasMasterPin) {
                MasterPinSetupSection(
                    isConfirming = firstPin != null,
                    pin = currentPin,
                    errorText = pinError,
                    onDigit = { digit ->
                        pinError = null
                        if (currentPin.length < MasterPin.PIN_LENGTH) {
                            val updated = currentPin + digit
                            if (updated.length < MasterPin.PIN_LENGTH) {
                                currentPin = updated
                            } else if (firstPin == null) {
                                firstPin = updated
                                currentPin = ""
                            } else if (updated == firstPin) {
                                val salt = MasterPin.generateSalt()
                                val hash = MasterPin.hash(updated, salt)
                                secretStore.saveMasterPin(salt, hash)
                                secretStore.getOrCreateDailySeed()
                                hasMasterPin = true
                                firstPin = null
                                currentPin = ""
                                pinError = null
                            } else {
                                firstPin = null
                                currentPin = ""
                                pinError = "PIN tidak cocok. Ulangi dari awal."
                            }
                        }
                    },
                    onBackspace = {
                        if (currentPin.isNotEmpty()) currentPin = currentPin.dropLast(1)
                    },
                    onClear = {
                        currentPin = ""
                        pinError = null
                    },
                )
            } else {
                PermissionChecklistSection(
                    status = permissionStatus,
                    onOpenAccessibility = { PermissionChecker.openAccessibilitySettings(context) },
                    onOpenOverlay = { PermissionChecker.openOverlaySettings(context) },
                    onOpenExactAlarm = { PermissionChecker.openExactAlarmSettings(context) },
                    onOpenBattery = { PermissionChecker.openBatteryOptimizationSettings(context) },
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Button(
                onClick = onCompleted,
                enabled = hasMasterPin && permissionStatus.allRequiredGranted,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                Text(text = "Masuk ke Dashboard")
            }
        }
    }
}

@Composable
private fun MasterPinSetupSection(
    isConfirming: Boolean,
    pin: String,
    errorText: String?,
    onDigit: (Char) -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = if (isConfirming) {
                "Konfirmasi Master PIN (6 angka)"
            } else {
                "Buat Master PIN (6 angka)"
            },
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            text = "Master PIN dipakai untuk mengintip PIN harian. Tidak ada fitur reset di v1 selain Clear App Data.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (errorText != null) {
            Text(
                text = errorText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        PinPad(
            pin = pin,
            pinLength = MasterPin.PIN_LENGTH,
            onDigit = onDigit,
            onBackspace = onBackspace,
            onClear = onClear,
        )
    }
}

@Composable
private fun PermissionChecklistSection(
    status: PermissionStatus,
    onOpenAccessibility: () -> Unit,
    onOpenOverlay: () -> Unit,
    onOpenExactAlarm: () -> Unit,
    onOpenBattery: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = "Aktifkan izin wajib agar pemblokiran bekerja tanpa polling.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        PermissionItemCard(
            title = "Accessibility Service",
            description = "Mendeteksi aplikasi target saat dibuka dan mengembalikan ke Home.",
            granted = status.accessibilityGranted,
            actionLabel = "Buka Pengaturan",
            onAction = onOpenAccessibility,
        )
        PermissionItemCard(
            title = "Tampil di Atas Aplikasi (Overlay)",
            description = "Memungkinkan layar kunci muncul cepat di atas aplikasi terblokir.",
            granted = status.overlayGranted,
            actionLabel = "Buka Pengaturan",
            onAction = onOpenOverlay,
        )
        if (status.requiresExactAlarm) {
            PermissionItemCard(
                title = "Exact Alarm (Android 12+)",
                description = "Mengunci otomatis tepat saat jadwal atau timer habis.",
                granted = status.exactAlarmGranted,
                actionLabel = "Buka Pengaturan",
                onAction = onOpenExactAlarm,
            )
        }
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Opsional: Kecualikan Optimasi Baterai",
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    text = "Pada Xiaomi, Oppo, Vivo, atau Samsung, atur Log-In ke Unrestricted agar layanan tidak dimatikan sistem.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    onClick = onOpenBattery,
                    modifier = Modifier.height(48.dp),
                ) {
                    Text(text = "Pengaturan Baterai")
                }
            }
        }
    }
}

@Composable
private fun PermissionItemCard(
    title: String,
    description: String,
    granted: Boolean,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = if (granted) "Aktif" else "Belum Aktif",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (granted) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.error
                    },
                )
            }
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!granted) {
                OutlinedButton(
                    onClick = onAction,
                    modifier = Modifier.height(48.dp),
                ) {
                    Text(text = actionLabel)
                }
            }
        }
    }
}
