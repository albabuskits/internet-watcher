package com.netscope.watcher.domain.repository

import com.netscope.watcher.domain.model.DownloadProgress
import com.netscope.watcher.domain.model.SavedUpdateApk
import com.netscope.watcher.domain.model.UpdateInfo
import java.io.File

/**
 * Checks the public release feed produced by the build pipeline and downloads
 * the signed release APK for the in-app update prompt.
 */
interface UpdateRepository {

    /** Latest published release, or null when offline / nothing published yet. */
    suspend fun fetchLatestRelease(): UpdateInfo?

    /**
     * Downloads [info] into persistent app-private storage, reporting [onProgress],
     * and returns the ready-to-install APK. If a valid APK for the same version was
     * already downloaded it is reused instead of downloading again.
     */
    suspend fun downloadApk(
        info: UpdateInfo,
        onProgress: (DownloadProgress) -> Unit = {}
    ): File

    /** Returns a valid previously downloaded APK for [versionName], if one is saved. */
    suspend fun findDownloadedApk(versionName: String, expectedSizeBytes: Long? = null): File?

    /** Returns the highest-versioned valid saved update APK in app storage, if any. */
    suspend fun findLatestDownloadedApk(): SavedUpdateApk?
}
