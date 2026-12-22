package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ActiveCallSession
import com.example.data.CallDirection
import com.example.data.CallFilter
import com.example.data.CallPhase
import com.example.data.CallType
import com.example.data.ChatFilter
import com.example.data.CompressionPreset
import com.example.data.ConnectivityMode
import com.example.data.Formatters
import com.example.data.MediaAssetItem
import com.example.data.MediaType
import com.example.data.MessagingRepository
import com.example.data.NearbyPeer
import com.example.data.PendingMediaDraft
import com.example.data.PreferencesManager
import com.example.data.QueueFilter
import com.example.data.QueueState
import com.example.data.StorageCategory
import com.example.data.StorageStats
import com.example.data.ThemeMode
import com.example.data.UserPreferences
import com.example.data.local.AppDatabase
import com.example.data.local.CallLogEntity
import com.example.data.local.ContactEntity
import com.example.data.local.MessageEntity
import com.example.data.local.QueueItemEntity
import com.example.media.MediaCompressor
import com.example.media.StorageManager
import com.example.network.NetworkModeMonitor
import com.example.network.NetworkStatus
import com.example.offline.OfflineCallManager
import com.example.offline.OfflineTransportManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ChatListRow(
    val contact: ContactEntity,
    val lastMessage: MessageEntity?,
    val queuedCount: Int,
    val failedCount: Int
)

class BaatCheetViewModel(application: Application) : AndroidViewModel(application) {
    private val db = AppDatabase.getInstance(application)
    val prefsManager = PreferencesManager(application)
    private val compressor = MediaCompressor(application)
    private val storageManager = StorageManager(application, db, compressor)
    val networkMonitor = NetworkModeMonitor(application)
    val callManager = OfflineCallManager(application)

    private lateinit var repository: MessagingRepository
    val transport: OfflineTransportManager = OfflineTransportManager(application) { packet ->
        if (::repository.isInitialized) {
            repository.handleIncomingPacket(packet)
        }
    }

    init {
        repository = MessagingRepository(
            db = db,
            compressor = compressor,
            storageManager = storageManager,
            prefsManager = prefsManager,
            transport = transport,
            networkMonitor = networkMonitor
        )
        viewModelScope.launch {
            prefsManager.ensureDeviceId()
            AppDatabase.seedIfEmpty(application, db)
            repository.enforceStoragePolicy()
            refreshStorageStats()
            transport.startServer()
        }
        // Background exponential-backoff queue retry scheduler
        viewModelScope.launch {
            while (true) {
                kotlinx.coroutines.delay(15_000L)
                runCatching { repository.retryDueQueuedItems() }
            }
        }
    }

    val networkStatus: StateFlow<NetworkStatus> = networkMonitor.networkStatus
    val activeCall: StateFlow<ActiveCallSession?> = callManager.activeCall

    val callLogs: StateFlow<List<CallLogEntity>> = repository.callLogsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val preferences: StateFlow<UserPreferences> = repository.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserPreferences())

    val contacts: StateFlow<List<ContactEntity>> = repository.contactsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val queueItems: StateFlow<List<QueueItemEntity>> = repository.queueItemsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val totalCompressionSavings: StateFlow<Long> = combine(repository.totalSavingsFlow) { arr ->
        arr[0] ?: 0L
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    val chatRows: StateFlow<List<ChatListRow>> = combine(
        repository.contactsFlow,
        repository.allMessagesFlow,
        repository.queueItemsFlow
    ) { contacts, messages, queue ->
        val msgsByChat = messages.groupBy { it.chatId }
        val queueByChat = queue.groupBy { it.chatId }
        contacts.map { contact ->
            val chatMsgs = msgsByChat[contact.id].orEmpty()
            val last = chatMsgs.maxByOrNull { it.timestamp }
            val qItems = queueByChat[contact.id].orEmpty()
            ChatListRow(
                contact = contact,
                lastMessage = last,
                queuedCount = qItems.count { it.state == QueueState.WAITING_PEER.name || it.state == QueueState.PENDING.name || it.state == QueueState.RETRYING.name },
                failedCount = qItems.count { it.state == QueueState.FAILED.name }
            )
        }.sortedWith(
            compareByDescending<ChatListRow> { it.contact.isPinned }
                .thenByDescending { it.lastMessage?.timestamp ?: it.contact.lastSeenAt }
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val mediaAssets: StateFlow<List<MediaAssetItem>> = combine(
        repository.mediaMessagesFlow,
        repository.contactsFlow
    ) { msgs, contacts ->
        val nameMap = contacts.associate { it.id to it.displayName }
        msgs.mapNotNull { msg ->
            val path = msg.localMediaPath ?: return@mapNotNull null
            MediaAssetItem(
                messageId = msg.id,
                chatId = msg.chatId,
                contactName = nameMap[msg.chatId] ?: "Unknown",
                mediaType = runCatching { MediaType.valueOf(msg.mediaType) }.getOrDefault(MediaType.IMAGE),
                localMediaPath = path,
                thumbnailPath = msg.thumbnailPath,
                sizeBytes = msg.compressedSizeBytes,
                originalSizeBytes = msg.originalSizeBytes,
                durationMs = msg.durationMs,
                timestamp = msg.timestamp,
                isOutgoing = msg.senderId == "me",
                caption = msg.text
            )
        }
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedChatFilter = MutableStateFlow(ChatFilter.ALL)
    val selectedChatFilter: StateFlow<ChatFilter> = _selectedChatFilter.asStateFlow()

    private val _selectedQueueFilter = MutableStateFlow(QueueFilter.ALL)
    val selectedQueueFilter: StateFlow<QueueFilter> = _selectedQueueFilter.asStateFlow()

    private val _selectedCallFilter = MutableStateFlow(CallFilter.ALL)
    val selectedCallFilter: StateFlow<CallFilter> = _selectedCallFilter.asStateFlow()

    private val _storageCategory = MutableStateFlow(StorageCategory.ALL)
    val storageCategory: StateFlow<StorageCategory> = _storageCategory.asStateFlow()

    private val _storageStats = MutableStateFlow(StorageStats())
    val storageStats: StateFlow<StorageStats> = _storageStats.asStateFlow()

    private val _pendingDraft = MutableStateFlow<PendingMediaDraft?>(null)
    val pendingDraft: StateFlow<PendingMediaDraft?> = _pendingDraft.asStateFlow()

    private val _compressionProgress = MutableStateFlow<Float?>(null)
    val compressionProgress: StateFlow<Float?> = _compressionProgress.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    val isServerRunning: StateFlow<Boolean> = transport.isServerRunning
    val isScanning: StateFlow<Boolean> = transport.isScanning
    val discoveredPeers: StateFlow<List<NearbyPeer>> = transport.discoveredPeers
    val localIpAddress: StateFlow<String> = transport.localIpAddress
    val transportStatus: StateFlow<String> = transport.statusMessage

    fun observeMessages(chatId: String) = repository.observeMessages(chatId)
    fun observeContact(chatId: String) = repository.observeContact(chatId)

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun selectChatFilter(filter: ChatFilter) {
        _selectedChatFilter.value = filter
    }

    fun selectQueueFilter(filter: QueueFilter) {
        _selectedQueueFilter.value = filter
    }

    fun selectCallFilter(filter: CallFilter) {
        _selectedCallFilter.value = filter
    }

    fun selectStorageCategory(category: StorageCategory) {
        _storageCategory.value = category
    }

    fun consumeToast() {
        _toastMessage.value = null
    }

    fun onChatOpened(chatId: String) {
        viewModelScope.launch { repository.clearUnread(chatId) }
    }

    fun togglePin(contact: ContactEntity) {
        viewModelScope.launch { repository.togglePin(contact.id, contact.isPinned) }
    }

    fun createContact(name: String, handle: String, hostIp: String, onCreated: (String) -> Unit) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val contact = repository.addContact(name, handle, hostIp)
            onCreated(contact.id)
        }
    }

    fun connectDiscoveredPeer(peer: NearbyPeer) {
        viewModelScope.launch {
            val contact = repository.addContact(
                name = peer.deviceName,
                handle = "@${peer.deviceAddress.takeLast(5).replace(":", "").lowercase()}.p2p",
                hostIp = peer.hostIp.orEmpty()
            )
            _toastMessage.value = "Added ${contact.displayName} to offline contacts"
        }
    }

    fun deleteContact(chatId: String) {
        viewModelScope.launch {
            repository.deleteContact(chatId)
            refreshStorageStats()
            _toastMessage.value = "Chat deleted"
        }
    }

    fun sendText(chatId: String, text: String) {
        viewModelScope.launch {
            repository.sendTextMessage(chatId, text)
        }
    }

    fun preparePickedMedia(uri: Uri) {
        viewModelScope.launch {
            runCatching {
                compressor.inspectPickedMedia(uri, preferences.value.defaultCompression)
            }.onSuccess { draft ->
                _pendingDraft.value = draft
            }.onFailure {
                _toastMessage.value = "Could not open selected media"
            }
        }
    }

    fun updateDraftPreset(preset: CompressionPreset) {
        val current = _pendingDraft.value ?: return
        val estimated = compressor.estimateCompressedSize(current.originalSizeBytes, current.mediaType, preset)
        _pendingDraft.value = current.copy(
            selectedPreset = preset,
            estimatedCompressedBytes = estimated
        )
    }

    fun dismissDraft() {
        _pendingDraft.value = null
    }

    fun confirmSendMedia(chatId: String, caption: String) {
        val draft = _pendingDraft.value ?: return
        _pendingDraft.value = null
        viewModelScope.launch {
            _compressionProgress.value = 0.05f
            runCatching {
                repository.sendMediaMessage(chatId, draft, caption) { p ->
                    _compressionProgress.value = p
                }
            }.onSuccess { result ->
                repository.enforceStoragePolicy()
                refreshStorageStats()
                val saved = result.savedPercent
                _toastMessage.value = if (saved > 0) {
                    "Compressed ${Formatters.formatBytes(result.originalSizeBytes)} → ${Formatters.formatBytes(result.compressedSizeBytes)} ($saved% saved)"
                } else {
                    "Saved ${Formatters.formatBytes(result.compressedSizeBytes)} and queued offline"
                }
            }.onFailure {
                _toastMessage.value = "Media compression failed: ${it.localizedMessage ?: "unknown error"}"
            }
            _compressionProgress.value = null
        }
    }

    fun deleteMessage(messageId: String) {
        viewModelScope.launch {
            repository.deleteMessage(messageId)
            refreshStorageStats()
        }
    }

    fun clearChat(chatId: String) {
        viewModelScope.launch {
            repository.clearChatMessages(chatId)
            refreshStorageStats()
            _toastMessage.value = "Chat history cleared"
        }
    }

    fun updatePeerIp(chatId: String, hostIp: String) {
        viewModelScope.launch {
            repository.updatePeerIpForContact(chatId, hostIp)
            _toastMessage.value = if (hostIp.isNotBlank()) "Direct peer IP updated" else "Peer IP cleared"
        }
    }

    // Queue actions
    fun retryQueueItem(queueItemId: String) {
        viewModelScope.launch {
            val ok = repository.attemptDeliverQueueItem(queueItemId)
            _toastMessage.value = if (ok) "Message delivered via P2P" else "Peer unreachable — kept in queue"
        }
    }

    fun retryAllQueued() {
        viewModelScope.launch {
            _isBusy.value = true
            val (delivered, total) = repository.retryAllQueued()
            _isBusy.value = false
            _toastMessage.value = when {
                total == 0 -> "Queue is already empty"
                delivered > 0 -> "Delivered $delivered of $total queued messages"
                else -> "No reachable peers — $total message(s) stay safely queued"
            }
        }
    }

    fun simulateLocalFlush() {
        viewModelScope.launch {
            _isBusy.value = true
            val count = repository.simulateLocalQueueFlush()
            _isBusy.value = false
            _toastMessage.value = if (count > 0) {
                "Flushed $count queued message(s) via local test sync"
            } else {
                "No pending messages in queue"
            }
        }
    }

    fun removeQueueItem(id: String) {
        viewModelScope.launch { repository.removeQueueItem(id) }
    }

    fun clearCompletedQueue() {
        viewModelScope.launch { repository.clearCompletedQueue() }
    }

    fun boostQueuePriority(id: String) {
        viewModelScope.launch {
            repository.boostQueuePriority(id)
            _toastMessage.value = "Moved to front of offline queue"
        }
    }

    fun scanNearby() {
        transport.startNearbyDiscovery()
    }

    // Storage actions
    fun refreshStorageStats() {
        viewModelScope.launch {
            _storageStats.value = storageManager.computeStats(totalCompressionSavings.value)
        }
    }

    fun clearTempCache() {
        viewModelScope.launch {
            val freed = storageManager.clearTempCache()
            refreshStorageStats()
            _toastMessage.value = "Cleared ${Formatters.formatBytes(freed)} temp cache"
        }
    }

    fun deleteMediaAsset(messageId: String) {
        viewModelScope.launch {
            val freed = storageManager.deleteMediaForMessage(messageId)
            refreshStorageStats()
            _toastMessage.value = "Freed ${Formatters.formatBytes(freed)} of local storage"
        }
    }

    fun deleteMultipleMediaAssets(messageIds: List<String>) {
        if (messageIds.isEmpty()) return
        viewModelScope.launch {
            _isBusy.value = true
            val (count, freed) = repository.deleteMultipleMedia(messageIds)
            refreshStorageStats()
            _isBusy.value = false
            _toastMessage.value = "Deleted $count file(s), freed ${Formatters.formatBytes(freed)}"
        }
    }

    fun recompressAllPhotos(preset: CompressionPreset) {
        viewModelScope.launch {
            _isBusy.value = true
            val (count, freed) = storageManager.recompressAllImages(preset)
            refreshStorageStats()
            _isBusy.value = false
            _toastMessage.value = if (count > 0) {
                "Optimized $count photo(s), freed ${Formatters.formatBytes(freed)}"
            } else {
                "All stored photos are already optimized"
            }
        }
    }

    fun deleteOldMedia(days: Int) {
        viewModelScope.launch {
            val (count, freed) = storageManager.deleteMediaOlderThanDays(days)
            refreshStorageStats()
            _toastMessage.value = if (count > 0) {
                "Removed $count old file(s), freed ${Formatters.formatBytes(freed)}"
            } else {
                "No media older than $days days"
            }
        }
    }

    // Preferences actions
    fun updateProfile(name: String, about: String) {
        viewModelScope.launch {
            prefsManager.updateProfile(name, about)
            _toastMessage.value = "Profile saved locally"
        }
    }

    fun setDefaultCompression(preset: CompressionPreset) {
        viewModelScope.launch { prefsManager.setDefaultCompression(preset) }
    }

    fun setStrictOfflineMode(enabled: Boolean) {
        viewModelScope.launch {
            prefsManager.setStrictOfflineMode(enabled)
            if (enabled) transport.stopServer() else transport.startServer()
        }
    }

    fun setConnectivityMode(mode: ConnectivityMode) {
        viewModelScope.launch {
            prefsManager.setConnectivityMode(mode)
            if (mode == ConnectivityMode.OFFLINE_P2P_ONLY) {
                transport.startServer()
            } else {
                transport.startServer()
                networkMonitor.refresh()
                repository.retryDueQueuedItems()
            }
            _toastMessage.value = "Mode set to ${mode.label}"
        }
    }

    fun setRelayServerUrl(url: String) {
        viewModelScope.launch {
            prefsManager.setRelayServerUrl(url)
            _toastMessage.value = if (url.isBlank()) "Relay URL cleared" else "Internet relay URL saved"
        }
    }

    // Call actions
    fun startCall(contactId: String, callType: CallType) {
        val contact = contacts.value.firstOrNull { it.id == contactId } ?: return
        val net = networkStatus.value
        val allowInternet = preferences.value.connectivityMode != ConnectivityMode.OFFLINE_P2P_ONLY && !preferences.value.strictOfflineMode
        val transportHint = if (allowInternet && net.isOnline) net.transportLabel else "Wi-Fi Direct"
        callManager.startCall(
            contact = contact,
            callType = callType,
            transportHint = transportHint,
            isNetworkOnline = allowInternet && net.isOnline
        )
    }

    fun endActiveCall() {
        val ended = callManager.endCall() ?: return
        viewModelScope.launch {
            val statusLabel = when {
                ended.phase == CallPhase.CONNECTED -> if (ended.hostIp.isBlank()) "Local test preview" else "Connected"
                ended.phase == CallPhase.NO_PEER_REACHABLE -> "Offline · No peer"
                else -> "Cancelled"
            }
            repository.logCall(
                contactId = ended.contactId,
                contactName = ended.contactName,
                accentIndex = ended.accentIndex,
                callType = ended.callType,
                direction = CallDirection.OUTGOING,
                statusLabel = statusLabel,
                durationSeconds = ended.elapsedSeconds
            )
        }
    }

    fun clearCallLogs() {
        viewModelScope.launch {
            repository.clearCallLogs()
            _toastMessage.value = "Call history cleared"
        }
    }

    fun setAutoCleanCache(enabled: Boolean) {
        viewModelScope.launch { prefsManager.setAutoCleanCache(enabled) }
    }

    fun setMaxCacheLimitMb(limitMb: Int) {
        viewModelScope.launch { prefsManager.setMaxCacheLimitMb(limitMb) }
    }

    fun setAutoRetryQueue(enabled: Boolean) {
        viewModelScope.launch { prefsManager.setAutoRetryQueue(enabled) }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { prefsManager.setThemeMode(mode) }
    }

    fun shareAppInvite() {
        val prefs = preferences.value
        com.example.util.AppShareHelper.shareAppInvite(
            context = getApplication(),
            displayName = prefs.displayName,
            deviceId = prefs.deviceId,
            localIp = localIpAddress.value
        )
    }

    fun shareAppApkOffline() {
        viewModelScope.launch {
            _isBusy.value = true
            val result = com.example.util.AppShareHelper.shareAppApkOffline(getApplication())
            _isBusy.value = false
            if (result.isFailure) {
                _toastMessage.value = "Could not package APK: ${result.exceptionOrNull()?.localizedMessage ?: "error"}"
            }
        }
    }

    fun shareViaWhatsApp(sendApk: Boolean) {
        val prefs = preferences.value
        if (!sendApk) {
            val openedWhatsApp = com.example.util.AppShareHelper.shareInviteOnWhatsApp(
                context = getApplication(),
                displayName = prefs.displayName,
                deviceId = prefs.deviceId,
                localIp = localIpAddress.value
            )
            if (!openedWhatsApp) {
                _toastMessage.value = "WhatsApp not found — opening share menu"
            }
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            val result = com.example.util.AppShareHelper.shareApkOnWhatsApp(
                context = getApplication(),
                displayName = prefs.displayName,
                deviceId = prefs.deviceId,
                localIp = localIpAddress.value
            )
            _isBusy.value = false
            result.onSuccess { openedWhatsApp ->
                if (!openedWhatsApp) {
                    _toastMessage.value = "WhatsApp not found — opening share menu"
                }
            }.onFailure { err ->
                _toastMessage.value = "Could not share APK: ${err.localizedMessage ?: "error"}"
            }
        }
    }

    fun downloadMediaToGallery(filePath: String, isVideo: Boolean) {
        viewModelScope.launch {
            val result = com.example.util.MediaDownloadHelper.saveMediaToDevice(
                context = getApplication(),
                filePath = filePath,
                isVideo = isVideo
            )
            _toastMessage.value = result.getOrElse {
                "Download failed: ${it.localizedMessage ?: "error"}"
            }
        }
    }

    fun downloadApkToDownloads() {
        viewModelScope.launch {
            _isBusy.value = true
            val result = com.example.util.MediaDownloadHelper.saveApkToDownloads(getApplication())
            _isBusy.value = false
            _toastMessage.value = result.getOrElse {
                "Could not save APK: ${it.localizedMessage ?: "error"}"
            }
        }
    }

    fun clearAllChatsAndReset() {
        viewModelScope.launch {
            repository.resetAllData()
            refreshStorageStats()
            _toastMessage.value = "Cleared all local messages and cache"
        }
    }

    override fun onCleared() {
        super.onCleared()
        callManager.endCall()
        networkMonitor.unregister()
        transport.stopServer()
    }
}
