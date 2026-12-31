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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.personal.login.MainActivity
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
import kotlin.math.roundToInt

class LockActivity : ComponentActivity() {
    private var targetPackage by mutableStateOf("")
    private var appLabel by mutableStateOf("Aplikasi")
    private var reasonLabel by mutableStateOf("Di luar jadwal main")
    private var detailLabel by mutableStateOf<String?>(null)
    private var selectedMinutes by mutableIntStateOf(PolicyEngine.DEFAULT_BYPASS_MINUTES)
    private var enteredPin by mutableStateOf("")
    private var errorText by mutableStateOf<String?>(null)

    private lateinit var sqliteBridge: SqliteBridge
    private lateinit var secretStore: KeystoreSecretStore

    @OptIn(ExperimentalLayoutApi::class)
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
                            .padding(horizontal = 24.dp, vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = appLabel,
                            style = MaterialTheme.typography.headlineMedium,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = reasonLabel,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center,
                        )
                        if (detailLabel != null) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = detailLabel!!,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }

                        Spacer(modifier = Modifier.height(20.dp))

                        Text(
                            text = "Durasi akses: ${formatDurationLabel(selectedMinutes)}",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ACCESS_PRESETS.forEach { (minutes, label) ->
                                FilterChip(
                                    selected = selectedMinutes == minutes,
                                    onClick = { selectedMinutes = minutes },
                                    label = { Text(text = label) },
                                )
                            }
                        }
                        Slider(
                            value = selectedMinutes.toFloat(),
                            onValueChange = {
                                selectedMinutes = it.roundToInt().coerceIn(
                                    PolicyEngine.MIN_BYPASS_MINUTES,
                                    PolicyEngine.MAX_BYPASS_MINUTES,
                                )
                            },
                            valueRange = PolicyEngine.MIN_BYPASS_MINUTES.toFloat()..PolicyEngine.MAX_BYPASS_MINUTES.toFloat(),
                            modifier = Modifier.fillMaxWidth(),
                        )

                        Spacer(modifier = Modifier.height(10.dp))
                        if (errorText != null) {
                            Text(
                                text = errorText!!,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                        } else {
                            Text(
                                text = "Masukkan PIN harian 6 angka untuk masuk",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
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

                        Spacer(modifier = Modifier.height(16.dp))

                        OutlinedButton(
                            onClick = ::goHome,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                        ) {
                            Text(text = "Kembali ke Home")
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        TextButton(onClick = ::openPeekPin) {
                            Text(text = "Intip PIN Hari Ini")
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
                "Terkunci 24/7"
            } else {
                "Di luar jadwal main"
            }
        }
        detailLabel = when (rawReason) {
            BlockReason.SESSION_TIMER.name -> "Tunggu 5 menit untuk sesi baru atau masuk dengan PIN harian."
            BlockReason.DAILY_TIMER.name -> "Kuota harian habis untuk hari ini."
            else -> {
                val nowDate = LocalDate.now()
                val nowTime = LocalTime.now()
                PolicyEngine.nextAllowedWindow(
                    schedules = schedules,
                    dayOfWeek = nowDate.dayOfWeek.value,
                    minuteOfDay = nowTime.hour * 60 + nowTime.minute,
                )?.let {
                    val dayName = DAY_NAMES[it.dayOfWeek - 1]
                    "Jadwal main berikutnya: $dayName ${PolicyEngine.formatMinutes(it.startMinute)}"
                }
            }
        }
        selectedMinutes = PolicyEngine.DEFAULT_BYPASS_MINUTES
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
        val durationMs = PolicyEngine.clampBypassDurationMs(selectedMinutes)
        if (targetPackage.isNotBlank()) {
            sqliteBridge.upsertBypassGrant(
                BypassGrantRow(
                    packageName = targetPackage,
                    grantedAtEpochMs = nowEpoch,
                    expiresAtElapsedMs = nowElapsed + durationMs,
                    expiresAtEpochMs = nowEpoch + durationMs,
                ),
            )
            ScheduleAlarmScheduler.scheduleBypassEnd(
                context = this,
                packageName = targetPackage,
                triggerAtElapsedMs = nowElapsed + durationMs,
            )
        }
        finishAndRemoveTask()
    }

    private fun openPeekPin() {
        val intent = Intent(this, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_OPEN_PEEK_PIN, true)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        startActivity(intent)
        finishAndRemoveTask()
    }

    private fun goHome() {
        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        startActivity(homeIntent)
        finishAndRemoveTask()
    }

    companion object {
        const val EXTRA_PACKAGE_NAME = "extra_package_name"
        const val EXTRA_APP_LABEL = "extra_app_label"
        const val EXTRA_BLOCK_REASON = "extra_block_reason"

        private val DAY_NAMES = listOf("Sen", "Sel", "Rab", "Kam", "Jum", "Sab", "Min")
        private val ACCESS_PRESETS = listOf(
            15 to "15m",
            30 to "30m",
            60 to "1j",
            120 to "2j",
        )

        private fun formatDurationLabel(minutes: Int): String {
            val hours = minutes / 60
            val rem = minutes % 60
            return when {
                hours == 0 -> "$rem menit"
                rem == 0 -> "$hours jam"
                else -> "$hours jam $rem menit"
            }
        }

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
