package com.personal.login.system

import com.personal.login.core.PolicyEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class TimerTrackerTest {
    @Test
    fun wallClockJumpBackwardsDoesNotAffectMonotonicDurationOrProduceNegativeEpoch() {
        val tracker = TimerTracker()
        tracker.onAppEntered("com.game.test", nowElapsedMs = 10_000L, nowEpochMs = 1_000_000L, dateKey = "2027-01-01")
        // Wall clock moves backwards by 5 minutes while 45s elapsed monotonically.
        val closed = tracker.onAppLeft(nowElapsedMs = 55_000L, nowEpochMs = 700_000L)
        assertNotNull(closed)
        assertEquals(45_000L, closed!!.durationMs)
        assertEquals(1_000_000L, closed.startEpochMs)
        assertEquals(1_045_000L, closed.endEpochMs)
    }

    @Test
    fun leavingLessThanFiveMinutesResumesAndAtLeastFiveMinutesResets() {
        val tracker = TimerTracker()
        val pkg = "com.game.test"
        tracker.onAppEntered(pkg, nowElapsedMs = 0L, nowEpochMs = 100_000L, dateKey = "2027-01-01")
        tracker.onAppLeft(nowElapsedMs = 120_000L, nowEpochMs = 220_000L)

        val shortBreak = PolicyEngine.SESSION_RESET_COOLDOWN_MS - 1L
        val snapResumed = tracker.snapshot(pkg, nowElapsedMs = 120_000L + shortBreak)
        assertEquals(120_000L, snapResumed.activeSessionElapsedMs)

        val fullBreak = PolicyEngine.SESSION_RESET_COOLDOWN_MS
        val snapReset = tracker.snapshot(pkg, nowElapsedMs = 120_000L + fullBreak)
        assertEquals(0L, snapReset.activeSessionElapsedMs)
    }

    @Test
    fun markSessionLimitReachedEnforcesFiveMinuteCooldownThenResets() {
        val tracker = TimerTracker()
        val pkg = "com.game.test"
        tracker.onAppEntered(pkg, nowElapsedMs = 0L, nowEpochMs = 0L, dateKey = "2027-01-01")
        tracker.onAppLeft(nowElapsedMs = 60_000L, nowEpochMs = 60_000L)
        tracker.markSessionLimitReached(pkg, nowElapsedMs = 60_000L)

        val duringCooldown = tracker.snapshot(pkg, nowElapsedMs = 60_000L + 10_000L)
        assertEquals(60_000L + PolicyEngine.SESSION_RESET_COOLDOWN_MS, duringCooldown.sessionCooldownUntilElapsedMs)
        assertEquals(0L, duringCooldown.activeSessionElapsedMs)

        val afterCooldown = tracker.snapshot(pkg, nowElapsedMs = 60_000L + PolicyEngine.SESSION_RESET_COOLDOWN_MS)
        assertEquals(0L, afterCooldown.activeSessionElapsedMs)
    }

    @Test
    fun computeNextTimerDeadlineChoosesSoonestLimitOrNull() {
        val tracker = TimerTracker()
        val pkg = "com.game.test"
        assertNull(tracker.computeNextTimerDeadlineElapsedMs(pkg, null, null, 0L, 5_000L))

        tracker.onAppEntered(pkg, nowElapsedMs = 5_000L, nowEpochMs = 5_000L, dateKey = "2027-01-01")
        // Active delta = 60_000ms. Session = 10m (540_000ms left), Daily = 5m with 3m used (60_000ms left).
        val deadlineDailySoonest = tracker.computeNextTimerDeadlineElapsedMs(
            packageName = pkg,
            sessionLimitMinutes = 10,
            dailyLimitMinutes = 5,
            persistedUsedDailyMs = 3 * 60_000L,
            nowElapsedMs = 65_000L,
        )
        assertEquals(125_000L, deadlineDailySoonest)

        // Session = 2m (60_000ms left), Daily = 30m with 0 used (1_740_000ms left).
        val deadlineSessionSoonest = tracker.computeNextTimerDeadlineElapsedMs(
            packageName = pkg,
            sessionLimitMinutes = 2,
            dailyLimitMinutes = 30,
            persistedUsedDailyMs = 0L,
            nowElapsedMs = 65_000L,
        )
        assertEquals(125_000L, deadlineSessionSoonest)
    }
}
