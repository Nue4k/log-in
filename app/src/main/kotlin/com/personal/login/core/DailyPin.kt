package com.personal.login.core

import java.security.MessageDigest
import java.util.Locale
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

object DailyPin {
    const val PIN_LENGTH = 6
    const val SEED_BYTES = 32

    private const val HMAC_ALGORITHM = "HmacSHA256"
    private const val MODULO = 1_000_000L
    private val DATE_KEY_REGEX = Regex("""^\d{4}-\d{2}-\d{2}$""")

    fun isValidFormat(pin: String): Boolean =
        pin.length == PIN_LENGTH && pin.all { it in '0'..'9' }

    fun generate(seed: ByteArray, dateKey: String): String {
        require(seed.size == SEED_BYTES) { "Seed must be $SEED_BYTES bytes" }
        require(DATE_KEY_REGEX.matches(dateKey)) { "dateKey must match YYYY-MM-DD" }

        val mac = Mac.getInstance(HMAC_ALGORITHM).apply {
            init(SecretKeySpec(seed, HMAC_ALGORITHM))
        }
        val digest = mac.doFinal(dateKey.toByteArray(Charsets.UTF_8))
        val value = ((digest[0].toLong() and 0xFFL) shl 24) or
            ((digest[1].toLong() and 0xFFL) shl 16) or
            ((digest[2].toLong() and 0xFFL) shl 8) or
            (digest[3].toLong() and 0xFFL)
        return "%06d".format(Locale.US, value % MODULO)
    }

    fun verify(seed: ByteArray, dateKey: String, candidatePin: String): Boolean {
        if (!isValidFormat(candidatePin)) return false
        val expected = generate(seed, dateKey)
        return MessageDigest.isEqual(
            expected.toByteArray(Charsets.US_ASCII),
            candidatePin.toByteArray(Charsets.US_ASCII),
        )
    }
}
