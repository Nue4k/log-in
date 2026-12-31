package com.personal.login.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class ScheduleAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ScheduleAlarmScheduler.ACTION_ENFORCE_LOCK) return
        val pkg = intent.getStringExtra(ScheduleAlarmScheduler.EXTRA_PACKAGE_NAME)
        if (pkg.isNullOrBlank()) return
        if (AppMonitorAccessibilityService.currentForegroundPackage == pkg) {
            AppMonitorAccessibilityService.activeInstance?.forceLockIfBlocked(pkg)
        }
    }
}
