package com.personal.login.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class ManagedAppRow(
    val packageName: String,
    val appLabel: String,
    val isEnabled: Boolean,
    val sessionLimitMinutes: Int?,
    val dailyLimitMinutes: Int?,
    val createdAtEpochMs: Long,
)

data class ScheduleWindowRow(
    val id: Long = 0,
    val packageName: String,
    val dayOfWeek: Int,
    val startMinute: Int,
    val endMinute: Int,
)

data class BypassGrantRow(
    val packageName: String,
    val grantedAtEpochMs: Long,
    val expiresAtElapsedMs: Long,
    val expiresAtEpochMs: Long,
)

data class UsageSessionRow(
    val id: Long = 0,
    val packageName: String,
    val dateKey: String,
    val startEpochMs: Long,
    val endEpochMs: Long,
    val durationMs: Long,
)

data class AttemptLogRow(
    val id: Long = 0,
    val packageName: String,
    val dateKey: String,
    val timestampEpochMs: Long,
    val blockReason: String,
    val bypassed: Boolean,
)

class SqliteBridge internal constructor(
    context: Context,
    dbName: String,
) : SQLiteOpenHelper(context.applicationContext, dbName, null, DB_VERSION) {

    private val appContext = context.applicationContext

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
        db.enableWriteAheadLogging()
    }

    override fun onCreate(db: SQLiteDatabase) {
        val sql = appContext.assets.open(INIT_SQL_ASSET).bufferedReader().use { it.readText() }
        db.beginTransaction()
        try {
            sql.lineSequence()
                .filterNot { it.trimStart().startsWith("--") }
                .joinToString("\n")
                .split(";")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .forEach { db.execSQL(it) }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Apply numbered SQL migrations (002_*.sql, ...) here; never drop user data.
    }

    fun upsertManagedApp(app: ManagedAppRow) {
        val values = ContentValues().apply {
            put("package_name", app.packageName)
            put("app_label", app.appLabel)
            put("is_enabled", if (app.isEnabled) 1 else 0)
            if (app.sessionLimitMinutes != null) {
                put("session_limit_minutes", app.sessionLimitMinutes)
            } else {
                putNull("session_limit_minutes")
            }
            if (app.dailyLimitMinutes != null) {
                put("daily_limit_minutes", app.dailyLimitMinutes)
            } else {
                putNull("daily_limit_minutes")
            }
            put("created_at_epoch_ms", app.createdAtEpochMs)
        }
        writableDatabase.insertWithOnConflict(
            "managed_apps",
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    fun getManagedApp(packageName: String): ManagedAppRow? =
        readableDatabase.query(
            "managed_apps",
            null,
            "package_name = ?",
            arrayOf(packageName),
            null,
            null,
            null,
        ).use { cursor ->
            if (cursor.moveToFirst()) cursor.toManagedApp() else null
        }

    fun listManagedApps(): List<ManagedAppRow> =
        readableDatabase.query(
            "managed_apps",
            null,
            null,
            null,
            null,
            null,
            "app_label COLLATE NOCASE ASC",
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(cursor.toManagedApp())
            }
        }

    fun setAppEnabled(packageName: String, enabled: Boolean): Int {
        val values = ContentValues().apply {
            put("is_enabled", if (enabled) 1 else 0)
        }
        return writableDatabase.update(
            "managed_apps",
            values,
            "package_name = ?",
            arrayOf(packageName),
        )
    }

    fun deleteManagedApp(packageName: String): Int =
        writableDatabase.delete(
            "managed_apps",
            "package_name = ?",
            arrayOf(packageName),
        )

    fun replaceScheduleWindows(packageName: String, windows: List<ScheduleWindowRow>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("schedule_windows", "package_name = ?", arrayOf(packageName))
            for (window in windows) {
                val values = ContentValues().apply {
                    put("package_name", packageName)
                    put("day_of_week", window.dayOfWeek)
                    put("start_minute", window.startMinute)
                    put("end_minute", window.endMinute)
                }
                db.insertOrThrow("schedule_windows", null, values)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun listScheduleWindows(packageName: String): List<ScheduleWindowRow> =
        readableDatabase.query(
            "schedule_windows",
            null,
            "package_name = ?",
            arrayOf(packageName),
            null,
            null,
            "day_of_week ASC, start_minute ASC",
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(cursor.toScheduleWindow())
            }
        }

    fun listAllScheduleWindows(): List<ScheduleWindowRow> =
        readableDatabase.query(
            "schedule_windows",
            null,
            null,
            null,
            null,
            null,
            "package_name ASC, day_of_week ASC, start_minute ASC",
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(cursor.toScheduleWindow())
            }
        }

    fun upsertBypassGrant(grant: BypassGrantRow) {
        val values = ContentValues().apply {
            put("package_name", grant.packageName)
            put("granted_at_epoch_ms", grant.grantedAtEpochMs)
            put("expires_at_elapsed_ms", grant.expiresAtElapsedMs)
            put("expires_at_epoch_ms", grant.expiresAtEpochMs)
        }
        writableDatabase.insertWithOnConflict(
            "bypass_grants",
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    fun getBypassGrant(packageName: String): BypassGrantRow? =
        readableDatabase.query(
            "bypass_grants",
            null,
            "package_name = ?",
            arrayOf(packageName),
            null,
            null,
            null,
        ).use { cursor ->
            if (cursor.moveToFirst()) cursor.toBypassGrant() else null
        }

    fun deleteBypassGrant(packageName: String): Int =
        writableDatabase.delete(
            "bypass_grants",
            "package_name = ?",
            arrayOf(packageName),
        )

    fun insertUsageSession(session: UsageSessionRow): Long {
        val values = ContentValues().apply {
            put("package_name", session.packageName)
            put("date_key", session.dateKey)
            put("start_epoch_ms", session.startEpochMs)
            put("end_epoch_ms", session.endEpochMs)
            put("duration_ms", session.durationMs)
        }
        return writableDatabase.insertOrThrow("usage_sessions", null, values)
    }

    fun sumUsageDurationMs(packageName: String, dateKey: String): Long =
        readableDatabase.rawQuery(
            "SELECT COALESCE(SUM(duration_ms), 0) FROM usage_sessions WHERE package_name = ? AND date_key = ?",
            arrayOf(packageName, dateKey),
        ).use { cursor ->
            if (cursor.moveToFirst()) cursor.getLong(0) else 0L
        }

    fun listUsageSessionsByDate(dateKey: String): List<UsageSessionRow> =
        readableDatabase.query(
            "usage_sessions",
            null,
            "date_key = ?",
            arrayOf(dateKey),
            null,
            null,
            "start_epoch_ms ASC",
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(cursor.toUsageSession())
            }
        }

    fun insertAttemptLog(attempt: AttemptLogRow): Long {
        val values = ContentValues().apply {
            put("package_name", attempt.packageName)
            put("date_key", attempt.dateKey)
            put("timestamp_epoch_ms", attempt.timestampEpochMs)
            put("block_reason", attempt.blockReason)
            put("bypassed", if (attempt.bypassed) 1 else 0)
        }
        return writableDatabase.insertOrThrow("attempt_logs", null, values)
    }

    fun markAttemptBypassed(attemptId: Long): Int {
        val values = ContentValues().apply {
            put("bypassed", 1)
        }
        return writableDatabase.update(
            "attempt_logs",
            values,
            "id = ?",
            arrayOf(attemptId.toString()),
        )
    }

    fun listAttemptLogsByDate(dateKey: String): List<AttemptLogRow> =
        readableDatabase.query(
            "attempt_logs",
            null,
            "date_key = ?",
            arrayOf(dateKey),
            null,
            null,
            "timestamp_epoch_ms ASC",
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(cursor.toAttemptLog())
            }
        }

    fun pruneOldLogs(cutoffDateKey: String): Int {
        val db = writableDatabase
        db.beginTransaction()
        return try {
            val sessionsDeleted = db.delete("usage_sessions", "date_key < ?", arrayOf(cutoffDateKey))
            val attemptsDeleted = db.delete("attempt_logs", "date_key < ?", arrayOf(cutoffDateKey))
            db.setTransactionSuccessful()
            sessionsDeleted + attemptsDeleted
        } finally {
            db.endTransaction()
        }
    }

    private fun Cursor.toManagedApp() = ManagedAppRow(
        packageName = getString(getColumnIndexOrThrow("package_name")),
        appLabel = getString(getColumnIndexOrThrow("app_label")),
        isEnabled = getInt(getColumnIndexOrThrow("is_enabled")) == 1,
        sessionLimitMinutes = getColumnIndexOrThrow("session_limit_minutes").let {
            if (isNull(it)) null else getInt(it)
        },
        dailyLimitMinutes = getColumnIndexOrThrow("daily_limit_minutes").let {
            if (isNull(it)) null else getInt(it)
        },
        createdAtEpochMs = getLong(getColumnIndexOrThrow("created_at_epoch_ms")),
    )

    private fun Cursor.toScheduleWindow() = ScheduleWindowRow(
        id = getLong(getColumnIndexOrThrow("id")),
        packageName = getString(getColumnIndexOrThrow("package_name")),
        dayOfWeek = getInt(getColumnIndexOrThrow("day_of_week")),
        startMinute = getInt(getColumnIndexOrThrow("start_minute")),
        endMinute = getInt(getColumnIndexOrThrow("end_minute")),
    )

    private fun Cursor.toBypassGrant() = BypassGrantRow(
        packageName = getString(getColumnIndexOrThrow("package_name")),
        grantedAtEpochMs = getLong(getColumnIndexOrThrow("granted_at_epoch_ms")),
        expiresAtElapsedMs = getLong(getColumnIndexOrThrow("expires_at_elapsed_ms")),
        expiresAtEpochMs = getLong(getColumnIndexOrThrow("expires_at_epoch_ms")),
    )

    private fun Cursor.toUsageSession() = UsageSessionRow(
        id = getLong(getColumnIndexOrThrow("id")),
        packageName = getString(getColumnIndexOrThrow("package_name")),
        dateKey = getString(getColumnIndexOrThrow("date_key")),
        startEpochMs = getLong(getColumnIndexOrThrow("start_epoch_ms")),
        endEpochMs = getLong(getColumnIndexOrThrow("end_epoch_ms")),
        durationMs = getLong(getColumnIndexOrThrow("duration_ms")),
    )

    private fun Cursor.toAttemptLog() = AttemptLogRow(
        id = getLong(getColumnIndexOrThrow("id")),
        packageName = getString(getColumnIndexOrThrow("package_name")),
        dateKey = getString(getColumnIndexOrThrow("date_key")),
        timestampEpochMs = getLong(getColumnIndexOrThrow("timestamp_epoch_ms")),
        blockReason = getString(getColumnIndexOrThrow("block_reason")),
        bypassed = getInt(getColumnIndexOrThrow("bypassed")) == 1,
    )

    companion object {
        const val DB_NAME = "login.db"
        const val DB_VERSION = 1
        private const val INIT_SQL_ASSET = "001_init.sql"

        @Volatile
        private var instance: SqliteBridge? = null

        fun getInstance(context: Context): SqliteBridge =
            instance ?: synchronized(this) {
                instance ?: SqliteBridge(context, DB_NAME).also { instance = it }
            }
    }
}
