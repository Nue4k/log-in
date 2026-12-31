package com.personal.login.system

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import com.personal.login.core.BypassWindow
import com.personal.login.core.PolicyDecision
import com.personal.login.core.PolicyEngine
import com.personal.login.core.PolicyInput
import com.personal.login.core.ScheduleSlot
import com.personal.login.data.SqliteBridge
import com.personal.login.ui.LockActivity
import java.time.LocalDate
import java.time.LocalTime

class AppMonitorAccessibilityService : AccessibilityService() {
    private var lastBlockedPackage: String? = null
    private var lastBlockedElapsedMs: Long = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        activeInstance = this
    }

    override fun onUnbind(intent: Intent?): Boolean {
        if (activeInstance === this) activeInstance = null
        currentForegroundPackage = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (activeInstance === this) activeInstance = null
        currentForegroundPackage = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString()
        if (shouldIgnorePackage(pkg, packageName)) return

        currentForegroundPackage = pkg!!
        evaluateAndBlockIfNeeded(pkg)
    }

    override fun onInterrupt() {
        // No continuous state to pause; enforcement is strictly event-driven.
    }

    fun forceLockIfBlocked(targetPackage: String) {
        evaluateAndBlockIfNeeded(targetPackage)
    }

    private fun evaluateAndBlockIfNeeded(pkg: String) {
        val db = SqliteBridge.getInstance(this)
        val app = db.getManagedApp(pkg) ?: return
        if (!app.isEnabled) return

        val nowDate = LocalDate.now()
        val nowTime = LocalTime.now()
        val nowElapsed = SystemClock.elapsedRealtime()
        val nowEpoch = System.currentTimeMillis()
        val schedules = db.listScheduleWindows(pkg).map {
            ScheduleSlot(it.dayOfWeek, it.startMinute, it.endMinute)
        }
        val bypass = db.getBypassGrant(pkg)?.let {
            BypassWindow(it.expiresAtElapsedMs, it.expiresAtEpochMs)
        }
        val usedDailyMs = db.sumUsageDurationMs(pkg, nowDate.toString())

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
                usedDailyMs = usedDailyMs,
                activeSessionElapsedMs = 0L,
            ),
        )
        if (decision !is PolicyDecision.Blocked) {
            if (decision is PolicyDecision.Allowed && !decision.viaBypass) {
                ScheduleAlarmScheduler.scheduleNextScheduleEnd(this, pkg, schedules)
            }
            return
        }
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

    companion object {
        private const val BLOCK_DEBOUNCE_MS = 700L
        private val SYSTEM_PACKAGES = setOf("android", "com.android.systemui")

        @Volatile
        var activeInstance: AppMonitorAccessibilityService? = null
            private set

        @Volatile
        var currentForegroundPackage: String? = null
            private set

        internal fun shouldIgnorePackage(pkg: String?, ownPackageName: String): Boolean =
            pkg.isNullOrBlank() || pkg == ownPackageName || pkg in SYSTEM_PACKAGES

        internal fun shouldDebounceBlock(
            pkg: String,
            nowElapsedMs: Long,
            lastBlockedPkg: String?,
            lastBlockedElapsedMs: Long,
            debounceMs: Long = BLOCK_DEBOUNCE_MS,
        ): Boolean = lastBlockedPkg == pkg && (nowElapsedMs - lastBlockedElapsedMs) in 0 until debounceMs
    }
}
