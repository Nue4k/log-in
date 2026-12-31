package com.personal.login.ui

import android.os.SystemClock
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.personal.login.core.BlockReason
import com.personal.login.core.BypassWindow
import com.personal.login.core.PolicyDecision
import com.personal.login.core.PolicyEngine
import com.personal.login.core.PolicyInput
import com.personal.login.core.ScheduleSlot
import com.personal.login.data.KeystoreSecretStore
import com.personal.login.data.ManagedAppRow
import com.personal.login.data.SqliteBridge
import com.personal.login.system.PermissionChecker
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime

private data class ManagedAppUiState(
    val app: ManagedAppRow,
    val statusLabel: String,
    val isBlocked: Boolean,
    val scheduleCount: Int,
)

private sealed class PendingPinAction {
    data class EditRule(val packageName: String) : PendingPinAction()
    data class ToggleRule(val packageName: String, val targetEnabled: Boolean) : PendingPinAction()
}

@Composable
fun DashboardScreen(
    sqliteBridge: SqliteBridge,
    secretStore: KeystoreSecretStore,
    onAddApp: () -> Unit,
    onEditApp: (String) -> Unit,
    onFixPermissions: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    fun loadItems(): List<ManagedAppUiState> {
        val nowDate = LocalDate.now()
        val nowTime = LocalTime.now()
        val dateKey = nowDate.toString()
        val dayOfWeek = nowDate.dayOfWeek.value
        val minuteOfDay = nowTime.hour * 60 + nowTime.minute
        val nowElapsed = SystemClock.elapsedRealtime()
        val nowEpoch = System.currentTimeMillis()
        val allSchedules = sqliteBridge.listAllScheduleWindows().groupBy { it.packageName }

        return sqliteBridge.listManagedApps().map { app ->
            val schedules = allSchedules[app.packageName].orEmpty().map {
                ScheduleSlot(it.dayOfWeek, it.startMinute, it.endMinute)
            }
            val bypassRow = sqliteBridge.getBypassGrant(app.packageName)
            val bypass = bypassRow?.let { BypassWindow(it.expiresAtElapsedMs, it.expiresAtEpochMs) }
            val usedTodayMs = sqliteBridge.sumUsageDurationMs(app.packageName, dateKey)
            val decision = PolicyEngine.evaluate(
                PolicyInput(
                    isEnabled = app.isEnabled,
                    schedules = schedules,
                    sessionLimitMinutes = app.sessionLimitMinutes,
                    dailyLimitMinutes = app.dailyLimitMinutes,
                    bypass = bypass,
                    dayOfWeek = dayOfWeek,
                    minuteOfDay = minuteOfDay,
                    nowElapsedMs = nowElapsed,
                    nowEpochMs = nowEpoch,
                    usedDailyMs = usedTodayMs,
                    activeSessionElapsedMs = 0L,
                ),
            )
            val (label, blocked) = when {
                !app.isEnabled -> "Nonaktif" to false
                decision is PolicyDecision.Allowed && decision.viaBypass -> "Bypass Aktif" to false
                decision is PolicyDecision.Allowed -> "Diizinkan" to false
                decision is PolicyDecision.Blocked && decision.reason == BlockReason.SCHEDULE -> {
                    val text = if (schedules.isEmpty() && app.sessionLimitMinutes == null && app.dailyLimitMinutes == null) {
                        "Terkunci 24/7"
                    } else {
                        "Terkunci (Jadwal)"
                    }
                    text to true
                }
                else -> "Terkunci (Timer)" to true
            }
            ManagedAppUiState(
                app = app,
                statusLabel = label,
                isBlocked = blocked,
                scheduleCount = schedules.size,
            )
        }
    }

    var permissionStatus by remember { mutableStateOf(PermissionChecker.checkStatus(context)) }
    var items by remember { mutableStateOf(loadItems()) }
    var pendingPinAction by remember { mutableStateOf<PendingPinAction?>(null) }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                permissionStatus = PermissionChecker.checkStatus(context)
                items = loadItems()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onAddApp,
                text = { Text(text = "Tambah Aplikasi") },
                icon = { Text(text = "+") },
            )
        },
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Log-In",
                    style = MaterialTheme.typography.headlineSmall,
                )
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            snackbarHostState.showSnackbar("Layar Intip PIN hadir di T010.")
                        }
                    },
                    modifier = Modifier.height(48.dp),
                ) {
                    Text(text = "Intip PIN")
                }
            }

            if (!permissionStatus.allRequiredGranted) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                    ),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Sebagian izin wajib belum aktif",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        Button(
                            onClick = onFixPermissions,
                            modifier = Modifier.height(48.dp),
                        ) {
                            Text(text = "Perbaiki Izin")
                        }
                    }
                }
            }

            if (items.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = "Belum ada aplikasi dibatasi",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = onAddApp,
                        modifier = Modifier.height(48.dp),
                    ) {
                        Text(text = "Pilih Aplikasi")
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 84.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(items, key = { it.app.packageName }) { item ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    pendingPinAction = PendingPinAction.EditRule(item.app.packageName)
                                },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = item.app.appLabel,
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                    Text(
                                        text = "${item.statusLabel} • ${item.scheduleCount} jadwal",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (item.isBlocked) {
                                            MaterialTheme.colorScheme.error
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                    )
                                }
                                Switch(
                                    checked = item.app.isEnabled,
                                    onCheckedChange = { checked ->
                                        pendingPinAction = PendingPinAction.ToggleRule(
                                            packageName = item.app.packageName,
                                            targetEnabled = checked,
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    val action = pendingPinAction
    if (action != null) {
        val title = when (action) {
            is PendingPinAction.EditRule -> "Verifikasi Ubah Aturan"
            is PendingPinAction.ToggleRule -> if (action.targetEnabled) {
                "Verifikasi Aktifkan Aturan"
            } else {
                "Verifikasi Nonaktifkan Aturan"
            }
        }
        DailyPinDialog(
            title = title,
            secretStore = secretStore,
            onVerified = {
                pendingPinAction = null
                when (action) {
                    is PendingPinAction.EditRule -> onEditApp(action.packageName)
                    is PendingPinAction.ToggleRule -> {
                        sqliteBridge.setAppEnabled(action.packageName, action.targetEnabled)
                        items = loadItems()
                    }
                }
            },
            onDismiss = { pendingPinAction = null },
        )
    }
}
