package com.personal.login.system

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PermissionCheckerTest {
    private val pkg = "com.personal.login"
    private val service = "com.personal.login.system.AppMonitorAccessibilityService"

    @Test
    fun isServiceEnabledMatchesFullAndShortNamesAndRejectsLookalikes() {
        assertTrue(
            PermissionChecker.isServiceEnabledInSetting(
                enabledServices = "$pkg/$service",
                packageName = pkg,
                serviceClassName = service,
            ),
        )
        assertTrue(
            PermissionChecker.isServiceEnabledInSetting(
                enabledServices = "com.other.app/.Service:$pkg/.system.AppMonitorAccessibilityService",
                packageName = pkg,
                serviceClassName = service,
            ),
        )
        assertFalse(PermissionChecker.isServiceEnabledInSetting(null, pkg, service))
        assertFalse(PermissionChecker.isServiceEnabledInSetting("", pkg, service))
        assertFalse(
            PermissionChecker.isServiceEnabledInSetting(
                enabledServices = "com.personal.login.other/$service",
                packageName = pkg,
                serviceClassName = service,
            ),
        )
    }

    @Test
    fun allRequiredGrantedRespectsRequiresExactAlarmFlag() {
        assertTrue(
            PermissionStatus(
                accessibilityGranted = true,
                overlayGranted = true,
                exactAlarmGranted = false,
                requiresExactAlarm = false,
            ).allRequiredGranted,
        )
        assertFalse(
            PermissionStatus(
                accessibilityGranted = true,
                overlayGranted = true,
                exactAlarmGranted = false,
                requiresExactAlarm = true,
            ).allRequiredGranted,
        )
        assertTrue(
            PermissionStatus(
                accessibilityGranted = true,
                overlayGranted = true,
                exactAlarmGranted = true,
                requiresExactAlarm = true,
            ).allRequiredGranted,
        )
    }
}
