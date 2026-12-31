package com.personal.login.system

import com.personal.login.core.PolicyEngine

data class CompletedSession(
    val packageName: String,
    val dateKey: String,
    val startEpochMs: Long,
    val endEpochMs: Long,
    val durationMs: Long,
)

data class ActiveSessionSnapshot(
    val packageName: String,
    val activeSessionElapsedMs: Long,
    val sessionCooldownUntilElapsedMs: Long,
)

class TimerTracker {
    private data class PackageSessionState(
        var accumulatedSessionMs: Long = 0L,
        var lastExitedElapsedMs: Long? = null,
        var cooldownUntilElapsedMs: Long = 0L,
    )

    private val states = mutableMapOf<String, PackageSessionState>()
    private var activePkg: String? = null
    private var activeStartElapsedMs: Long = 0L
    private var activeStartEpochMs: Long = 0L
    private var activeDateKey: String = ""

    fun activePackage(): String? = activePkg

    fun activeRunDeltaMs(packageName: String, nowElapsedMs: Long): Long {
        if (activePkg != packageName) return 0L
        return (nowElapsedMs - activeStartElapsedMs).coerceAtLeast(0L)
    }

    fun snapshot(packageName: String, nowElapsedMs: Long): ActiveSessionSnapshot {
        val state = states.getOrPut(packageName) { PackageSessionState() }
        if (activePkg != packageName) {
            refreshResetIfCooledDown(state, nowElapsedMs)
        }
        val activeTotal = state.accumulatedSessionMs + activeRunDeltaMs(packageName, nowElapsedMs)
        return ActiveSessionSnapshot(
            packageName = packageName,
            activeSessionElapsedMs = activeTotal,
            sessionCooldownUntilElapsedMs = state.cooldownUntilElapsedMs,
        )
    }

    fun onAppEntered(
        packageName: String,
        nowElapsedMs: Long,
        nowEpochMs: Long,
        dateKey: String,
    ): CompletedSession? {
        if (activePkg == packageName) return null
        val closedPrevious = onAppLeft(nowElapsedMs, nowEpochMs)
        val state = states.getOrPut(packageName) { PackageSessionState() }
        refreshResetIfCooledDown(state, nowElapsedMs)

        activePkg = packageName
        activeStartElapsedMs = nowElapsedMs
        activeStartEpochMs = nowEpochMs
        activeDateKey = dateKey
        return closedPrevious
    }

    fun onAppLeft(nowElapsedMs: Long, nowEpochMs: Long): CompletedSession? {
        val pkg = activePkg ?: return null
        val deltaMs = (nowElapsedMs - activeStartElapsedMs).coerceAtLeast(0L)
        val state = states.getOrPut(pkg) { PackageSessionState() }
        state.accumulatedSessionMs += deltaMs
        state.lastExitedElapsedMs = nowElapsedMs

        val completed = if (deltaMs > 0L) {
            // Derive endEpochMs from monotonic delta so wall-clock jumps never yield negative duration.
            CompletedSession(
                packageName = pkg,
                dateKey = activeDateKey,
                startEpochMs = activeStartEpochMs,
                endEpochMs = activeStartEpochMs + deltaMs,
                durationMs = deltaMs,
            )
        } else {
            null
        }
        activePkg = null
        activeStartElapsedMs = 0L
        activeStartEpochMs = 0L
        activeDateKey = ""
        return completed
    }

    fun markSessionLimitReached(packageName: String, nowElapsedMs: Long) {
        val state = states.getOrPut(packageName) { PackageSessionState() }
        state.cooldownUntilElapsedMs = nowElapsedMs + PolicyEngine.SESSION_RESET_COOLDOWN_MS
        state.accumulatedSessionMs = 0L
        state.lastExitedElapsedMs = nowElapsedMs
    }

    fun computeNextTimerDeadlineElapsedMs(
        packageName: String,
        sessionLimitMinutes: Int?,
        dailyLimitMinutes: Int?,
        persistedUsedDailyMs: Long,
        nowElapsedMs: Long,
    ): Long? {
        if (sessionLimitMinutes == null && dailyLimitMinutes == null) return null
        val snap = snapshot(packageName, nowElapsedMs)
        val activeDelta = activeRunDeltaMs(packageName, nowElapsedMs)
        val candidates = buildList {
            if (sessionLimitMinutes != null) {
                add(sessionLimitMinutes * 60_000L - snap.activeSessionElapsedMs)
            }
            if (dailyLimitMinutes != null) {
                add(dailyLimitMinutes * 60_000L - (persistedUsedDailyMs + activeDelta))
            }
        }
        val minRemainingMs = candidates.minOrNull() ?: return null
        return nowElapsedMs + minRemainingMs.coerceAtLeast(0L)
    }

    private fun refreshResetIfCooledDown(state: PackageSessionState, nowElapsedMs: Long) {
        val lastExit = state.lastExitedElapsedMs ?: return
        val awayMs = nowElapsedMs - lastExit
        if (awayMs >= PolicyEngine.SESSION_RESET_COOLDOWN_MS &&
            nowElapsedMs >= state.cooldownUntilElapsedMs
        ) {
            state.accumulatedSessionMs = 0L
            state.lastExitedElapsedMs = null
        }
    }
}
