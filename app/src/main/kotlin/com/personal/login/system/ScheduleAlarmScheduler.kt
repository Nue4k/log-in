package com.personal.login.system

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import com.personal.login.core.PolicyEngine
import com.personal.login.core.ScheduleSlot
import com.personal.login.data.SqliteBridge
import java.time.ZonedDateTime

object ScheduleAlarmScheduler {
    const val ACTION_ENFORCE_LOCK = "com.personal.login.action.ENFORCE_LOCK"
    const val EXTRA_PACKAGE_NAME = "extra_package_name"
    const val EXTRA_KIND = "extra_kind"

    const val KIND_SCHEDULE_END = "SCHEDULE_END"
    const val KIND_BYPASS_END = "BYPASS_END"
    const val KIND_TIMER_END = "TIMER_END"

    fun computeActiveWindowEndEpochMs(
        schedules: List<ScheduleSlot>,
        now: ZonedDateTime,
    ): Long? {
        if (schedules.isEmpty()) return null
        val startDay = now.dayOfWeek.value
        val minuteOfDay = now.hour * 60 + now.minute
        var currentSlot = schedules.firstOrNull { slot ->
            slot.dayOfWeek == startDay && minuteOfDay in slot.startMinute until slot.endMinute
        } ?: return null

        var baseDate = now.toLocalDate()
        var steps = 0
        while (currentSlot.endMinute == PolicyEngine.MINUTES_PER_DAY && steps < 7) {
            val nextDate = baseDate.plusDays(1)
            val nextSlot = schedules.firstOrNull { slot ->
                slot.dayOfWeek == nextDate.dayOfWeek.value && slot.startMinute == 0
            } ?: break
            baseDate = nextDate
            currentSlot = nextSlot
            steps += 1
        }
        return baseDate.atStartOfDay(now.zone)
            .plusMinutes(currentSlot.endMinute.toLong())
            .toInstant()
            .toEpochMilli()
    }

    fun scheduleBypassEnd(context: Context, packageName: String, triggerAtElapsedMs: Long) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = buildPendingIntent(context, packageName, KIND_BYPASS_END, create = true) ?: return
        scheduleExact(alarmManager, AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAtElapsedMs, pi)
    }

    fun cancelBypassEnd(context: Context, packageName: String) {
        cancel(context, packageName, KIND_BYPASS_END)
    }

    fun scheduleTimerEnd(context: Context, packageName: String, triggerAtElapsedMs: Long) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = buildPendingIntent(context, packageName, KIND_TIMER_END, create = true) ?: return
        scheduleExact(alarmManager, AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAtElapsedMs, pi)
    }

    fun cancelTimerEnd(context: Context, packageName: String) {
        cancel(context, packageName, KIND_TIMER_END)
    }

    fun scheduleNextScheduleEnd(
        context: Context,
        packageName: String,
        schedules: List<ScheduleSlot>,
        now: ZonedDateTime = ZonedDateTime.now(),
    ) {
        val endEpochMs = computeActiveWindowEndEpochMs(schedules, now)
        if (endEpochMs == null) {
            cancelScheduleEnd(context, packageName)
            return
        }
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = buildPendingIntent(context, packageName, KIND_SCHEDULE_END, create = true) ?: return
        scheduleExact(alarmManager, AlarmManager.RTC_WAKEUP, endEpochMs, pi)
    }

    fun cancelScheduleEnd(context: Context, packageName: String) {
        cancel(context, packageName, KIND_SCHEDULE_END)
    }

    fun rescheduleAllActive(context: Context) {
        val db = SqliteBridge.getInstance(context)
        val now = ZonedDateTime.now()
        val nowEpoch = System.currentTimeMillis()
        val nowElapsed = SystemClock.elapsedRealtime()
        val allSchedules = db.listAllScheduleWindows().groupBy { it.packageName }

        for (app in db.listManagedApps()) {
            val bypass = db.getBypassGrant(app.packageName)
            if (bypass != null) {
                if (bypass.expiresAtEpochMs <= nowEpoch) {
                    db.deleteBypassGrant(app.packageName)
                    cancelBypassEnd(context, app.packageName)
                } else {
                    val remainingMs = (bypass.expiresAtEpochMs - nowEpoch)
                        .coerceAtMost(PolicyEngine.MAX_BYPASS_DURATION_MS)
                    scheduleBypassEnd(context, app.packageName, nowElapsed + remainingMs)
                }
            }
            if (!app.isEnabled) {
                cancelScheduleEnd(context, app.packageName)
                cancelTimerEnd(context, app.packageName)
                continue
            }
            val schedules = allSchedules[app.packageName].orEmpty().map {
                ScheduleSlot(it.dayOfWeek, it.startMinute, it.endMinute)
            }
            scheduleNextScheduleEnd(context, app.packageName, schedules, now)
        }
    }

    private fun cancel(context: Context, packageName: String, kind: String) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = buildPendingIntent(context, packageName, kind, create = false) ?: return
        alarmManager.cancel(pi)
        pi.cancel()
    }

    private fun scheduleExact(
        alarmManager: AlarmManager,
        type: Int,
        triggerAtMs: Long,
        pendingIntent: PendingIntent,
    ) {
        val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
        if (canExact) {
            alarmManager.setExactAndAllowWhileIdle(type, triggerAtMs, pendingIntent)
        } else {
            alarmManager.setAndAllowWhileIdle(type, triggerAtMs, pendingIntent)
        }
    }

    private fun buildPendingIntent(
        context: Context,
        packageName: String,
        kind: String,
        create: Boolean,
    ): PendingIntent? {
        val intent = Intent(context, ScheduleAlarmReceiver::class.java).apply {
            action = ACTION_ENFORCE_LOCK
            data = Uri.parse("login://alarm/$kind/$packageName")
            putExtra(EXTRA_PACKAGE_NAME, packageName)
            putExtra(EXTRA_KIND, kind)
        }
        val requestCode = ((packageName.hashCode() * 31) + kind.hashCode()) and 0x7FFFFFFF
        val flags = if (create) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        }
        return PendingIntent.getBroadcast(context, requestCode, intent, flags)
    }
}
