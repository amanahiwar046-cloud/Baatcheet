package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.AirplanemodeActive
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PriorityHigh
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.Formatters
import com.example.data.MediaType
import com.example.data.NearbyPeer
import com.example.data.QueueFilter
import com.example.data.QueueState
import com.example.data.local.QueueItemEntity
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalChatPalette

private data class QueueSummaryPartition(
    val pending: List<QueueItemEntity>,
    val failed: List<QueueItemEntity>,
    val sent: List<QueueItemEntity>,
    val totalPendingBytes: Long
)

@Composable
fun QueueScreen(
    queueItems: List<QueueItemEntity>,
    selectedFilter: QueueFilter,
    discoveredPeers: List<NearbyPeer>,
    strictOfflineMode: Boolean,
    isServerRunning: Boolean,
    isScanning: Boolean,
    localIpAddress: String,
    transportStatus: String,
    isBusy: Boolean,
    onFilterSelected: (QueueFilter) -> Unit,
    onToggleOfflineMode: (Boolean) -> Unit,
    onScanNearby: () -> Unit,
    onAddPeer: (NearbyPeer) -> Unit,
    onRetryItem: (String) -> Unit,
    onBoostPriority: (String) -> Unit,
    onRetryAll: () -> Unit,
    onSimulateLocalFlush: () -> Unit,
    onRemoveItem: (String) -> Unit,
    onClearCompleted: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalChatPalette.current
    val (pendingItems, failedItems, sentItems, totalPendingBytes) = remember(queueItems) {
        val pending = queueItems.filter {
            it.state == QueueState.WAITING_PEER.name ||
                it.state == QueueState.PENDING.name ||
                it.state == QueueState.RETRYING.name
        }
        val failed = queueItems.filter { it.state == QueueState.FAILED.name }
        val sent = queueItems.filter { it.state == QueueState.SENT.name }
        val bytes = pending.sumOf { it.payloadBytes } + failed.sumOf { it.payloadBytes }
        QueueSummaryPartition(pending, failed, sent, bytes)
    }
    val filteredItems = remember(queueItems, pendingItems, failedItems, sentItems, selectedFilter) {
        when (selectedFilter) {
            QueueFilter.ALL -> queueItems
            QueueFilter.PENDING -> pendingItems
            QueueFilter.FAILED -> failedItems
            QueueFilter.SENT -> sentItems
        }
    }

    val permissionToRequest = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.NEARBY_WIFI_DEVICES
    } else {
        Manifest.permission.ACCESS_FINE_LOCATION
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) onScanNearby()
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column {
                Text(
                    text = "Offline Queue",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Smart delivery queue & nearby Wi-Fi Direct discovery",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Connectivity & P2P card
        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (strictOfflineMode) MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f)
                    else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (strictOfflineMode) Icons.Filled.AirplanemodeActive
                                    else Icons.Filled.WifiTethering,
                                    contentDescription = null,
                                    tint = if (strictOfflineMode) MaterialTheme.colorScheme.tertiary
                                    else MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (strictOfflineMode) "Strict Offline Mode" else if (isServerRunning) "Nearby P2P Listening" else "P2P Initializing",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = transportStatus,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Switch(
                            checked = strictOfflineMode,
                            onCheckedChange = onToggleOfflineMode,
                            modifier = Modifier.testTag("strict_offline_switch")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "My Local IP (port 45888)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = localIpAddress,
                                style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMono)
                            )
                        }
                        FilledTonalButton(
                            onClick = { permissionLauncher.launch(permissionToRequest) },
                            enabled = !strictOfflineMode && !isScanning,
                            modifier = Modifier.testTag("scan_nearby_button")
                        ) {
                            if (isScanning) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.Radar,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(if (isScanning) "Scanning…" else "Scan Nearby")
                        }
                    }
                }
            }
        }

        // Queue stats strip
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                QueueStatCard(
                    label = "Pending",
                    value = pendingItems.size.toString(),
                    accent = palette.queuedAmber,
                    modifier = Modifier.weight(1f)
                )
                QueueStatCard(
                    label = "Failed",
                    value = failedItems.size.toString(),
                    accent = palette.danger,
                    modifier = Modifier.weight(1f)
                )
                QueueStatCard(
                    label = "Payload",
                    value = Formatters.formatBytes(totalPendingBytes),
                    accent = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Batch actions
        if (pendingItems.isNotEmpty() || failedItems.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onRetryAll,
                        enabled = !isBusy && !strictOfflineMode,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("retry_all_queue_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Retry All")
                    }
                    OutlinedButton(
                        onClick = onSimulateLocalFlush,
                        enabled = !isBusy,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("simulate_flush_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Filled.DoneAll, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Test Flush")
                    }
                }
            }
        }

        // Discovered nearby Wi-Fi Direct peers
        if (discoveredPeers.isNotEmpty()) {
            item {
                Text(
                    text = "Nearby Phones (${discoveredPeers.size})",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            items(discoveredPeers, key = { it.deviceAddress }) { peer ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.WifiTethering,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(peer.deviceName, style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "${peer.signalLabel} · ${peer.deviceAddress}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        FilledTonalButton(onClick = { onAddPeer(peer) }) {
                            Icon(Icons.Filled.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Add")
                        }
                    }
                }
            }
        }

        // Delivery queue items & filter chips
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Delivery Queue (${filteredItems.size})",
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f)
                    )
                    if (sentItems.isNotEmpty()) {
                        TextButton(onClick = onClearCompleted) {
                            Text("Clear Sent")
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QueueFilter.entries.forEach { filter ->
                        FilterChip(
                            selected = filter == selectedFilter,
                            onClick = { onFilterSelected(filter) },
                            label = {
                                val count = when (filter) {
                                    QueueFilter.ALL -> queueItems.size
                                    QueueFilter.PENDING -> pendingItems.size
                                    QueueFilter.FAILED -> failedItems.size
                                    QueueFilter.SENT -> sentItems.size
                                }
                                Text("${filter.label} ($count)", style = MaterialTheme.typography.labelMedium)
                            },
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.testTag("queue_filter_${filter.name.lowercase()}")
                        )
                    }
                }
            }
        }

        if (filteredItems.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_empty_nearby),
                        contentDescription = "Offline peer messaging illustration",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .size(168.dp)
                            .clip(RoundedCornerShape(24.dp))
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = if (selectedFilter == QueueFilter.ALL) "Queue is clear" else "No ${selectedFilter.label.lowercase()} messages",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Turn on Offline Mode or send to an out-of-range contact to see messages wait safely here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(filteredItems, key = { it.id }) { item ->
                QueueItemCard(
                    item = item,
                    onRetry = { onRetryItem(item.id) },
                    onBoostPriority = { onBoostPriority(item.id) },
                    onDelete = { onRemoveItem(item.id) }
                )
            }
        }

        item { Spacer(Modifier.height(84.dp)) }
    }
}

@Composable
private fun QueueStatCard(
    label: String,
    value: String,
    accent: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontFamily = JetBrainsMono,
                    fontWeight = FontWeight.Bold
                ),
                color = accent,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun QueueItemCard(
    item: QueueItemEntity,
    onRetry: () -> Unit,
    onBoostPriority: () -> Unit,
    onDelete: () -> Unit
) {
    val palette = LocalChatPalette.current
    val state = runCatching { QueueState.valueOf(item.state) }.getOrDefault(QueueState.WAITING_PEER)
    val mediaType = runCatching { MediaType.valueOf(item.mediaType) }.getOrDefault(MediaType.NONE)

    val (icon, tint, stateLabel) = when (state) {
        QueueState.RETRYING -> Triple(Icons.Filled.Sync, MaterialTheme.colorScheme.primary, "Sending")
        QueueState.PENDING -> Triple(Icons.Filled.Schedule, palette.queuedAmber, "Pending")
        QueueState.WAITING_PEER -> Triple(Icons.Filled.Schedule, palette.queuedAmber, "Waiting Peer")
        QueueState.SENT -> Triple(Icons.Filled.CheckCircle, palette.readTick, "Delivered")
        QueueState.FAILED -> Triple(Icons.Filled.ErrorOutline, palette.danger, "Failed")
    }

    val isUrgent = item.priority >= 2

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("queue_item_${item.id}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = CircleShape,
                    color = tint.copy(alpha = 0.14f),
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = stateLabel,
                            tint = tint,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = item.targetName,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (isUrgent && state != QueueState.SENT) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    text = "Priority",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = tint.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = stateLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = tint,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (mediaType == MediaType.IMAGE) {
                            Icon(Icons.Filled.Image, contentDescription = null, modifier = Modifier.size(13.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else if (mediaType == MediaType.VIDEO) {
                            Icon(Icons.Filled.Videocam, contentDescription = null, modifier = Modifier.size(13.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(
                            text = item.previewText.ifBlank { mediaType.name },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = buildString {
                        append(Formatters.formatBytes(item.payloadBytes))
                        if (item.attempts > 0) append(" · Attempt ${item.attempts}/${item.maxAttempts}")
                        if (item.lastError.isNotBlank() && state != QueueState.SENT) {
                            append(" · ${item.lastError}")
                        }
                    },
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (state != QueueState.SENT && !isUrgent) {
                    IconButton(onClick = onBoostPriority) {
                        Icon(
                            imageVector = Icons.Filled.PriorityHigh,
                            contentDescription = "Prioritize message",
                            tint = palette.queuedAmber
                        )
                    }
                }
                if (state != QueueState.SENT) {
                    IconButton(onClick = onRetry) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Retry sending",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Filled.DeleteOutline,
                        contentDescription = "Remove from queue",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
