package com.netscope.watcher.domain.repository

import com.netscope.watcher.domain.model.DownloadProgress
import com.netscope.watcher.domain.model.UpdateInfo
import java.io.File

/**
 * Checks the public release feed produced by the build pipeline and downloads
 * the signed release APK for the in-app update prompt.
 */
interface UpdateRepository {

    /** Latest published release, or null when offline / nothing published yet. */
    suspend fun fetchLatestRelease(): UpdateInfo?

    /** Downloads [info] into the app cache, reporting [onProgress], and returns the ready-to-install APK. */
    suspend fun downloadApk(
        info: UpdateInfo,
        onProgress: (DownloadProgress) -> Unit = {}
    ): File
}
