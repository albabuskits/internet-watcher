package com.netscope.watcher

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.netscope.watcher.engine.collector.ActiveNetworkProbe
import com.netscope.watcher.notification.NetScopeNotificationManager
import com.netscope.watcher.worker.AccountingSyncWorker
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class NetScopeApplication : Application(), Configuration.Provider {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var notificationManager: NetScopeNotificationManager

    @Inject
    lateinit var activeNetworkProbe: ActiveNetworkProbe

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        notificationManager.ensureChannels()
        activeNetworkProbe.startObserving()
        AccountingSyncWorker.enqueuePeriodic(this)
    }
}
