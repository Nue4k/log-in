package com.personal.login.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PolicyEngineTest {
    private fun baseInput(
        isEnabled: Boolean = true,
        schedules: List<ScheduleSlot> = emptyList(),
        sessionLimitMinutes: Int? = null,
        dailyLimitMinutes: Int? = null,
        bypass: BypassWindow? = null,
        dayOfWeek: Int = 2,
        minuteOfDay: Int = 10 * 60,
        nowElapsedMs: Long = 1_000L,
        nowEpochMs: Long = 1_000_000L,
        usedDailyMs: Long = 0L,
        activeSessionElapsedMs: Long = 0L,
        sessionCooldownUntilElapsedMs: Long = 0L,
    ) = PolicyInput(
        isEnabled = isEnabled,
        schedules = schedules,
        sessionLimitMinutes = sessionLimitMinutes,
        dailyLimitMinutes = dailyLimitMinutes,
        bypass = bypass,
        dayOfWeek = dayOfWeek,
        minuteOfDay = minuteOfDay,
        nowElapsedMs = nowElapsedMs,
        nowEpochMs = nowEpochMs,
        usedDailyMs = usedDailyMs,
        activeSessionElapsedMs = activeSessionElapsedMs,
        sessionCooldownUntilElapsedMs = sessionCooldownUntilElapsedMs,
    )

    @Test
    fun disabledRuleAlwaysAllows() {
        assertEquals(
            PolicyDecision.Allowed(viaBypass = false),
            PolicyEngine.evaluate(baseInput(isEnabled = false)),
        )
    }

    @Test
    fun emptyScheduleSemanticsRespectTimersAndFullBlock() {
        assertEquals(
            PolicyDecision.Blocked(BlockReason.SCHEDULE),
            PolicyEngine.evaluate(baseInput(schedules = emptyList())),
        )
        assertEquals(
            PolicyDecision.Allowed(viaBypass = false),
            PolicyEngine.evaluate(baseInput(schedules = emptyList(), sessionLimitMinutes = 10)),
        )
        assertEquals(
            PolicyDecision.Blocked(BlockReason.DAILY_TIMER),
            PolicyEngine.evaluate(
                baseInput(schedules = emptyList(), dailyLimitMinutes = 30, usedDailyMs = 30 * 60_000L),
            ),
        )
    }

    @Test
    fun scheduleBoundsAreInclusiveStartAndExclusiveEndAndSupportMidnightSplit() {
        val slots = listOf(
            ScheduleSlot(dayOfWeek = 5, startMinute = 22 * 60, endMinute = 24 * 60),
            ScheduleSlot(dayOfWeek = 6, startMinute = 0, endMinute = 2 * 60),
        )
        assertEquals(
            PolicyDecision.Allowed(false),
            PolicyEngine.evaluate(baseInput(schedules = slots, dayOfWeek = 5, minuteOfDay = 22 * 60)),
        )
        assertEquals(
            PolicyDecision.Allowed(false),
            PolicyEngine.evaluate(baseInput(schedules = slots, dayOfWeek = 5, minuteOfDay = 23 * 60 + 59)),
        )
        assertEquals(
            PolicyDecision.Allowed(false),
            PolicyEngine.evaluate(baseInput(schedules = slots, dayOfWeek = 6, minuteOfDay = 0)),
        )
        assertEquals(
            PolicyDecision.Blocked(BlockReason.SCHEDULE),
            PolicyEngine.evaluate(baseInput(schedules = slots, dayOfWeek = 6, minuteOfDay = 2 * 60)),
        )
    }

    @Test
    fun sessionLimitAndFiveMinuteCooldownBlockUntilExpired() {
        assertEquals(
            PolicyDecision.Blocked(BlockReason.SESSION_TIMER),
            PolicyEngine.evaluate(
                baseInput(sessionLimitMinutes = 10, activeSessionElapsedMs = 10 * 60_000L),
            ),
        )
        assertEquals(
            PolicyDecision.Blocked(BlockReason.SESSION_TIMER),
            PolicyEngine.evaluate(
                baseInput(
                    sessionLimitMinutes = 10,
                    nowElapsedMs = 100_000L,
                    sessionCooldownUntilElapsedMs = 100_000L + 60_000L,
                ),
            ),
        )
        assertEquals(
            PolicyDecision.Allowed(false),
            PolicyEngine.evaluate(
                baseInput(
                    sessionLimitMinutes = 10,
                    nowElapsedMs = 400_000L,
                    sessionCooldownUntilElapsedMs = 400_000L,
                ),
            ),
        )
    }

    @Test
    fun activeBypassOverridesBlocksAndExpiresOnEitherClock() {
        val bypass = BypassWindow(expiresAtElapsedMs = 5_000L, expiresAtEpochMs = 2_000_000L)
        assertTrue(PolicyEngine.isBypassActive(bypass, nowElapsedMs = 4_999L, nowEpochMs = 1_999_999L))
        assertFalse(PolicyEngine.isBypassActive(bypass, nowElapsedMs = 5_000L, nowEpochMs = 1_500_000L))
        assertFalse(PolicyEngine.isBypassActive(bypass, nowElapsedMs = 2_000L, nowEpochMs = 2_000_000L))

        assertEquals(
            PolicyDecision.Allowed(viaBypass = true),
            PolicyEngine.evaluate(baseInput(bypass = bypass, nowElapsedMs = 2_000L, nowEpochMs = 1_500_000L)),
        )
        assertEquals(
            PolicyDecision.Blocked(BlockReason.SCHEDULE),
            PolicyEngine.evaluate(baseInput(bypass = bypass, nowElapsedMs = 6_000L, nowEpochMs = 1_500_000L)),
        )
    }

    @Test
    fun validateScheduleSlotsAndTimeHelpersWork() {
        assertNull(
            PolicyEngine.validateScheduleSlots(
                listOf(
                    ScheduleSlot(1, 9 * 60, 12 * 60),
                    ScheduleSlot(1, 12 * 60, 15 * 60),
                ),
            ),
        )
        assertNotNull(
            PolicyEngine.validateScheduleSlots(
                listOf(
                    ScheduleSlot(1, 9 * 60, 12 * 60),
                    ScheduleSlot(1, 11 * 60 + 59, 15 * 60),
                ),
            ),
        )
        assertNotNull(PolicyEngine.validateScheduleSlots(listOf(ScheduleSlot(1, 600, 600))))
        assertNotNull(PolicyEngine.validateScheduleSlots(listOf(ScheduleSlot(8, 0, 60))))

        assertEquals(1440, PolicyEngine.parseTimeToMinutes("24:00", allowEndOfDay = true))
        assertNull(PolicyEngine.parseTimeToMinutes("24:00", allowEndOfDay = false))
        assertNull(PolicyEngine.parseTimeToMinutes("09:60", allowEndOfDay = true))
        assertEquals("00:00", PolicyEngine.formatMinutes(0))
        assertEquals("24:00", PolicyEngine.formatMinutes(1440))
    }

    @Test
    fun nextAllowedWindowFindsSameDayLaterOrWrapsWeek() {
        assertNull(PolicyEngine.nextAllowedWindow(emptyList(), dayOfWeek = 1, minuteOfDay = 600))

        val slots = listOf(
            ScheduleSlot(dayOfWeek = 1, startMinute = 9 * 60, endMinute = 10 * 60),
            ScheduleSlot(dayOfWeek = 3, startMinute = 19 * 60, endMinute = 20 * 60),
            ScheduleSlot(dayOfWeek = 3, startMinute = 8 * 60, endMinute = 9 * 60),
        )
        assertEquals(
            ScheduleSlot(3, 19 * 60, 20 * 60),
            PolicyEngine.nextAllowedWindow(slots, dayOfWeek = 3, minuteOfDay = 12 * 60),
        )
        assertEquals(
            ScheduleSlot(1, 9 * 60, 10 * 60),
            PolicyEngine.nextAllowedWindow(slots, dayOfWeek = 6, minuteOfDay = 23 * 60),
        )
    }

    @Test
    fun clampBypassDurationMsEnforcesOneMinuteToTwoHours() {
        assertEquals(1 * 60_000L, PolicyEngine.clampBypassDurationMs(0))
        assertEquals(1 * 60_000L, PolicyEngine.clampBypassDurationMs(-10))
        assertEquals(45 * 60_000L, PolicyEngine.clampBypassDurationMs(45))
        assertEquals(120 * 60_000L, PolicyEngine.clampBypassDurationMs(120))
        assertEquals(120 * 60_000L, PolicyEngine.clampBypassDurationMs(300))
    }
}
