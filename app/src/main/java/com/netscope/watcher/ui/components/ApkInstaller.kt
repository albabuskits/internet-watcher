package com.netscope.watcher.ui.components

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File

/** True when Android will let this app hand an APK to the package installer. */
fun canInstallPackages(context: Context): Boolean =
    context.packageManager.canRequestPackageInstalls()

/** Opens the per-app "Install unknown apps" screen (Android 8+). */
fun openInstallPermissionSettings(context: Context) {
    val intent = Intent(
        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
        Uri.parse("package:${context.packageName}")
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}

/**
 * Launches the system package installer for a downloaded APK. Returns false when
 * the install permission is missing or no installer activity is available.
 */
fun launchApkInstaller(context: Context, apk: File): Boolean {
    if (!canInstallPackages(context)) {
        openInstallPermissionSettings(context)
        return false
    }
    return try {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apk
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: IllegalArgumentException) {
        false
    }
}
