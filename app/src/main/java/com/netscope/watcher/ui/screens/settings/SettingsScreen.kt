package com.netscope.watcher.ui.screens.settings

import android.app.Activity
import android.content.Intent
import android.net.VpnService
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Feedback
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.netscope.watcher.data.telemetry.FeedbackCategory
import com.netscope.watcher.domain.model.SpeedUnit
import com.netscope.watcher.domain.model.ThemeMode
import com.netscope.watcher.domain.util.BackupNaming
import com.netscope.watcher.domain.util.ByteFormatter
import com.netscope.watcher.ui.components.netScopeFocusRing
import com.netscope.watcher.ui.permissions.PermissionHelper
import com.netscope.watcher.ui.theme.AmberMobile
import com.netscope.watcher.ui.theme.CrimsonAlert
import com.netscope.watcher.ui.theme.EmeraldUpload
import com.netscope.watcher.ui.viewmodel.BackupOperation
import com.netscope.watcher.ui.viewmodel.SettingsSideEffect
import com.netscope.watcher.ui.viewmodel.SettingsViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

@Composable
fun SettingsScreen(
    onOpenOnboarding: () -> Unit,
    onOpenStats: () -> Unit = {},
    onOpenAppsTab: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val backupOperation by viewModel.backupOperation.collectAsStateWithLifecycle()
    val isSubmittingFeedback by viewModel.isSubmittingFeedback.collectAsStateWithLifecycle()
    var showAddLimitDialog by remember { mutableStateOf(false) }
    var showFeedbackDialog by remember { mutableStateOf(false) }
    var showRestartDialog by rememberSaveable { mutableStateOf(false) }
    var pendingRestore by remember { mutableStateOf<Pair<android.net.Uri, String>?>(null) }
    var recoveryMessage by rememberSaveable { mutableStateOf<String?>(null) }

    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.setVpnFirewallEnabled(true)
        }
    }

    val restartApp: () -> Unit = {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)
        if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            context.startActivity(launchIntent)
        }
        // Hard restart so the restored Room database is reopened cleanly.
        android.os.Process.killProcess(android.os.Process.myPid())
    }

    val restoreLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.requestRestoreFromUri(uri)
        }
    }

    val backupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) {
            viewModel.createBackupToUri(uri)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.sideEffects.collectLatest { effect ->
            when (effect) {
                is SettingsSideEffect.Message -> {
                    Toast.makeText(context, effect.text, Toast.LENGTH_LONG).show()
                }
                is SettingsSideEffect.ConfirmRestore -> {
                    pendingRestore = effect.uri to effect.fileName
                }
                is SettingsSideEffect.RestartRequiredAfterRestore -> {
                    showRestartDialog = true
                }
                is SettingsSideEffect.RestoreRecoveryRequired -> {
                    recoveryMessage = effect.message
                }
                is SettingsSideEffect.ShareFile -> {
                    val uri = FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        effect.file
                    )
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = effect.mimeType
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(intent, effect.title))
                }
            }
        }
    }

    // Restore has already closed the Room database, so restart even if the
    // dialog is ignored. The short delay lets the confirmation be read.
    LaunchedEffect(showRestartDialog) {
        if (showRestartDialog) {
            delay(2500)
            restartApp()
        }
    }
    LaunchedEffect(recoveryMessage) {
        if (recoveryMessage != null) {
            delay(5000)
            restartApp()
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Settings", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Backups, appearance, data limits, and permissions.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Theme & Monitoring Settings
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Appearance & Telemetry", style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = state.themeMode == mode,
                                onClick = { viewModel.setThemeMode(mode) },
                                label = { Text(mode.label) },
                                modifier = Modifier.netScopeFocusRing(RoundedCornerShape(8.dp))
                            )
                        }
                    }

                    Text("Speed Display Unit", style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SpeedUnit.entries.forEach { unit ->
                            FilterChip(
                                selected = state.speedUnit == unit,
                                onClick = { viewModel.setSpeedUnit(unit) },
                                label = { Text(unit.label) },
                                modifier = Modifier.netScopeFocusRing(RoundedCornerShape(8.dp))
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Persistent Speed Notification", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "Shows live UL/DL speed (Bits or Bytes) & active SSID / SIM usage in the top notification bar",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = state.liveNotificationEnabled,
                            onCheckedChange = viewModel::setLiveNotification,
                            modifier = Modifier.netScopeFocusRing(RoundedCornerShape(16.dp))
                        )
                    }

                    Text("Accounting Poll Cadence", style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(15, 30, 60, 120).forEach { sec ->
                            FilterChip(
                                selected = state.pollingIntervalSeconds == sec,
                                onClick = { viewModel.setPollingInterval(sec) },
                                label = { Text("${sec}s") },
                                modifier = Modifier.netScopeFocusRing(RoundedCornerShape(8.dp))
                            )
                        }
                    }
                }
            }
        }

        // Data Limits & Alerts
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Data Limits & Alerts", style = MaterialTheme.typography.titleMedium)
                Button(
                    onClick = { showAddLimitDialog = true },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.netScopeFocusRing(RoundedCornerShape(10.dp))
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("Add Limit")
                }
            }
        }

        if (state.limits.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                ) {
                    Text(
                        text = "No limits configured. Add monthly limits per SSID (e.g. FFRA2 = 20 GB), Mobile Data, or per App (e.g. YouTube on FFRA2 = 5 GB).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        } else {
            items(state.limits, key = { it.id }) { limit ->
                val ratio = limit.progressRatio.coerceIn(0f, 1f)
                val barColor = when {
                    ratio >= 0.95f -> CrimsonAlert
                    ratio >= (limit.warningPercentage / 100f) -> AmberMobile
                    else -> EmeraldUpload
                }
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(limit.targetLabel, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${ByteFormatter.formatBytes(limit.currentUsedBytes)} / ${ByteFormatter.formatBytes(limit.limitBytes)} (Warn ${limit.warningPercentage}%, Crit ${limit.criticalPercentage}%)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Switch(
                                    checked = limit.enabled,
                                    onCheckedChange = { viewModel.toggleLimit(limit.id, it) },
                                    modifier = Modifier.netScopeFocusRing(RoundedCornerShape(16.dp))
                                )
                                IconButton(
                                    onClick = { viewModel.deleteLimit(limit.id) },
                                    modifier = Modifier.netScopeFocusRing(CircleShape)
                                ) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Delete limit", tint = CrimsonAlert)
                                }
                            }
                        }
                        LinearProgressIndicator(
                            progress = { ratio },
                            color = barColor,
                            modifier = Modifier.fillMaxWidth().height(6.dp)
                        )
                    }
                }
            }
        }

        // Backup & restore
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Backup & restore", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Save a full copy of your NetScope data (networks, sessions, per-app usage history, and limits). Everything stays on your device.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (backupOperation != null) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text(
                            if (backupOperation == BackupOperation.RESTORING) {
                                "Restoring your backup. Keep NetScope open."
                            } else {
                                "Creating your backup. Keep NetScope open."
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Button(
                        enabled = backupOperation == null,
                        onClick = {
                            backupLauncher.launch(
                                BackupNaming.suggestedBackupFileName(System.currentTimeMillis())
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .netScopeFocusRing(RoundedCornerShape(20.dp))
                    ) {
                        Text("Save backup to phone storage")
                    }
                    Text(
                        "Tip: save it in Downloads or Documents so you can find it later.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        enabled = backupOperation == null,
                        onClick = { restoreLauncher.launch(arrayOf("application/octet-stream", "application/x-sqlite3", "*/*")) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .netScopeFocusRing(RoundedCornerShape(20.dp))
                    ) {
                        Text("Restore from backup file")
                    }
                    Text(
                        "Restoring replaces the data on this device with the selected backup and then restarts NetScope. Use a .db file created by NetScope.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(
                        enabled = backupOperation == null,
                        onClick = viewModel::createBackup,
                        modifier = Modifier
                            .fillMaxWidth()
                            .netScopeFocusRing(RoundedCornerShape(20.dp))
                    ) {
                        Text("Share backup instead", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        // Export
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Export reports (CSV)", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "CSV files are for spreadsheets; they are not backups and cannot be restored.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        onClick = viewModel::exportAppsCsv,
                        modifier = Modifier
                            .fillMaxWidth()
                            .netScopeFocusRing(RoundedCornerShape(20.dp))
                    ) {
                        Text("Export app usage (CSV)")
                    }
                    OutlinedButton(
                        onClick = viewModel::exportNetworksCsv,
                        modifier = Modifier
                            .fillMaxWidth()
                            .netScopeFocusRing(RoundedCornerShape(20.dp))
                    ) {
                        Text("Export network usage (CSV)")
                    }
                    OutlinedButton(
                        onClick = viewModel::exportSessionsCsv,
                        modifier = Modifier
                            .fillMaxWidth()
                            .netScopeFocusRing(RoundedCornerShape(20.dp))
                    ) {
                        Text("Export sessions (CSV)")
                    }
                }
            }
        }

        // Permissions & Feasibility
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Permissions & System Access", style = MaterialTheme.typography.titleSmall)
                    OutlinedButton(
                        onClick = onOpenOnboarding,
                        modifier = Modifier
                            .fillMaxWidth()
                            .netScopeFocusRing(RoundedCornerShape(20.dp))
                    ) {
                        Text("Review Permission Onboarding Checklist")
                    }
                    OutlinedButton(
                        onClick = { context.startActivity(PermissionHelper.usageAccessSettingsIntent(context)) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .netScopeFocusRing(RoundedCornerShape(20.dp))
                    ) {
                        Text("Open Android Usage Access Settings")
                    }
                    OutlinedButton(
                        onClick = { context.startActivity(PermissionHelper.appSettingsIntent(context)) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .netScopeFocusRing(RoundedCornerShape(20.dp))
                    ) {
                        Text("Open App Location Settings (Background SSID)")
                    }
                    OutlinedButton(
                        onClick = { context.startActivity(PermissionHelper.batteryOptimizationIntent(context)) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .netScopeFocusRing(RoundedCornerShape(20.dp))
                    ) {
                        Text("Allow Unrestricted Battery Usage")
                    }
                    OutlinedButton(
                        onClick = viewModel::checkForUpdatesNow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .netScopeFocusRing(RoundedCornerShape(20.dp))
                    ) {
                        Text("Check for App Updates (v${com.netscope.watcher.BuildConfig.VERSION_NAME.substringBefore("-debug")})")
                    }
                }
            }
        }

        // Optional Feedback & Anonymous Diagnostics
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(
                                imageVector = Icons.Rounded.Feedback,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text("Feedback & Diagnostics", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "Optional — off by default",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Share Anonymous Diagnostics", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "Sends only a random install ID, app version, device model, Android version, country code (no GPS), and timezone. Never sends Wi-Fi names, GPS, app lists, or traffic.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = state.telemetryOptIn,
                            onCheckedChange = viewModel::setTelemetryOptIn,
                            modifier = Modifier.netScopeFocusRing(RoundedCornerShape(16.dp))
                        )
                    }

                    if (!state.telemetryConfigured) {
                        Text(
                            text = "Note: No backend server is configured in this build yet.",
                            style = MaterialTheme.typography.labelSmall,
                            color = AmberMobile
                        )
                    }

                    Button(
                        onClick = { showFeedbackDialog = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .netScopeFocusRing(RoundedCornerShape(20.dp))
                    ) {
                        Text("Send Feedback")
                    }
                }
            }
        }

        // VPN Firewall & Statistics shortcut
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = 1.dp,
                        color = if (state.isFirewallTunnelActive) CrimsonAlert.copy(alpha = 0.45f)
                        else MaterialTheme.colorScheme.outline,
                        shape = RoundedCornerShape(16.dp)
                    )
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(
                                imageVector = Icons.Rounded.Shield,
                                contentDescription = null,
                                tint = if (state.isFirewallTunnelActive) CrimsonAlert else EmeraldUpload
                            )
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text("VPN App Blocker (Firewall)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = if (state.isFirewallTunnelActive) {
                                        "Active • ${state.blockedCount} app(s) blocked"
                                    } else {
                                        "${state.blockedCount} app(s) selected"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = state.vpnFirewallEnabled,
                            onCheckedChange = { enable ->
                                if (enable) {
                                    val prepare = VpnService.prepare(context)
                                    if (prepare != null) vpnPermissionLauncher.launch(prepare)
                                    else viewModel.setVpnFirewallEnabled(true)
                                } else {
                                    viewModel.setVpnFirewallEnabled(false)
                                }
                            },
                            modifier = Modifier.netScopeFocusRing(RoundedCornerShape(16.dp))
                        )
                    }
                    Text(
                        "Uses a local on-device VPN tunnel that only routes blocked apps into a blackhole. Unblocked apps bypass the VPN completely at full speed, and no data leaves your device to any VPN server.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onOpenAppsTab,
                            modifier = Modifier
                                .weight(1f)
                                .netScopeFocusRing(RoundedCornerShape(20.dp))
                        ) {
                            Text("Manage Apps")
                        }
                        if (state.blockedCount > 0) {
                            TextButton(
                                onClick = viewModel::clearBlockedApps,
                                modifier = Modifier.netScopeFocusRing(RoundedCornerShape(20.dp))
                            ) {
                                Text("Unblock All", color = CrimsonAlert)
                            }
                        }
                    }
                }
            }
        }

        // Full Statistics & Reports shortcut (kept accessible without cluttering bottom nav)
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(
                            imageVector = Icons.Rounded.BarChart,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text("Full Statistics & Charts", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Compare usage by day, network, or app with custom date ranges",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    TextButton(
                        onClick = onOpenStats,
                        modifier = Modifier.netScopeFocusRing(RoundedCornerShape(20.dp))
                    ) {
                        Text("Open")
                    }
                }
            }
        }
    }

    if (showAddLimitDialog) {
        AddDataLimitDialog(
            state = state,
            onDismiss = { showAddLimitDialog = false },
            onSave = { netId, appId, label, gb, warn, crit ->
                viewModel.saveLimit(netId, appId, label, gb, warn, crit)
                showAddLimitDialog = false
            }
        )
    }

    if (showFeedbackDialog) {
        SendFeedbackDialog(
            isSubmitting = isSubmittingFeedback,
            onDismiss = { if (!isSubmittingFeedback) showFeedbackDialog = false },
            onSubmit = { message, category, rating, includeDevice ->
                viewModel.submitFeedback(
                    message = message,
                    category = category,
                    rating = rating,
                    includeDeviceInfo = includeDevice
                ) { success ->
                    if (success) showFeedbackDialog = false
                }
            }
        )
    }

    if (pendingRestore != null) {
        val (uri, name) = pendingRestore!!
        AlertDialog(
            onDismissRequest = { pendingRestore = null },
            title = { Text("Restore backup?") },
            text = {
                Text(
                    "This will replace the data currently on this device with the backup \"$name\". " +
                        "Your current networks, app usage history, and limits will be overwritten by the backup. " +
                        "The app will restart after the restore finishes."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingRestore = null
                        viewModel.restoreBackupFromUri(uri)
                    },
                    modifier = Modifier.netScopeFocusRing(RoundedCornerShape(20.dp))
                ) { Text("Restore & restart") }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingRestore = null },
                    modifier = Modifier.netScopeFocusRing(RoundedCornerShape(20.dp))
                ) { Text("Cancel") }
            }
        )
    }

    if (showRestartDialog) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Backup restored") },
            text = { Text("Your backup was restored successfully. NetScope will restart now to load the restored data.") },
            confirmButton = {
                TextButton(
                    onClick = restartApp,
                    modifier = Modifier.netScopeFocusRing(RoundedCornerShape(20.dp))
                ) {
                    Text("Restart now")
                }
            }
        )
    }

    if (recoveryMessage != null) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Restore failed") },
            text = { Text(recoveryMessage!!) },
            confirmButton = {
                TextButton(
                    onClick = restartApp,
                    modifier = Modifier.netScopeFocusRing(RoundedCornerShape(20.dp))
                ) {
                    Text("Restart NetScope")
                }
            }
        )
    }
}

@Composable
private fun SendFeedbackDialog(
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (String, FeedbackCategory, Int?, Boolean) -> Unit
) {
    var category by remember { mutableStateOf(FeedbackCategory.GENERAL) }
    var rating by remember { mutableStateOf(0) }
    var message by remember { mutableStateOf("") }
    var includeDeviceInfo by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Send Feedback") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FeedbackCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat.label.substringBefore(' '), style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Rating:", style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.width(6.dp))
                    for (star in 1..5) {
                        IconButton(
                            onClick = { rating = if (rating == star) 0 else star },
                            modifier = Modifier.netScopeFocusRing(CircleShape)
                        ) {
                            Icon(
                                imageVector = if (star <= rating) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                                contentDescription = "Rate $star stars",
                                tint = if (star <= rating) AmberMobile else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = message,
                    onValueChange = { if (it.length <= 2000) message = it },
                    label = { Text("Tell us what works or what to fix") },
                    minLines = 3,
                    maxLines = 6,
                    enabled = !isSubmitting,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = includeDeviceInfo,
                        onCheckedChange = { includeDeviceInfo = it },
                        enabled = !isSubmitting
                    )
                    Text(
                        text = "Include app version, device model, Android OS, country & timezone",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isSubmitting && message.trim().isNotEmpty(),
                onClick = {
                    onSubmit(message, category, rating.takeIf { it in 1..5 }, includeDeviceInfo)
                }
            ) {
                Text(if (isSubmitting) "Sending..." else "Send")
            }
        },
        dismissButton = {
            TextButton(enabled = !isSubmitting, onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddDataLimitDialog(
    state: com.netscope.watcher.ui.viewmodel.SettingsUiState,
    onDismiss: () -> Unit,
    onSave: (Long?, Long?, String, Double, Int, Int) -> Unit
) {
    var selectedNetId by remember { mutableStateOf<Long?>(null) }
    var selectedNetLabel by remember { mutableStateOf("All Networks (Monthly)") }
    var selectedAppId by remember { mutableStateOf<Long?>(null) }
    var selectedAppLabel by remember { mutableStateOf("All Apps") }
    var limitGbText by remember { mutableStateOf("20") }
    var warnText by remember { mutableStateOf("80") }
    var critText by remember { mutableStateOf("95") }

    var netExpanded by remember { mutableStateOf(false) }
    var appExpanded by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Configure Data Limit") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ExposedDropdownMenuBox(
                    expanded = netExpanded,
                    onExpandedChange = { netExpanded = it }
                ) {
                    OutlinedTextField(
                        value = selectedNetLabel,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Network Scope") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(netExpanded) },
                        modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = netExpanded,
                        onDismissRequest = { netExpanded = false }
                    ) {
                        DropdownMenuItem(
                            modifier = Modifier.netScopeFocusRing(RoundedCornerShape(8.dp)),
                            text = { Text("All Networks (Monthly Total)") },
                            onClick = {
                                selectedNetId = null
                                selectedNetLabel = "All Networks (Monthly)"
                                netExpanded = false
                            }
                        )
                        DropdownMenuItem(
                            modifier = Modifier.netScopeFocusRing(RoundedCornerShape(8.dp)),
                            text = { Text("Mobile Data Total") },
                            onClick = {
                                selectedNetId = null
                                selectedNetLabel = "Mobile Data"
                                netExpanded = false
                            }
                        )
                        state.networks.forEach { net ->
                            DropdownMenuItem(
                                modifier = Modifier.netScopeFocusRing(RoundedCornerShape(8.dp)),
                                text = { Text("${net.networkName} (${net.networkType.name})") },
                                onClick = {
                                    selectedNetId = net.id
                                    selectedNetLabel = net.networkName
                                    netExpanded = false
                                }
                            )
                        }
                    }
                }

                ExposedDropdownMenuBox(
                    expanded = appExpanded,
                    onExpandedChange = { appExpanded = it }
                ) {
                    OutlinedTextField(
                        value = selectedAppLabel,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Application Scope") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(appExpanded) },
                        modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = appExpanded,
                        onDismissRequest = { appExpanded = false }
                    ) {
                        DropdownMenuItem(
                            modifier = Modifier.netScopeFocusRing(RoundedCornerShape(8.dp)),
                            text = { Text("All Applications") },
                            onClick = {
                                selectedAppId = null
                                selectedAppLabel = "All Apps"
                                appExpanded = false
                            }
                        )
                        state.apps.take(40).forEach { app ->
                            DropdownMenuItem(
                                modifier = Modifier.netScopeFocusRing(RoundedCornerShape(8.dp)),
                                text = { Text(app.applicationName) },
                                onClick = {
                                    selectedAppId = app.id
                                    selectedAppLabel = app.applicationName
                                    appExpanded = false
                                }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = limitGbText,
                    onValueChange = { limitGbText = it },
                    label = { Text("Monthly Limit (GB)") },
                    singleLine = true
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = warnText,
                        onValueChange = { warnText = it },
                        label = { Text("Warning %") },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = critText,
                        onValueChange = { critText = it },
                        label = { Text("Critical %") },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val gb = limitGbText.toDoubleOrNull() ?: 10.0
                    val warn = (warnText.toIntOrNull() ?: 80).coerceIn(50, 99)
                    val crit = (critText.toIntOrNull() ?: 95).coerceIn(warn, 100)
                    val label = if (selectedAppId != null) "$selectedAppLabel on $selectedNetLabel" else selectedNetLabel
                    onSave(selectedNetId, selectedAppId, label, gb, warn, crit)
                },
                modifier = Modifier.netScopeFocusRing(RoundedCornerShape(20.dp))
            ) {
                Text("Save Limit")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.netScopeFocusRing(RoundedCornerShape(20.dp))
            ) { Text("Cancel") }
        }
    )
}
