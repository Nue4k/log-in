package com.personal.login.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.personal.login.core.PolicyEngine
import com.personal.login.core.ScheduleSlot
import com.personal.login.data.ManagedAppRow
import com.personal.login.data.ScheduleWindowRow
import com.personal.login.data.SqliteBridge
import com.personal.login.system.InstalledApp
import com.personal.login.system.InstalledAppsLoader
import com.personal.login.system.ScheduleAlarmScheduler

private val DAY_LABELS = listOf(
    1 to "Sen",
    2 to "Sel",
    3 to "Rab",
    4 to "Kam",
    5 to "Jum",
    6 to "Sab",
    7 to "Min",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RuleEditorScreen(
    sqliteBridge: SqliteBridge,
    existingPackageName: String?,
    onDone: () -> Unit,
) {
    val context = LocalContext.current
    val existingApp = remember(existingPackageName) {
        existingPackageName?.let { sqliteBridge.getManagedApp(it) }
    }
    var selectedApp by remember(existingPackageName) {
        mutableStateOf(
            existingApp?.let { InstalledApp(packageName = it.packageName, label = it.appLabel) },
        )
    }
    var isEnabled by remember(existingPackageName) { mutableStateOf(existingApp?.isEnabled ?: true) }
    var windows by remember(existingPackageName) {
        mutableStateOf(
            existingPackageName?.let { pkg ->
                sqliteBridge.listScheduleWindows(pkg).map {
                    ScheduleSlot(it.dayOfWeek, it.startMinute, it.endMinute)
                }
            }.orEmpty(),
        )
    }
    var selectedDays by remember { mutableStateOf(setOf(1, 2, 3, 4, 5)) }
    var startText by remember { mutableStateOf("19:00") }
    var endText by remember { mutableStateOf("20:00") }
    var errorText by remember { mutableStateOf<String?>(null) }

    var searchQuery by remember { mutableStateOf("") }
    val availableApps = remember(existingPackageName) {
        if (existingPackageName != null) {
            emptyList()
        } else {
            val managed = sqliteBridge.listManagedApps().map { it.packageName }.toSet()
            InstalledAppsLoader.loadLaunchableApps(context).filterNot { it.packageName in managed }
        }
    }

    Scaffold { paddingValues ->
        if (selectedApp == null) {
            val filtered = availableApps.filter { app ->
                searchQuery.isBlank() ||
                    app.label.contains(searchQuery, ignoreCase = true) ||
                    app.packageName.contains(searchQuery, ignoreCase = true)
            }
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
                        text = "Pilih Aplikasi",
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    TextButton(onClick = onDone) {
                        Text(text = "Batal")
                    }
                }
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text(text = "Cari nama atau package") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (filtered.isEmpty()) {
                    Text(
                        text = "Tidak ada aplikasi tersedia.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(filtered, key = { it.packageName }) { app ->
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedApp = app },
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = app.label,
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    Text(
                                        text = app.packageName,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            return@Scaffold
        }

        val targetApp = selectedApp!!
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (existingPackageName == null) "Aturan Baru" else "Ubah Aturan",
                    style = MaterialTheme.typography.headlineSmall,
                )
                TextButton(onClick = onDone) {
                    Text(text = "Batal")
                }
            }

            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = targetApp.label, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = targetApp.packageName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = isEnabled,
                        onCheckedChange = { isEnabled = it },
                    )
                }
            }

            Text(
                text = "Jadwal Boleh Dibuka",
                style = MaterialTheme.typography.titleMedium,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DAY_LABELS.forEach { (dayIso, label) ->
                    FilterChip(
                        selected = dayIso in selectedDays,
                        onClick = {
                            selectedDays = if (dayIso in selectedDays) {
                                selectedDays - dayIso
                            } else {
                                selectedDays + dayIso
                            }
                        },
                        label = { Text(text = label) },
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = startText,
                    onValueChange = {
                        startText = it
                        errorText = null
                    },
                    label = { Text(text = "Mulai (HH:mm)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = endText,
                    onValueChange = {
                        endText = it
                        errorText = null
                    },
                    label = { Text(text = "Selesai (HH:mm)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
            }
            Text(
                text = "Rentang lintas tengah malam dipecah per hari (mis. 22:00–24:00 & 00:00–02:00).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (errorText != null) {
                Text(
                    text = errorText!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            OutlinedButton(
                onClick = {
                    val startMin = PolicyEngine.parseTimeToMinutes(startText, allowEndOfDay = false)
                    val endMin = PolicyEngine.parseTimeToMinutes(endText, allowEndOfDay = true)
                    if (selectedDays.isEmpty()) {
                        errorText = "Pilih minimal satu hari."
                        return@OutlinedButton
                    }
                    if (startMin == null || endMin == null) {
                        errorText = "Format jam harus HH:mm (selesai maks 24:00)."
                        return@OutlinedButton
                    }
                    val additions = selectedDays.sorted().map { day ->
                        ScheduleSlot(dayOfWeek = day, startMinute = startMin, endMinute = endMin)
                    }
                    val candidate = (windows + additions).sortedWith(compareBy({ it.dayOfWeek }, { it.startMinute }))
                    val validationError = PolicyEngine.validateScheduleSlots(candidate)
                    if (validationError != null) {
                        errorText = validationError
                    } else {
                        windows = candidate
                        errorText = null
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
            ) {
                Text(text = "Tambah Jadwal")
            }

            if (windows.isEmpty()) {
                val hasTimer = existingApp?.sessionLimitMinutes != null || existingApp?.dailyLimitMinutes != null
                Text(
                    text = if (hasTimer) {
                        "Tanpa jadwal: hanya dibatasi timer (bebas jam)."
                    } else {
                        "Tanpa jadwal & timer: diblokir penuh 24/7 (butuh PIN harian)."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    windows.forEachIndexed { index, slot ->
                        val dayName = DAY_LABELS.firstOrNull { it.first == slot.dayOfWeek }?.second ?: "?"
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "$dayName  ${PolicyEngine.formatMinutes(slot.startMinute)}–${PolicyEngine.formatMinutes(slot.endMinute)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                TextButton(
                                    onClick = { windows = windows.filterIndexed { i, _ -> i != index } },
                                ) {
                                    Text(text = "Hapus")
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Button(
                onClick = {
                    val validationError = PolicyEngine.validateScheduleSlots(windows)
                    if (validationError != null) {
                        errorText = validationError
                        return@Button
                    }
                    sqliteBridge.upsertManagedApp(
                        ManagedAppRow(
                            packageName = targetApp.packageName,
                            appLabel = targetApp.label,
                            isEnabled = isEnabled,
                            sessionLimitMinutes = existingApp?.sessionLimitMinutes,
                            dailyLimitMinutes = existingApp?.dailyLimitMinutes,
                            createdAtEpochMs = existingApp?.createdAtEpochMs ?: System.currentTimeMillis(),
                        ),
                    )
                    sqliteBridge.replaceScheduleWindows(
                        targetApp.packageName,
                        windows.map {
                            ScheduleWindowRow(
                                packageName = targetApp.packageName,
                                dayOfWeek = it.dayOfWeek,
                                startMinute = it.startMinute,
                                endMinute = it.endMinute,
                            )
                        },
                    )
                    if (isEnabled) {
                        ScheduleAlarmScheduler.scheduleNextScheduleEnd(context, targetApp.packageName, windows)
                    } else {
                        ScheduleAlarmScheduler.cancelScheduleEnd(context, targetApp.packageName)
                        ScheduleAlarmScheduler.cancelTimerEnd(context, targetApp.packageName)
                    }
                    onDone()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                Text(text = "Simpan Aturan")
            }

            if (existingPackageName != null) {
                OutlinedButton(
                    onClick = {
                        sqliteBridge.deleteManagedApp(existingPackageName)
                        ScheduleAlarmScheduler.cancelScheduleEnd(context, existingPackageName)
                        ScheduleAlarmScheduler.cancelTimerEnd(context, existingPackageName)
                        ScheduleAlarmScheduler.cancelBypassEnd(context, existingPackageName)
                        onDone()
                    },
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                ) {
                    Text(text = "Hapus Aturan")
                }
            }
        }
    }
}
