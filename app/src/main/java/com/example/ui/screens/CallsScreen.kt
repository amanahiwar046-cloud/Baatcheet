package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.filled.AddIcCall
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.CallDirection
import com.example.data.CallFilter
import com.example.data.CallType
import com.example.data.Formatters
import com.example.data.local.CallLogEntity
import com.example.data.local.ContactEntity
import com.example.network.NetworkStatus
import com.example.ui.components.ContactAvatar
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalChatPalette

@Composable
fun CallsScreen(
    callLogs: List<CallLogEntity>,
    contacts: List<ContactEntity>,
    selectedFilter: CallFilter,
    networkStatus: NetworkStatus,
    strictOfflineMode: Boolean,
    onFilterSelected: (CallFilter) -> Unit,
    onStartCall: (contactId: String, callType: CallType) -> Unit,
    onClearCallLogs: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showNewCallDialog by remember { mutableStateOf(false) }
    val palette = LocalChatPalette.current

    val filteredLogs = remember(callLogs, selectedFilter) {
        callLogs.filter { log ->
            when (selectedFilter) {
                CallFilter.ALL -> true
                CallFilter.MISSED -> log.direction == CallDirection.MISSED.name
                CallFilter.VIDEO -> log.callType == CallType.VIDEO.name
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showNewCallDialog = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.testTag("new_call_fab")
            ) {
                Icon(Icons.Filled.AddIcCall, contentDescription = "Start new call")
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding())
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Calls",
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Text(
                        text = if (!strictOfflineMode && networkStatus.isOnline) {
                            "Internet (${networkStatus.transportLabel}) & Wi-Fi Direct ready"
                        } else {
                            "Offline Wi-Fi Direct / LAN voice & video calls"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (callLogs.isNotEmpty()) {
                    IconButton(
                        onClick = onClearCallLogs,
                        modifier = Modifier.testTag("clear_call_logs_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteSweep,
                            contentDescription = "Clear call history"
                        )
                    }
                }
            }

            // Transport status card
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (!strictOfflineMode && networkStatus.isOnline) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                } else {
                    MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = if (!strictOfflineMode && networkStatus.isOnline) Icons.Filled.Wifi else Icons.Filled.WifiTethering,
                        contentDescription = null,
                        tint = if (!strictOfflineMode && networkStatus.isOnline) MaterialTheme.colorScheme.onPrimaryContainer
                        else MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = if (!strictOfflineMode && networkStatus.isOnline) {
                            "Hybrid Calling Active · Uses ${networkStatus.transportLabel} or Local IP"
                        } else {
                            "Offline Calling · Direct UDP audio over Wi-Fi Direct (port 45889)"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = if (!strictOfflineMode && networkStatus.isOnline) MaterialTheme.colorScheme.onPrimaryContainer
                        else MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            // Filter chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CallFilter.entries.forEach { filter ->
                    FilterChip(
                        selected = filter == selectedFilter,
                        onClick = { onFilterSelected(filter) },
                        label = { Text(filter.label, style = MaterialTheme.typography.labelMedium) },
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.testTag("call_filter_${filter.name.lowercase()}")
                    )
                }
            }

            if (filteredLogs.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(64.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.Call,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Text("No calls yet", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Tap the call button to make a voice or video call online or offline.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 6.dp, bottom = 96.dp)
                ) {
                    items(filteredLogs, key = { it.id }) { log ->
                        CallLogRow(
                            log = log,
                            onCallBack = {
                                val type = runCatching { CallType.valueOf(log.callType) }.getOrDefault(CallType.VOICE)
                                onStartCall(log.contactId, type)
                            }
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 80.dp, end = 16.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
                        )
                    }
                }
            }
        }
    }

    if (showNewCallDialog) {
        AlertDialog(
            onDismissRequest = { showNewCallDialog = false },
            title = { Text("Start Voice or Video Call") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (contacts.isEmpty()) {
                        Text(
                            text = "Add a contact from the Chats tab first.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    } else {
                        contacts.forEach { contact ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ContactAvatar(
                                    name = contact.displayName,
                                    accentIndex = contact.accentIndex,
                                    size = 40.dp,
                                    isOnline = contact.isOnline
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = contact.displayName,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (contact.hostIp.isNotBlank()) contact.hostIp else "Local preview / P2P",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        showNewCallDialog = false
                                        onStartCall(contact.id, CallType.VOICE)
                                    }
                                ) {
                                    Icon(Icons.Filled.Call, contentDescription = "Voice call ${contact.displayName}", tint = MaterialTheme.colorScheme.primary)
                                }
                                IconButton(
                                    onClick = {
                                        showNewCallDialog = false
                                        onStartCall(contact.id, CallType.VIDEO)
                                    }
                                ) {
                                    Icon(Icons.Filled.Videocam, contentDescription = "Video call ${contact.displayName}", tint = palette.readTick)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showNewCallDialog = false }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun CallLogRow(
    log: CallLogEntity,
    onCallBack: () -> Unit
) {
    val palette = LocalChatPalette.current
    val direction = runCatching { CallDirection.valueOf(log.direction) }.getOrDefault(CallDirection.OUTGOING)
    val isVideo = log.callType == CallType.VIDEO.name
    val isMissed = direction == CallDirection.MISSED

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onCallBack)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("call_log_row_${log.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ContactAvatar(
            name = log.contactName,
            accentIndex = log.accentIndex,
            size = 50.dp,
            showOnlineDot = false
        )
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = log.contactName,
                style = MaterialTheme.typography.titleMedium,
                color = if (isMissed) palette.danger else MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(3.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = when (direction) {
                        CallDirection.OUTGOING -> Icons.AutoMirrored.Filled.CallMade
                        CallDirection.INCOMING -> Icons.AutoMirrored.Filled.CallReceived
                        CallDirection.MISSED -> Icons.AutoMirrored.Filled.CallMissed
                    },
                    contentDescription = direction.name,
                    tint = if (isMissed) palette.danger else palette.readTick,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = buildString {
                        append(Formatters.formatChatListTime(log.timestamp))
                        if (log.durationSeconds > 0) {
                            append(" · ${Formatters.formatDuration(log.durationSeconds * 1000L)}")
                        } else if (log.statusLabel.isNotBlank()) {
                            append(" · ${log.statusLabel}")
                        }
                    },
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Normal),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        IconButton(onClick = onCallBack) {
            Icon(
                imageVector = if (isVideo) Icons.Filled.Videocam else Icons.Filled.Call,
                contentDescription = if (isVideo) "Video call back" else "Voice call back",
                tint = MaterialTheme.colorScheme.primary
            )
        }
    }
}
