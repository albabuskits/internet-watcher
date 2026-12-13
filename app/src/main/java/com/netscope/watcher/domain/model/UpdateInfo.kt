package com.netscope.watcher.domain.model

/** Latest release published by the build pipeline, ready to offer as an update. */
data class UpdateInfo(
    val versionName: String,
    val downloadUrl: String,
    val releaseUrl: String,
    val notes: String
)
