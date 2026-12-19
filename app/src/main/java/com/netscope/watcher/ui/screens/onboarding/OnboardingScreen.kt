package com.netscope.watcher.ui.screens.onboarding

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SimCard
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.netscope.watcher.ui.components.netScopeFocusRing
import com.netscope.watcher.ui.permissions.PermissionHelper
import com.netscope.watcher.ui.theme.AmberMobile
import com.netscope.watcher.ui.theme.EmeraldUpload

@Composable
fun OnboardingScreen(
    onContinue: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var perms by remember { mutableStateOf(PermissionHelper.inspect(context)) }

    val runtimeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        perms = PermissionHelper.inspect(context)
    }
    val bgLocationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        perms = PermissionHelper.inspect(context)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                perms = PermissionHelper.inspect(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Scaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Security,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(32.dp)
                )
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("Welcome to NetScope", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "Per-SSID & Per-App Data Accounting",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Text(
                text = "NetScope separates Wi-Fi usage for every individual SSID (e.g. FFRA2, DUN#2, Home_5G) and keeps all data strictly local on your device.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Text(
                text = "NetScope tracks every Wi-Fi & SIM separately and includes an optional local VPN blocker to disconnect selected apps.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )

            PermissionSetupCard(
                icon = Icons.Rounded.DataUsage,
                title = "1. Usage Access (PACKAGE_USAGE_STATS)",
                description = "Required by Android NetworkStatsManager to read per-app Wi-Fi and Mobile byte counters.",
                granted = perms.usageAccessGranted,
                buttonLabel = if (perms.usageAccessGranted) "Granted" else "Open Usage Settings",
                onAction = { context.startActivity(PermissionHelper.usageAccessSettingsIntent(context)) }
            )

            PermissionSetupCard(
                icon = Icons.Rounded.LocationOn,
                title = "2. Precise Location & Nearby Wi-Fi",
                description = "Required on Android 10–15 to read non-redacted Wi-Fi SSID & BSSID. Select 'Precise' location — Android hides SSIDs as <unknown ssid> if 'Approximate' is chosen.",
                granted = perms.locationPermissionGranted && perms.nearbyWifiGranted,
                buttonLabel = if (perms.locationPermissionGranted) "Granted" else "Grant Runtime Permissions",
                onAction = { runtimeLauncher.launch(PermissionHelper.runtimePermissionsToRequest()) }
            )

            PermissionSetupCard(
                icon = Icons.Rounded.LocationOn,
                title = "3. System Location Toggle",
                description = "Android requires device Location Services to be ON to expose connected Wi-Fi SSIDs.",
                granted = perms.locationServicesEnabled,
                buttonLabel = if (perms.locationServicesEnabled) "Location On" else "Enable Location",
                onAction = { context.startActivity(PermissionHelper.locationSourceSettingsIntent()) }
            )

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val bgLabel = remember { PermissionHelper.backgroundLocationOptionLabel(context) }
                PermissionSetupCard(
                    icon = Icons.Rounded.LocationOn,
                    title = "4. Background Wi-Fi SSID ($bgLabel)",
                    description = if (perms.locationPermissionGranted) {
                        "Recommended on Android 10–15 so background sync & Wi-Fi switches keep detecting SSIDs when the app is closed. Choose Permissions → Location → '$bgLabel'."
                    } else {
                        "Grant Step 2 (Precise Location) first, then set Location permission to '$bgLabel' for reliable background SSID detection."
                    },
                    granted = perms.backgroundLocationGranted,
                    buttonLabel = if (perms.backgroundLocationGranted) "Granted" else "Set '$bgLabel'",
                    onAction = {
                        if (!perms.locationPermissionGranted) {
                            runtimeLauncher.launch(PermissionHelper.runtimePermissionsToRequest())
                        } else if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q) {
                            bgLocationLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                        } else {
                            context.startActivity(PermissionHelper.appSettingsIntent(context))
                        }
                    }
                )
            }

            PermissionSetupCard(
                icon = Icons.Rounded.SimCard,
                title = "5. Phone State & Notifications (Optional)",
                description = "Phone State helps label SIM 1 vs SIM 2 separately; Notifications enables data limit alerts & live speed monitor.",
                granted = perms.phoneStateGranted && perms.notificationsGranted,
                buttonLabel = if (perms.phoneStateGranted && perms.notificationsGranted) "Granted" else "Request Permissions",
                onAction = { runtimeLauncher.launch(PermissionHelper.runtimePermissionsToRequest()) }
            )

            PermissionSetupCard(
                icon = Icons.Rounded.BatteryChargingFull,
                title = "6. Unrestricted Background Execution (Recommended)",
                description = "Prevents OEM battery killers from closing SSID session boundaries when switching Wi-Fi networks.",
                granted = perms.batteryOptimizationIgnored,
                buttonLabel = if (perms.batteryOptimizationIgnored) "Unrestricted" else "Allow Background",
                onAction = { context.startActivity(PermissionHelper.batteryOptimizationIntent(context)) }
            )

            Spacer(Modifier.height(6.dp))

            Button(
                onClick = onContinue,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .netScopeFocusRing(RoundedCornerShape(14.dp)),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(
                    text = if (perms.allCoreGranted) "Start Monitoring with NetScope" else "Continue to Dashboard",
                    fontWeight = FontWeight.SemiBold
                )
            }
            if (!perms.usageAccessGranted) {
                Text(
                    text = "Tip: You can continue now and grant Usage Access anytime from Settings, though per-app counters stay empty until granted.",
                    style = MaterialTheme.typography.bodySmall,
                    color = AmberMobile
                )
            }
        }
    }
}

@Composable
private fun PermissionSetupCard(
    icon: ImageVector,
    title: String,
    description: String,
    granted: Boolean,
    buttonLabel: String,
    onAction: () -> Unit
) {
    com.netscope.watcher.ui.components.NetSurfaceCard(
        cornerRadius = 18.dp,
        borderColor = if (granted) EmeraldUpload.copy(alpha = 0.35f)
        else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    com.netscope.watcher.ui.components.NetIconBadge(
                        icon = icon,
                        tint = if (granted) EmeraldUpload else MaterialTheme.colorScheme.primary,
                        size = 36.dp,
                        iconSize = 18.dp,
                        cornerRadius = 11.dp
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                }
                Icon(
                    imageVector = if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    contentDescription = null,
                    tint = if (granted) EmeraldUpload else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!granted) {
                OutlinedButton(
                    onClick = onAction,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.netScopeFocusRing(RoundedCornerShape(12.dp))
                ) {
                    Text(buttonLabel)
                }
            }
        }
    }
}
