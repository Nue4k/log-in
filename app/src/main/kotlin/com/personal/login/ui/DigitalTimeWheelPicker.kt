package com.personal.login.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs

private val ITEM_HEIGHT = 44.dp
private val WHEEL_HEIGHT = ITEM_HEIGHT * 3

@Composable
fun DigitalTimeWheelPicker(
    hour: Int,
    minute: Int,
    allowEndOfDay: Boolean,
    onTimeChange: (hour: Int, minute: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val maxHour = if (allowEndOfDay) 24 else 23
    val hourValues = remember(maxHour) { (0..maxHour).toList() }
    val minuteValues = remember(allowEndOfDay, hour) {
        if (allowEndOfDay && hour == 24) listOf(0) else (0..59).toList()
    }
    val safeHour = hour.coerceIn(0, maxHour)
    val safeMinute = if (allowEndOfDay && safeHour == 24) 0 else minute.coerceIn(0, 59)

    val latestHour by rememberUpdatedState(safeHour)
    val latestMinute by rememberUpdatedState(safeMinute)
    val latestOnChange by rememberUpdatedState(onTimeChange)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(WHEEL_HEIGHT),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(ITEM_HEIGHT)
                .background(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                    shape = RoundedCornerShape(12.dp),
                ),
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NumberWheel(
                values = hourValues,
                selectedValue = safeHour,
                onValueSelected = { newHour ->
                    val adjustedMinute = if (allowEndOfDay && newHour == 24) 0 else latestMinute
                    latestOnChange(newHour, adjustedMinute)
                },
            )
            Text(
                text = ":",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
            )
            NumberWheel(
                values = minuteValues,
                selectedValue = safeMinute,
                onValueSelected = { newMinute ->
                    latestOnChange(latestHour, newMinute)
                },
            )
        }
    }
}

@Composable
private fun NumberWheel(
    values: List<Int>,
    selectedValue: Int,
    onValueSelected: (Int) -> Unit,
) {
    val initialIndex = values.indexOf(selectedValue).coerceAtLeast(0)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialIndex)
    val snapFling = rememberSnapFlingBehavior(lazyListState = listState)
    val scope = rememberCoroutineScope()
    val latestOnSelected by rememberUpdatedState(onValueSelected)

    val centeredIndex by remember(values) {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val visible = layoutInfo.visibleItemsInfo
            if (visible.isEmpty()) return@derivedStateOf initialIndex
            val center = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
            visible.minByOrNull { abs((it.offset + it.size / 2) - center) }?.index
                ?.coerceIn(0, values.lastIndex) ?: initialIndex
        }
    }

    LaunchedEffect(values) {
        snapshotFlow { centeredIndex }
            .distinctUntilChanged()
            .collect { idx ->
                val value = values.getOrNull(idx) ?: return@collect
                latestOnSelected(value)
            }
    }

    LaunchedEffect(selectedValue, values) {
        val targetIndex = values.indexOf(selectedValue).coerceAtLeast(0)
        if (!listState.isScrollInProgress && listState.firstVisibleItemIndex != targetIndex) {
            listState.scrollToItem(targetIndex)
        }
    }

    LazyColumn(
        state = listState,
        flingBehavior = snapFling,
        contentPadding = PaddingValues(vertical = ITEM_HEIGHT),
        modifier = Modifier
            .width(76.dp)
            .height(WHEEL_HEIGHT),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        items(values.size) { index ->
            val value = values[index]
            val isSelected = index == centeredIndex
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(ITEM_HEIGHT)
                    .clickable {
                        scope.launch { listState.animateScrollToItem(index) }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = String.format(Locale.US, "%02d", value),
                    style = if (isSelected) {
                        MaterialTheme.typography.headlineMedium
                    } else {
                        MaterialTheme.typography.titleMedium
                    },
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                    },
                )
            }
        }
    }
}
