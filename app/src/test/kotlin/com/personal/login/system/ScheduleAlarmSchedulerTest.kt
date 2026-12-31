package com.personal.login.system

import android.app.AlarmManager
import android.content.Context
import com.personal.login.core.ScheduleSlot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ScheduleAlarmSchedulerTest {
    private val zone = ZoneId.of("Asia/Makassar")

    @Test
    fun computeActiveWindowEndEpochMsHandlesNormalOutsideAndMidnightChain() {
        val slots = listOf(
            ScheduleSlot(dayOfWeek = 5, startMinute = 19 * 60, endMinute = 20 * 60),
            ScheduleSlot(dayOfWeek = 5, startMinute = 22 * 60, endMinute = 24 * 60),
            ScheduleSlot(dayOfWeek = 6, startMinute = 0, endMinute = 2 * 60),
        )

        val insideNormal = ZonedDateTime.of(2027, 1, 1, 19, 15, 0, 0, zone) // Friday = 5
        val expectedNormalEnd = ZonedDateTime.of(2027, 1, 1, 20, 0, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals(expectedNormalEnd, ScheduleAlarmScheduler.computeActiveWindowEndEpochMs(slots, insideNormal))

        val outside = ZonedDateTime.of(2027, 1, 1, 21, 0, 0, 0, zone)
        assertNull(ScheduleAlarmScheduler.computeActiveWindowEndEpochMs(slots, outside))

        val insideMidnight = ZonedDateTime.of(2027, 1, 1, 23, 0, 0, 0, zone)
        val expectedMidnightEnd = ZonedDateTime.of(2027, 1, 2, 2, 0, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals(expectedMidnightEnd, ScheduleAlarmScheduler.computeActiveWindowEndEpochMs(slots, insideMidnight))
    }

    @Test
    fun scheduleAndCancelAlarmsRegisterWithAlarmManager() {
        val context: Context = RuntimeEnvironment.getApplication()
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        val shadow = Shadows.shadowOf(alarmManager)

        ScheduleAlarmScheduler.scheduleBypassEnd(context, "com.instagram.android", 10_000L)
        assertEquals(1, shadow.scheduledAlarms.size)
        val firstAlarm = shadow.scheduledAlarms.first()
        assertEquals(10_000L, firstAlarm.triggerAtTime)
        assertEquals(
            ScheduleAlarmScheduler.KIND_BYPASS_END,
            Shadows.shadowOf(firstAlarm.operation).savedIntent.getStringExtra(ScheduleAlarmScheduler.EXTRA_KIND),
        )

        ScheduleAlarmScheduler.scheduleTimerEnd(context, "com.instagram.android", 20_000L)
        assertEquals(2, shadow.scheduledAlarms.size)

        ScheduleAlarmScheduler.cancelTimerEnd(context, "com.instagram.android")
        assertEquals(1, shadow.scheduledAlarms.size)
        assertEquals(
            ScheduleAlarmScheduler.KIND_BYPASS_END,
            Shadows.shadowOf(shadow.scheduledAlarms.first().operation).savedIntent.getStringExtra(ScheduleAlarmScheduler.EXTRA_KIND),
        )
    }
}
