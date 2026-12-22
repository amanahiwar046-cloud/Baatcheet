package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.filled.AutoDelete
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.rememberAsyncImagePainter
import com.example.data.CompressionPreset
import com.example.data.Formatters
import com.example.data.MediaAssetItem
import com.example.data.MediaType
import com.example.data.StorageCategory
import com.example.data.StorageStats
import com.example.ui.components.FullScreenMediaDialog
import com.example.ui.components.rememberSizedImageRequest
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalChatPalette
import java.io.File

@Composable
fun StorageScreen(
    stats: StorageStats,
    mediaAssets: List<MediaAssetItem>,
    selectedCategory: StorageCategory,
    defaultPreset: CompressionPreset,
    maxCacheLimitMb: Int,
    isBusy: Boolean,
    onRefresh: () -> Unit,
    onCategorySelected: (StorageCategory) -> Unit,
    onClearCache: () -> Unit,
    onRecompressAll: (CompressionPreset) -> Unit,
    onDeleteMediaAsset: (String) -> Unit,
    onDeleteMultipleAssets: (List<String>) -> Unit,
    onDeleteOldMedia: (days: Int) -> Unit,
    onDownloadMedia: (filePath: String, isVideo: Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    LaunchedEffect(Unit) { onRefresh() }

    var previewAsset by remember { mutableStateOf<MediaAssetItem?>(null) }
    var deleteCandidate by remember { mutableStateOf<MediaAssetItem?>(null) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showBatchDeleteConfirm by remember { mutableStateOf(false) }

    val limitBytes = maxCacheLimitMb.toLong() * 1024L * 1024L
    val usageRatio = if (limitBytes > 0L) (stats.totalAppUsedBytes.toFloat() / limitBytes.toFloat()) else 0f
    val selectedBytes = remember(mediaAssets, selectedIds) {
        if (selectedIds.isEmpty()) 0L
        else mediaAssets.filter { it.messageId in selectedIds }.sumOf { it.sizeBytes }
    }
    val palette = LocalChatPalette.current

    val filteredAssets = remember(mediaAssets, selectedCategory) {
        mediaAssets.filter { asset ->
            when (selectedCategory) {
                StorageCategory.ALL -> true
                StorageCategory.IMAGES -> asset.mediaType == MediaType.IMAGE
                StorageCategory.VIDEOS -> asset.mediaType == MediaType.VIDEO
                StorageCategory.LARGE -> asset.sizeBytes >= 500L * 1024L
            }
        }
    }

    val imagesColor = MaterialTheme.colorScheme.primary
    val videosColor = MaterialTheme.colorScheme.tertiary
    val dbColor = MaterialTheme.colorScheme.secondary
    val cacheColor = MaterialTheme.colorScheme.outline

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
                    text = "Storage & Media",
                    style = MaterialTheme.typography.headlineSmall
                )
                Text(
                    text = "Local compression savings & disk usage manager",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Visual storage breakdown card
        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "App Local Storage",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = Formatters.formatBytes(stats.totalAppUsedBytes),
                                style = MaterialTheme.typography.displaySmall.copy(fontFamily = JetBrainsMono),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "Device Free",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = Formatters.formatBytes(stats.freeDeviceBytes),
                                style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMono),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    // Segmented storage bar chart
                    StorageSegmentedBar(
                        imagesBytes = stats.imagesBytes,
                        videosBytes = stats.videosBytes,
                        dbAndThumbBytes = stats.databaseBytes + stats.thumbnailsBytes,
                        cacheBytes = stats.cacheBytes,
                        imagesColor = imagesColor,
                        videosColor = videosColor,
                        dbColor = dbColor,
                        cacheColor = cacheColor
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        LegendDot("Photos", Formatters.formatBytes(stats.imagesBytes), imagesColor)
                        LegendDot("Videos", Formatters.formatBytes(stats.videosBytes), videosColor)
                        LegendDot("DB/Thumbs", Formatters.formatBytes(stats.databaseBytes + stats.thumbnailsBytes), dbColor)
                        LegendDot("Cache", Formatters.formatBytes(stats.cacheBytes), cacheColor)
                    }

                    // Storage limit alert when approaching/exceeding threshold
                    if (usageRatio >= 0.75f) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (usageRatio >= 1f) palette.dangerContainer else MaterialTheme.colorScheme.tertiaryContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.WarningAmber,
                                    contentDescription = null,
                                    tint = if (usageRatio >= 1f) palette.danger else MaterialTheme.colorScheme.onTertiaryContainer
                                )
                                Text(
                                    text = if (usageRatio >= 1f) "Over ${maxCacheLimitMb} MB limit — clear cache or delete old media"
                                    else "Using ${(usageRatio * 100).toInt()}% of your ${maxCacheLimitMb} MB limit",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (usageRatio >= 1f) palette.danger else MaterialTheme.colorScheme.onTertiaryContainer
                                )
                            }
                        }
                    }

                    // Compression savings highlight
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Bolt,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "Saved ${Formatters.formatBytes(stats.totalSavedByCompressionBytes)} via media compression · Limit ${maxCacheLimitMb} MB",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
            }
        }

        // Quick maintenance actions
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilledTonalButton(
                    onClick = onClearCache,
                    enabled = !isBusy,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("clear_cache_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Filled.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Clear Cache", maxLines = 1)
                }
                Button(
                    onClick = { onRecompressAll(defaultPreset) },
                    enabled = !isBusy,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("optimize_photos_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.Compress, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Optimize", maxLines = 1)
                }
            }
        }

        item {
            OutlinedButton(
                onClick = { onDeleteOldMedia(30) },
                enabled = !isBusy,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Filled.AutoDelete, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Remove Media Older Than 30 Days")
            }
        }

        // Category filters
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StorageCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = cat == selectedCategory,
                        onClick = { onCategorySelected(cat) },
                        label = { Text(cat.label, style = MaterialTheme.typography.labelMedium) },
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.testTag("storage_filter_${cat.name.lowercase()}")
                    )
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (selectedIds.isNotEmpty()) "${selectedIds.size} selected (${Formatters.formatBytes(selectedBytes)})"
                    else "Stored Files (${filteredAssets.size})",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f)
                )
                if (selectedIds.isNotEmpty()) {
                    TextButton(onClick = { selectedIds = emptySet() }) {
                        Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Cancel")
                    }
                    Button(
                        colors = ButtonDefaults.buttonColors(containerColor = palette.danger),
                        onClick = { showBatchDeleteConfirm = true },
                        modifier = Modifier.testTag("batch_delete_media_button")
                    ) {
                        Text("Delete")
                    }
                } else if (filteredAssets.isNotEmpty()) {
                    TextButton(
                        onClick = { selectedIds = filteredAssets.map { it.messageId }.toSet() },
                        modifier = Modifier.testTag("select_all_media_button")
                    ) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Select All")
                    }
                }
            }
        }

        if (filteredAssets.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Compress,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(34.dp)
                        )
                        Spacer(Modifier.height(8.dp))
                        Text("No stored media in this filter", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "Shared photos and videos are saved locally right here.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(filteredAssets, key = { it.messageId }) { asset ->
                val isSelected = asset.messageId in selectedIds
                MediaAssetRow(
                    asset = asset,
                    selectionMode = selectedIds.isNotEmpty(),
                    isSelected = isSelected,
                    onClick = {
                        if (selectedIds.isNotEmpty()) {
                            selectedIds = if (isSelected) selectedIds - asset.messageId else selectedIds + asset.messageId
                        } else {
                            previewAsset = asset
                        }
                    },
                    onToggleSelect = {
                        selectedIds = if (isSelected) selectedIds - asset.messageId else selectedIds + asset.messageId
                    },
                    onDownloadClick = {
                        onDownloadMedia(asset.localMediaPath, asset.mediaType == MediaType.VIDEO)
                    },
                    onDeleteClick = { deleteCandidate = asset }
                )
            }
        }

        item { Spacer(Modifier.height(84.dp)) }
    }

    previewAsset?.let { asset ->
        if (File(asset.localMediaPath).exists()) {
            FullScreenMediaDialog(
                filePath = asset.localMediaPath,
                isVideo = asset.mediaType == MediaType.VIDEO,
                caption = asset.caption,
                sizeLabel = buildString {
                    append(Formatters.formatBytes(asset.sizeBytes))
                    if (asset.savedPercent > 0) append(" · saved ${asset.savedPercent}%")
                },
                onDownload = {
                    onDownloadMedia(asset.localMediaPath, asset.mediaType == MediaType.VIDEO)
                },
                onDismiss = { previewAsset = null }
            )
        } else {
            previewAsset = null
        }
    }

    deleteCandidate?.let { asset ->
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            title = { Text("Delete media file?") },
            text = {
                Text("Free ${Formatters.formatBytes(asset.sizeBytes)} from local storage? The chat bubble text will remain intact.")
            },
            confirmButton = {
                Button(onClick = {
                    onDeleteMediaAsset(asset.messageId)
                    deleteCandidate = null
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidate = null }) { Text("Cancel") }
            }
        )
    }

    if (showBatchDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showBatchDeleteConfirm = false },
            title = { Text("Delete ${selectedIds.size} files?") },
            text = {
                Text("Free ${Formatters.formatBytes(selectedBytes)} from local storage? Your chat text messages will stay intact.")
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = palette.danger),
                    onClick = {
                        onDeleteMultipleAssets(selectedIds.toList())
                        selectedIds = emptySet()
                        showBatchDeleteConfirm = false
                    }
                ) { Text("Delete All") }
            },
            dismissButton = {
                TextButton(onClick = { showBatchDeleteConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun StorageSegmentedBar(
    imagesBytes: Long,
    videosBytes: Long,
    dbAndThumbBytes: Long,
    cacheBytes: Long,
    imagesColor: Color,
    videosColor: Color,
    dbColor: Color,
    cacheColor: Color
) {
    val total = (imagesBytes + videosBytes + dbAndThumbBytes + cacheBytes).coerceAtLeast(1L).toFloat()
    val trackColor = MaterialTheme.colorScheme.surfaceVariant

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(14.dp)
            .clip(RoundedCornerShape(8.dp))
    ) {
        drawRoundRect(color = trackColor, size = size, cornerRadius = CornerRadius(24f, 24f))
        var cursorX = 0f
        val segments = listOf(
            imagesBytes to imagesColor,
            videosBytes to videosColor,
            dbAndThumbBytes to dbColor,
            cacheBytes to cacheColor
        )
        segments.forEach { (bytes, color) ->
            if (bytes > 0L) {
                val segWidth = (bytes.toFloat() / total) * size.width
                val drawWidth = segWidth.coerceAtLeast(8f).coerceAtMost(size.width - cursorX)
                if (drawWidth > 0f) {
                    drawRect(
                        color = color,
                        topLeft = Offset(cursorX, 0f),
                        size = Size(drawWidth, size.height)
                    )
                    cursorX += drawWidth
                }
            }
        }
    }
}

@Composable
private fun LegendDot(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.Start, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(color)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = JetBrainsMono,
                fontWeight = FontWeight.SemiBold
            )
        )
    }
}

@Composable
private fun MediaAssetRow(
    asset: MediaAssetItem,
    selectionMode: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onToggleSelect: () -> Unit,
    onDownloadClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val palette = LocalChatPalette.current
    val thumb = remember(asset.thumbnailPath, asset.localMediaPath) {
        asset.thumbnailPath?.let { File(it) }?.takeIf { it.exists() }
            ?: File(asset.localMediaPath).takeIf { it.exists() }
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        else MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selectionMode) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onToggleSelect() }
                )
            }
            Box(
                modifier = Modifier
                    .size(62.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                if (thumb != null) {
                    val imageRequest = rememberSizedImageRequest(thumb, 200)
                    Image(
                        painter = rememberAsyncImagePainter(model = imageRequest),
                        contentDescription = asset.caption.ifBlank { "Stored media" },
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                if (asset.mediaType == MediaType.VIDEO) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.56f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = "Video",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = asset.contactName,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = buildString {
                        append(if (asset.mediaType == MediaType.VIDEO) "Video" else "Photo")
                        append(" · ")
                        if (asset.originalSizeBytes > asset.sizeBytes) {
                            append("${Formatters.formatBytes(asset.originalSizeBytes)} → ")
                        }
                        append(Formatters.formatBytes(asset.sizeBytes))
                        if (asset.savedPercent > 0) append(" (-${asset.savedPercent}%)")
                    },
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = Formatters.formatChatListTime(asset.timestamp) +
                        if (asset.isOutgoing) " · Sent" else " · Received",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (!selectionMode) {
                IconButton(
                    onClick = onDownloadClick,
                    modifier = Modifier.testTag("download_media_${asset.messageId}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Download,
                        contentDescription = "Save to gallery",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(
                    onClick = onDeleteClick,
                    modifier = Modifier.testTag("delete_media_${asset.messageId}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.DeleteOutline,
                        contentDescription = "Delete file",
                        tint = palette.danger
                    )
                }
            }
        }
    }
}
