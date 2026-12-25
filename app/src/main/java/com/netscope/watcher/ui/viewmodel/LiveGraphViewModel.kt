package com.netscope.watcher.ui.viewmodel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.netscope.watcher.data.db.dao.AppDao
import com.netscope.watcher.domain.model.AppUsageSummary
import com.netscope.watcher.domain.model.BucketGranularity
import com.netscope.watcher.domain.model.LiveAppTraffic
import com.netscope.watcher.domain.model.LiveTrafficState
import com.netscope.watcher.domain.model.NetworkFilter
import com.netscope.watcher.domain.model.NetworkRecord
import com.netscope.watcher.domain.model.NetworkType
import com.netscope.watcher.domain.model.SortOrder
import com.netscope.watcher.domain.model.SpeedUnit
import com.netscope.watcher.domain.model.TimeRangeFilter
import com.netscope.watcher.domain.model.TimeSeriesUsagePoint
import com.netscope.watcher.domain.repository.AppUsageRepository
import com.netscope.watcher.domain.repository.DataLimitRepository
import com.netscope.watcher.domain.repository.NetworkRepository
import com.netscope.watcher.domain.repository.PreferencesRepository
import com.netscope.watcher.engine.collector.InstalledAppsProvider
import com.netscope.watcher.engine.collector.SystemStatsCollector
import com.netscope.watcher.engine.collector.TransportKind
import com.netscope.watcher.engine.reconciler.LiveAppActivityTracker
import com.netscope.watcher.engine.reconciler.LiveMonitorCoordinator
import com.netscope.watcher.ui.components.LivePinBarMath
import com.netscope.watcher.util.launchSafely
import com.netscope.watcher.util.logError
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

data class LiveGraphUiState(
    val selectedDate: LocalDate = LocalDate.now(),
    val selectedHour: Int? = null,
    val selectedFilter: NetworkFilter = NetworkFilter.AllNetworks,
    val networks: List<NetworkRecord> = emptyList(),
    val speedUnit: SpeedUnit = SpeedUnit.BYTES,
    val liveState: LiveTrafficState = LiveTrafficState(),
    val hourlyPoints: List<TimeSeriesUsagePoint> = emptyList(),
    val dayRxBytes: Long = 0L,
    val dayTxBytes: Long = 0L,
    val appsForSelection: List<AppUsageSummary> = emptyList(),
    val liveApps: List<LiveAppTraffic> = emptyList(),
    val alertCount: Int = 0
) {
    val isToday: Boolean get() = selectedDate == LocalDate.now()
    val dayTotalBytes: Long get() = dayRxBytes + dayTxBytes
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LiveGraphViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val preferencesRepository: PreferencesRepository,
    private val appUsageRepository: AppUsageRepository,
    private val networkRepository: NetworkRepository,
    private val dataLimitRepository: DataLimitRepository,
    private val liveMonitorCoordinator: LiveMonitorCoordinator,
    private val statsCollector: SystemStatsCollector,
    private val installedAppsProvider: InstalledAppsProvider,
    private val appDao: AppDao
) : ViewModel() {

    private val initialDate: LocalDate = savedStateHandle.get<Long>("epochDay")
        ?.takeIf { it > 0L }
        ?.let { runCatching { LocalDate.ofEpochDay(it) }.getOrNull() }
        ?.takeIf { !it.isAfter(LocalDate.now()) }
        ?: LocalDate.now()

    private val selectedDateFlow = MutableStateFlow(initialDate)
    private val selectedHourFlow = MutableStateFlow<Int?>(null)
    private val liveAppTracker = LiveAppActivityTracker()

    private val filterFlow = preferencesRepository.selectedNetworkFilter

    private val hourlyFlow = combine(filterFlow, selectedDateFlow) { filter, date ->
        filter to date
    }.flatMapLatest { (filter, date) ->
        val (start, end) = LivePinBarMath.dayBoundsMillis(date, ZoneId.systemDefault())
        appUsageRepository.observeUsageTimeSeries(
            networkFilter = filter,
            timeRangeFilter = TimeRangeFilter.Custom(start, end),
            granularity = BucketGranularity.HOUR
        )
    }

    private val dayTotalsFlow = combine(filterFlow, selectedDateFlow) { filter, date ->
        filter to date
    }.flatMapLatest { (filter, date) ->
        val (start, end) = LivePinBarMath.dayBoundsMillis(date, ZoneId.systemDefault())
        appUsageRepository.observeTotalUsage(filter, TimeRangeFilter.Custom(start, end))
    }

    private val appsFlow = combine(filterFlow, selectedDateFlow, selectedHourFlow) { filter, date, hour ->
        Triple(filter, date, hour)
    }.flatMapLatest { (filter, date, hour) ->
        val zone = ZoneId.systemDefault()
        val range = if (hour != null) {
            val h = hour.coerceIn(0, 23)
            val start = date.atTime(h, 0).atZone(zone).toInstant().toEpochMilli()
            val end = date.atTime(h, 59, 59, 999_000_000).atZone(zone).toInstant().toEpochMilli()
            TimeRangeFilter.Custom(start, end)
        } else {
            val (start, end) = LivePinBarMath.dayBoundsMillis(date, zone)
            TimeRangeFilter.Custom(start, end)
        }
        appUsageRepository.observeAppsUsage(
            networkFilter = filter,
            timeRangeFilter = range,
            sortOrder = SortOrder.HIGHEST_USAGE,
            searchQuery = ""
        ).map { it.take(25) }
    }

    private val alertCountFlow = dataLimitRepository.observeAllLimits().map { limits ->
        limits.count { it.enabled && it.limitBytes > 0L && (it.progressRatio * 100f) >= it.warningPercentage }
    }

    private val liveAppsFlow = flow {
        val metaCache = HashMap<Int, Triple<Long?, String, Pair<String, Boolean>>>()
        runCatching {
            appDao.getAllApps().forEach { e ->
                metaCache[e.uid] = Triple(e.id, e.packageName, e.applicationName to e.isSystemApp)
            }
        }
        var lastTransport: TransportKind? = null
        while (currentCoroutineContext().isActive) {
            try {
                if (!statsCollector.hasUsageStatsPermission()) {
                    emit(emptyList())
                } else {
                    val now = System.currentTimeMillis()
                    val activeType = liveMonitorCoordinator.liveState.value.activeNetwork?.networkType
                    val transport = when (activeType) {
                        NetworkType.WIFI -> TransportKind.WIFI
                        NetworkType.MOBILE -> TransportKind.MOBILE
                        else -> null
                    }
                    if (transport == null) {
                        if (lastTransport != null) {
                            liveAppTracker.reset()
                            lastTransport = null
                        }
                        emit(emptyList())
                    } else {
                        if (lastTransport != transport) {
                            liveAppTracker.reset()
                            lastTransport = transport
                        }
                        val anchor = liveAppTracker.currentAnchorMillis(now)
                        val query = statsCollector.queryUidSummary(transport, anchor, now)
                        val samples = if (query.permissionGranted && query.errorMessage == null) {
                            liveAppTracker.recordSample(transport, now, query.countersByUid)
                        } else {
                            liveAppTracker.snapshotActive(now)
                        }
                        emit(
                            samples.map { s ->
                                val meta = metaCache[s.uid] ?: run {
                                    val dbApp = runCatching { appDao.getByUid(s.uid) }.getOrNull()
                                    if (dbApp != null) {
                                        Triple(dbApp.id, dbApp.packageName, dbApp.applicationName to dbApp.isSystemApp)
                                    } else {
                                        val r = installedAppsProvider.resolveUid(s.uid)
                                        Triple(null, r.primaryPackageName, r.displayName to r.isSystemApp)
                                    }
                                }.also { metaCache[s.uid] = it }
                                LiveAppTraffic(
                                    uid = s.uid,
                                    appId = meta.first,
                                    packageName = meta.second,
                                    applicationName = meta.third.first,
                                    isSystemApp = meta.third.second,
                                    downloadBytesPerSec = s.downloadBytesPerSec,
                                    uploadBytesPerSec = s.uploadBytesPerSec,
                                    momentRxBytes = s.momentRxBytes,
                                    momentTxBytes = s.momentTxBytes,
                                    lastActivityMillis = s.lastActivityMillis,
                                    isCurrentlyActive = s.isCurrentlyActive
                                )
                            }
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logError("Live graph app sampling failed", e)
            }
            delay(2_000L)
        }
    }.flowOn(Dispatchers.IO)

    private val headerPart = combine(
        selectedDateFlow,
        selectedHourFlow,
        filterFlow,
        networkRepository.observeAllNetworks(),
        preferencesRepository.speedUnit
    ) { date, hour, filter, nets, unit ->
        HeaderPart(date, hour, filter, nets, unit)
    }

    private val metricsPart = combine(
        liveMonitorCoordinator.liveState,
        hourlyFlow,
        dayTotalsFlow,
        appsFlow,
        alertCountFlow
    ) { live, hourly, totals, apps, alerts ->
        MetricsPart(live, hourly, totals, apps, alerts)
    }

    val uiState: StateFlow<LiveGraphUiState> = combine(
        headerPart,
        metricsPart,
        liveAppsFlow
    ) { h, m, liveApps ->
        LiveGraphUiState(
            selectedDate = h.date,
            selectedHour = h.hour,
            selectedFilter = h.filter,
            networks = h.networks,
            speedUnit = h.unit,
            liveState = m.live,
            hourlyPoints = m.hourly,
            dayRxBytes = m.totals.first,
            dayTxBytes = m.totals.second,
            appsForSelection = m.apps,
            liveApps = liveApps,
            alertCount = m.alerts
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), LiveGraphUiState(selectedDate = initialDate))

    fun shiftDate(deltaDays: Long) {
        val today = LocalDate.now()
        val next = selectedDateFlow.value.plusDays(deltaDays)
        selectedDateFlow.value = if (next.isAfter(today)) today else next
        selectedHourFlow.value = null
    }

    fun resetToday() {
        selectedDateFlow.value = LocalDate.now()
        selectedHourFlow.value = null
    }

    fun selectHour(hour: Int?) {
        selectedHourFlow.value = hour
    }

    fun selectFilter(filter: NetworkFilter) {
        viewModelScope.launchSafely { preferencesRepository.setSelectedNetworkFilter(filter) }
    }

    fun toggleSpeedUnit() {
        val next = if (uiState.value.speedUnit == SpeedUnit.BYTES) SpeedUnit.BITS else SpeedUnit.BYTES
        viewModelScope.launchSafely { preferencesRepository.setSpeedUnit(next) }
    }

    private data class HeaderPart(
        val date: LocalDate,
        val hour: Int?,
        val filter: NetworkFilter,
        val networks: List<NetworkRecord>,
        val unit: SpeedUnit
    )

    private data class MetricsPart(
        val live: LiveTrafficState,
        val hourly: List<TimeSeriesUsagePoint>,
        val totals: Pair<Long, Long>,
        val apps: List<AppUsageSummary>,
        val alerts: Int
    )
}
