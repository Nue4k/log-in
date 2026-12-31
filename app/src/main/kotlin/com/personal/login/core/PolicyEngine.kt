package com.personal.login.core

import java.util.Locale

enum class BlockReason {
    SCHEDULE,
    SESSION_TIMER,
    DAILY_TIMER,
}

sealed class PolicyDecision {
    data class Allowed(val viaBypass: Boolean = false) : PolicyDecision()
    data class Blocked(val reason: BlockReason) : PolicyDecision()
}

data class ScheduleSlot(
    val dayOfWeek: Int,
    val startMinute: Int,
    val endMinute: Int,
)

data class BypassWindow(
    val expiresAtElapsedMs: Long,
    val expiresAtEpochMs: Long,
)

data class PolicyInput(
    val isEnabled: Boolean,
    val schedules: List<ScheduleSlot>,
    val sessionLimitMinutes: Int?,
    val dailyLimitMinutes: Int?,
    val bypass: BypassWindow?,
    val dayOfWeek: Int,
    val minuteOfDay: Int,
    val nowElapsedMs: Long,
    val nowEpochMs: Long,
    val usedDailyMs: Long,
    val activeSessionElapsedMs: Long,
    val sessionCooldownUntilElapsedMs: Long = 0L,
)

object PolicyEngine {
    const val MIN_BYPASS_MINUTES = 1
    const val DEFAULT_BYPASS_MINUTES = 15
    const val MAX_BYPASS_MINUTES = 120
    const val BYPASS_DURATION_MS = DEFAULT_BYPASS_MINUTES * 60_000L
    const val MAX_BYPASS_DURATION_MS = MAX_BYPASS_MINUTES * 60_000L
    const val SESSION_RESET_COOLDOWN_MS = 5 * 60_000L
    const val MINUTES_PER_DAY = 1440

    fun clampBypassDurationMs(minutes: Int): Long =
        minutes.coerceIn(MIN_BYPASS_MINUTES, MAX_BYPASS_MINUTES) * 60_000L

    private val TIME_REGEX = Regex("""^(\d{2}):(\d{2})$""")

    fun isBypassActive(
        bypass: BypassWindow?,
        nowElapsedMs: Long,
        nowEpochMs: Long,
    ): Boolean = bypass != null &&
        nowElapsedMs < bypass.expiresAtElapsedMs &&
        nowEpochMs < bypass.expiresAtEpochMs

    fun evaluate(input: PolicyInput): PolicyDecision {
        if (!input.isEnabled) return PolicyDecision.Allowed(viaBypass = false)
        if (isBypassActive(input.bypass, input.nowElapsedMs, input.nowEpochMs)) {
            return PolicyDecision.Allowed(viaBypass = true)
        }

        if (input.schedules.isNotEmpty()) {
            val inWindow = input.schedules.any { slot ->
                slot.dayOfWeek == input.dayOfWeek &&
                    input.minuteOfDay in slot.startMinute until slot.endMinute
            }
            if (!inWindow) return PolicyDecision.Blocked(BlockReason.SCHEDULE)
        } else if (input.sessionLimitMinutes == null && input.dailyLimitMinutes == null) {
            return PolicyDecision.Blocked(BlockReason.SCHEDULE)
        }

        if (input.dailyLimitMinutes != null && input.usedDailyMs >= input.dailyLimitMinutes * 60_000L) {
            return PolicyDecision.Blocked(BlockReason.DAILY_TIMER)
        }

        if (input.sessionLimitMinutes != null) {
            if (input.nowElapsedMs < input.sessionCooldownUntilElapsedMs ||
                input.activeSessionElapsedMs >= input.sessionLimitMinutes * 60_000L
            ) {
                return PolicyDecision.Blocked(BlockReason.SESSION_TIMER)
            }
        }

        return PolicyDecision.Allowed(viaBypass = false)
    }

    fun validateScheduleSlots(slots: List<ScheduleSlot>): String? {
        for (slot in slots) {
            if (slot.dayOfWeek !in 1..7) return "Hari jadwal tidak valid."
            if (slot.startMinute !in 0 until MINUTES_PER_DAY) return "Jam mulai harus antara 00:00–23:59."
            if (slot.endMinute !in 1..MINUTES_PER_DAY) return "Jam selesai harus antara 00:01–24:00."
            if (slot.startMinute >= slot.endMinute) return "Jam mulai harus lebih awal dari jam selesai."
        }
        val byDay = slots.groupBy { it.dayOfWeek }
        for ((_, daySlots) in byDay) {
            val sorted = daySlots.sortedBy { it.startMinute }
            for (i in 1 until sorted.size) {
                if (sorted[i].startMinute < sorted[i - 1].endMinute) {
                    return "Ada rentang jadwal yang saling bertumpuk."
                }
            }
        }
        return null
    }

    fun parseTimeToMinutes(text: String, allowEndOfDay: Boolean): Int? {
        val match = TIME_REGEX.matchEntire(text.trim()) ?: return null
        val hour = match.groupValues[1].toIntOrNull() ?: return null
        val minute = match.groupValues[2].toIntOrNull() ?: return null
        if (minute !in 0..59) return null
        val total = hour * 60 + minute
        return when {
            allowEndOfDay && total in 1..MINUTES_PER_DAY -> total
            !allowEndOfDay && total in 0 until MINUTES_PER_DAY -> total
            else -> null
        }
    }

    fun formatMinutes(minute: Int): String {
        val hour = minute / 60
        val min = minute % 60
        return "%02d:%02d".format(Locale.US, hour, min)
    }

    fun nextAllowedWindow(
        schedules: List<ScheduleSlot>,
        dayOfWeek: Int,
        minuteOfDay: Int,
    ): ScheduleSlot? {
        if (schedules.isEmpty()) return null
        val sameDayLater = schedules
            .filter { it.dayOfWeek == dayOfWeek && it.startMinute > minuteOfDay }
            .minByOrNull { it.startMinute }
        if (sameDayLater != null) return sameDayLater

        for (offset in 1..7) {
            val targetDay = ((dayOfWeek - 1 + offset) % 7) + 1
            val match = schedules
                .filter { it.dayOfWeek == targetDay }
                .minByOrNull { it.startMinute }
            if (match != null) return match
        }
        return null
    }
}
