package com.netscope.watcher

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.netscope.watcher.notification.NetScopeNotificationManager
import com.netscope.watcher.service.NetScopeFirewallVpnService
import com.netscope.watcher.service.NetworkMonitorService
import com.netscope.watcher.ui.adaptive.isTelevisionDevice
import com.netscope.watcher.ui.permissions.PermissionHelper
import com.netscope.watcher.ui.components.UpdateAvailableDialog
import com.netscope.watcher.ui.components.canInstallPackages
import com.netscope.watcher.ui.components.launchApkInstaller
import com.netscope.watcher.ui.components.openInstallPermissionSettings
import com.netscope.watcher.ui.navigation.NetScopeRootNav
import com.netscope.watcher.ui.theme.NetScopeTheme
import com.netscope.watcher.ui.viewmodel.MainViewModel
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private var openUpdateFromIntent by mutableStateOf(false)

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        openUpdateFromIntent = intent?.getBooleanExtra(NetScopeNotificationManager.EXTRA_OPEN_UPDATE, false) == true
        enableEdgeToEdge()
        setContent {
            val mainViewModel: MainViewModel = hiltViewModel()
            val shellState by mainViewModel.shellState.collectAsStateWithLifecycle()
            val updateState by mainViewModel.updateState.collectAsStateWithLifecycle()
            val lifecycleOwner = LocalLifecycleOwner.current
            val context = LocalContext.current

            LaunchedEffect(openUpdateFromIntent) {
                if (openUpdateFromIntent) {
                    openUpdateFromIntent = false
                    mainViewModel.openUpdateFromNotification()
                }
            }

            // Compact widths (phones in portrait) keep the bottom navigation
            // bar; medium/expanded widths (tablets, landscape phones, TVs) use
            // a navigation rail. The content column is width-capped by the shell.
            val windowSizeClass = calculateWindowSizeClass(this@MainActivity)
            val useNavigationRail = windowSizeClass.widthSizeClass != WindowWidthSizeClass.Compact
            val isTv = remember { isTelevisionDevice() }

            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        mainViewModel.onAppResumed()
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            LaunchedEffect(shellState.onboardingCompleted) {
                if (shellState.onboardingCompleted == true) {
                    mainViewModel.triggerSyncNow()
                }
            }

            LaunchedEffect(shellState.onboardingCompleted, shellState.liveNotificationEnabled) {
                if (shellState.onboardingCompleted == true &&
                    shellState.liveNotificationEnabled &&
                    PermissionHelper.inspect(context).notificationsGranted
                ) {
                    runCatching { NetworkMonitorService.start(context) }
                }
            }

            LaunchedEffect(shellState.onboardingCompleted, shellState.vpnFirewallEnabled) {
                if (shellState.onboardingCompleted == true &&
                    shellState.vpnFirewallEnabled &&
                    NetScopeFirewallVpnService.isPermissionGranted(context)
                ) {
                    NetScopeFirewallVpnService.sync(context)
                }
            }

            NetScopeTheme(themeMode = shellState.themeMode) {
                val onboarded = shellState.onboardingCompleted
                if (onboarded == null) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else {
                    NetScopeRootNav(
                        onboardingCompleted = onboarded,
                        onCompleteOnboarding = mainViewModel::completeOnboarding,
                        useNavigationRail = useNavigationRail,
                        isTv = isTv
                    )
                }

                LaunchedEffect(updateState.downloadedApk) {
                    val apk = updateState.downloadedApk ?: return@LaunchedEffect
                    launchApkInstaller(context, apk)
                    mainViewModel.consumeDownloadedUpdate()
                }

                updateState.available?.let { info ->
                    UpdateAvailableDialog(
                        versionName = info.versionName,
                        notes = info.notes,
                        apkSizeBytes = info.apkSizeBytes,
                        isDownloading = updateState.isDownloading,
                        isDownloaded = updateState.updateSavedOnDevice,
                        downloadProgress = updateState.downloadProgress,
                        error = updateState.error,
                        onDismiss = mainViewModel::dismissUpdate,
                        onUpdate = {
                            if (canInstallPackages(context)) {
                                mainViewModel.downloadUpdate()
                            } else {
                                openInstallPermissionSettings(context)
                            }
                        }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(NetScopeNotificationManager.EXTRA_OPEN_UPDATE, false)) {
            openUpdateFromIntent = true
        }
    }
}
