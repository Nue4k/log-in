package com.personal.login.data

import android.content.ContentValues
import android.database.sqlite.SQLiteConstraintException
import org.junit.After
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SqliteBridgeTest {
    private val testDbName = "test_login.db"
    private lateinit var bridge: SqliteBridge

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication()
        context.deleteDatabase(testDbName)
        bridge = SqliteBridge(context, testDbName)
    }

    @After
    fun tearDown() {
        bridge.close()
        RuntimeEnvironment.getApplication().deleteDatabase(testDbName)
    }

    @Test
    fun schemaAndPragmasAreConfigured() {
        val db = bridge.writableDatabase

        db.rawQuery("PRAGMA foreign_keys", null).use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(1, c.getInt(0))
        }
        db.rawQuery("PRAGMA user_version", null).use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(1, c.getInt(0))
        }
        assertTrue(db.isWriteAheadLoggingEnabled)

        val tables = mutableSetOf<String>()
        db.rawQuery("SELECT name FROM sqlite_master WHERE type = 'table'", null).use { c ->
            while (c.moveToNext()) tables.add(c.getString(0))
        }
        assertTrue(
            tables.containsAll(
                listOf("managed_apps", "schedule_windows", "bypass_grants", "usage_sessions", "attempt_logs"),
            ),
        )

        val indices = mutableSetOf<String>()
        db.rawQuery("SELECT name FROM sqlite_master WHERE type = 'index'", null).use { c ->
            while (c.moveToNext()) indices.add(c.getString(0))
        }
        assertTrue(
            indices.containsAll(
                listOf("idx_schedule_pkg_day", "idx_sessions_pkg_date", "idx_attempts_pkg_date"),
            ),
        )
    }

    @Test
    fun crudAcrossAllTablesAndPruneWork() {
        val pkg = "com.instagram.android"
        bridge.upsertManagedApp(
            ManagedAppRow(pkg, "Instagram", true, sessionLimitMinutes = 10, dailyLimitMinutes = 30, createdAtEpochMs = 1000L),
        )
        val loadedApp = bridge.getManagedApp(pkg)
        assertNotNull(loadedApp)
        assertEquals("Instagram", loadedApp!!.appLabel)
        assertEquals(10, loadedApp.sessionLimitMinutes)

        assertEquals(1, bridge.setAppEnabled(pkg, false))
        assertFalse(bridge.getManagedApp(pkg)!!.isEnabled)
        assertEquals(1, bridge.listManagedApps().size)

        bridge.replaceScheduleWindows(
            pkg,
            listOf(
                ScheduleWindowRow(packageName = pkg, dayOfWeek = 1, startMinute = 1140, endMinute = 1200),
                ScheduleWindowRow(packageName = pkg, dayOfWeek = 2, startMinute = 0, endMinute = 120),
            ),
        )
        assertEquals(2, bridge.listScheduleWindows(pkg).size)
        assertEquals(2, bridge.listAllScheduleWindows().size)

        bridge.upsertBypassGrant(BypassGrantRow(pkg, 2000L, 902_000L, 902_000L))
        assertEquals(902_000L, bridge.getBypassGrant(pkg)!!.expiresAtElapsedMs)
        assertEquals(1, bridge.deleteBypassGrant(pkg))
        assertNull(bridge.getBypassGrant(pkg))

        bridge.insertUsageSession(UsageSessionRow(packageName = pkg, dateKey = "2026-12-31", startEpochMs = 100L, endEpochMs = 60_100L, durationMs = 60_000L))
        bridge.insertUsageSession(UsageSessionRow(packageName = pkg, dateKey = "2026-12-31", startEpochMs = 70_000L, endEpochMs = 100_000L, durationMs = 30_000L))
        bridge.insertUsageSession(UsageSessionRow(packageName = pkg, dateKey = "2026-09-01", startEpochMs = 10L, endEpochMs = 1010L, durationMs = 1000L))
        assertEquals(90_000L, bridge.sumUsageDurationMs(pkg, "2026-12-31"))
        assertEquals(2, bridge.listUsageSessionsByDate("2026-12-31").size)

        val attemptId = bridge.insertAttemptLog(
            AttemptLogRow(packageName = pkg, dateKey = "2026-12-31", timestampEpochMs = 5000L, blockReason = "SCHEDULE", bypassed = false),
        )
        bridge.insertAttemptLog(
            AttemptLogRow(packageName = pkg, dateKey = "2026-09-01", timestampEpochMs = 50L, blockReason = "DAILY_TIMER", bypassed = false),
        )
        assertEquals(1, bridge.markAttemptBypassed(attemptId))
        val todayAttempts = bridge.listAttemptLogsByDate("2026-12-31")
        assertEquals(1, todayAttempts.size)
        assertTrue(todayAttempts[0].bypassed)

        val pruned = bridge.pruneOldLogs("2026-10-01")
        assertEquals(2, pruned)
        assertEquals(0, bridge.listUsageSessionsByDate("2026-09-01").size)
        assertEquals(0, bridge.listAttemptLogsByDate("2026-09-01").size)
        assertEquals(2, bridge.listUsageSessionsByDate("2026-12-31").size)
    }

    @Test
    fun deletingManagedAppCascadesSchedulesAndGrantsButKeepsLogs() {
        val pkg = "com.twitter.android"
        bridge.upsertManagedApp(ManagedAppRow(pkg, "X", true, null, null, 1000L))
        bridge.replaceScheduleWindows(
            pkg,
            listOf(ScheduleWindowRow(packageName = pkg, dayOfWeek = 3, startMinute = 600, endMinute = 720)),
        )
        bridge.upsertBypassGrant(BypassGrantRow(pkg, 2000L, 902_000L, 902_000L))
        bridge.insertUsageSession(UsageSessionRow(packageName = pkg, dateKey = "2026-12-31", startEpochMs = 1L, endEpochMs = 5001L, durationMs = 5000L))
        bridge.insertAttemptLog(AttemptLogRow(packageName = pkg, dateKey = "2026-12-31", timestampEpochMs = 6000L, blockReason = "SESSION_TIMER", bypassed = false))

        assertEquals(1, bridge.deleteManagedApp(pkg))
        assertTrue(bridge.listScheduleWindows(pkg).isEmpty())
        assertNull(bridge.getBypassGrant(pkg))
        assertEquals(1, bridge.listUsageSessionsByDate("2026-12-31").size)
        assertEquals(1, bridge.listAttemptLogsByDate("2026-12-31").size)
    }

    @Test
    fun checkConstraintsRejectInvalidRows() {
        val pkg = "com.game.test"
        bridge.upsertManagedApp(ManagedAppRow(pkg, "Game", true, null, null, 1000L))

        assertConstraintError {
            bridge.replaceScheduleWindows(pkg, listOf(ScheduleWindowRow(packageName = pkg, dayOfWeek = 0, startMinute = 10, endMinute = 20)))
        }
        assertConstraintError {
            bridge.replaceScheduleWindows(pkg, listOf(ScheduleWindowRow(packageName = pkg, dayOfWeek = 8, startMinute = 10, endMinute = 20)))
        }
        assertConstraintError {
            bridge.replaceScheduleWindows(pkg, listOf(ScheduleWindowRow(packageName = pkg, dayOfWeek = 1, startMinute = 60, endMinute = 60)))
        }
        assertConstraintError {
            val badApp = ContentValues().apply {
                put("package_name", "com.bad.limit")
                put("app_label", "Bad")
                put("session_limit_minutes", 0)
                put("created_at_epoch_ms", 1000L)
            }
            bridge.writableDatabase.insertOrThrow("managed_apps", null, badApp)
        }
        assertConstraintError {
            bridge.insertAttemptLog(AttemptLogRow(packageName = pkg, dateKey = "2026-12-31", timestampEpochMs = 1L, blockReason = "UNKNOWN", bypassed = false))
        }
    }

    private fun assertConstraintError(block: () -> Unit) {
        try {
            block()
            fail("Expected SQLiteConstraintException")
        } catch (_: SQLiteConstraintException) {
            // Expected
        }
    }
}
