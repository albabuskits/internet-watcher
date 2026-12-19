package com.netscope.watcher.worker

import com.netscope.watcher.BuildConfig
import com.netscope.watcher.domain.model.UpdateInfo
import com.netscope.watcher.domain.repository.PreferencesRepository
import com.netscope.watcher.domain.repository.UpdateRepository
import com.netscope.watcher.domain.util.VersionComparator
import com.netscope.watcher.notification.NetScopeNotificationManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Shared update checker used by [MainViewModel], [NetworkMonitorService], and
 * [AccountingSyncWorker].
 *
 * Only persists [PreferencesRepository.setLastNotifiedUpdateVersion] when the
 * update notification was actually posted, so revoked/deferred notification
 * permissions never permanently silence an available update.
 */
@Singleton
class AppUpdateChecker @Inject constructor(
    private val updateRepository: UpdateRepository,
    private val preferencesRepository: PreferencesRepository,
    private val notificationManager: NetScopeNotificationManager
) {
    private val checkMutex = Mutex()

    data class UpdateCheckResult(
        val updateInfo: UpdateInfo?,
        val notificationPosted: Boolean,
        val notificationsBlocked: Boolean
    )

    suspend fun checkForUpdate(
        force: Boolean = false,
        repostIfNotActive: Boolean = false,
        nowMillis: Long = System.currentTimeMillis(),
        installedVersion: String = BuildConfig.VERSION_NAME.substringBefore("-debug")
    ): UpdateCheckResult? = checkMutex.withLock {
        if (!force) {
            val lastCheck = runCatching { preferencesRepository.lastUpdateCheckMillis.first() }
                .getOrDefault(0L)
            if (lastCheck > 0L && nowMillis - lastCheck < UPDATE_CHECK_INTERVAL_MS) {
                return@withLock null
            }
        }

        val latest = try {
            updateRepository.fetchLatestRelease()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        } ?: return@withLock null

        runCatching { preferencesRepository.setLastUpdateCheckMillis(nowMillis) }

        if (!VersionComparator.isNewer(latest.versionName, installedVersion)) {
            return@withLock UpdateCheckResult(
                updateInfo = null,
                notificationPosted = false,
                notificationsBlocked = false
            )
        }

        val lastNotified = runCatching { preferencesRepository.lastNotifiedUpdateVersion.first() }
            .getOrNull()
        val isActive = notificationManager.isUpdateNotificationActive()
        val shouldNotify = (lastNotified != latest.versionName) || (repostIfNotActive && !isActive)

        var posted = false
        var blocked = false
        if (shouldNotify) {
            if (!notificationManager.canPostUpdateNotification()) {
                blocked = true
            } else {
                posted = notificationManager.notifyUpdateAvailable(
                    versionName = latest.versionName,
                    apkSizeBytes = latest.apkSizeBytes,
                    notes = latest.notes
                )
                if (posted) {
                    runCatching { preferencesRepository.setLastNotifiedUpdateVersion(latest.versionName) }
                }
            }
        }

        UpdateCheckResult(
            updateInfo = latest,
            notificationPosted = posted,
            notificationsBlocked = blocked
        )
    }

    companion object {
        const val UPDATE_CHECK_INTERVAL_MS = 30 * 60 * 1000L
    }
}
