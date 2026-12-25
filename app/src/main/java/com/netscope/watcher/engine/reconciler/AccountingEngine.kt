package com.netscope.watcher.engine.reconciler

import com.netscope.watcher.data.db.NetScopeDatabase
import com.netscope.watcher.data.db.withSafeTransaction
import com.netscope.watcher.data.db.entity.AccountingStateEntity
import com.netscope.watcher.data.db.entity.AppEntity
import com.netscope.watcher.data.db.entity.DataLimitEntity
import com.netscope.watcher.data.db.entity.DiagnosticEventEntity
import com.netscope.watcher.data.db.entity.NetworkEntity
import com.netscope.watcher.data.db.entity.NetworkSessionEntity
import com.netscope.watcher.data.db.entity.TrafficSnapshotEntity
import com.netscope.watcher.data.db.entity.UsageAggregateEntity
import com.netscope.watcher.domain.model.ActiveNetworkDescriptor
import com.netscope.watcher.domain.model.ConfidenceLevel
import com.netscope.watcher.domain.model.MeasurementQuality
import com.netscope.watcher.domain.model.NetworkType
import com.netscope.watcher.domain.model.TrafficSource
import com.netscope.watcher.domain.util.NetworkIdentityHasher
import com.netscope.watcher.engine.collector.ActiveNetworkProbe
import com.netscope.watcher.engine.collector.InstalledAppsProvider
import com.netscope.watcher.engine.collector.SystemStatsCollector
import com.netscope.watcher.engine.collector.TransportKind
import com.netscope.watcher.engine.collector.UidTrafficCounter
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

interface AlertNotifier {
    fun notifyDataLimit(
        limitId: Long,
        targetLabel: String,
        alertLevel: String,
        usedBytes: Long,
        limitBytes: Long
    )
}

interface SystemClockSource {
    fun currentTimeMillis(): Long
    fun elapsedRealtimeMillis(): Long
    fun zoneId(): ZoneId
}

@Singleton
class AndroidSystemClockSource @Inject constructor() : SystemClockSource {
    override fun currentTimeMillis(): Long = System.currentTimeMillis()
    override fun elapsedRealtimeMillis(): Long = android.os.SystemClock.elapsedRealtime()
    override fun zoneId(): ZoneId = ZoneId.systemDefault()
}

/**
 * Core Per-SSID Network Accounting Engine.
 * Strictly decoupled from UI. Coordinates NetworkCallback session boundaries,
 * NetworkStatsManager cumulative differential snapshots, anchor rollovers, reboot/gap
 * reconciliation, counter-reset protection, and atomic Room persistence.
 */
@Singleton
class AccountingEngine @Inject constructor(
    private val database: NetScopeDatabase,
    private val statsCollector: SystemStatsCollector,
    private val networkProbe: ActiveNetworkProbe,
    private val appsProvider: InstalledAppsProvider,
    private val clock: SystemClockSource,
    private val alertNotifier: AlertNotifier
) {
    private val mutex = Mutex()
    private val networkDao = database.networkDao()
    private val appDao = database.appDao()
    private val trafficDao = database.trafficDao()
    private val dataLimitDao = database.dataLimitDao()
    private val stateDao = database.accountingStateDao()

    private val json = Json { ignoreUnknownKeys = true }

    companion object {
        private const val KEY_SEEDED = "meta:seeded"
        private const val KEY_ANCHOR_MILLIS = "meta:anchorMillis"
        private const val KEY_LAST_POLL_MILLIS = "meta:lastPollMillis"
        private const val KEY_LAST_ELAPSED_MS = "meta:lastElapsedMs"
        private const val KEY_LAST_BOOT_APPROX_MS = "meta:lastBootApproxMs"
        private const val KEY_ACTIVE_NETWORK_ID = "meta:activeNetworkId"
        private const val KEY_ACTIVE_SESSION_ID = "meta:activeSessionId"
        private const val CURSOR_PREFIX = "cursor:"

        private const val ANCHOR_ROLLOVER_AGE_MS = 48L * 3_600_000L
        private const val UNATTRIBUTED_GAP_THRESHOLD_MS = 25L * 60_000L
    }

    suspend fun syncInstalledApps(nowMillis: Long = clock.currentTimeMillis()) {
        val discovered = appsProvider.getAllAppsByUid()
        if (discovered.isEmpty()) return
        database.withSafeTransaction {
            for ((uid, info) in discovered) {
                val existing = appDao.getByUid(uid)
                val packagesJson = json.encodeToString(info.sharedPackages)
                if (existing == null) {
                    appDao.insertApp(
                        AppEntity(
                            packageName = info.primaryPackageName,
                            applicationName = info.displayName,
                            uid = uid,
                            iconReference = info.primaryPackageName,
                            isSystemApp = info.isSystemApp,
                            isSharedUid = info.isSharedUid,
                            sharedPackagesJson = packagesJson,
                            firstSeen = nowMillis
                        )
                    )
                } else if (
                    existing.applicationName != info.displayName ||
                    existing.packageName != info.primaryPackageName ||
                    existing.isSharedUid != info.isSharedUid ||
                    existing.sharedPackagesJson != packagesJson
                ) {
                    appDao.updateApp(
                        existing.copy(
                            packageName = info.primaryPackageName,
                            applicationName = info.displayName,
                            iconReference = info.primaryPackageName,
                            isSystemApp = info.isSystemApp,
                            isSharedUid = info.isSharedUid,
                            sharedPackagesJson = packagesJson
                        )
                    )
                }
            }
        }
    }

    /**
     * Handles an active network change or disconnection event.
     * Flushes any accrued traffic to the departing session BEFORE opening a new session for the arriving network.
     */
    suspend fun onNetworkChanged(descriptor: ActiveNetworkDescriptor?) = mutex.withLock {
        val now = clock.currentTimeMillis()
        val elapsed = clock.elapsedRealtimeMillis()

        // Step 1: Ensure initial baseline exists before attributing any deltas.
        val seeded = ensureSeededLocked(now, elapsed)
        if (!seeded) return@withLock

        val openSession = networkDao.getLatestOpenSession()
        val currentOpenNetwork = openSession?.let { networkDao.getById(it.networkId) }

        // If same network identity is still active, simply refresh lastSeen and return.
        if (descriptor != null && currentOpenNetwork != null &&
            currentOpenNetwork.stableIdentity == descriptor.stableIdentity
        ) {
            networkDao.touchLastSeen(currentOpenNetwork.id, now)
            return@withLock
        }

        // Step 2: Reconcile departing session traffic BEFORE switching session pointer.
        if (openSession != null && currentOpenNetwork != null) {
            val transportToFlush = when (currentOpenNetwork.networkType) {
                NetworkType.WIFI.name -> TransportKind.WIFI
                NetworkType.MOBILE.name -> TransportKind.MOBILE
                else -> null
            }
            if (transportToFlush != null) {
                attributeTransportLocked(
                    transportKind = transportToFlush,
                    targetNetworkId = currentOpenNetwork.id,
                    targetSessionId = openSession.id,
                    confidence = ConfidenceLevel.BOUNDARY_DELAYED,
                    source = TrafficSource.NETWORK_STATS_MANAGER,
                    now = now
                )
            }
            val otherTransport = when (transportToFlush) {
                TransportKind.WIFI -> TransportKind.MOBILE
                TransportKind.MOBILE -> TransportKind.WIFI
                null -> null
            }
            if (otherTransport != null) {
                advanceBaselinesSilentlyLocked(otherTransport, now)
            }
            networkDao.closeSession(openSession.id, now)
            recordDiagnostic(
                now,
                "SESSION_END",
                "Closed session #${openSession.id} for ${currentOpenNetwork.networkName}",
                currentOpenNetwork.id
            )
        } else {
            // Transitioning from offline (no open session): silently absorb any counter drift that occurred
            // while Wi-Fi and Mobile Data were off so it is never dumped onto the newly connected network.
            advanceBaselinesSilentlyLocked(TransportKind.WIFI, now)
            advanceBaselinesSilentlyLocked(TransportKind.MOBILE, now)
        }

        // Step 3: Open session for the new active network (if connected).
        if (descriptor != null) {
            val networkEntity = resolveOrInsertNetworkLocked(descriptor, now)
            val newSessionId = networkDao.insertSession(
                NetworkSessionEntity(
                    networkId = networkEntity.id,
                    startTime = now,
                    endTime = null,
                    connectionType = descriptor.networkType.name,
                    measurementQuality = descriptor.measurementQuality.name
                )
            )
            saveMetaState(KEY_ACTIVE_NETWORK_ID, networkEntity.id, descriptor.stableIdentity, now)
            saveMetaState(KEY_ACTIVE_SESSION_ID, newSessionId, null, now)
            recordDiagnostic(
                now,
                "NETWORK_SWITCH",
                "Started session #$newSessionId on ${networkEntity.networkName} (${descriptor.measurementQuality.name})",
                networkEntity.id
            )
        } else {
            saveMetaState(KEY_ACTIVE_NETWORK_ID, -1L, null, now)
            saveMetaState(KEY_ACTIVE_SESSION_ID, -1L, null, now)
            recordDiagnostic(now, "DISCONNECTED", "Device disconnected from active internet network", null)
        }

        updateClockBookmarks(now, elapsed)
    }

    /**
     * Periodic / on-demand reconciliation poll.
     * Safe to invoke concurrently from Foreground Service, WorkManager, or UI refresh; mutex guarantees
     * duplicate-free snapshot persistence.
     */
    suspend fun pollNow() = mutex.withLock {
        val now = clock.currentTimeMillis()
        val elapsed = clock.elapsedRealtimeMillis()

        if (!statsCollector.hasUsageStatsPermission()) {
            return@withLock
        }

        val seeded = ensureSeededLocked(now, elapsed)
        if (!seeded) return@withLock

        val currentDescriptor = networkProbe.refreshNow()
        val lastPollMs = stateDao.getState(KEY_LAST_POLL_MILLIS)?.longValue
        val lastElapsedMs = stateDao.getState(KEY_LAST_ELAPSED_MS)?.longValue
        val lastBootApproxMs = stateDao.getState(KEY_LAST_BOOT_APPROX_MS)?.longValue

        val rebooted = TrafficDeltaCalculator.detectReboot(
            previousElapsedRealtimeMs = lastElapsedMs,
            previousBootTimestampApproxMs = lastBootApproxMs,
            currentElapsedRealtimeMs = elapsed,
            currentWallTimeMs = now
        )
        val longGap = lastPollMs != null && (now - lastPollMs) > UNATTRIBUTED_GAP_THRESHOLD_MS

        var openSession = networkDao.getLatestOpenSession()
        var openNetwork = openSession?.let { networkDao.getById(it.networkId) }

        if (rebooted) {
            recordDiagnostic(now, "REBOOT_DETECTED", "Device reboot detected; isolating pre-boot/gap traffic", openNetwork?.id, "WARN")
            if (openSession != null) {
                networkDao.closeSession(openSession.id, lastPollMs ?: now)
                openSession = null
                openNetwork = null
            }
        }

        // Check if anchor needs daily rollover (when older than 48h).
        val anchorMillis = stateDao.getState(KEY_ANCHOR_MILLIS)?.longValue ?: defaultAnchorMillis(now)
        val needsRollover = (now - anchorMillis) > ANCHOR_ROLLOVER_AGE_MS

        val isOfflineNow = !rebooted && !longGap && currentDescriptor == null && openSession == null
        if (isOfflineNow) {
            // Both Wi-Fi and Mobile Data are off: never record new traffic or create Unattributed Gap totals.
            // Silently keep baselines synced so delayed/control-plane drift does not spike when reconnecting.
            advanceBaselinesSilentlyLocked(TransportKind.WIFI, now)
            advanceBaselinesSilentlyLocked(TransportKind.MOBILE, now)
        } else {
            val activeTransport = when {
                rebooted || longGap -> null // Attribute both transports safely during gap/reboot reconciliation
                currentDescriptor?.networkType == NetworkType.WIFI -> TransportKind.WIFI
                currentDescriptor?.networkType == NetworkType.MOBILE -> TransportKind.MOBILE
                openNetwork?.networkType == NetworkType.WIFI.name -> TransportKind.WIFI
                openNetwork?.networkType == NetworkType.MOBILE.name -> TransportKind.MOBILE
                else -> null
            }

            if (activeTransport == null || activeTransport == TransportKind.WIFI) {
                val wifiTarget = resolveAttributionTargetLocked(
                    transportKind = TransportKind.WIFI,
                    currentDescriptor = currentDescriptor,
                    openSession = openSession,
                    openNetwork = openNetwork,
                    rebooted = rebooted,
                    longGap = longGap,
                    now = now
                )
                attributeTransportLocked(
                    transportKind = TransportKind.WIFI,
                    targetNetworkId = wifiTarget.networkId,
                    targetSessionId = wifiTarget.sessionId,
                    confidence = wifiTarget.confidence,
                    source = wifiTarget.source,
                    now = now
                )
            } else {
                advanceBaselinesSilentlyLocked(TransportKind.WIFI, now)
            }

            if (activeTransport == null || activeTransport == TransportKind.MOBILE) {
                val mobileTarget = resolveAttributionTargetLocked(
                    transportKind = TransportKind.MOBILE,
                    currentDescriptor = currentDescriptor,
                    openSession = openSession,
                    openNetwork = openNetwork,
                    rebooted = rebooted,
                    longGap = longGap,
                    now = now
                )
                attributeTransportLocked(
                    transportKind = TransportKind.MOBILE,
                    targetNetworkId = mobileTarget.networkId,
                    targetSessionId = mobileTarget.sessionId,
                    confidence = mobileTarget.confidence,
                    source = mobileTarget.source,
                    now = now
                )
            } else {
                advanceBaselinesSilentlyLocked(TransportKind.MOBILE, now)
            }
        }

        // Ensure an open session exists for the currently connected network after gap/reboot reconciliation.
        if (currentDescriptor != null && (openNetwork == null || openNetwork.stableIdentity != currentDescriptor.stableIdentity)) {
            if (openSession != null) {
                networkDao.closeSession(openSession.id, now)
            }
            val resolved = resolveOrInsertNetworkLocked(currentDescriptor, now)
            val newSessionId = networkDao.insertSession(
                NetworkSessionEntity(
                    networkId = resolved.id,
                    startTime = now,
                    endTime = null,
                    connectionType = currentDescriptor.networkType.name,
                    measurementQuality = currentDescriptor.measurementQuality.name
                )
            )
            saveMetaState(KEY_ACTIVE_NETWORK_ID, resolved.id, currentDescriptor.stableIdentity, now)
            saveMetaState(KEY_ACTIVE_SESSION_ID, newSessionId, null, now)
        } else if (currentDescriptor != null && openNetwork != null) {
            networkDao.touchLastSeen(openNetwork.id, now)
        }

        if (needsRollover) {
            performAnchorRolloverLocked(now)
        }

        updateClockBookmarks(now, elapsed)
        evaluateLimitsLocked(now)
    }

    private data class AttributionTarget(
        val networkId: Long,
        val sessionId: Long?,
        val confidence: ConfidenceLevel,
        val source: TrafficSource
    )

    private suspend fun resolveAttributionTargetLocked(
        transportKind: TransportKind,
        currentDescriptor: ActiveNetworkDescriptor?,
        openSession: NetworkSessionEntity?,
        openNetwork: NetworkEntity?,
        rebooted: Boolean,
        longGap: Boolean,
        now: Long
    ): AttributionTarget {
        val expectedTypeName = if (transportKind == TransportKind.WIFI) NetworkType.WIFI.name else NetworkType.MOBILE.name

        // Case 1: Continuous active session matching this transport type (no reboot, no long unmonitored gap).
        if (!rebooted && !longGap && openSession != null && openNetwork != null && openNetwork.networkType == expectedTypeName) {
            return AttributionTarget(
                networkId = openNetwork.id,
                sessionId = openSession.id,
                confidence = if (openNetwork.isUnattributedBucket) ConfidenceLevel.ESTIMATED_AGGREGATE else ConfidenceLevel.EXACT_SESSION,
                source = TrafficSource.NETWORK_STATS_MANAGER
            )
        }

        // Case 2: Current descriptor matches this transport & matches open session across a brief gap or ongoing connection.
        if (!rebooted && currentDescriptor != null &&
            ((transportKind == TransportKind.WIFI && currentDescriptor.networkType == NetworkType.WIFI) ||
                (transportKind == TransportKind.MOBILE && currentDescriptor.networkType == NetworkType.MOBILE))
        ) {
            val resolved = resolveOrInsertNetworkLocked(currentDescriptor, now)
            val sameAsOpen = openNetwork?.id == resolved.id
            if (!longGap || sameAsOpen) {
                return AttributionTarget(
                    networkId = resolved.id,
                    sessionId = if (sameAsOpen) openSession?.id else null,
                    confidence = if (longGap) ConfidenceLevel.RECONCILED_GAP else currentDescriptor.confidenceLevel,
                    source = TrafficSource.NETWORK_STATS_MANAGER
                )
            }
        }

        // Case 3: Traffic occurred during a reboot or unknown offline gap where network identity is uncertain.
        // Never invent an SSID! Isolate cleanly into Unattributed Wi-Fi / Mobile (Offline Gap).
        val gapNetwork = ensureUnattributedGapNetworkLocked(transportKind == TransportKind.WIFI, now)
        return AttributionTarget(
            networkId = gapNetwork.id,
            sessionId = null,
            confidence = ConfidenceLevel.RECONCILED_GAP,
            source = TrafficSource.SYSTEM_GAP_FALLBACK
        )
    }

    private suspend fun ensureSeededLocked(now: Long, elapsed: Long): Boolean {
        val seededState = stateDao.getState(KEY_SEEDED)
        if (seededState?.longValue == 1L) return true
        if (!statsCollector.hasUsageStatsPermission()) return false

        val anchor = defaultAnchorMillis(now)
        val wifiQuery = statsCollector.queryUidSummary(TransportKind.WIFI, anchor, now)
        val mobileQuery = statsCollector.queryUidSummary(TransportKind.MOBILE, anchor, now)
        if (!wifiQuery.permissionGranted && !mobileQuery.permissionGranted) return false

        val wifiDelta = TrafficDeltaCalculator.computeDeltas(
            TransportKind.WIFI, anchor, emptyMap(), wifiQuery.countersByUid, isInitialSeeding = true
        )
        val mobileDelta = TrafficDeltaCalculator.computeDeltas(
            TransportKind.MOBILE, anchor, emptyMap(), mobileQuery.countersByUid, isInitialSeeding = true
        )

        database.withSafeTransaction {
            val states = mutableListOf<AccountingStateEntity>()
            states += AccountingStateEntity(KEY_SEEDED, 1L, null, now)
            states += AccountingStateEntity(KEY_ANCHOR_MILLIS, anchor, null, now)
            states += AccountingStateEntity(KEY_LAST_POLL_MILLIS, now, null, now)
            states += AccountingStateEntity(KEY_LAST_ELAPSED_MS, elapsed, null, now)
            states += AccountingStateEntity(KEY_LAST_BOOT_APPROX_MS, now - elapsed, null, now)
            for ((key, counter) in wifiDelta.updatedBaselines + mobileDelta.updatedBaselines) {
                states += AccountingStateEntity(
                    key = cursorKey(key.transportKind, key.uid),
                    longValue = counter.rxBytes,
                    stringValue = "${counter.anchorMillis}:${counter.txBytes}",
                    updatedAt = now
                )
            }
            stateDao.upsertAll(states)

            val initialNet = networkProbe.refreshNow()
            if (initialNet != null) {
                val netEntity = resolveOrInsertNetworkLocked(initialNet, now)
                val sessionId = networkDao.insertSession(
                    NetworkSessionEntity(
                        networkId = netEntity.id,
                        startTime = now,
                        endTime = null,
                        connectionType = initialNet.networkType.name,
                        measurementQuality = initialNet.measurementQuality.name
                    )
                )
                stateDao.upsert(AccountingStateEntity(KEY_ACTIVE_NETWORK_ID, netEntity.id, initialNet.stableIdentity, now))
                stateDao.upsert(AccountingStateEntity(KEY_ACTIVE_SESSION_ID, sessionId, null, now))
            }

            stateDao.insertDiagnosticEvent(
                DiagnosticEventEntity(
                    timestamp = now,
                    category = "INITIAL_SEEDING",
                    message = "Baseline established (${wifiQuery.countersByUid.size} Wi-Fi UIDs, ${mobileQuery.countersByUid.size} Mobile UIDs). Pre-install traffic excluded from SSID attribution."
                )
            )
        }
        return true
    }

    /**
     * Silently updates persisted baselines for [transportKind] without emitting any traffic
     * snapshots, aggregates, or alerts. Used when a transport (or the entire device) is offline
     * so stray OS/local/control-plane ticks are never counted as data usage.
     */
    private suspend fun advanceBaselinesSilentlyLocked(
        transportKind: TransportKind,
        now: Long
    ) {
        val anchor = stateDao.getState(KEY_ANCHOR_MILLIS)?.longValue ?: defaultAnchorMillis(now)
        val query = statsCollector.queryUidSummary(transportKind, anchor, now)
        if (!query.permissionGranted || query.errorMessage != null) return

        val prevBaselines = loadBaselinesForTransport(transportKind, anchor)
        val deltaResult = TrafficDeltaCalculator.computeDeltas(
            transportKind = transportKind,
            anchorMillis = anchor,
            previousBaselines = prevBaselines,
            currentCounters = query.countersByUid,
            isInitialSeeding = true
        )
        val updatedStates = deltaResult.updatedBaselines.entries.map { (key, counter) ->
            AccountingStateEntity(
                key = cursorKey(key.transportKind, key.uid),
                longValue = counter.rxBytes,
                stringValue = "${counter.anchorMillis}:${counter.txBytes}",
                updatedAt = now
            )
        }
        if (updatedStates.isNotEmpty()) {
            stateDao.upsertAll(updatedStates)
        }
    }

    private suspend fun attributeTransportLocked(
        transportKind: TransportKind,
        targetNetworkId: Long,
        targetSessionId: Long?,
        confidence: ConfidenceLevel,
        source: TrafficSource,
        now: Long
    ) {
        val anchor = stateDao.getState(KEY_ANCHOR_MILLIS)?.longValue ?: defaultAnchorMillis(now)
        val query = statsCollector.queryUidSummary(transportKind, anchor, now)
        if (!query.permissionGranted || query.errorMessage != null) return

        val prevBaselines = loadBaselinesForTransport(transportKind, anchor)
        val deltaResult = TrafficDeltaCalculator.computeDeltas(
            transportKind = transportKind,
            anchorMillis = anchor,
            previousBaselines = prevBaselines,
            currentCounters = query.countersByUid,
            isInitialSeeding = false
        )

        val zone = clock.zoneId()
        val zoned = Instant.ofEpochMilli(now).atZone(zone)
        val epochDay = zoned.toLocalDate().toEpochDay()
        val hourOfDay = zoned.hour

        database.withSafeTransaction {
            val snapshotsToInsert = mutableListOf<TrafficSnapshotEntity>()

            for (uidDelta in deltaResult.deltas) {
                if (uidDelta.totalDelta <= 0L) continue
                val appId = ensureAppIdLocked(uidDelta.uid, now)
                snapshotsToInsert += TrafficSnapshotEntity(
                    appId = appId,
                    networkId = targetNetworkId,
                    sessionId = targetSessionId,
                    timestamp = now,
                    receivedBytes = uidDelta.rxDelta,
                    transmittedBytes = uidDelta.txDelta,
                    source = source.name,
                    confidenceLevel = confidence.name
                )

                val existingAgg = trafficDao.getAggregate(appId, targetNetworkId, epochDay, hourOfDay)
                if (existingAgg == null) {
                    trafficDao.insertAggregate(
                        UsageAggregateEntity(
                            appId = appId,
                            networkId = targetNetworkId,
                            dateEpochDay = epochDay,
                            hourOfDay = hourOfDay,
                            receivedBytes = uidDelta.rxDelta,
                            transmittedBytes = uidDelta.txDelta,
                            totalBytes = uidDelta.totalDelta,
                            lastUpdated = now,
                            confidenceLevel = confidence.name
                        )
                    )
                } else {
                    trafficDao.addToAggregate(
                        id = existingAgg.id,
                        rxDelta = uidDelta.rxDelta,
                        txDelta = uidDelta.txDelta,
                        updatedAt = now,
                        confidenceLevel = confidence.name
                    )
                }
            }

            if (snapshotsToInsert.isNotEmpty()) {
                trafficDao.insertSnapshots(snapshotsToInsert)
                networkDao.touchLastSeen(targetNetworkId, now)
            }

            if (deltaResult.counterResetUids.isNotEmpty()) {
                stateDao.insertDiagnosticEvent(
                    DiagnosticEventEntity(
                        timestamp = now,
                        category = "COUNTER_RESET",
                        message = "Counter reset detected for ${deltaResult.counterResetUids.size} $transportKind UID(s); baseline re-anchored without negative deltas.",
                        networkId = targetNetworkId,
                        severity = "WARN"
                    )
                )
            }

            val updatedStates = deltaResult.updatedBaselines.entries.map { (key, counter) ->
                AccountingStateEntity(
                    key = cursorKey(key.transportKind, key.uid),
                    longValue = counter.rxBytes,
                    stringValue = "${counter.anchorMillis}:${counter.txBytes}",
                    updatedAt = now
                )
            }
            if (updatedStates.isNotEmpty()) {
                stateDao.upsertAll(updatedStates)
            }
        }
    }

    private suspend fun performAnchorRolloverLocked(now: Long) {
        val newAnchor = defaultAnchorMillis(now)
        val wifiSnap = statsCollector.queryUidSummary(TransportKind.WIFI, newAnchor, now)
        val mobileSnap = statsCollector.queryUidSummary(TransportKind.MOBILE, newAnchor, now)

        val states = mutableListOf<AccountingStateEntity>()
        states += AccountingStateEntity(KEY_ANCHOR_MILLIS, newAnchor, null, now)
        for ((uid, counter) in wifiSnap.countersByUid) {
            states += AccountingStateEntity(
                cursorKey(TransportKind.WIFI, uid),
                counter.rxBytes.coerceAtLeast(0L),
                "$newAnchor:${counter.txBytes.coerceAtLeast(0L)}",
                now
            )
        }
        for ((uid, counter) in mobileSnap.countersByUid) {
            states += AccountingStateEntity(
                cursorKey(TransportKind.MOBILE, uid),
                counter.rxBytes.coerceAtLeast(0L),
                "$newAnchor:${counter.txBytes.coerceAtLeast(0L)}",
                now
            )
        }
        database.withSafeTransaction {
            stateDao.deleteStatesByPrefix("${CURSOR_PREFIX}%")
            stateDao.upsertAll(states)
            stateDao.insertDiagnosticEvent(
                DiagnosticEventEntity(
                    timestamp = now,
                    category = "ANCHOR_ROLLOVER",
                    message = "Rolled anchor window cleanly to avoid Android stats history bucket expiration."
                )
            )
        }
    }

    private suspend fun resolveOrInsertNetworkLocked(
        descriptor: ActiveNetworkDescriptor,
        now: Long
    ): NetworkEntity {
        val existing = networkDao.getByStableIdentity(descriptor.stableIdentity)
        if (existing != null) {
            val updated = existing.copy(
                lastSeen = now,
                securityType = descriptor.securityType ?: existing.securityType,
                bssidSuffix = descriptor.bssidMaskedOrHashed ?: existing.bssidSuffix
            )
            networkDao.updateNetwork(updated)
            return updated
        }

        // Disambiguate when two physically distinct routers share the exact same SSID.
        var nameToSave = descriptor.displayName
        val rawSsid = descriptor.rawSsid
        if (descriptor.networkType == NetworkType.WIFI &&
            rawSsid != null &&
            descriptor.bssidMaskedOrHashed != null
        ) {
            val sameSsidCount = networkDao.countOtherNetworksWithSameSsid(rawSsid, descriptor.stableIdentity)
            if (sameSsidCount > 0) {
                nameToSave = "$rawSsid (${descriptor.bssidMaskedOrHashed})"
            }
        }

        val insertedId = networkDao.insertNetwork(
            NetworkEntity(
                networkName = nameToSave,
                rawSsid = descriptor.rawSsid,
                bssidSuffix = descriptor.bssidMaskedOrHashed,
                securityType = descriptor.securityType,
                networkType = descriptor.networkType.name,
                simSlotIndex = descriptor.simSlotIndex,
                subscriptionId = descriptor.subscriptionId,
                stableIdentity = descriptor.stableIdentity,
                isUnattributedBucket = false,
                firstSeen = now,
                lastSeen = now
            )
        )
        return networkDao.getById(insertedId)!!
    }

    private suspend fun ensureUnattributedGapNetworkLocked(isWifi: Boolean, now: Long): NetworkEntity {
        val identity = NetworkIdentityHasher.unattributedGapIdentity(isWifi)
        val existing = networkDao.getByStableIdentity(identity)
        if (existing != null) return existing
        val name = if (isWifi) "Unattributed Wi-Fi (Offline Gap)" else "Unattributed Mobile (Offline Gap)"
        val id = networkDao.insertNetwork(
            NetworkEntity(
                networkName = name,
                rawSsid = null,
                bssidSuffix = null,
                securityType = null,
                networkType = if (isWifi) NetworkType.WIFI.name else NetworkType.MOBILE.name,
                simSlotIndex = null,
                subscriptionId = null,
                stableIdentity = identity,
                isUnattributedBucket = true,
                firstSeen = now,
                lastSeen = now
            )
        )
        return networkDao.getById(id)!!
    }

    private suspend fun ensureAppIdLocked(uid: Int, now: Long): Long {
        val existing = appDao.getByUid(uid)
        if (existing != null) return existing.id
        val info = appsProvider.resolveUid(uid)
        val id = appDao.insertApp(
            AppEntity(
                packageName = info.primaryPackageName,
                applicationName = info.displayName,
                uid = uid,
                iconReference = info.primaryPackageName,
                isSystemApp = info.isSystemApp,
                isSharedUid = info.isSharedUid,
                sharedPackagesJson = json.encodeToString(info.sharedPackages),
                firstSeen = now
            )
        )
        return if (id > 0L) id else appDao.getByUid(uid)!!.id
    }

    private suspend fun evaluateLimitsLocked(now: Long) {
        val enabled = dataLimitDao.getEnabledLimits()
        if (enabled.isEmpty()) return

        val zone = clock.zoneId()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val yearMonthKey = today.year * 100 + today.monthValue
        val monthStart = YearMonth.from(today).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()

        for (limit in enabled) {
            val used = computeUsedBytesForLimit(limit, monthStart, now)
            val pct = if (limit.limitBytes > 0L) ((used * 100L) / limit.limitBytes).toInt() else 0
            val newState = when {
                pct >= 100 -> "EXCEEDED"
                pct >= limit.criticalPercentage -> "CRITICAL"
                pct >= limit.warningPercentage -> "WARNING"
                else -> "NONE"
            }

            val prevRank = alertStateRank(if (limit.lastAlertYearMonth == yearMonthKey) limit.lastAlertState else "NONE")
            val newRank = alertStateRank(newState)
            if (newRank > prevRank) {
                alertNotifier.notifyDataLimit(
                    limitId = limit.id,
                    targetLabel = limit.targetLabel,
                    alertLevel = newState,
                    usedBytes = used,
                    limitBytes = limit.limitBytes
                )
                dataLimitDao.updateLimit(
                    limit.copy(
                        lastAlertState = newState,
                        lastAlertYearMonth = yearMonthKey
                    )
                )
                recordDiagnostic(
                    now,
                    "LIMIT_ALERT",
                    "${limit.targetLabel} reached $newState threshold ($pct%)",
                    limit.networkId,
                    "WARN"
                )
            }
        }
    }

    suspend fun computeUsedBytesForLimit(limit: DataLimitEntity, startMillis: Long, endMillis: Long): Long {
        val networkTypeFilter = when {
            limit.networkId == null && limit.targetLabel.contains("Mobile Data", ignoreCase = true) ->
                NetworkType.MOBILE.name
            else -> ""
        }
        return trafficDao.sumBytesForScope(
            startTime = startMillis,
            endTime = endMillis,
            appId = limit.appId ?: -1L,
            networkId = limit.networkId ?: -1L,
            networkType = networkTypeFilter
        )
    }

    private fun alertStateRank(state: String): Int = when (state) {
        "WARNING" -> 1
        "CRITICAL" -> 2
        "EXCEEDED" -> 3
        else -> 0
    }

    private suspend fun loadBaselinesForTransport(
        transportKind: TransportKind,
        expectedAnchor: Long
    ): Map<TrafficDeltaCalculator.BaselineKey, TrafficDeltaCalculator.BaselineCounter> {
        val prefix = "$CURSOR_PREFIX${transportKind.name}:"
        val rows = stateDao.getStatesByPrefix("$prefix%")
        val result = LinkedHashMap<TrafficDeltaCalculator.BaselineKey, TrafficDeltaCalculator.BaselineCounter>(rows.size)
        for (row in rows) {
            val uid = row.key.removePrefix(prefix).toIntOrNull() ?: continue
            val parts = row.stringValue?.split(":") ?: continue
            if (parts.size != 2) continue
            val anchor = parts[0].toLongOrNull() ?: continue
            val tx = parts[1].toLongOrNull() ?: continue
            if (anchor == expectedAnchor) {
                result[TrafficDeltaCalculator.BaselineKey(transportKind, uid)] =
                    TrafficDeltaCalculator.BaselineCounter(anchor, row.longValue, tx)
            }
        }
        return result
    }

    private suspend fun updateClockBookmarks(now: Long, elapsed: Long) {
        stateDao.upsertAll(
            listOf(
                AccountingStateEntity(KEY_LAST_POLL_MILLIS, now, null, now),
                AccountingStateEntity(KEY_LAST_ELAPSED_MS, elapsed, null, now),
                AccountingStateEntity(KEY_LAST_BOOT_APPROX_MS, now - elapsed, null, now)
            )
        )
    }

    private suspend fun saveMetaState(key: String, longVal: Long, strVal: String?, now: Long) {
        stateDao.upsert(AccountingStateEntity(key, longVal, strVal, now))
    }

    private suspend fun recordDiagnostic(
        now: Long,
        category: String,
        message: String,
        networkId: Long?,
        severity: String = "INFO"
    ) {
        stateDao.insertDiagnosticEvent(
            DiagnosticEventEntity(
                timestamp = now,
                category = category,
                message = message,
                networkId = networkId,
                severity = severity
            )
        )
        stateDao.trimOldDiagnostics()
    }

    private fun cursorKey(transportKind: TransportKind, uid: Int): String =
        "$CURSOR_PREFIX${transportKind.name}:$uid"

    private fun defaultAnchorMillis(nowMillis: Long): Long {
        val zone = clock.zoneId()
        return Instant.ofEpochMilli(nowMillis)
            .atZone(zone)
            .toLocalDate()
            .minusDays(1)
            .atStartOfDay(zone)
            .toInstant()
            .toEpochMilli()
    }
}
