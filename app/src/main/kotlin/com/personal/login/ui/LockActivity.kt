package com.personal.login.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.personal.login.core.BlockReason
import com.personal.login.core.DailyPin
import com.personal.login.core.PolicyEngine
import com.personal.login.core.ScheduleSlot
import com.personal.login.data.BypassGrantRow
import com.personal.login.data.KeystoreSecretStore
import com.personal.login.data.SqliteBridge
import com.personal.login.system.ScheduleAlarmScheduler
import java.time.LocalDate
import java.time.LocalTime

class LockActivity : ComponentActivity() {
    private var targetPackage by mutableStateOf("")
    private var appLabel by mutableStateOf("Aplikasi")
    private var reasonLabel by mutableStateOf("Di luar jadwal")
    private var nextWindowLabel by mutableStateOf<String?>(null)
    private var showPinPad by mutableStateOf(false)
    private var enteredPin by mutableStateOf("")
    private var errorText by mutableStateOf<String?>(null)

    private lateinit var sqliteBridge: SqliteBridge
    private lateinit var secretStore: KeystoreSecretStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sqliteBridge = SqliteBridge.getInstance(this)
        secretStore = KeystoreSecretStore(this)
        applyIntent(intent)

        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    goHome()
                }
            },
        )

        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 24.dp, vertical = 40.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = appLabel,
                            style = MaterialTheme.typography.headlineMedium,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = reasonLabel,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center,
                        )
                        if (nextWindowLabel != null) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = nextWindowLabel!!,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }

                        Spacer(modifier = Modifier.height(28.dp))

                        Button(
                            onClick = ::goHome,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                        ) {
                            Text(text = "Kembali ke Home")
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        OutlinedButton(
                            onClick = {
                                showPinPad = !showPinPad
                                enteredPin = ""
                                errorText = null
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                        ) {
                            Text(text = if (showPinPad) "Tutup Keypad PIN" else "Masukkan PIN Harian")
                        }

                        if (showPinPad) {
                            Spacer(modifier = Modifier.height(20.dp))
                            if (errorText != null) {
                                Text(
                                    text = errorText!!,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.error,
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                            }
                            PinPad(
                                pin = enteredPin,
                                pinLength = DailyPin.PIN_LENGTH,
                                onDigit = ::onPinDigit,
                                onBackspace = {
                                    if (enteredPin.isNotEmpty()) enteredPin = enteredPin.dropLast(1)
                                },
                                onClear = {
                                    enteredPin = ""
                                    errorText = null
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyIntent(intent)
    }

    private fun applyIntent(source: Intent?) {
        val pkg = source?.getStringExtra(EXTRA_PACKAGE_NAME).orEmpty()
        targetPackage = pkg
        appLabel = source?.getStringExtra(EXTRA_APP_LABEL).orEmpty().ifBlank { "Aplikasi" }
        val rawReason = source?.getStringExtra(EXTRA_BLOCK_REASON).orEmpty()
        val schedules = if (pkg.isNotBlank()) {
            sqliteBridge.listScheduleWindows(pkg).map {
                ScheduleSlot(it.dayOfWeek, it.startMinute, it.endMinute)
            }
        } else {
            emptyList()
        }
        val app = if (pkg.isNotBlank()) sqliteBridge.getManagedApp(pkg) else null
        reasonLabel = when (rawReason) {
            BlockReason.SESSION_TIMER.name -> "Batas sesi habis"
            BlockReason.DAILY_TIMER.name -> "Batas harian habis"
            else -> if (schedules.isEmpty() && app?.sessionLimitMinutes == null && app?.dailyLimitMinutes == null) {
                "Diblokir 24/7"
            } else {
                "Di luar jadwal"
            }
        }
        val nowDate = LocalDate.now()
        val nowTime = LocalTime.now()
        val next = PolicyEngine.nextAllowedWindow(
            schedules = schedules,
            dayOfWeek = nowDate.dayOfWeek.value,
            minuteOfDay = nowTime.hour * 60 + nowTime.minute,
        )
        nextWindowLabel = next?.let {
            val dayName = DAY_NAMES[it.dayOfWeek - 1]
            "Jadwal buka berikutnya: $dayName ${PolicyEngine.formatMinutes(it.startMinute)}"
        }
        showPinPad = false
        enteredPin = ""
        errorText = null
    }

    private fun onPinDigit(digit: Char) {
        errorText = null
        if (enteredPin.length >= DailyPin.PIN_LENGTH) return
        val updated = enteredPin + digit
        if (updated.length < DailyPin.PIN_LENGTH) {
            enteredPin = updated
            return
        }
        val valid = runCatching {
            val seed = secretStore.getDailySeed() ?: return@runCatching false
            DailyPin.verify(seed, LocalDate.now().toString(), updated)
        }.getOrDefault(false)

        if (!valid) {
            enteredPin = ""
            errorText = "PIN harian salah."
            return
        }

        val nowElapsed = SystemClock.elapsedRealtime()
        val nowEpoch = System.currentTimeMillis()
        if (targetPackage.isNotBlank()) {
            sqliteBridge.upsertBypassGrant(
                BypassGrantRow(
                    packageName = targetPackage,
                    grantedAtEpochMs = nowEpoch,
                    expiresAtElapsedMs = nowElapsed + PolicyEngine.BYPASS_DURATION_MS,
                    expiresAtEpochMs = nowEpoch + PolicyEngine.BYPASS_DURATION_MS,
                ),
            )
            ScheduleAlarmScheduler.scheduleBypassEnd(
                context = this,
                packageName = targetPackage,
                triggerAtElapsedMs = nowElapsed + PolicyEngine.BYPASS_DURATION_MS,
            )
        }
        finish()
    }

    private fun goHome() {
        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        startActivity(homeIntent)
        finish()
    }

    companion object {
        const val EXTRA_PACKAGE_NAME = "extra_package_name"
        const val EXTRA_APP_LABEL = "extra_app_label"
        const val EXTRA_BLOCK_REASON = "extra_block_reason"

        private val DAY_NAMES = listOf("Sen", "Sel", "Rab", "Kam", "Jum", "Sab", "Min")

        fun createIntent(
            context: Context,
            packageName: String,
            appLabel: String,
            blockReason: String,
        ): Intent = Intent(context, LockActivity::class.java).apply {
            putExtra(EXTRA_PACKAGE_NAME, packageName)
            putExtra(EXTRA_APP_LABEL, appLabel)
            putExtra(EXTRA_BLOCK_REASON, blockReason)
        }
    }
}
