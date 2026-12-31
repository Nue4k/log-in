package com.personal.login.system

import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings

data class PermissionStatus(
    val accessibilityGranted: Boolean,
    val overlayGranted: Boolean,
    val exactAlarmGranted: Boolean,
    val requiresExactAlarm: Boolean,
) {
    val allRequiredGranted: Boolean
        get() = accessibilityGranted && overlayGranted && (!requiresExactAlarm || exactAlarmGranted)
}

object PermissionChecker {
    const val ACCESSIBILITY_SERVICE_CLASS = "com.personal.login.system.AppMonitorAccessibilityService"

    fun checkStatus(context: Context): PermissionStatus {
        val enabledServices = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        )
        val accessibilityGranted = isServiceEnabledInSetting(
            enabledServices = enabledServices,
            packageName = context.packageName,
            serviceClassName = ACCESSIBILITY_SERVICE_CLASS,
        )
        val overlayGranted = Settings.canDrawOverlays(context)
        val requiresExactAlarm = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        val exactAlarmGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
        return PermissionStatus(
            accessibilityGranted = accessibilityGranted,
            overlayGranted = overlayGranted,
            exactAlarmGranted = exactAlarmGranted,
            requiresExactAlarm = requiresExactAlarm,
        )
    }

    internal fun isServiceEnabledInSetting(
        enabledServices: String?,
        packageName: String,
        serviceClassName: String,
    ): Boolean {
        if (enabledServices.isNullOrBlank()) return false
        val shortName = if (serviceClassName.startsWith("$packageName.")) {
            serviceClassName.removePrefix(packageName)
        } else {
            serviceClassName
        }
        return enabledServices.split(':').any { entry ->
            val slashIndex = entry.indexOf('/')
            if (slashIndex <= 0) return@any false
            val entryPkg = entry.substring(0, slashIndex)
            val entryCls = entry.substring(slashIndex + 1)
            entryPkg == packageName && (entryCls == serviceClassName || entryCls == shortName)
        }
    }

    fun openAccessibilitySettings(context: Context) {
        launchSettings(context, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    fun openOverlaySettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}"),
        )
        launchSettings(context, intent)
    }

    fun openExactAlarmSettings(context: Context) {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Intent(
                Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                Uri.parse("package:${context.packageName}"),
            )
        } else {
            appDetailsIntent(context)
        }
        launchSettings(context, intent)
    }

    fun openBatteryOptimizationSettings(context: Context) {
        launchSettings(context, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
    }

    private fun appDetailsIntent(context: Context): Intent =
        Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}"),
        )

    private fun launchSettings(context: Context, intent: Intent) {
        val primary = intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(primary) }
            .onFailure {
                runCatching { context.startActivity(appDetailsIntent(context).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
    }
}
