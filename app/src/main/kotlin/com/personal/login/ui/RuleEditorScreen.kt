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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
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

private val ALL_DAYS = setOf(1, 2, 3, 4, 5, 6, 7)
private val WEEKDAYS = setOf(1, 2, 3, 4, 5)
private val DURATION_PRESETS = listOf(15, 30, 60)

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
    var sessionLimitText by remember(existingPackageName) {
        mutableStateOf(existingApp?.sessionLimitMinutes?.toString().orEmpty())
    }
    var dailyLimitText by remember(existingPackageName) {
        mutableStateOf(existingApp?.dailyLimitMinutes?.toString().orEmpty())
    }
    var errorText by remember { mutableStateOf<String?>(null) }

    var showAddWindowDialog by remember { mutableStateOf(false) }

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
        val hasValidFormTimer = parseLimitMinutes(sessionLimitText).let { it != null && it >= 1 } ||
            parseLimitMinutes(dailyLimitText).let { it != null && it >= 1 }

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
                text = "Jadwal Waktu Main (Boleh Dibuka)",
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = "Aplikasi hanya boleh dibuka pada jam ini; di luar jadwal otomatis terkunci.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            OutlinedButton(
                onClick = { showAddWindowDialog = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
            ) {
                Text(text = "+ Tambah Jam Main")
            }

            if (windows.isEmpty()) {
                Text(
                    text = if (hasValidFormTimer) {
                        "Tanpa jadwal jam: bebas dibuka kapan saja selama batas durasi belum habis."
                    } else {
                        "Tanpa jadwal & tanpa batas durasi: terkunci penuh 24/7 (butuh PIN harian)."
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

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = "Batas Durasi Main (Opsional)",
                style = MaterialTheme.typography.titleMedium,
            )
            DurationLimitField(
                label = "Batas per Sesi (menit)",
                value = sessionLimitText,
                onValueChange = {
                    sessionLimitText = it
                    errorText = null
                },
            )
            DurationLimitField(
                label = "Batas Harian (menit)",
                value = dailyLimitText,
                onValueChange = {
                    dailyLimitText = it
                    errorText = null
                },
            )

            if (errorText != null) {
                Text(
                    text = errorText!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Button(
                onClick = {
                    val scheduleError = PolicyEngine.validateScheduleSlots(windows)
                    if (scheduleError != null) {
                        errorText = scheduleError
                        return@Button
                    }
                    val sessionLimit = validateLimitInput(sessionLimitText)
                    if (sessionLimit is LimitResult.Invalid) {
                        errorText = "Batas durasi harus angka minimal 1 menit."
                        return@Button
                    }
                    val dailyLimit = validateLimitInput(dailyLimitText)
                    if (dailyLimit is LimitResult.Invalid) {
                        errorText = "Batas durasi harus angka minimal 1 menit."
                        return@Button
                    }
                    sqliteBridge.upsertManagedApp(
                        ManagedAppRow(
                            packageName = targetApp.packageName,
                            appLabel = targetApp.label,
                            isEnabled = isEnabled,
                            sessionLimitMinutes = (sessionLimit as LimitResult.Valid).minutes,
                            dailyLimitMinutes = (dailyLimit as LimitResult.Valid).minutes,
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

    if (showAddWindowDialog) {
        AddScheduleWindowDialog(
            existingWindows = windows,
            onAdd = { updated ->
                windows = updated
                errorText = null
                showAddWindowDialog = false
            },
            onDismiss = { showAddWindowDialog = false },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DurationLimitField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(
            value = value,
            onValueChange = { raw -> onValueChange(raw.filter { it.isDigit() }) },
            label = { Text(text = label) },
            placeholder = { Text(text = "Kosong = tanpa batas") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DURATION_PRESETS.forEach { preset ->
                FilterChip(
                    selected = value == preset.toString(),
                    onClick = { onValueChange(preset.toString()) },
                    label = { Text(text = "${preset}m") },
                )
            }
            if (value.isNotEmpty()) {
                FilterChip(
                    selected = false,
                    onClick = { onValueChange("") },
                    label = { Text(text = "Kosongkan") },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddScheduleWindowDialog(
    existingWindows: List<ScheduleSlot>,
    onAdd: (List<ScheduleSlot>) -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedDays by remember { mutableStateOf(ALL_DAYS) }
    var editingStart by remember { mutableStateOf(true) }
    var startHour by remember { mutableIntStateOf(19) }
    var startMinute by remember { mutableIntStateOf(0) }
    var endHour by remember { mutableIntStateOf(20) }
    var endMinute by remember { mutableIntStateOf(0) }
    var dialogError by remember { mutableStateOf<String?>(null) }

    val startTotal = startHour * 60 + startMinute
    val endTotal = endHour * 60 + endMinute

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "Tambah Jam Main") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = selectedDays == ALL_DAYS,
                        onClick = {
                            selectedDays = ALL_DAYS
                            dialogError = null
                        },
                        label = { Text(text = "Semua") },
                    )
                    FilterChip(
                        selected = selectedDays == WEEKDAYS,
                        onClick = {
                            selectedDays = WEEKDAYS
                            dialogError = null
                        },
                        label = { Text(text = "Hari Kerja") },
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DAY_LABELS.forEach { (dayIso, label) ->
                        FilterChip(
                            selected = dayIso in selectedDays,
                            onClick = {
                                selectedDays = if (dayIso in selectedDays) {
                                    selectedDays - dayIso
                                } else {
                                    selectedDays + dayIso
                                }
                                dialogError = null
                            },
                            label = { Text(text = label) },
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = editingStart,
                        onClick = { editingStart = true },
                        label = { Text(text = "Mulai: ${PolicyEngine.formatMinutes(startTotal)}") },
                        modifier = Modifier.weight(1f),
                    )
                    FilterChip(
                        selected = !editingStart,
                        onClick = { editingStart = false },
                        label = { Text(text = "Selesai: ${PolicyEngine.formatMinutes(endTotal)}") },
                        modifier = Modifier.weight(1f),
                    )
                }
                key(editingStart) {
                    DigitalTimeWheelPicker(
                        hour = if (editingStart) startHour else endHour,
                        minute = if (editingStart) startMinute else endMinute,
                        allowEndOfDay = !editingStart,
                        onTimeChange = { h, m ->
                            if (editingStart) {
                                startHour = h
                                startMinute = m
                            } else {
                                endHour = h
                                endMinute = m
                            }
                            dialogError = null
                        },
                    )
                }
                Text(
                    text = "Lintas tengah malam dipecah per hari (22:00–24:00 & 00:00–02:00).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (dialogError != null) {
                    Text(
                        text = dialogError!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (selectedDays.isEmpty()) {
                        dialogError = "Pilih minimal satu hari."
                        return@Button
                    }
                    val additions = selectedDays.sorted().map { day ->
                        ScheduleSlot(dayOfWeek = day, startMinute = startTotal, endMinute = endTotal)
                    }
                    val candidate = (existingWindows + additions)
                        .sortedWith(compareBy({ it.dayOfWeek }, { it.startMinute }))
                    val validationError = PolicyEngine.validateScheduleSlots(candidate)
                    if (validationError != null) {
                        dialogError = validationError
                    } else {
                        onAdd(candidate)
                    }
                },
            ) {
                Text(text = "Tambahkan")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "Batal")
            }
        },
    )
}

private sealed class LimitResult {
    data class Valid(val minutes: Int?) : LimitResult()
    data object Invalid : LimitResult()
}

private fun parseLimitMinutes(text: String): Int? = text.trim().takeIf { it.isNotEmpty() }?.toIntOrNull()

private fun validateLimitInput(text: String): LimitResult {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return LimitResult.Valid(null)
    val value = trimmed.toIntOrNull() ?: return LimitResult.Invalid
    return if (value >= 1) LimitResult.Valid(value) else LimitResult.Invalid
}
