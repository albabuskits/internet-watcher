package com.netscope.watcher.domain.model

/** Latest release published by the build pipeline, ready to offer as an update. */
data class UpdateInfo(
    val versionName: String,
    val downloadUrl: String,
    val releaseUrl: String,
    val notes: String,
    val apkSizeBytes: Long? = null
)

/** A previously downloaded update APK kept in app-private storage for later installation. */
data class SavedUpdateApk(
    val versionName: String,
    val file: java.io.File,
    val sizeBytes: Long
)

/** Live download progress for the in-app update dialog. */
data class DownloadProgress(
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = -1L,
    val bytesPerSecond: Long = 0L,
    val etaMillis: Long? = null
) {
    val fraction: Float?
        get() = if (totalBytes > 0L) (downloadedBytes.toDouble() / totalBytes.toDouble()).toFloat().coerceIn(0f, 1f) else null

    val percent: Int?
        get() = fraction?.let { (it * 100f).toInt().coerceIn(0, 100) }
}
