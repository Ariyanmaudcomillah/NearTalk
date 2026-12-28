package com.example.online.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.online.OnlineAdminUiState
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.BrandTeal
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.EmeraldSuccess

@Composable
fun OnlineAdminScreen(
    adminUid: String,
    uiState: OnlineAdminUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onCleanExpired: () -> Unit,
    onWipeLegacy: () -> Unit,
    onUpdateReportStatus: (String, String) -> Unit,
    onUpdateUserStatus: (String, String) -> Unit,
    onDeleteModerationEvent: (String) -> Unit,
    onSaveSettings: (Int, Int, Int, Int) -> Unit,
    onClearMessages: () -> Unit,
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var wipeStep by remember { mutableIntStateOf(0) } // 0=hidden, 1=first confirm, 2=second confirm

    LaunchedEffect(Unit) { onRefresh() }

    val kpis = uiState.snapshot.kpis

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(vertical = 8.dp),
    ) {
        // Header + Top Actions
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("admin_back_btn")) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Text("Admin Panel", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            IconButton(onClick = onRefresh, modifier = Modifier.testTag("admin_refresh_btn")) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Refresh")
            }
        }

        // Top maintenance actions
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = onCleanExpired,
                modifier = Modifier.weight(1f).testTag("admin_clean_expired_btn"),
            ) {
                Icon(Icons.Rounded.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Clean 7+ Days", maxLines = 1)
            }
            Button(
                onClick = { wipeStep = 1 },
                colors = ButtonDefaults.buttonColors(containerColor = CrimsonError),
                modifier = Modifier.weight(1f).testTag("admin_wipe_legacy_btn"),
            ) {
                Icon(Icons.Rounded.DeleteForever, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Wipe Legacy", maxLines = 1)
            }
        }

        if (uiState.isLoading) {
            Row(modifier = Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.Center) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp), color = BrandTeal)
            }
        }
        uiState.statusMessage?.let { msg ->
            Surface(color = EmeraldSuccess.copy(alpha = 0.14f), modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                Row(modifier = Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(msg, color = EmeraldSuccess, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                    TextButton(onClick = onClearMessages) { Text("OK") }
                }
            }
        }
        uiState.errorMessage?.let { msg ->
            Surface(color = CrimsonError.copy(alpha = 0.14f), modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                Row(modifier = Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(msg, color = CrimsonError, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                    TextButton(onClick = onClearMessages) { Text("OK") }
                }
            }
        }

        // 6 KPI Counts
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                KpiCard("Total Users", kpis.totalUsers, Modifier.weight(1f))
                KpiCard("Active Users", kpis.activeUsers, Modifier.weight(1f))
                KpiCard("Queue", kpis.waitingQueueCount, Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                KpiCard("Active Chats", kpis.activeChatsCount, Modifier.weight(1f))
                KpiCard("Pending Reports", kpis.pendingReportsCount, Modifier.weight(1f))
                KpiCard("Mod Events", kpis.moderationEventsCount, Modifier.weight(1f))
            }
        }

        // 4 Tabs
        val tabs = listOf("Reports", "Users", "Mod Events", "Settings")
        TabRow(selectedTabIndex = selectedTab) {
            tabs.forEachIndexed { idx, title ->
                Tab(
                    selected = selectedTab == idx,
                    onClick = { selectedTab = idx },
                    text = { Text(title, maxLines = 1) },
                )
            }
        }

        when (selectedTab) {
            0 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(uiState.snapshot.reports, key = { it.id }) { rep ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("${rep.reason.uppercase()} • ${rep.status}", fontWeight = FontWeight.Bold)
                                Text("Target: ${rep.reportedUserId.take(12)} • Chat: ${rep.chatId.take(12)}", style = MaterialTheme.typography.labelSmall)
                                if (rep.details.isNotBlank()) Text(rep.details, style = MaterialTheme.typography.bodySmall)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf("reviewed", "resolved", "dismissed").forEach { st ->
                                        FilterChip(
                                            selected = rep.status == st,
                                            onClick = { onUpdateReportStatus(rep.id, st) },
                                            label = { Text(st) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            1 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(uiState.snapshot.users, key = { it.userId }) { u ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(u.displayLabel, fontWeight = FontWeight.Bold)
                                Text("Warnings: ${u.warningCount} • Status: ${u.accountStatus}", style = MaterialTheme.typography.labelSmall)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf("active", "restricted", "banned").forEach { st ->
                                        FilterChip(
                                            selected = u.accountStatus == st,
                                            enabled = u.userId != adminUid || st == "active",
                                            onClick = { onUpdateUserStatus(u.userId, st) },
                                            label = { Text(st) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            2 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(uiState.snapshot.moderationEvents, key = { it.id }) { ev ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(ev.type, fontWeight = FontWeight.Bold, color = AmberWarning)
                                    Text(ev.reason, style = MaterialTheme.typography.bodySmall)
                                    Text("User: ${ev.userId.take(12)}", style = MaterialTheme.typography.labelSmall)
                                }
                                IconButton(onClick = { onDeleteModerationEvent(ev.id) }) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Delete event", tint = CrimsonError)
                                }
                            }
                        }
                    }
                }
            }
            3 -> {
                val s = uiState.snapshot.settings
                var retention by remember(s.retentionHours) { mutableStateOf(s.retentionHours.toString()) }
                var maxLen by remember(s.maxMessageLength) { mutableStateOf(s.maxMessageLength.toString()) }
                var queueMin by remember(s.queueExpiryMinutes) { mutableStateOf(s.queueExpiryMinutes.toString()) }
                var rateLim by remember(s.rateLimitPerMinute) { mutableStateOf(s.rateLimitPerMinute.toString()) }

                Column(
                    modifier = Modifier.fillMaxSize().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedTextField(retention, { retention = it.filter(Char::isDigit) }, label = { Text("Retention Hours (1-720)") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(maxLen, { maxLen = it.filter(Char::isDigit) }, label = { Text("Max Message Length (100-1000)") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(queueMin, { queueMin = it.filter(Char::isDigit) }, label = { Text("Queue Expiry Minutes (1-60)") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(rateLim, { rateLim = it.filter(Char::isDigit) }, label = { Text("Rate Limit / Minute (5-120)") }, modifier = Modifier.fillMaxWidth())
                    Button(
                        onClick = {
                            onSaveSettings(
                                retention.toIntOrNull() ?: 168,
                                maxLen.toIntOrNull() ?: 500,
                                queueMin.toIntOrNull() ?: 10,
                                rateLim.toIntOrNull() ?: 30,
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = BrandTeal),
                        modifier = Modifier.fillMaxWidth().height(50.dp).testTag("admin_save_settings_btn"),
                    ) {
                        Text("Save Settings", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    // Double Confirmation for Reset / Wipe Legacy Data
    if (wipeStep == 1) {
        AlertDialog(
            onDismissRequest = { wipeStep = 0 },
            title = { Text("Reset / Wipe Legacy Data?", fontWeight = FontWeight.Bold) },
            text = { Text("Step 1 of 2: This will batch-delete waitingQueue, chats, reports, moderationEvents, blocks, friendRequests, friends, publicProfiles, and non-admin users. Your admin account will be kept intact.") },
            confirmButton = {
                Button(
                    onClick = { wipeStep = 2 },
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonError),
                ) {
                    Text("Continue", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { wipeStep = 0 }) { Text("Cancel") }
            },
        )
    } else if (wipeStep == 2) {
        AlertDialog(
            onDismissRequest = { wipeStep = 0 },
            title = { Text("Final Confirmation", fontWeight = FontWeight.Bold, color = CrimsonError) },
            text = { Text("Step 2 of 2: This action cannot be undone. Confirm permanent legacy data wipe?") },
            confirmButton = {
                Button(
                    onClick = {
                        wipeStep = 0
                        onWipeLegacy()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonError),
                    modifier = Modifier.testTag("admin_confirm_wipe_final_btn"),
                ) {
                    Text("Wipe Now", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { wipeStep = 0 }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun KpiCard(label: String, value: Int, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(value.toString(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, color = BrandTeal)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}
