package com.netscope.admin.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Feedback
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.netscope.admin.data.AppInstallRow
import com.netscope.admin.data.BreakdownEntry
import com.netscope.admin.data.FeedbackRow
import com.netscope.admin.ui.theme.AmberAccent
import com.netscope.admin.ui.theme.CrimsonAccent
import com.netscope.admin.ui.theme.CyanAccent
import com.netscope.admin.ui.theme.EmeraldAccent
import com.netscope.admin.ui.theme.IndigoAccent
import java.time.Duration
import java.time.Instant

enum class AdminTab(val label: String, val icon: ImageVector) {
    OVERVIEW("Overview", Icons.Rounded.Dashboard),
    DEVICES("Devices", Icons.Rounded.Devices),
    FEEDBACK("Feedback", Icons.Rounded.Feedback)
}

@Composable
fun AdminLoginScreen(
    state: AdminUiState,
    onSignIn: (String, String, String, String) -> Unit
) {
    var supabaseUrl by rememberSaveable(state.session.supabaseUrl) {
        mutableStateOf(state.session.supabaseUrl)
    }
    var anonKey by rememberSaveable(state.session.anonKey) {
        mutableStateOf(state.session.anonKey)
    }
    var email by rememberSaveable(state.session.email) {
        mutableStateOf(state.session.email)
    }
    var password by rememberSaveable { mutableStateOf("") }
    var showServerFields by rememberSaveable {
        mutableStateOf(state.session.supabaseUrl.isBlank() || state.session.anonKey.isBlank())
    }

    Scaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Spacer(Modifier.height(12.dp))
            Text("NetScope Admin", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(
                "Sign in with your Supabase admin account to view opted-in installs, device/OS/country stats, and user feedback.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            TextButton(onClick = { showServerFields = !showServerFields }) {
                Text(if (showServerFields) "Hide Supabase Server Config" else "Configure Supabase Server")
            }

            if (showServerFields) {
                OutlinedTextField(
                    value = supabaseUrl,
                    onValueChange = { supabaseUrl = it },
                    label = { Text("Supabase Project URL") },
                    placeholder = { Text("https://xxxx.supabase.co") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = anonKey,
                    onValueChange = { anonKey = it },
                    label = { Text("Supabase Anon Public Key") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                label = { Text("Admin Email") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("Password") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth()
            )

            state.error?.let { err ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = CrimsonAccent.copy(alpha = 0.14f)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = err,
                        color = CrimsonAccent,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            Button(
                enabled = !state.isSigningIn &&
                    email.isNotBlank() &&
                    password.isNotBlank() &&
                    supabaseUrl.isNotBlank() &&
                    anonKey.isNotBlank(),
                onClick = { onSignIn(supabaseUrl, anonKey, email, password) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                if (state.isSigningIn) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    Text("Sign In")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminDashboardShell(
    state: AdminUiState,
    onRefresh: () -> Unit,
    onSignOut: () -> Unit,
    onSearchDevice: (String) -> Unit,
    onSelectFeedbackFilter: (String) -> Unit,
    onUpdateFeedbackStatus: (Long, String) -> Unit,
    onClearMessage: () -> Unit
) {
    var selectedTab by rememberSaveable { mutableStateOf(AdminTab.OVERVIEW) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.statusMessage) {
        state.statusMessage?.let {
            snackbarHostState.showSnackbar(it)
            onClearMessage()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("NetScope Admin", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        if (state.session.email.isNotBlank()) {
                            Text(
                                state.session.email,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = onRefresh, enabled = !state.isLoading) {
                        if (state.isLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Refresh", tint = CyanAccent)
                        }
                    }
                    IconButton(onClick = onSignOut) {
                        Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = "Sign Out")
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                AdminTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = selectedTab == tab,
                        onClick = { selectedTab = tab },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = {
                            val label = if (tab == AdminTab.FEEDBACK && state.summary.openFeedback > 0) {
                                "Feedback (${state.summary.openFeedback})"
                            } else {
                                tab.label
                            }
                            Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    )
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(padding)
        ) {
            state.error?.let { err ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = CrimsonAccent.copy(alpha = 0.14f)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = err,
                        color = CrimsonAccent,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            when (selectedTab) {
                AdminTab.OVERVIEW -> OverviewTab(state)
                AdminTab.DEVICES -> DevicesTab(state, onSearchDevice)
                AdminTab.FEEDBACK -> FeedbackTab(state, onSelectFeedbackFilter, onUpdateFeedbackStatus)
            }
        }
    }
}

@Composable
private fun OverviewTab(state: AdminUiState) {
    val s = state.summary
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                KpiCard("Total Installs", s.totalInstalls.toString(), CyanAccent, Modifier.weight(1f))
                KpiCard("Active 24h", s.active24h.toString(), EmeraldAccent, Modifier.weight(1f))
            }
        }
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                KpiCard("Active 7d", s.active7d.toString(), IndigoAccent, Modifier.weight(1f))
                KpiCard("Active 30d", s.active30d.toString(), AmberAccent, Modifier.weight(1f))
            }
        }
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                KpiCard("Open Feedback", s.openFeedback.toString(), CrimsonAccent, Modifier.weight(1f))
                KpiCard("Total Feedback", s.totalFeedback.toString(), MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
            }
        }
        item { BreakdownCard("App Versions", s.byVersion, CyanAccent) }
        item { BreakdownCard("Countries (Locale)", s.byCountry, EmeraldAccent) }
        item { BreakdownCard("Timezones", s.byTimezone, IndigoAccent) }
        item { BreakdownCard("Android OS Versions", s.byAndroid, AmberAccent) }
        item { BreakdownCard("Top Devices", s.byDevice, CyanAccent) }
    }
}

@Composable
private fun DevicesTab(
    state: AdminUiState,
    onSearch: (String) -> Unit
) {
    val q = state.deviceSearch.trim().lowercase()
    val filtered = remember(state.installs, q) {
        if (q.isEmpty()) state.installs
        else state.installs.filter { row ->
            row.deviceDisplayName.lowercase().contains(q) ||
                row.appVersion.lowercase().contains(q) ||
                row.countryCode.lowercase().contains(q) ||
                row.timezone.lowercase().contains(q) ||
                row.androidRelease.lowercase().contains(q)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            OutlinedTextField(
                value = state.deviceSearch,
                onValueChange = onSearch,
                placeholder = { Text("Search device, OS, version, country...") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (state.deviceSearch.isNotEmpty()) {
                        IconButton(onClick = { onSearch("") }) {
                            Icon(Icons.Rounded.Clear, contentDescription = "Clear")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (filtered.isEmpty()) {
            item {
                EmptyCard(
                    title = "No opted-in devices yet",
                    body = "Devices appear here once users enable 'Share Anonymous Diagnostics' in NetScope Settings."
                )
            }
        } else {
            items(filtered, key = { it.installId }) { row ->
                DeviceRowCard(row)
            }
        }
    }
}

@Composable
private fun FeedbackTab(
    state: AdminUiState,
    onSelectFilter: (String) -> Unit,
    onUpdateStatus: (Long, String) -> Unit
) {
    val filters = listOf("ALL", "OPEN", "BUG", "FEATURE", "GENERAL", "RESOLVED")
    val filtered = remember(state.feedback, state.feedbackFilter) {
        when (state.feedbackFilter) {
            "ALL" -> state.feedback
            "OPEN", "REVIEWED", "RESOLVED" -> state.feedback.filter { it.status == state.feedbackFilter }
            else -> state.feedback.filter { it.category == state.feedbackFilter }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                filters.forEach { f ->
                    FilterChip(
                        selected = state.feedbackFilter == f,
                        onClick = { onSelectFilter(f) },
                        label = { Text(f) }
                    )
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                EmptyCard(
                    title = "No feedback items",
                    body = "Messages submitted from NetScope Settings → Send Feedback will appear here."
                )
            }
        } else {
            items(filtered, key = { it.id }) { row ->
                FeedbackRowCard(row = row, onUpdateStatus = { newStatus -> onUpdateStatus(row.id, newStatus) })
            }
        }
    }
}

@Composable
private fun KpiCard(title: String, value: String, accent: Color, modifier: Modifier = Modifier) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = accent)
        }
    }
}

@Composable
private fun BreakdownCard(title: String, entries: List<BreakdownEntry>, accent: Color) {
    val maxCount = entries.maxOfOrNull { it.count }?.coerceAtLeast(1) ?: 1
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            if (entries.isEmpty()) {
                Text("No data yet", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                entries.forEach { entry ->
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                text = entry.label,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = entry.count.toString(),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = accent
                            )
                        }
                        LinearProgressIndicator(
                            progress = { (entry.count.toFloat() / maxCount.toFloat()).coerceIn(0f, 1f) },
                            color = accent,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp))
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DeviceRowCard(row: AppInstallRow) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    row.deviceDisplayName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Pill("v${row.appVersion}", CyanAccent)
            }
            Text(
                text = "Android ${row.androidRelease} (SDK ${row.androidSdk})  •  ${row.countryCode.ifBlank { "??" }}  •  ${row.timezone.ifBlank { "Unknown" }}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "Last seen: ${relativeTime(row.lastSeenAt)}  •  First: ${relativeTime(row.firstSeenAt)}  •  Pings: ${row.pingCount}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun FeedbackRowCard(
    row: FeedbackRow,
    onUpdateStatus: (String) -> Unit
) {
    val statusColor = when (row.status) {
        "RESOLVED" -> EmeraldAccent
        "REVIEWED" -> AmberAccent
        else -> CrimsonAccent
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
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Pill(row.category, IndigoAccent)
                    Pill(row.status, statusColor)
                    row.rating?.let { stars ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Star, contentDescription = null, tint = AmberAccent, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(2.dp))
                            Text(stars.toString(), style = MaterialTheme.typography.labelSmall, color = AmberAccent)
                        }
                    }
                }
                Text(relativeTime(row.createdAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(row.message, style = MaterialTheme.typography.bodyMedium)
            val meta = listOfNotNull(
                row.appVersion?.let { "v$it" },
                row.deviceModel,
                row.androidRelease?.let { "Android $it" },
                row.countryCode,
                row.timezone
            ).joinToString(" • ")
            if (meta.isNotBlank()) {
                Text(meta, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("OPEN", "REVIEWED", "RESOLVED").forEach { st ->
                    FilterChip(
                        selected = row.status == st,
                        onClick = { onUpdateStatus(st) },
                        label = { Text(st, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
        }
    }
}

@Composable
private fun Pill(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(color.copy(alpha = 0.16f))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(text, style = MaterialTheme.typography.labelSmall, color = color, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun EmptyCard(title: String, body: String) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun relativeTime(iso: String): String {
    if (iso.isBlank()) return "—"
    return runCatching {
        val instant = Instant.parse(iso)
        val dur = Duration.between(instant, Instant.now())
        val mins = dur.toMinutes()
        when {
            mins < 1 -> "just now"
            mins < 60 -> "${mins}m ago"
            dur.toHours() < 24 -> "${dur.toHours()}h ago"
            else -> "${dur.toDays()}d ago"
        }
    }.getOrDefault(iso.take(10))
}
