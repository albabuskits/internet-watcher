package com.netscope.watcher.engine.collector

import com.netscope.watcher.domain.model.ActiveNetworkDescriptor
import kotlinx.coroutines.flow.StateFlow

interface ActiveNetworkProbe {
    val activeNetwork: StateFlow<ActiveNetworkDescriptor?>
    fun startObserving()
    fun stopObserving()
    fun refreshNow(): ActiveNetworkDescriptor?
    fun isVpnCurrentlyActive(): Boolean
    fun getActiveSimSlotCount(): Int
}
