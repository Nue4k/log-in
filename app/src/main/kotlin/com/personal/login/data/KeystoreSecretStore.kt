package com.personal.login.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class KeystoreSecretStore internal constructor(
    context: Context,
    prefsName: String = PREFS_NAME,
    private val keyProvider: () -> SecretKey,
) {
    constructor(context: Context) : this(
        context = context,
        prefsName = PREFS_NAME,
        keyProvider = ::getOrCreateKeystoreKey,
    )

    private val prefs = context.applicationContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    fun hasMasterPin(): Boolean =
        prefs.contains(KEY_MASTER_PIN_SALT) && prefs.contains(KEY_MASTER_PIN_HASH)

    fun saveMasterPin(salt: ByteArray, hash: ByteArray) {
        require(salt.size == SALT_BYTES) { "Salt must be $SALT_BYTES bytes" }
        require(hash.size == HASH_BYTES) { "Hash must be $HASH_BYTES bytes" }
        prefs.edit()
            .putString(KEY_MASTER_PIN_SALT, encode(salt))
            .putString(KEY_MASTER_PIN_HASH, encode(hash))
            .apply()
    }

    fun getMasterPinCredentials(): Pair<ByteArray, ByteArray>? {
        val saltB64 = prefs.getString(KEY_MASTER_PIN_SALT, null) ?: return null
        val hashB64 = prefs.getString(KEY_MASTER_PIN_HASH, null) ?: return null
        return decode(saltB64) to decode(hashB64)
    }

    fun saveDailySeed(seed: ByteArray) {
        require(seed.size == SEED_BYTES) { "Daily seed must be $SEED_BYTES bytes" }
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, keyProvider())
        val encrypted = cipher.doFinal(seed)
        val iv = cipher.iv
        prefs.edit()
            .putString(KEY_DAILY_SEED_ENC, encode(encrypted))
            .putString(KEY_DAILY_SEED_IV, encode(iv))
            .apply()
    }

    fun getDailySeed(): ByteArray? {
        val encB64 = prefs.getString(KEY_DAILY_SEED_ENC, null) ?: return null
        val ivB64 = prefs.getString(KEY_DAILY_SEED_IV, null) ?: return null
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, keyProvider(), GCMParameterSpec(GCM_TAG_BITS, decode(ivB64)))
        return cipher.doFinal(decode(encB64))
    }

    fun getOrCreateDailySeed(random: SecureRandom = SecureRandom()): ByteArray {
        getDailySeed()?.let { return it }
        val seed = ByteArray(SEED_BYTES).also { random.nextBytes(it) }
        saveDailySeed(seed)
        return seed
    }

    fun getMasterPinFailCount(): Int = prefs.getInt(KEY_MASTER_PIN_FAIL_COUNT, 0)

    fun getMasterPinLockoutUntilElapsed(): Long = prefs.getLong(KEY_MASTER_PIN_LOCKOUT_UNTIL_ELAPSED, 0L)

    fun saveMasterPinLockoutState(failCount: Int, lockoutUntilElapsedMs: Long) {
        prefs.edit()
            .putInt(KEY_MASTER_PIN_FAIL_COUNT, failCount)
            .putLong(KEY_MASTER_PIN_LOCKOUT_UNTIL_ELAPSED, lockoutUntilElapsedMs)
            .apply()
    }

    fun resetMasterPinLockout() {
        saveMasterPinLockoutState(failCount = 0, lockoutUntilElapsedMs = 0L)
    }

    private fun encode(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)

    private fun decode(value: String): ByteArray = Base64.decode(value, Base64.NO_WRAP)

    companion object {
        const val PREFS_NAME = "login_secrets"
        const val KEYSTORE_ALIAS = "login_master_key"
        const val SALT_BYTES = 16
        const val HASH_BYTES = 32
        const val SEED_BYTES = 32

        internal const val KEY_MASTER_PIN_SALT = "master_pin_salt"
        internal const val KEY_MASTER_PIN_HASH = "master_pin_hash"
        internal const val KEY_DAILY_SEED_ENC = "daily_seed_enc"
        internal const val KEY_DAILY_SEED_IV = "daily_seed_iv"
        internal const val KEY_MASTER_PIN_FAIL_COUNT = "master_pin_fail_count"
        internal const val KEY_MASTER_PIN_LOCKOUT_UNTIL_ELAPSED = "master_pin_lockout_until_elapsed"

        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128

        private fun getOrCreateKeystoreKey(): SecretKey {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val existing = keyStore.getKey(KEYSTORE_ALIAS, null) as? SecretKey
            if (existing != null) return existing

            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            val spec = KeyGenParameterSpec.Builder(
                KEYSTORE_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setKeySize(256)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
            generator.init(spec)
            return generator.generateKey()
        }
    }
}
