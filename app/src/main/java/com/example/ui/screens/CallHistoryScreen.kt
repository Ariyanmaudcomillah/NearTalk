package com.example.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMade
import androidx.compose.material.icons.automirrored.rounded.CallMissed
import androidx.compose.material.icons.automirrored.rounded.CallReceived
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.bluetooth.ConnectedPeer
import com.example.bluetooth.ConnectionState
import com.example.data.local.entities.CallHistoryEntity
import com.example.data.local.entities.CallHistoryStatus
import com.example.data.local.entities.CallType
import com.example.ui.components.EmptyStateCard
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.CrimsonSoft
import com.example.ui.theme.EmeraldSoft
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.MintSoft
import com.example.ui.viewmodel.CallHistoryFilter
import com.example.util.DateTimeUtils
import com.example.util.LocalAppStrings

@Composable
fun CallHistoryScreen(
    calls: List<CallHistoryEntity>,
    selectedFilter: CallHistoryFilter,
    connectedPeer: ConnectedPeer?,
    connectedPeers: List<ConnectedPeer>,
    connectionState: ConnectionState,
    onSelectFilter: (CallHistoryFilter) -> Unit,
    onDeleteCall: (String) -> Unit,
    onClearAll: () -> Unit,
    onStartVoiceCall: (String) -> Unit,
    onOpenNearby: () -> Unit,
) {
    val strings = LocalAppStrings.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .testTag("call_history_screen"),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp),
            contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp),
        ) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = strings.navCalls,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    if (calls.isNotEmpty()) {
                        TextButton(onClick = onClearAll) {
                            Text(strings.clearAll)
                        }
                    }
                }
            }

            if (calls.isNotEmpty() || selectedFilter != CallHistoryFilter.ALL) {
                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(CallHistoryFilter.entries) { filter ->
                            FilterChip(
                                selected = selectedFilter == filter,
                                onClick = { onSelectFilter(filter) },
                                shape = RoundedCornerShape(999.dp),
                                label = { Text(filter.label) },
                            )
                        }
                    }
                }
            }

            if (calls.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Rounded.History,
                        title = strings.noCallsTitle,
                        subtitle = strings.noCallsSubtitle,
                        actionLabel = strings.scanNearby,
                        onAction = onOpenNearby,
                    )
                }
            } else {
                items(calls, key = { it.id }) { call ->
                    val canCallConnected =
                        connectedPeers.any { it.deviceId == call.remoteDeviceId } ||
                            (connectionState == ConnectionState.CONNECTED &&
                                connectedPeer?.deviceId == call.remoteDeviceId)
                    CallHistoryRow(
                        call = call,
                        canCallNow = canCallConnected,
                        onCallNow = { onStartVoiceCall(call.remoteDeviceId) },
                        onDelete = { onDeleteCall(call.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun CallHistoryRow(
    call: CallHistoryEntity,
    canCallNow: Boolean,
    onCallNow: () -> Unit,
    onDelete: () -> Unit,
) {
    val isMissedOrRejected = call.callStatus == CallHistoryStatus.MISSED ||
        call.callStatus == CallHistoryStatus.REJECTED ||
        call.callStatus == CallHistoryStatus.FAILED

    val (icon, bg, fg) = when {
        isMissedOrRejected && call.callType == CallType.INCOMING -> Triple(
            Icons.AutoMirrored.Rounded.CallMissed,
            CrimsonSoft,
            CrimsonError,
        )
        call.callType == CallType.INCOMING -> Triple(
            Icons.AutoMirrored.Rounded.CallReceived,
            EmeraldSoft,
            EmeraldSuccess,
        )
        else -> Triple(
            Icons.AutoMirrored.Rounded.CallMade,
            MintSoft,
            MaterialTheme.colorScheme.primary,
        )
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = CircleShape,
                color = bg,
                modifier = Modifier.size(48.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = fg,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = call.remoteDisplayName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                val statusLabel = when (call.callStatus) {
                    CallHistoryStatus.COMPLETED -> DateTimeUtils.formatCallDuration(call.duration)
                    CallHistoryStatus.MISSED -> "Missed"
                    CallHistoryStatus.REJECTED -> "Declined"
                    CallHistoryStatus.FAILED -> "Lost"
                }
                Text(
                    text = "${DateTimeUtils.formatFullDateTime(call.startTime)} • $statusLabel",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isMissedOrRejected) CrimsonError else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (canCallNow) {
                IconButton(onClick = onCallNow, modifier = Modifier.size(44.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Call,
                        contentDescription = "Call again",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(44.dp)) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Remove call log entry",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        HorizontalDivider(
            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
            modifier = Modifier.padding(start = 82.dp, end = 20.dp),
        )
    }
}
