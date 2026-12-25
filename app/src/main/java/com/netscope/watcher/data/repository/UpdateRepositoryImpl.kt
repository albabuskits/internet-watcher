package com.netscope.watcher.data.repository

import android.content.Context
import com.netscope.watcher.BuildConfig
import com.netscope.watcher.domain.model.DownloadProgress
import com.netscope.watcher.domain.model.SavedUpdateApk
import com.netscope.watcher.domain.model.UpdateInfo
import com.netscope.watcher.domain.repository.UpdateRepository
import com.netscope.watcher.domain.util.DownloadProgressTracker
import com.netscope.watcher.domain.util.VersionComparator
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Talks to the public GitHub Releases feed that `.github/workflows/android-build.yml`
 * populates after every `main` build. Unauthenticated reads are fine for a public
 * repository and avoid shipping any token in the APK.
 */
@Singleton
class UpdateRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context
) : UpdateRepository {

    private val json = Json { ignoreUnknownKeys = true }
    private val latestReleaseUrl =
        "https://api.github.com/repos/albabuskits/internet-watcher/releases/latest"

    override suspend fun fetchLatestRelease(): UpdateInfo? = withContext(Dispatchers.IO) {
        val response = runCatching { readText(latestReleaseUrl) }.getOrNull() ?: return@withContext null
        val release = runCatching {
            json.decodeFromString<GitHubReleaseDto>(response)
        }.getOrNull() ?: return@withContext null

        if (release.draft || release.prerelease) return@withContext null

        val apkAsset = release.assets.firstOrNull {
            it.name.orEmpty().endsWith(".apk", ignoreCase = true) &&
                !it.downloadUrl.isNullOrBlank()
        } ?: return@withContext null
        val version = release.tagName.orEmpty().removePrefix("v")
            .ifBlank { release.name.orEmpty() }
            .trim()
        if (version.isBlank()) return@withContext null

        UpdateInfo(
            versionName = version,
            downloadUrl = apkAsset.downloadUrl.orEmpty(),
            releaseUrl = release.htmlUrl.orEmpty(),
            notes = release.body.orEmpty().trim(),
            apkSizeBytes = apkAsset.size?.takeIf { it > 0L }
        )
    }

    override suspend fun downloadApk(
        info: UpdateInfo,
        onProgress: (DownloadProgress) -> Unit
    ): File = withContext(Dispatchers.IO) {
        val dir = updatesDir().apply { mkdirs() }
        val target = apkFile(dir, info.versionName)
        val expectedSize = info.apkSizeBytes?.takeIf { it > 0L }

        if (isValidApk(target, expectedSize)) {
            onProgress(DownloadProgress(target.length(), target.length(), 0L, 0L))
            return@withContext target
        }
        target.delete()

        if (info.downloadUrl.isBlank()) throw IOException("Release has no APK asset")

        val temp = File(dir, "${target.name}.part")
        temp.delete()
        val connection = (URL(info.downloadUrl).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 15_000
            readTimeout = 60_000
            setRequestProperty("User-Agent", "NetScope/${BuildConfig.VERSION_NAME}")
            setRequestProperty("Accept", "application/octet-stream")
        }
        try {
            if (connection.responseCode !in 200..299) {
                throw IOException("Download failed (HTTP ${connection.responseCode})")
            }
            val totalBytes = connection.contentLengthLong.takeIf { it > 0L }
                ?: expectedSize
                ?: -1L
            val tracker = DownloadProgressTracker()
            onProgress(tracker.record(0L, totalBytes))

            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            var downloaded = 0L
            var lastEmitMillis = 0L

            connection.inputStream.use { input ->
                temp.outputStream().use { output ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        val now = System.currentTimeMillis()
                        if (now - lastEmitMillis >= PROGRESS_EMIT_INTERVAL_MS) {
                            lastEmitMillis = now
                            onProgress(tracker.record(downloaded, totalBytes, now))
                        }
                    }
                }
            }
            onProgress(tracker.record(downloaded, if (totalBytes > 0L) totalBytes else downloaded))

            if (!isValidApk(temp, expectedSize)) {
                temp.delete()
                throw IOException("Downloaded file is not a valid APK")
            }
            if (!temp.renameTo(target)) {
                temp.delete()
                throw IOException("Unable to save downloaded APK")
            }
        } catch (e: Throwable) {
            temp.delete()
            throw e
        } finally {
            connection.disconnect()
        }

        // Keep only the latest downloaded update to avoid accumulating old APKs.
        dir.listFiles()?.forEach { file ->
            if (file.name != target.name && (file.name.endsWith(".apk") || file.name.endsWith(".part"))) {
                file.delete()
            }
        }
        target
    }

    override suspend fun findDownloadedApk(versionName: String, expectedSizeBytes: Long?): File? =
        withContext(Dispatchers.IO) {
            val file = apkFile(updatesDir(), versionName)
            if (isValidApk(file, expectedSizeBytes?.takeIf { it > 0L })) {
                file
            } else {
                if (file.exists()) file.delete()
                null
            }
        }

    override suspend fun findLatestDownloadedApk(): SavedUpdateApk? = withContext(Dispatchers.IO) {
        val dir = updatesDir()
        val candidates = dir.listFiles().orEmpty()
            .filter { it.isFile && it.name.startsWith(APK_PREFIX) && it.name.endsWith(".apk") }
            .filter { isValidApk(it) }
            .mapNotNull { file ->
                val version = file.name.removePrefix(APK_PREFIX).removeSuffix(".apk")
                    .takeIf { it.isNotBlank() } ?: return@mapNotNull null
                SavedUpdateApk(versionName = version, file = file, sizeBytes = file.length())
            }
        candidates.maxWithOrNull(Comparator { a, b -> VersionComparator.compare(a.versionName, b.versionName) })
    }

    private fun updatesDir(): File = File(context.filesDir, "updates")

    private fun apkFile(dir: File, versionName: String): File {
        val safeVersion = versionName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return File(dir, "$APK_PREFIX$safeVersion.apk")
    }

    private fun isValidApk(file: File, expectedSizeBytes: Long? = null): Boolean {
        if (!file.isFile) return false
        if (file.length() < MIN_APK_BYTES) return false
        if (expectedSizeBytes != null && expectedSizeBytes > 0L && file.length() != expectedSizeBytes) return false
        return file.hasZipHeader()
    }

    private fun readText(url: String): String {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 10_000
            readTimeout = 10_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "NetScope/${BuildConfig.VERSION_NAME}")
        }
        try {
            if (connection.responseCode != 200) {
                throw IOException("HTTP ${connection.responseCode}")
            }
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private fun File.hasZipHeader(): Boolean {
        if (length() < 2L) return false
        return runCatching {
            inputStream().use { stream ->
                stream.read() == 0x50 && stream.read() == 0x4B // "PK"
            }
        }.getOrDefault(false)
    }

    @Serializable
    private data class GitHubReleaseDto(
        @SerialName("tag_name") val tagName: String? = null,
        val name: String? = null,
        // Optional fields can be explicitly null in the GitHub payload, so they
        // must be nullable rather than merely defaulted.
        val body: String? = null,
        @SerialName("html_url") val htmlUrl: String? = null,
        val draft: Boolean = false,
        val prerelease: Boolean = false,
        val assets: List<GitHubAssetDto> = emptyList()
    )

    @Serializable
    private data class GitHubAssetDto(
        val name: String? = null,
        val size: Long? = null,
        @SerialName("browser_download_url") val downloadUrl: String? = null
    )

    private companion object {
        const val APK_PREFIX = "NetScope-"
        const val MIN_APK_BYTES = 100_000L
        const val PROGRESS_EMIT_INTERVAL_MS = 150L
    }
}
