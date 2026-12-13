package com.netscope.watcher.ui.screens.settings

import android.content.Intent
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.netscope.watcher.domain.model.ThemeMode
import com.netscope.watcher.domain.util.BackupNaming
import com.netscope.watcher.domain.util.ByteFormatter
import com.netscope.watcher.ui.permissions.PermissionHelper
import com.netscope.watcher.ui.theme.AmberMobile
import com.netscope.watcher.ui.theme.CrimsonAlert
import com.netscope.watcher.ui.theme.EmeraldUpload
import com.netscope.watcher.ui.viewmodel.SettingsSideEffect
import com.netscope.watcher.ui.viewmodel.SettingsViewModel
import kotlinx.coroutines.flow.collectLatest

@Composable
fun SettingsScreen(
    onOpenOnboarding: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showAddLimitDialog by remember { mutableStateOf(false) }
    var showRestartDialog by remember { mutableStateOf(false) }

    val restoreLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.restoreBackupFromUri(uri)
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
                is SettingsSideEffect.RestartRequiredAfterRestore -> {
                    showRestartDialog = true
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

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text("Settings & Controls", style = MaterialTheme.typography.headlineSmall)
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
                    Text("Appearance", style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = state.themeMode == mode,
                                onClick = { viewModel.setThemeMode(mode) },
                                label = { Text(mode.label) }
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
                            Text("Display active SSID and speed in status bar", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = state.liveNotificationEnabled,
                            onCheckedChange = viewModel::setLiveNotification
                        )
                    }

                    Text("Accounting Poll Cadence", style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(15, 30, 60, 120).forEach { sec ->
                            FilterChip(
                                selected = state.pollingIntervalSeconds == sec,
                                onClick = { viewModel.setPollingInterval(sec) },
                                label = { Text("${sec}s") }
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
                    shape = RoundedCornerShape(10.dp)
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
                                    onCheckedChange = { viewModel.toggleLimit(limit.id, it) }
                                )
                                IconButton(onClick = { viewModel.deleteLimit(limit.id) }) {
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

        // Export & Local Backup
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Export & Local Backup", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "All telemetry stays 100% local on your device. No account or cloud sync required.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "Backup DB opens the system file picker so you can save the database anywhere you like — Downloads, Documents, an SD card, or another app's folder.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(onClick = viewModel::exportAppsCsv, modifier = Modifier.fillMaxWidth()) {
                        Text("Export Application Usage (CSV)")
                    }
                    OutlinedButton(onClick = viewModel::exportNetworksCsv, modifier = Modifier.fillMaxWidth()) {
                        Text("Export Per-SSID Network Usage (CSV)")
                    }
                    OutlinedButton(onClick = viewModel::exportSessionsCsv, modifier = Modifier.fillMaxWidth()) {
                        Text("Export Historical Session Report (CSV)")
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                backupLauncher.launch(
                                    BackupNaming.suggestedBackupFileName(System.currentTimeMillis())
                                )
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Backup DB")
                        }
                        OutlinedButton(
                            onClick = { restoreLauncher.launch(arrayOf("*/*")) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Restore DB")
                        }
                    }
                    TextButton(
                        onClick = viewModel::createBackup,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Share Backup File Instead", style = MaterialTheme.typography.bodySmall)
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
                    OutlinedButton(onClick = onOpenOnboarding, modifier = Modifier.fillMaxWidth()) {
                        Text("Review Permission Onboarding Checklist")
                    }
                    OutlinedButton(
                        onClick = { context.startActivity(PermissionHelper.usageAccessSettingsIntent(context)) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Open Android Usage Access Settings")
                    }
                    OutlinedButton(
                        onClick = { context.startActivity(PermissionHelper.appSettingsIntent(context)) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Open App Location Settings (Background SSID)")
                    }
                    OutlinedButton(
                        onClick = { context.startActivity(PermissionHelper.batteryOptimizationIntent(context)) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Allow Unrestricted Battery Usage")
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

    if (showRestartDialog) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Backup Restored") },
            text = { Text("NetScope restored your local database backup. Restart the app now to reload all historical records cleanly.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)
                        if (launchIntent != null) {
                            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                            context.startActivity(launchIntent)
                        }
                        Runtime.getRuntime().exit(0)
                    }
                ) {
                    Text("Restart Now")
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
                            text = { Text("All Networks (Monthly Total)") },
                            onClick = {
                                selectedNetId = null
                                selectedNetLabel = "All Networks (Monthly)"
                                netExpanded = false
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Mobile Data Total") },
                            onClick = {
                                selectedNetId = null
                                selectedNetLabel = "Mobile Data"
                                netExpanded = false
                            }
                        )
                        state.networks.forEach { net ->
                            DropdownMenuItem(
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
                            text = { Text("All Applications") },
                            onClick = {
                                selectedAppId = null
                                selectedAppLabel = "All Apps"
                                appExpanded = false
                            }
                        )
                        state.apps.take(40).forEach { app ->
                            DropdownMenuItem(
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
                }
            ) {
                Text("Save Limit")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
