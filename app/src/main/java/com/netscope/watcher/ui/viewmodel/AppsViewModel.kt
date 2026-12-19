package com.netscope.watcher.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.netscope.watcher.data.db.dao.AppDao
import com.netscope.watcher.data.repository.RepositoryMappers.toDomain
import com.netscope.watcher.domain.model.AppRecord
import com.netscope.watcher.domain.model.AppUsageSummary
import com.netscope.watcher.domain.model.ConfidenceLevel
import com.netscope.watcher.domain.model.NetworkFilter
import com.netscope.watcher.domain.model.NetworkRecord
import com.netscope.watcher.domain.model.SortOrder
import com.netscope.watcher.domain.model.TimeRangeFilter
import com.netscope.watcher.domain.repository.AppUsageRepository
import com.netscope.watcher.domain.repository.NetworkRepository
import com.netscope.watcher.domain.repository.PreferencesRepository
import com.netscope.watcher.domain.util.FirewallPackages
import com.netscope.watcher.service.NetScopeFirewallVpnService
import com.netscope.watcher.util.launchSafely
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class AppsUiState(
    val selectedFilter: NetworkFilter = NetworkFilter.AllNetworks,
    val networks: List<NetworkRecord> = emptyList(),
    val timeRange: TimeRangeFilter = TimeRangeFilter.ThisMonth,
    val sortOrder: SortOrder = SortOrder.HIGHEST_USAGE,
    val searchQuery: String = "",
    val includeSystemApps: Boolean = true,
    val showBlockedOnly: Boolean = false,
    val vpnFirewallEnabled: Boolean = false,
    val isFirewallTunnelActive: Boolean = false,
    val blockedPackages: Set<String> = emptySet(),
    val apps: List<AppUsageSummary> = emptyList()
) {
    val blockedCount: Int get() = blockedPackages.size
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AppsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferencesRepository: PreferencesRepository,
    private val appUsageRepository: AppUsageRepository,
    private val appDao: AppDao,
    networkRepository: NetworkRepository
) : ViewModel() {

    private val timeRange = MutableStateFlow<TimeRangeFilter>(TimeRangeFilter.ThisMonth)
    private val sortOrder = MutableStateFlow(SortOrder.HIGHEST_USAGE)
    private val searchQuery = MutableStateFlow("")
    private val includeSystemApps = MutableStateFlow(true)
    private val showBlockedOnly = MutableStateFlow(false)
    private val knownApps = MutableStateFlow<List<AppRecord>>(emptyList())

    init {
        viewModelScope.launchSafely(Dispatchers.IO) {
            knownApps.value = appDao.getAllApps().map { it.toDomain() }
        }
    }

    private val queryParams = combine(
        preferencesRepository.selectedNetworkFilter,
        timeRange,
        sortOrder,
        searchQuery
    ) { filter, range, sort, query ->
        QueryParams(filter, range, sort, query)
    }

    private val toggleParams = combine(
        includeSystemApps,
        showBlockedOnly,
        knownApps
    ) { showSystem, blockedOnly, allApps ->
        Triple(showSystem, blockedOnly, allApps)
    }

    private val firewallState = combine(
        preferencesRepository.vpnFirewallEnabled,
        preferencesRepository.blockedAppPackages,
        NetScopeFirewallVpnService.isTunnelActive
    ) { enabled, blocked, active ->
        Triple(enabled, FirewallPackages.sanitizeBlockedSet(blocked, context.packageName), active)
    }

    private val appsResultFlow = queryParams.flatMapLatest { p ->
        appUsageRepository.observeAppsUsage(p.filter, p.range, p.sort, p.query)
    }

    val uiState: StateFlow<AppsUiState> = combine(
        queryParams,
        toggleParams,
        firewallState,
        networkRepository.observeAllNetworks(),
        appsResultFlow
    ) { params, toggles, fw, networks, usageApps ->
        val (showSystem, blockedOnly, allKnown) = toggles
        val (fwEnabled, blockedPkgs, fwActive) = fw

        // Include zero-byte known apps when searching or filtering Blocked so users
        // can block/unblock apps that haven't generated traffic in this window.
        val mergedApps = if (blockedOnly || params.query.isNotBlank()) {
            val presentIds = usageApps.map { it.app.id }.toHashSet()
            val q = params.query.trim().lowercase()
            val extras = allKnown
                .filter { it.id !in presentIds }
                .filter { app ->
                    if (q.isNotBlank()) {
                        app.applicationName.lowercase().contains(q) ||
                            app.packageName.lowercase().contains(q)
                    } else {
                        FirewallPackages.isAppBlocked(app, blockedPkgs, context.packageName)
                    }
                }
                .map { app ->
                    AppUsageSummary(
                        app = app,
                        receivedBytes = 0L,
                        transmittedBytes = 0L,
                        wifiBytes = 0L,
                        mobileBytes = 0L,
                        primaryConfidence = ConfidenceLevel.EXACT_SESSION
                    )
                }
            usageApps + extras
        } else {
            usageApps
        }

        val filtered = mergedApps
            .filter { showSystem || !it.app.isSystemApp }
            .filter {
                !blockedOnly || FirewallPackages.isAppBlocked(it.app, blockedPkgs, context.packageName)
            }

        AppsUiState(
            selectedFilter = params.filter,
            networks = networks,
            timeRange = params.range,
            sortOrder = params.sort,
            searchQuery = params.query,
            includeSystemApps = showSystem,
            showBlockedOnly = blockedOnly,
            vpnFirewallEnabled = fwEnabled,
            isFirewallTunnelActive = fwActive,
            blockedPackages = blockedPkgs,
            apps = filtered
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), AppsUiState())

    fun selectFilter(filter: NetworkFilter) {
        viewModelScope.launchSafely { preferencesRepository.setSelectedNetworkFilter(filter) }
    }

    fun selectTimeRange(range: TimeRangeFilter) {
        timeRange.value = range
    }

    fun selectSortOrder(order: SortOrder) {
        sortOrder.value = order
    }

    fun updateSearch(query: String) {
        searchQuery.value = query
    }

    fun toggleSystemApps() {
        includeSystemApps.value = !includeSystemApps.value
    }

    fun toggleBlockedOnly() {
        showBlockedOnly.value = !showBlockedOnly.value
    }

    fun setVpnFirewallEnabled(enabled: Boolean) {
        viewModelScope.launchSafely {
            preferencesRepository.setVpnFirewallEnabled(enabled)
            if (enabled) {
                NetScopeFirewallVpnService.sync(context)
            } else {
                NetScopeFirewallVpnService.stop(context)
            }
        }
    }

    fun setAppBlocked(app: AppRecord, blocked: Boolean, enableFirewallIfReady: Boolean = false) {
        val pkgs = FirewallPackages.blockablePackagesFor(app, context.packageName)
        if (pkgs.isEmpty()) return
        viewModelScope.launchSafely {
            preferencesRepository.setAppsBlocked(pkgs, blocked)
            if (enableFirewallIfReady && NetScopeFirewallVpnService.isPermissionGranted(context)) {
                preferencesRepository.setVpnFirewallEnabled(true)
            }
            if (enableFirewallIfReady || uiState.value.vpnFirewallEnabled) {
                NetScopeFirewallVpnService.sync(context)
            }
        }
    }

    private data class QueryParams(
        val filter: NetworkFilter,
        val range: TimeRangeFilter,
        val sort: SortOrder,
        val query: String
    )
}
