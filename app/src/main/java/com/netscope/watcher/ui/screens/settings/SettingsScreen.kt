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
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import com.netscope.watcher.domain.model.SpeedUnit
import com.netscope.watcher.domain.model.ThemeMode
import com.netscope.watcher.domain.util.BackupNaming
import com.netscope.watcher.domain.util.ByteFormatter
import com.netscope.watcher.ui.components.NetActionRow
import com.netscope.watcher.ui.components.NetHairlineDivider
import com.netscope.watcher.ui.components.NetHeroCard
import com.netscope.watcher.ui.components.NetIconBadge
import com.netscope.watcher.ui.components.NetSectionHeader
import com.netscope.watcher.ui.components.NetSurfaceCard
import com.netscope.watcher.ui.components.netScopeFocusRing
import com.netscope.watcher.ui.permissions.PermissionHelper
import com.netscope.watcher.ui.theme.AmberMobile
import com.netscope.watcher.ui.theme.CrimsonAlert
import com.netscope.watcher.ui.theme.CyanDownload
import com.netscope.watcher.ui.theme.EmeraldUpload
import com.netscope.watcher.ui.theme.IndigoWifi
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
    var showAddLimitDialog by remember { mutableStateOf(false) }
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
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Settings", style = MaterialTheme.typography.headlineLarge)
                Text(
                    "Appearance, firewall, limits & backups",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Appearance & Telemetry
        item {
            NetSurfaceCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        NetIconBadge(
                            icon = Icons.Rounded.Tune,
                            tint = MaterialTheme.colorScheme.primary,
                            size = 32.dp,
                            iconSize = 17.dp,
                            cornerRadius = 10.dp
                        )
                        Text(
                            "Appearance & Telemetry",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Text("Theme", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = state.themeMode == mode,
                                onClick = { viewModel.setThemeMode(mode) },
                                shape = RoundedCornerShape(10.dp),
                                label = { Text(mode.label) },
                                modifier = Modifier.netScopeFocusRing(RoundedCornerShape(10.dp))
                            )
                        }
                    }

                    Text("Speed Unit", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SpeedUnit.entries.forEach { unit ->
                            FilterChip(
                                selected = state.speedUnit == unit,
                                onClick = { viewModel.setSpeedUnit(unit) },
                                shape = RoundedCornerShape(10.dp),
                                label = { Text(unit.label) },
                                modifier = Modifier.netScopeFocusRing(RoundedCornerShape(10.dp))
                            )
                        }
                    }

                    NetHairlineDivider()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Persistent Speed Notification", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                "Live speed & active SSID / SIM usage in status bar",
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

                    Text("Accounting Poll Cadence", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(15, 30, 60, 120).forEach { sec ->
                            FilterChip(
                                selected = state.pollingIntervalSeconds == sec,
                                onClick = { viewModel.setPollingInterval(sec) },
                                shape = RoundedCornerShape(10.dp),
                                label = { Text("${sec}s") },
                                modifier = Modifier.netScopeFocusRing(RoundedCornerShape(10.dp))
                            )
                        }
                    }
                }
            }
        }

        // Data Limits & Alerts
        item {
            NetSectionHeader(
                title = "Data Limits",
                trailing = {
                    Button(
                        onClick = { showAddLimitDialog = true },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.netScopeFocusRing(RoundedCornerShape(12.dp))
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.padding(end = 4.dp))
                        Text("Add")
                    }
                }
            )
        }

        if (state.limits.isEmpty()) {
            item {
                NetSurfaceCard(cornerRadius = 18.dp) {
                    Text(
                        text = "No limits configured yet. Add monthly alerts per SSID, Mobile Data, or per App.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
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
                NetSurfaceCard(cornerRadius = 18.dp) {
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
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth().height(6.dp)
                        )
                    }
                }
            }
        }

        // VPN Firewall Hero Card
        item {
            val accent = if (state.isFirewallTunnelActive) CrimsonAlert else EmeraldUpload
            NetHeroCard(accentStart = accent, accentEnd = MaterialTheme.colorScheme.surface, cornerRadius = 20.dp) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            NetIconBadge(icon = Icons.Rounded.Shield, tint = accent, size = 36.dp, iconSize = 19.dp, cornerRadius = 11.dp)
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text("VPN App Blocker", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = if (state.isFirewallTunnelActive) "Active • ${state.blockedCount} app(s) blocked"
                                    else "${state.blockedCount} app(s) selected",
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
                        "Local on-device blackhole VPN. Unblocked apps bypass it at full speed and no data leaves your phone to any VPN server.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onOpenAppsTab,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).netScopeFocusRing(RoundedCornerShape(12.dp))
                        ) {
                            Text("Manage Apps")
                        }
                        if (state.blockedCount > 0) {
                            TextButton(
                                onClick = viewModel::clearBlockedApps,
                                modifier = Modifier.netScopeFocusRing(RoundedCornerShape(12.dp))
                            ) {
                                Text("Unblock All", color = CrimsonAlert)
                            }
                        }
                    }
                }
            }
        }

        // Full Statistics & Reports shortcut
        item {
            NetSurfaceCard(cornerRadius = 18.dp) {
                NetActionRow(
                    icon = Icons.Rounded.BarChart,
                    iconTint = IndigoWifi,
                    title = "Full Statistics & Charts",
                    subtitle = "Compare usage by day, network, or app with custom ranges",
                    onClick = onOpenStats
                )
            }
        }

        // Backup & Restore (grouped list)
        item { NetSectionHeader(title = "Backup & Restore") }
        item {
            NetSurfaceCard(cornerRadius = 18.dp) {
                if (backupOperation != null) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text(
                            if (backupOperation == BackupOperation.RESTORING) "Restoring backup — keep NetScope open."
                            else "Creating backup — keep NetScope open.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    NetHairlineDivider()
                }
                NetActionRow(
                    icon = Icons.Rounded.Save,
                    iconTint = CyanDownload,
                    title = "Save backup to storage",
                    subtitle = "Full copy of networks, sessions, history & limits",
                    enabled = backupOperation == null,
                    onClick = {
                        backupLauncher.launch(BackupNaming.suggestedBackupFileName(System.currentTimeMillis()))
                    }
                )
                NetHairlineDivider(startIndent = 60.dp)
                NetActionRow(
                    icon = Icons.Rounded.Restore,
                    iconTint = AmberMobile,
                    title = "Restore from backup file",
                    subtitle = "Loads a .db file and restarts NetScope",
                    enabled = backupOperation == null,
                    onClick = { restoreLauncher.launch(arrayOf("application/octet-stream", "application/x-sqlite3", "*/*")) }
                )
                NetHairlineDivider(startIndent = 60.dp)
                NetActionRow(
                    icon = Icons.Rounded.Share,
                    iconTint = EmeraldUpload,
                    title = "Share backup file",
                    subtitle = "Send your database backup to another app",
                    enabled = backupOperation == null,
                    onClick = viewModel::createBackup
                )
            }
        }

        // Export CSV (grouped list)
        item { NetSectionHeader(title = "Export CSV") }
        item {
            NetSurfaceCard(cornerRadius = 18.dp) {
                NetActionRow(
                    icon = Icons.Rounded.Description,
                    iconTint = CyanDownload,
                    title = "App usage report",
                    subtitle = "Spreadsheet export (not restorable)",
                    onClick = viewModel::exportAppsCsv
                )
                NetHairlineDivider(startIndent = 60.dp)
                NetActionRow(
                    icon = Icons.Rounded.Description,
                    iconTint = IndigoWifi,
                    title = "Network usage report",
                    subtitle = "Per-SSID & mobile totals CSV",
                    onClick = viewModel::exportNetworksCsv
                )
                NetHairlineDivider(startIndent = 60.dp)
                NetActionRow(
                    icon = Icons.Rounded.Description,
                    iconTint = EmeraldUpload,
                    title = "Sessions log report",
                    subtitle = "Connection start/end history CSV",
                    onClick = viewModel::exportSessionsCsv
                )
            }
        }

        // Permissions & Updates (grouped list)
        item { NetSectionHeader(title = "System & Updates") }
        item {
            NetSurfaceCard(cornerRadius = 18.dp) {
                NetActionRow(
                    icon = Icons.Rounded.Checklist,
                    iconTint = EmeraldUpload,
                    title = "Permission checklist",
                    subtitle = "Review onboarding & SSID access setup",
                    onClick = onOpenOnboarding
                )
                NetHairlineDivider(startIndent = 60.dp)
                NetActionRow(
                    icon = Icons.Rounded.DataUsage,
                    iconTint = CyanDownload,
                    title = "Usage Access settings",
                    subtitle = "Required for per-app byte counters",
                    onClick = { context.startActivity(PermissionHelper.usageAccessSettingsIntent(context)) }
                )
                NetHairlineDivider(startIndent = 60.dp)
                NetActionRow(
                    icon = Icons.Rounded.LocationOn,
                    iconTint = IndigoWifi,
                    title = "App Location settings",
                    subtitle = "Needed for background Wi-Fi SSID names",
                    onClick = { context.startActivity(PermissionHelper.appSettingsIntent(context)) }
                )
                NetHairlineDivider(startIndent = 60.dp)
                NetActionRow(
                    icon = Icons.Rounded.BatteryChargingFull,
                    iconTint = AmberMobile,
                    title = "Unrestricted battery",
                    subtitle = "Prevents background monitor from closing",
                    onClick = { context.startActivity(PermissionHelper.batteryOptimizationIntent(context)) }
                )
                NetHairlineDivider(startIndent = 60.dp)
                NetActionRow(
                    icon = Icons.Rounded.SystemUpdate,
                    iconTint = MaterialTheme.colorScheme.primary,
                    title = "Check for updates",
                    subtitle = "Installed: v${com.netscope.watcher.BuildConfig.VERSION_NAME.substringBefore("-debug")}",
                    onClick = viewModel::checkForUpdatesNow
                )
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
