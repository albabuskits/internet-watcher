package com.netscope.watcher.domain.util

import com.netscope.watcher.domain.model.AppRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FirewallPackagesTest {

    private val selfPkg = "com.netscope.watcher"

    private fun app(
        packageName: String,
        sharedPackages: List<String> = emptyList()
    ) = AppRecord(
        id = 1L,
        uid = 10100,
        packageName = packageName,
        applicationName = packageName,
        isSystemApp = false,
        isSharedUid = sharedPackages.size > 1,
        sharedPackages = sharedPackages,
        firstSeen = 0L
    )

    @Test
    fun `excludes self package and synthetic UID pseudo-packages`() {
        assertFalse(FirewallPackages.isBlockablePackage(selfPkg, selfPkg))
        assertFalse(FirewallPackages.isBlockablePackage("android.uid.system", selfPkg))
        assertFalse(FirewallPackages.isBlockablePackage("android.uid.removed", selfPkg))
        assertFalse(FirewallPackages.isBlockablePackage("uid:1000", selfPkg))
        assertFalse(FirewallPackages.isBlockablePackage("android", selfPkg))
        assertFalse(FirewallPackages.isBlockablePackage("", selfPkg))
        assertTrue(FirewallPackages.isBlockablePackage("com.instagram.android", selfPkg))
    }

    @Test
    fun `resolves shared UID packages and filters out un-blockable entries`() {
        val shared = app(
            packageName = "com.example.primary",
            sharedPackages = listOf("com.example.primary", "com.example.secondary", selfPkg, "android")
        )
        assertEquals(
            listOf("com.example.primary", "com.example.secondary"),
            FirewallPackages.blockablePackagesFor(shared, selfPkg)
        )
        assertTrue(FirewallPackages.isAppBlocked(shared, setOf("com.example.secondary"), selfPkg))
        assertFalse(FirewallPackages.isAppBlocked(shared, setOf("com.other.app"), selfPkg))
    }

    @Test
    fun `sanitizes blocked set removing self and synthetic entries`() {
        val raw = setOf("com.google.android.youtube", selfPkg, "android.uid.tethering", "  ")
        assertEquals(
            setOf("com.google.android.youtube"),
            FirewallPackages.sanitizeBlockedSet(raw, selfPkg)
        )
    }
}
