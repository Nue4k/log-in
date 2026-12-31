package com.personal.login.system

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import com.personal.login.core.BlockReason
import com.personal.login.core.BypassWindow
import com.personal.login.core.PolicyDecision
import com.personal.login.core.PolicyEngine
import com.personal.login.core.PolicyInput
import com.personal.login.core.ScheduleSlot
import com.personal.login.data.SqliteBridge
import com.personal.login.data.UsageSessionRow
import com.personal.login.ui.LockActivity
import java.time.LocalDate
import java.time.LocalTime

class AppMonitorAccessibilityService : AccessibilityService() {
    private val timerTracker = TimerTracker()
    private var lastBlockedPackage: String? = null
    private var lastBlockedElapsedMs: Long = 0L
    private var screenOffReceiverRegistered = false

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != Intent.ACTION_SCREEN_OFF) return
            finalizeActiveSession()
            currentForegroundPackage = null
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        activeInstance = this
        registerScreenOffReceiver()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        finalizeActiveSession()
        unregisterScreenOffReceiver()
        if (activeInstance === this) activeInstance = null
        currentForegroundPackage = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        finalizeActiveSession()
        unregisterScreenOffReceiver()
        if (activeInstance === this) activeInstance = null
        currentForegroundPackage = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString()
        // Ignore transient system UI (notification shade, volume HUD) so active sessions are not split.
        if (isTransientSystemPackage(pkg)) return

        val nonNullPkg = pkg!!
        if (timerTracker.activePackage() != null && timerTracker.activePackage() != nonNullPkg) {
            finalizeActiveSession()
        }
        currentForegroundPackage = nonNullPkg
        if (nonNullPkg == packageName) return

        evaluateAndBlockIfNeeded(nonNullPkg)
    }

    override fun onInterrupt() {
        // No continuous state to pause; enforcement is strictly event-driven.
    }

    fun forceLockIfBlocked(targetPackage: String) {
        if (currentForegroundPackage != targetPackage) return
        evaluateAndBlockIfNeeded(targetPackage)
    }

    private fun evaluateAndBlockIfNeeded(pkg: String) {
        val db = SqliteBridge.getInstance(this)
        val app = db.getManagedApp(pkg) ?: return
        if (!app.isEnabled) {
            if (timerTracker.activePackage() == pkg) finalizeActiveSession()
            return
        }

        val nowDate = LocalDate.now()
        val nowTime = LocalTime.now()
        val dateKey = nowDate.toString()
        val nowElapsed = SystemClock.elapsedRealtime()
        val nowEpoch = System.currentTimeMillis()
        val schedules = db.listScheduleWindows(pkg).map {
            ScheduleSlot(it.dayOfWeek, it.startMinute, it.endMinute)
        }
        val bypass = db.getBypassGrant(pkg)?.let {
            BypassWindow(it.expiresAtElapsedMs, it.expiresAtEpochMs)
        }
        val persistedUsedDailyMs = db.sumUsageDurationMs(pkg, dateKey)
        val activeDeltaMs = timerTracker.activeRunDeltaMs(pkg, nowElapsed)
        val snap = timerTracker.snapshot(pkg, nowElapsed)

        val decision = PolicyEngine.evaluate(
            PolicyInput(
                isEnabled = app.isEnabled,
                schedules = schedules,
                sessionLimitMinutes = app.sessionLimitMinutes,
                dailyLimitMinutes = app.dailyLimitMinutes,
                bypass = bypass,
                dayOfWeek = nowDate.dayOfWeek.value,
                minuteOfDay = nowTime.hour * 60 + nowTime.minute,
                nowElapsedMs = nowElapsed,
                nowEpochMs = nowEpoch,
                usedDailyMs = persistedUsedDailyMs + activeDeltaMs,
                activeSessionElapsedMs = snap.activeSessionElapsedMs,
                sessionCooldownUntilElapsedMs = snap.sessionCooldownUntilElapsedMs,
            ),
        )
        if (decision !is PolicyDecision.Blocked) {
            val closedPrev = timerTracker.onAppEntered(pkg, nowElapsed, nowEpoch, dateKey)
            persistCompletedSession(db, closedPrev)
            if (decision is PolicyDecision.Allowed && !decision.viaBypass) {
                ScheduleAlarmScheduler.scheduleNextScheduleEnd(this, pkg, schedules)
                val timerDeadline = timerTracker.computeNextTimerDeadlineElapsedMs(
                    packageName = pkg,
                    sessionLimitMinutes = app.sessionLimitMinutes,
                    dailyLimitMinutes = app.dailyLimitMinutes,
                    persistedUsedDailyMs = persistedUsedDailyMs,
                    nowElapsedMs = nowElapsed,
                )
                if (timerDeadline != null) {
                    ScheduleAlarmScheduler.scheduleTimerEnd(this, pkg, timerDeadline)
                } else {
                    ScheduleAlarmScheduler.cancelTimerEnd(this, pkg)
                }
            }
            return
        }

        if (timerTracker.activePackage() == pkg) finalizeActiveSession()
        if (decision.reason == BlockReason.SESSION_TIMER) {
            timerTracker.markSessionLimitReached(pkg, nowElapsed)
        }
        ScheduleAlarmScheduler.cancelTimerEnd(this, pkg)

        if (shouldDebounceBlock(pkg, nowElapsed, lastBlockedPackage, lastBlockedElapsedMs)) return
        lastBlockedPackage = pkg
        lastBlockedElapsedMs = nowElapsed

        // Kick target app out of foreground before launching LockActivity.
        performGlobalAction(GLOBAL_ACTION_HOME)
        val lockIntent = LockActivity.createIntent(
            context = this,
            packageName = pkg,
            appLabel = app.appLabel,
            blockReason = decision.reason.name,
        ).addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP,
        )
        startActivity(lockIntent)
    }

    private fun finalizeActiveSession() {
        val activePkg = timerTracker.activePackage() ?: return
        val completed = timerTracker.onAppLeft(
            nowElapsedMs = SystemClock.elapsedRealtime(),
            nowEpochMs = System.currentTimeMillis(),
        )
        persistCompletedSession(SqliteBridge.getInstance(this), completed)
        ScheduleAlarmScheduler.cancelTimerEnd(this, activePkg)
    }

    private fun persistCompletedSession(db: SqliteBridge, session: CompletedSession?) {
        if (session == null || session.durationMs <= 0L) return
        db.insertUsageSession(
            UsageSessionRow(
                packageName = session.packageName,
                dateKey = session.dateKey,
                startEpochMs = session.startEpochMs,
                endEpochMs = session.endEpochMs,
                durationMs = session.durationMs,
            ),
        )
    }

    private fun registerScreenOffReceiver() {
        if (screenOffReceiverRegistered) return
        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(screenOffReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(screenOffReceiver, filter)
        }
        screenOffReceiverRegistered = true
    }

    private fun unregisterScreenOffReceiver() {
        if (!screenOffReceiverRegistered) return
        runCatching { unregisterReceiver(screenOffReceiver) }
        screenOffReceiverRegistered = false
    }

    companion object {
        private const val BLOCK_DEBOUNCE_MS = 700L
        private val SYSTEM_PACKAGES = setOf("android", "com.android.systemui")

        @Volatile
        var activeInstance: AppMonitorAccessibilityService? = null
            private set

        @Volatile
        var currentForegroundPackage: String? = null
            private set

        internal fun isTransientSystemPackage(pkg: String?): Boolean =
            pkg.isNullOrBlank() || pkg in SYSTEM_PACKAGES

        internal fun shouldIgnorePackage(pkg: String?, ownPackageName: String): Boolean =
            isTransientSystemPackage(pkg) || pkg == ownPackageName

        internal fun shouldDebounceBlock(
            pkg: String,
            nowElapsedMs: Long,
            lastBlockedPkg: String?,
            lastBlockedElapsedMs: Long,
            debounceMs: Long = BLOCK_DEBOUNCE_MS,
        ): Boolean = lastBlockedPkg == pkg && (nowElapsedMs - lastBlockedElapsedMs) in 0 until debounceMs
    }
}
