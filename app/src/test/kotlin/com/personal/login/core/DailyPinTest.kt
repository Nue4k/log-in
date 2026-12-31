package com.personal.login.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class DailyPinTest {
    private val seed = ByteArray(DailyPin.SEED_BYTES) { (it * 7 + 1).toByte() }

    @Test
    fun generateIsDeterministicForSameDateAndChangesAcrossDates() {
        val pinA = DailyPin.generate(seed, "2026-12-31")
        val pinB = DailyPin.generate(seed, "2026-12-31")
        val pinNextDay = DailyPin.generate(seed, "2027-01-01")

        assertEquals(pinA, pinB)
        assertNotEquals(pinA, pinNextDay)
        assertTrue(DailyPin.isValidFormat(pinA))
        assertTrue(DailyPin.isValidFormat(pinNextDay))
    }

    @Test
    fun verifyAcceptsMatchingSixDigitPinAndRejectsInvalidOnes() {
        val pin = DailyPin.generate(seed, "2027-01-01")
        assertTrue(DailyPin.verify(seed, "2027-01-01", pin))
        assertFalse(DailyPin.verify(seed, "2027-01-02", pin))
        assertFalse(DailyPin.verify(seed, "2027-01-01", "12345"))
        assertFalse(DailyPin.verify(seed, "2027-01-01", "12345a"))
    }

    @Test
    fun generateRejectsInvalidSeedAndDateFormat() {
        try {
            DailyPin.generate(ByteArray(16), "2027-01-01")
            fail("Expected IllegalArgumentException for bad seed length")
        } catch (_: IllegalArgumentException) {
            // Expected
        }
        try {
            DailyPin.generate(seed, "20270101")
            fail("Expected IllegalArgumentException for bad dateKey format")
        } catch (_: IllegalArgumentException) {
            // Expected
        }
    }
}
