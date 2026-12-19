package com.netscope.watcher.domain.util

import com.netscope.watcher.domain.model.AppRecord

/**
 * Pure helper for resolving which Android package names can be safely routed
 * into the local blackhole VPN firewall.
 *
 * Excludes NetScope itself (so updates and control never break) and synthetic
 * NetworkStats UID pseudo-packages (android.uid.*, uid:*).
 */
object FirewallPackages {

    fun isBlockablePackage(packageName: String, selfPackageName: String): Boolean {
        val trimmed = packageName.trim()
        if (trimmed.isEmpty()) return false
        if (trimmed == selfPackageName) return false
        if (trimmed.startsWith("android.uid.")) return false
        if (trimmed.startsWith("uid:")) return false
        if (trimmed == "android") return false
        return trimmed.contains('.')
    }

    fun blockablePackagesFor(app: AppRecord, selfPackageName: String): List<String> {
        val candidates = if (app.sharedPackages.isNotEmpty()) {
            app.sharedPackages
        } else {
            listOf(app.packageName)
        }
        return candidates
            .map { it.trim() }
            .filter { isBlockablePackage(it, selfPackageName) }
            .distinct()
    }

    fun isAppBlocked(
        app: AppRecord,
        blockedPackages: Set<String>,
        selfPackageName: String
    ): Boolean {
        val pkgs = blockablePackagesFor(app, selfPackageName)
        return pkgs.isNotEmpty() && pkgs.any { it in blockedPackages }
    }

    fun sanitizeBlockedSet(
        blockedPackages: Set<String>,
        selfPackageName: String
    ): Set<String> = blockedPackages
        .map { it.trim() }
        .filter { isBlockablePackage(it, selfPackageName) }
        .toSet()
}
