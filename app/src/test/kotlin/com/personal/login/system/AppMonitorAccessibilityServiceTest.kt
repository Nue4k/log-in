package com.personal.login.system

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppMonitorAccessibilityServiceTest {
    @Test
    fun shouldIgnorePackageFiltersNullOwnAndSystemPackages() {
        val own = "com.personal.login"
        assertTrue(AppMonitorAccessibilityService.shouldIgnorePackage(null, own))
        assertTrue(AppMonitorAccessibilityService.shouldIgnorePackage("", own))
        assertTrue(AppMonitorAccessibilityService.shouldIgnorePackage(own, own))
        assertTrue(AppMonitorAccessibilityService.shouldIgnorePackage("android", own))
        assertTrue(AppMonitorAccessibilityService.shouldIgnorePackage("com.android.systemui", own))
        assertTrue(AppMonitorAccessibilityService.isTransientSystemPackage(null))
        assertTrue(AppMonitorAccessibilityService.isTransientSystemPackage("android"))
        assertTrue(AppMonitorAccessibilityService.isTransientSystemPackage("com.android.systemui"))
        assertFalse(AppMonitorAccessibilityService.isTransientSystemPackage(own))
        assertFalse(AppMonitorAccessibilityService.isTransientSystemPackage("com.instagram.android"))
    }

    @Test
    fun shouldDebounceBlockSuppressesRapidDuplicateEventsOnlyForSamePackage() {
        assertTrue(
            AppMonitorAccessibilityService.shouldDebounceBlock(
                pkg = "com.instagram.android",
                nowElapsedMs = 1_500L,
                lastBlockedPkg = "com.instagram.android",
                lastBlockedElapsedMs = 1_000L,
            ),
        )
        assertFalse(
            AppMonitorAccessibilityService.shouldDebounceBlock(
                pkg = "com.instagram.android",
                nowElapsedMs = 1_700L,
                lastBlockedPkg = "com.instagram.android",
                lastBlockedElapsedMs = 1_000L,
            ),
        )
        assertFalse(
            AppMonitorAccessibilityService.shouldDebounceBlock(
                pkg = "com.twitter.android",
                nowElapsedMs = 1_100L,
                lastBlockedPkg = "com.instagram.android",
                lastBlockedElapsedMs = 1_000L,
            ),
        )
    }
}
