package com.netscope.watcher.ui.adaptive

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration

/**
 * True on Android TV / Google TV devices (including emulators), so the shell
 * can enable D-pad focus handling and extra edge-of-screen safe padding.
 */
fun Context.isTelevisionDevice(): Boolean {
    val pm = packageManager
    val tvFeature = runCatching {
        pm.hasSystemFeature(PackageManager.FEATURE_TELEVISION) ||
            pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK) ||
            pm.hasSystemFeature("android.software.leanback_only")
    }.getOrDefault(false)
    if (tvFeature) return true
    val uiModeManager = getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        ?: return false
    return uiModeManager.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
}
