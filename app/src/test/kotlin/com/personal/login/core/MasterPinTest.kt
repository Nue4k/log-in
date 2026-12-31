package com.personal.login.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MasterPinTest {
    @Test
    fun hashAndVerifyRoundTripWithDistinctSalts() {
        val saltA = MasterPin.generateSalt()
        val saltB = MasterPin.generateSalt()
        val hashA = MasterPin.hash("123456", saltA)
        val hashB = MasterPin.hash("123456", saltB)

        assertFalse(hashA.contentEquals(hashB))
        assertTrue(MasterPin.verify("123456", saltA, hashA))
        assertFalse(MasterPin.verify("654321", saltA, hashA))
        assertFalse(MasterPin.verify("12345", saltA, hashA))
    }

    @Test
    fun lockoutTriggersOnFifthFailureAndResetsOnSuccess() {
        var state = LockoutState(failCount = 0, lockoutUntilElapsedMs = 0L)
        repeat(4) {
            state = MasterPin.recordAttemptResult(state, success = false, nowElapsedMs = 1_000L)
            assertFalse(MasterPin.isLockedOut(state, nowElapsedMs = 1_000L))
        }
        assertEquals(4, state.failCount)

        state = MasterPin.recordAttemptResult(state, success = false, nowElapsedMs = 5_000L)
        assertTrue(MasterPin.isLockedOut(state, nowElapsedMs = 5_000L))
        assertEquals(10_000L, MasterPin.remainingLockoutMs(state, nowElapsedMs = 5_000L))
        assertFalse(MasterPin.isLockedOut(state, nowElapsedMs = 15_000L))

        val reset = MasterPin.recordAttemptResult(LockoutState(3, 0L), success = true, nowElapsedMs = 20_000L)
        assertEquals(LockoutState(0, 0L), reset)
    }
}
