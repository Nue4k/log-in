package com.personal.login.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.SystemClock
import android.view.WindowManager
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.personal.login.core.DailyPin
import com.personal.login.core.LockoutState
import com.personal.login.core.MasterPin
import com.personal.login.data.KeystoreSecretStore
import kotlinx.coroutines.delay
import java.time.LocalDate
import kotlin.math.ceil

private const val PEEK_COOLDOWN_SECONDS = 10

private enum class PeekStep {
    VERIFY_MASTER_PIN,
    COOLDOWN,
    REVEALED,
}

@Composable
fun PeekPinScreen(
    secretStore: KeystoreSecretStore,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(context) {
        val window = context.findActivity()?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    var step by remember { mutableStateOf(PeekStep.VERIFY_MASTER_PIN) }
    var enteredMasterPin by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }
    var lockoutState by remember {
        mutableStateOf(
            LockoutState(
                failCount = secretStore.getMasterPinFailCount(),
                lockoutUntilElapsedMs = secretStore.getMasterPinLockoutUntilElapsed(),
            ),
        )
    }
    var lockoutRemainingSec by remember { mutableIntStateOf(0) }

    var isForeground by remember { mutableStateOf(true) }
    var cooldownRemainingSec by remember { mutableIntStateOf(PEEK_COOLDOWN_SECONDS) }
    var interruptedNotice by remember { mutableStateOf<String?>(null) }
    var revealedPin by remember { mutableStateOf<String?>(null) }
    var revealError by remember { mutableStateOf<String?>(null) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    isForeground = true
                }
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    isForeground = false
                    if (step == PeekStep.COOLDOWN || step == PeekStep.REVEALED) {
                        step = PeekStep.COOLDOWN
                        cooldownRemainingSec = PEEK_COOLDOWN_SECONDS
                        revealedPin = null
                        revealError = null
                        interruptedNotice = "Hitung mundur dibatalkan karena layar ditinggalkan."
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(lockoutState.lockoutUntilElapsedMs) {
        while (true) {
            val remainingMs = MasterPin.remainingLockoutMs(lockoutState, SystemClock.elapsedRealtime())
            lockoutRemainingSec = ceil(remainingMs / 1000.0).toInt()
            if (remainingMs <= 0L) break
            delay(250L)
        }
    }

    LaunchedEffect(step, isForeground) {
        if (step != PeekStep.COOLDOWN || !isForeground) return@LaunchedEffect
        while (cooldownRemainingSec > 0) {
            delay(1_000L)
            cooldownRemainingSec -= 1
        }
        val result = runCatching {
            val seed = secretStore.getDailySeed() ?: error("missing seed")
            DailyPin.generate(seed, LocalDate.now().toString())
        }
        revealedPin = result.getOrNull()
        revealError = if (result.isFailure) {
            "Gagal membuka kunci keamanan perangkat."
        } else {
            null
        }
        interruptedNotice = null
        step = PeekStep.REVEALED
    }

    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Intip PIN Hari Ini",
                    style = MaterialTheme.typography.headlineSmall,
                )
                TextButton(onClick = onBack) {
                    Text(text = "Kembali")
                }
            }

            when (step) {
                PeekStep.VERIFY_MASTER_PIN -> {
                    val lockedOut = lockoutRemainingSec > 0
                    Text(
                        text = "Masukkan Master PIN 6 angka untuk memulai jeda tunggu $PEEK_COOLDOWN_SECONDS detik.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (lockedOut) {
                        Text(
                            text = "Terlalu banyak percobaan salah. Coba lagi dalam $lockoutRemainingSec detik.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    } else if (errorText != null) {
                        Text(
                            text = errorText!!,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    PinPad(
                        pin = enteredMasterPin,
                        pinLength = MasterPin.PIN_LENGTH,
                        enabled = !lockedOut,
                        onDigit = { digit ->
                            if (lockedOut || enteredMasterPin.length >= MasterPin.PIN_LENGTH) return@PinPad
                            errorText = null
                            val updated = enteredMasterPin + digit
                            if (updated.length < MasterPin.PIN_LENGTH) {
                                enteredMasterPin = updated
                                return@PinPad
                            }
                            val creds = secretStore.getMasterPinCredentials()
                            val valid = creds != null && MasterPin.verify(updated, creds.first, creds.second)
                            val nextState = MasterPin.recordAttemptResult(
                                state = lockoutState,
                                success = valid,
                                nowElapsedMs = SystemClock.elapsedRealtime(),
                            )
                            lockoutState = nextState
                            secretStore.saveMasterPinLockoutState(
                                failCount = nextState.failCount,
                                lockoutUntilElapsedMs = nextState.lockoutUntilElapsedMs,
                            )
                            enteredMasterPin = ""
                            if (valid) {
                                cooldownRemainingSec = PEEK_COOLDOWN_SECONDS
                                interruptedNotice = null
                                step = PeekStep.COOLDOWN
                            } else {
                                errorText = "Master PIN salah."
                            }
                        },
                        onBackspace = {
                            if (enteredMasterPin.isNotEmpty()) enteredMasterPin = enteredMasterPin.dropLast(1)
                        },
                        onClear = {
                            enteredMasterPin = ""
                            errorText = null
                        },
                    )
                }

                PeekStep.COOLDOWN -> {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = "Tetap di layar ini: $cooldownRemainingSec detik",
                                style = MaterialTheme.typography.titleLarge,
                            )
                            LinearProgressIndicator(
                                progress = {
                                    (PEEK_COOLDOWN_SECONDS - cooldownRemainingSec).toFloat() /
                                        PEEK_COOLDOWN_SECONDS.toFloat()
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Text(
                                text = "Meninggalkan layar ini akan mereset hitung mundur dari $PEEK_COOLDOWN_SECONDS detik.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (interruptedNotice != null) {
                                Text(
                                    text = interruptedNotice!!,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }

                PeekStep.REVEALED -> {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            if (revealError != null) {
                                Text(
                                    text = revealError!!,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            } else {
                                Text(
                                    text = "PIN Hari Ini",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    text = revealedPin.orEmpty().chunked(3).joinToString(" "),
                                    style = MaterialTheme.typography.displaySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = "Otomatis berubah pukul 00:00 waktu lokal.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    Button(
                        onClick = onBack,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                    ) {
                        Text(text = "Selesai")
                    }
                }
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
