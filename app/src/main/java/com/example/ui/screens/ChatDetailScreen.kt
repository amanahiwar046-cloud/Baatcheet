package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.rememberAsyncImagePainter
import com.example.R
import com.example.data.Formatters
import com.example.data.MediaType
import com.example.data.MessageStatus
import com.example.data.PendingMediaDraft
import com.example.data.local.ContactEntity
import com.example.data.local.MessageEntity
import com.example.ui.components.ContactAvatar
import com.example.ui.components.FullScreenMediaDialog
import com.example.ui.components.MediaCompressionSheet
import com.example.ui.components.MessageStatusIcon
import com.example.ui.components.rememberSizedImageRequest
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalChatPalette
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatDetailScreen(
    contact: ContactEntity?,
    messages: List<MessageEntity>,
    pendingDraft: PendingMediaDraft?,
    compressionProgress: Float?,
    strictOfflineMode: Boolean,
    onBack: () -> Unit,
    onSendText: (String) -> Unit,
    onMediaPicked: (android.net.Uri) -> Unit,
    onDraftPresetSelected: (com.example.data.CompressionPreset) -> Unit,
    onConfirmSendMedia: (caption: String) -> Unit,
    onDismissDraft: () -> Unit,
    onDeleteMessage: (String) -> Unit,
    onClearChat: () -> Unit,
    onUpdatePeerIp: (String) -> Unit,
    onRetryMessageNow: () -> Unit,
    onDownloadMedia: (filePath: String, isVideo: Boolean) -> Unit,
    onVoiceCall: () -> Unit,
    onVideoCall: () -> Unit
) {
    BackHandler(onBack = onBack)

    var messageText by remember { mutableStateOf("") }
    var showAttachSheet by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var showIpDialog by remember { mutableStateOf(false) }
    var viewerMessage by remember { mutableStateOf<MessageEntity?>(null) }
    var messagePendingDelete by remember { mutableStateOf<MessageEntity?>(null) }

    val listState = rememberLazyListState()
    var initialScrollDone by remember(contact?.id) { mutableStateOf(false) }
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            if (!initialScrollDone) {
                listState.scrollToItem(messages.size - 1)
                initialScrollDone = true
            } else {
                listState.animateScrollToItem(messages.size - 1)
            }
        }
    }

    // Pre-compute day separators once per list update so Compose skips unchanged bubbles cleanly
    val dayHeaders = remember(messages) {
        var prevDay = ""
        buildMap {
            for (msg in messages) {
                val day = Formatters.formatDayLabel(msg.timestamp)
                if (day != prevDay) {
                    put(msg.id, day)
                    prevDay = day
                }
            }
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri -> uri?.let(onMediaPicked) }

    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri -> uri?.let(onMediaPicked) }

    val isDark = isSystemInDarkTheme()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Draw wallpaper alpha directly without expensive offscreen saveLayer Modifier.alpha()
        Image(
            painter = painterResource(id = R.drawable.img_chat_wallpaper),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alpha = if (isDark) 0.05f else 0.72f,
            modifier = Modifier.fillMaxSize()
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
        ) {
            // Top bar
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("chat_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                    if (contact != null) {
                        ContactAvatar(
                            name = contact.displayName,
                            accentIndex = contact.accentIndex,
                            size = 42.dp,
                            isOnline = contact.isOnline,
                            isGroup = contact.handle.startsWith("mesh://")
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = contact.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = when {
                                    strictOfflineMode -> "Offline Mode · messages will queue"
                                    contact.hostIp.isNotBlank() -> "Direct P2P · ${contact.hostIp}"
                                    contact.isOnline -> "Nearby on Wi-Fi Direct"
                                    else -> "Offline · last seen ${Formatters.formatChatListTime(contact.lastSeenAt)}"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (contact.isOnline && !strictOfflineMode) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else {
                        Spacer(Modifier.weight(1f))
                    }

                    IconButton(
                        onClick = onVoiceCall,
                        modifier = Modifier.testTag("chat_voice_call_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Call,
                            contentDescription = "Voice call",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(
                        onClick = onVideoCall,
                        modifier = Modifier.testTag("chat_video_call_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Videocam,
                            contentDescription = "Video call",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }

                    Box {
                        IconButton(
                            onClick = { showMenu = true },
                            modifier = Modifier.testTag("chat_more_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.MoreVert,
                                contentDescription = "More options"
                            )
                        }
                        DropdownMenu(
                            expanded = showMenu,
                            onDismissRequest = { showMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Set Direct Peer IP") },
                                leadingIcon = { Icon(Icons.Filled.Router, contentDescription = null) },
                                onClick = {
                                    showMenu = false
                                    showIpDialog = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Retry Queued") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null) },
                                onClick = {
                                    showMenu = false
                                    onRetryMessageNow()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Clear Chat") },
                                leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                                onClick = {
                                    showMenu = false
                                    onClearChat()
                                }
                            )
                        }
                    }
                }
            }

            // Real compression progress indicator
            AnimatedVisibility(visible = compressionProgress != null) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Compress,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Compressing media for offline transfer… ${((compressionProgress ?: 0f) * 100).toInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        LinearProgressIndicator(
                            progress = { compressionProgress ?: 0f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(4.dp))
                        )
                    }
                }
            }

            // Messages list
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(messages, key = { it.id }, contentType = { it.mediaType }) { msg ->
                    val day = dayHeaders[msg.id]
                    if (day != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                                shadowElevation = 1.dp
                            ) {
                                Text(
                                    text = day,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    MessageBubble(
                        message = msg,
                        onMediaClick = { viewerMessage = msg },
                        onDownloadClick = {
                            msg.localMediaPath?.let { path ->
                                onDownloadMedia(path, msg.mediaType == MediaType.VIDEO.name)
                            }
                        },
                        onLongPress = { messagePendingDelete = msg }
                    )
                }
            }

            // Bottom Composer bar
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 4.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    IconButton(
                        onClick = { showAttachSheet = true },
                        modifier = Modifier.testTag("attach_media_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AttachFile,
                            contentDescription = "Attach photo or video",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }

                    TextField(
                        value = messageText,
                        onValueChange = { messageText = it },
                        placeholder = {
                            Text(
                                text = "Message offline…",
                                style = MaterialTheme.typography.bodyLarge
                            )
                        },
                        maxLines = 4,
                        shape = RoundedCornerShape(24.dp),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("message_input")
                    )

                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable(enabled = messageText.isNotBlank()) {
                                val text = messageText
                                messageText = ""
                                onSendText(text)
                            }
                            .testTag("send_message_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Send,
                                contentDescription = "Send message",
                                tint = MaterialTheme.colorScheme.onPrimary.copy(
                                    alpha = if (messageText.isNotBlank()) 1f else 0.55f
                                ),
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    // Attachment Picker Bottom Sheet (zero-permission Android Photo Picker)
    if (showAttachSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAttachSheet = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Share Offline Media",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "Photos are auto-compressed locally so they send fast and save storage.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AttachOptionCard(
                        icon = Icons.Filled.PhotoLibrary,
                        title = "Photo",
                        subtitle = "Auto-compress JPEG",
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("pick_photo_option"),
                        onClick = {
                            showAttachSheet = false
                            photoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }
                    )
                    AttachOptionCard(
                        icon = Icons.Filled.Videocam,
                        title = "Video",
                        subtitle = "Thumbnail + queue",
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("pick_video_option"),
                        onClick = {
                            showAttachSheet = false
                            videoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                            )
                        }
                    )
                }
            }
        }
    }

    if (pendingDraft != null) {
        MediaCompressionSheet(
            draft = pendingDraft,
            onPresetSelected = onDraftPresetSelected,
            onSend = onConfirmSendMedia,
            onDismiss = onDismissDraft
        )
    }

    viewerMessage?.let { msg ->
        val path = msg.localMediaPath
        if (path != null && File(path).exists()) {
            FullScreenMediaDialog(
                filePath = path,
                isVideo = msg.mediaType == MediaType.VIDEO.name,
                caption = msg.text,
                sizeLabel = buildString {
                    append(Formatters.formatBytes(msg.compressedSizeBytes))
                    val pct = Formatters.savedPercent(msg.originalSizeBytes, msg.compressedSizeBytes)
                    if (pct > 0) append(" · saved $pct%")
                },
                onDownload = {
                    onDownloadMedia(path, msg.mediaType == MediaType.VIDEO.name)
                },
                onDismiss = { viewerMessage = null }
            )
        } else {
            viewerMessage = null
        }
    }

    messagePendingDelete?.let { msg ->
        AlertDialog(
            onDismissRequest = { messagePendingDelete = null },
            title = { Text("Delete message?") },
            text = {
                Text(
                    if (msg.localMediaPath != null) "This will also remove the saved media file from local storage."
                    else "Remove this message from your offline chat history?"
                )
            },
            confirmButton = {
                Button(onClick = {
                    onDeleteMessage(msg.id)
                    messagePendingDelete = null
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { messagePendingDelete = null }) { Text("Cancel") }
            }
        )
    }

    if (showIpDialog) {
        var ip by remember(contact?.hostIp) { mutableStateOf(contact?.hostIp.orEmpty()) }
        AlertDialog(
            onDismissRequest = { showIpDialog = false },
            title = { Text("Direct Offline Peer IP") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Connect two phones on the same Wi-Fi Direct group or hotspot without internet. Enter the friend's IP shown in their Queue tab (port 45888).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = ip,
                        onValueChange = { ip = it },
                        label = { Text("Peer IP Address") },
                        placeholder = { Text("192.168.49.1") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onUpdatePeerIp(ip)
                    showIpDialog = false
                }) { Text("Save IP") }
            },
            dismissButton = {
                TextButton(onClick = { showIpDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun AttachOptionCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = containerColor,
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 18.dp, horizontal = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = contentColor,
                modifier = Modifier.size(30.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = contentColor
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = contentColor.copy(alpha = 0.8f)
            )
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
    message: MessageEntity,
    onMediaClick: () -> Unit,
    onDownloadClick: () -> Unit,
    onLongPress: () -> Unit
) {
    val palette = LocalChatPalette.current
    val isMe = message.senderId == "me"
    val bubbleColor = if (isMe) palette.outgoingBubble else palette.incomingBubble
    val bubbleShape = RoundedCornerShape(
        topStart = 18.dp,
        topEnd = 18.dp,
        bottomStart = if (isMe) 18.dp else 4.dp,
        bottomEnd = if (isMe) 4.dp else 18.dp
    )
    val mediaType = remember(message.mediaType) {
        runCatching { MediaType.valueOf(message.mediaType) }.getOrDefault(MediaType.NONE)
    }
    val mediaFile = remember(message.localMediaPath) {
        message.localMediaPath?.let { File(it) }?.takeIf { it.exists() }
    }
    val thumbFile = remember(message.thumbnailPath) {
        message.thumbnailPath?.let { File(it) }?.takeIf { it.exists() }
    }
    val savedPct = remember(message.originalSizeBytes, message.compressedSizeBytes) {
        Formatters.savedPercent(message.originalSizeBytes, message.compressedSizeBytes)
    }
    val timeText = remember(message.timestamp) { Formatters.formatTime(message.timestamp) }

    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = if (isMe) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Surface(
            shape = bubbleShape,
            color = bubbleColor,
            shadowElevation = 0.8.dp,
            modifier = Modifier
                .widthIn(max = 304.dp)
                .clip(bubbleShape)
                .combinedClickable(
                    onClick = { if (mediaFile != null) onMediaClick() },
                    onLongClick = onLongPress
                )
        ) {
            Column(modifier = Modifier.padding(5.dp)) {
                if (mediaType != MediaType.NONE && (mediaFile != null || thumbFile != null)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(210.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(Color.Black.copy(alpha = 0.08f))
                    ) {
                        val previewFile = if (mediaType == MediaType.VIDEO) thumbFile else (mediaFile ?: thumbFile)
                        if (previewFile != null) {
                            Image(
                                painter = rememberAsyncImagePainter(model = rememberSizedImageRequest(previewFile, 640)),
                                contentDescription = message.text.ifBlank { "Shared media" },
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        if (mediaType == MediaType.VIDEO) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .size(52.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.56f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = "Play video",
                                    tint = Color.White,
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                        }

                        // Compression / duration chip overlay
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color.Black.copy(alpha = 0.58f),
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(8.dp)
                        ) {
                            Text(
                                text = buildString {
                                    if (mediaType == MediaType.VIDEO && message.durationMs > 0L) {
                                        append("${Formatters.formatDuration(message.durationMs)} · ")
                                    }
                                    append(Formatters.formatBytes(message.compressedSizeBytes))
                                    if (savedPct > 0) append(" (-$savedPct%)")
                                },
                                color = Color.White,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }

                        if (mediaFile != null) {
                            IconButton(
                                onClick = onDownloadClick,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .testTag("download_bubble_media_${message.id}")
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.58f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Download,
                                        contentDescription = "Save to gallery",
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }

                Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)) {
                    if (message.text.isNotBlank()) {
                        Text(
                            text = message.text,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Row(
                        modifier = Modifier
                            .align(Alignment.End)
                            .padding(top = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (isMe && (message.status == MessageStatus.QUEUED.name || message.status == MessageStatus.FAILED.name)) {
                            Text(
                                text = if (message.status == MessageStatus.FAILED.name) "Retry" else "Queued",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = if (message.status == MessageStatus.FAILED.name) palette.danger else palette.queuedAmber
                            )
                        }
                        Text(
                            text = timeText,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
                        )
                        if (isMe) {
                            MessageStatusIcon(status = message.status)
                        }
                    }
                }
            }
        }
    }
}
