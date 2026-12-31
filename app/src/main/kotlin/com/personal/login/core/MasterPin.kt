package com.personal.login.core

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

data class LockoutState(
    val failCount: Int,
    val lockoutUntilElapsedMs: Long,
)

object MasterPin {
    const val PIN_LENGTH = 6
    const val SALT_BYTES = 16
    const val HASH_BYTES = 32
    const val PBKDF2_ITERATIONS = 120_000
    const val MAX_FAILED_ATTEMPTS = 5
    const val LOCKOUT_DURATION_MS = 10_000L

    private const val PBKDF2_ALGORITHM = "PBKDF2WithHmacSHA256"

    fun isValidFormat(pin: String): Boolean =
        pin.length == PIN_LENGTH && pin.all { it in '0'..'9' }

    fun generateSalt(random: SecureRandom = SecureRandom()): ByteArray =
        ByteArray(SALT_BYTES).also { random.nextBytes(it) }

    fun hash(pin: String, salt: ByteArray): ByteArray {
        require(isValidFormat(pin)) { "Master PIN must be $PIN_LENGTH digits" }
        require(salt.size == SALT_BYTES) { "Salt must be $SALT_BYTES bytes" }

        val chars = pin.toCharArray()
        val spec = PBEKeySpec(chars, salt, PBKDF2_ITERATIONS, HASH_BYTES * 8)
        return try {
            SecretKeyFactory.getInstance(PBKDF2_ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
            chars.fill('\u0000')
        }
    }

    fun verify(pin: String, salt: ByteArray, expectedHash: ByteArray): Boolean {
        if (!isValidFormat(pin) || salt.size != SALT_BYTES || expectedHash.size != HASH_BYTES) {
            return false
        }
        val actual = hash(pin, salt)
        return MessageDigest.isEqual(actual, expectedHash)
    }

    fun remainingLockoutMs(state: LockoutState, nowElapsedMs: Long): Long =
        (state.lockoutUntilElapsedMs - nowElapsedMs).coerceAtLeast(0L)

    fun isLockedOut(state: LockoutState, nowElapsedMs: Long): Boolean =
        remainingLockoutMs(state, nowElapsedMs) > 0L

    fun recordAttemptResult(
        state: LockoutState,
        success: Boolean,
        nowElapsedMs: Long,
    ): LockoutState {
        if (success) return LockoutState(failCount = 0, lockoutUntilElapsedMs = 0L)
        val nextCount = state.failCount + 1
        return if (nextCount >= MAX_FAILED_ATTEMPTS) {
            LockoutState(failCount = 0, lockoutUntilElapsedMs = nowElapsedMs + LOCKOUT_DURATION_MS)
        } else {
            LockoutState(failCount = nextCount, lockoutUntilElapsedMs = 0L)
        }
    }
}
