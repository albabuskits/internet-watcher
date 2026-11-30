package com.netscope.watcher.engine.collector

import android.app.usage.NetworkStats
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Process
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

data class DiscoveredUidApp(
    val uid: Int,
    val primaryPackageName: String,
    val displayName: String,
    val isSystemApp: Boolean,
    val isSharedUid: Boolean,
    val sharedPackages: List<String>
)

interface InstalledAppsProvider {
    fun getAllAppsByUid(): Map<Int, DiscoveredUidApp>
    fun resolveUid(uid: Int): DiscoveredUidApp
}

@Singleton
class AndroidInstalledAppsProvider @Inject constructor(
    @ApplicationContext private val context: Context
) : InstalledAppsProvider {

    private val pm: PackageManager = context.packageManager

    override fun getAllAppsByUid(): Map<Int, DiscoveredUidApp> {
        val apps = try {
            pm.getInstalledApplications(PackageManager.GET_META_DATA)
        } catch (_: Exception) {
            emptyList()
        }

        val grouped = apps.groupBy { it.uid }
        val result = LinkedHashMap<Int, DiscoveredUidApp>(grouped.size + 4)

        for ((uid, group) in grouped) {
            result[uid] = buildUidDescriptor(uid, group)
        }

        // Ensure special Android NetworkStats UIDs always have deterministic labels.
        result.putIfAbsent(Process.SYSTEM_UID, specialUid(Process.SYSTEM_UID))
        result.putIfAbsent(NetworkStats.Bucket.UID_REMOVED, specialUid(NetworkStats.Bucket.UID_REMOVED))
        result.putIfAbsent(NetworkStats.Bucket.UID_TETHERING, specialUid(NetworkStats.Bucket.UID_TETHERING))
        result.putIfAbsent(0, specialUid(0))

        return result
    }

    override fun resolveUid(uid: Int): DiscoveredUidApp {
        if (uid == NetworkStats.Bucket.UID_REMOVED ||
            uid == NetworkStats.Bucket.UID_TETHERING ||
            uid == Process.SYSTEM_UID ||
            uid == 0
        ) {
            return specialUid(uid)
        }

        val packages = try {
            pm.getPackagesForUid(uid)?.toList().orEmpty()
        } catch (_: Exception) {
            emptyList()
        }

        if (packages.isEmpty()) {
            val uidName = try {
                pm.getNameForUid(uid)
            } catch (_: Exception) {
                null
            }
            return DiscoveredUidApp(
                uid = uid,
                primaryPackageName = uidName ?: "uid:$uid",
                displayName = uidName ?: "System / Unmapped UID ($uid)",
                isSystemApp = true,
                isSharedUid = false,
                sharedPackages = emptyList()
            )
        }

        val appInfos = packages.mapNotNull { pkg ->
            try {
                pm.getApplicationInfo(pkg, 0)
            } catch (_: Exception) {
                null
            }
        }
        return if (appInfos.isNotEmpty()) {
            buildUidDescriptor(uid, appInfos)
        } else {
            DiscoveredUidApp(
                uid = uid,
                primaryPackageName = packages.first(),
                displayName = packages.first(),
                isSystemApp = false,
                isSharedUid = packages.size > 1,
                sharedPackages = packages
            )
        }
    }

    private fun buildUidDescriptor(uid: Int, appInfos: List<ApplicationInfo>): DiscoveredUidApp {
        val sorted = appInfos.sortedBy { it.packageName }
        val nonSystem = sorted.firstOrNull { (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 } ?: sorted.first()
        val label = try {
            pm.getApplicationLabel(nonSystem).toString().ifBlank { nonSystem.packageName }
        } catch (_: Exception) {
            nonSystem.packageName
        }
        val pkgNames = sorted.map { it.packageName }
        val isShared = pkgNames.size > 1
        val display = if (isShared) "$label (+${pkgNames.size - 1} shared)" else label
        val allSystem = sorted.all { (it.flags and ApplicationInfo.FLAG_SYSTEM) != 0 }
        return DiscoveredUidApp(
            uid = uid,
            primaryPackageName = nonSystem.packageName,
            displayName = display,
            isSystemApp = allSystem,
            isSharedUid = isShared,
            sharedPackages = pkgNames
        )
    }

    private fun specialUid(uid: Int): DiscoveredUidApp = when (uid) {
        NetworkStats.Bucket.UID_REMOVED -> DiscoveredUidApp(
            uid = uid,
            primaryPackageName = "android.uid.removed",
            displayName = "Uninstalled Apps",
            isSystemApp = true,
            isSharedUid = false,
            sharedPackages = emptyList()
        )
        NetworkStats.Bucket.UID_TETHERING -> DiscoveredUidApp(
            uid = uid,
            primaryPackageName = "android.uid.tethering",
            displayName = "Hotspot & Tethering",
            isSystemApp = true,
            isSharedUid = false,
            sharedPackages = emptyList()
        )
        Process.SYSTEM_UID -> DiscoveredUidApp(
            uid = uid,
            primaryPackageName = "android.uid.system",
            displayName = "Android OS & System",
            isSystemApp = true,
            isSharedUid = true,
            sharedPackages = listOf("android")
        )
        0 -> DiscoveredUidApp(
            uid = uid,
            primaryPackageName = "android.uid.root",
            displayName = "Kernel & Root",
            isSystemApp = true,
            isSharedUid = false,
            sharedPackages = emptyList()
        )
        else -> DiscoveredUidApp(
            uid = uid,
            primaryPackageName = "uid:$uid",
            displayName = "System UID $uid",
            isSystemApp = true,
            isSharedUid = false,
            sharedPackages = emptyList()
        )
    }
}
