package com.personal.login.data

import android.content.Context
import android.util.Base64
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class KeystoreSecretStoreTest {
    private lateinit var testKey: SecretKey
    private lateinit var store: KeystoreSecretStore
    private val prefsName = "test_login_secrets"

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences(prefsName, Context.MODE_PRIVATE).edit().clear().commit()
        testKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        store = KeystoreSecretStore(context, prefsName) { testKey }
    }

    @Test
    fun dailySeedRoundTripEncryptsWithTwelveByteIv() {
        val seed = ByteArray(KeystoreSecretStore.SEED_BYTES) { it.toByte() }
        store.saveDailySeed(seed)

        val prefs = RuntimeEnvironment.getApplication().getSharedPreferences(prefsName, Context.MODE_PRIVATE)
        val enc = Base64.decode(prefs.getString(KeystoreSecretStore.KEY_DAILY_SEED_ENC, null), Base64.NO_WRAP)
        val iv = Base64.decode(prefs.getString(KeystoreSecretStore.KEY_DAILY_SEED_IV, null), Base64.NO_WRAP)

        assertFalse(enc.contentEquals(seed))
        assertEquals(12, iv.size)
        assertArrayEquals(seed, store.getDailySeed())
    }

    @Test
    fun getOrCreateDailySeedPersistsAcrossCalls() {
        assertNull(store.getDailySeed())
        val first = store.getOrCreateDailySeed(SecureRandom())
        val second = store.getOrCreateDailySeed(SecureRandom())
        assertEquals(KeystoreSecretStore.SEED_BYTES, first.size)
        assertArrayEquals(first, second)
    }

    @Test
    fun masterPinCredentialsRoundTripAndValidateLengths() {
        assertFalse(store.hasMasterPin())
        val salt = ByteArray(KeystoreSecretStore.SALT_BYTES) { (it + 1).toByte() }
        val hash = ByteArray(KeystoreSecretStore.HASH_BYTES) { (it + 10).toByte() }

        store.saveMasterPin(salt, hash)
        assertTrue(store.hasMasterPin())

        val loaded = store.getMasterPinCredentials()
        assertNotNull(loaded)
        assertArrayEquals(salt, loaded!!.first)
        assertArrayEquals(hash, loaded.second)

        try {
            store.saveMasterPin(ByteArray(8), hash)
            fail("Expected IllegalArgumentException for bad salt length")
        } catch (_: IllegalArgumentException) {
            // Expected
        }
        try {
            store.saveDailySeed(ByteArray(16))
            fail("Expected IllegalArgumentException for bad seed length")
        } catch (_: IllegalArgumentException) {
            // Expected
        }
    }

    @Test
    fun lockoutStatePersistsAndResets() {
        assertEquals(0, store.getMasterPinFailCount())
        assertEquals(0L, store.getMasterPinLockoutUntilElapsed())

        store.saveMasterPinLockoutState(failCount = 4, lockoutUntilElapsedMs = 123_456L)
        assertEquals(4, store.getMasterPinFailCount())
        assertEquals(123_456L, store.getMasterPinLockoutUntilElapsed())

        store.resetMasterPinLockout()
        assertEquals(0, store.getMasterPinFailCount())
        assertEquals(0L, store.getMasterPinLockoutUntilElapsed())
    }

    @Test
    fun tamperedCiphertextFailsGcmAuthentication() {
        val seed = ByteArray(KeystoreSecretStore.SEED_BYTES) { (it * 3).toByte() }
        store.saveDailySeed(seed)

        val prefs = RuntimeEnvironment.getApplication().getSharedPreferences(prefsName, Context.MODE_PRIVATE)
        val enc = Base64.decode(prefs.getString(KeystoreSecretStore.KEY_DAILY_SEED_ENC, null), Base64.NO_WRAP)
        enc[0] = (enc[0].toInt() xor 0xFF).toByte()
        prefs.edit().putString(KeystoreSecretStore.KEY_DAILY_SEED_ENC, Base64.encodeToString(enc, Base64.NO_WRAP)).commit()

        try {
            store.getDailySeed()
            fail("Expected GeneralSecurityException on tampered ciphertext")
        } catch (_: GeneralSecurityException) {
            // Expected
        }
    }
}
