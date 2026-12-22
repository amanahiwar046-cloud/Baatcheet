package com.example.data

import com.example.data.local.AppDatabase
import com.example.data.local.CallLogEntity
import com.example.data.local.ContactEntity
import com.example.data.local.MessageEntity
import com.example.data.local.QueueItemEntity
import com.example.media.MediaCompressor
import com.example.media.StorageManager
import com.example.network.NetworkModeMonitor
import com.example.offline.IncomingOfflinePacket
import com.example.offline.OfflineTransportManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

class MessagingRepository(
    private val db: AppDatabase,
    private val compressor: MediaCompressor,
    val storageManager: StorageManager,
    private val prefsManager: PreferencesManager,
    private val transport: OfflineTransportManager,
    private val networkMonitor: NetworkModeMonitor
) {
    val contactsFlow: Flow<List<ContactEntity>> = db.contactDao().observeContacts()
    val allMessagesFlow: Flow<List<MessageEntity>> = db.messageDao().observeAllMessages()
    val mediaMessagesFlow: Flow<List<MessageEntity>> = db.messageDao().observeMediaMessages()
    val queueItemsFlow: Flow<List<QueueItemEntity>> = db.queueDao().observeQueueItems()
    val callLogsFlow: Flow<List<CallLogEntity>> = db.callLogDao().observeCallLogs()
    val totalSavingsFlow: Flow<Long?> = db.messageDao().observeTotalCompressionSavings()
    val preferencesFlow: Flow<UserPreferences> = prefsManager.preferencesFlow

    fun observeContact(chatId: String): Flow<ContactEntity?> = db.contactDao().observeContact(chatId)
    fun observeMessages(chatId: String): Flow<List<MessageEntity>> = db.messageDao().observeMessagesForChat(chatId)

    suspend fun clearUnread(chatId: String) {
        db.contactDao().clearUnread(chatId)
    }

    suspend fun togglePin(chatId: String, currentPinned: Boolean) {
        db.contactDao().setPinned(chatId, !currentPinned)
    }

    suspend fun addContact(name: String, handle: String, hostIp: String = ""): ContactEntity {
        val id = "c_${UUID.randomUUID().toString().take(8)}"
        val cleanHandle = handle.trim().ifBlank { "@${name.lowercase().replace(" ", "")}.p2p" }
        val cleanIp = hostIp.trim()
        val contact = ContactEntity(
            id = id,
            displayName = name.trim(),
            handle = cleanHandle,
            hostIp = cleanIp,
            about = if (cleanIp.isNotBlank()) "Direct IP: $cleanIp" else "Offline P2P contact",
            isOnline = cleanIp.isNotBlank(),
            accentIndex = (name.hashCode() and 0x7FFFFFFF) % 5,
            lastSeenAt = System.currentTimeMillis()
        )
        db.contactDao().upsertContact(contact)
        return contact
    }

    suspend fun deleteContact(chatId: String) {
        db.messageDao().deleteMessagesForChat(chatId)
        db.contactDao().deleteContact(chatId)
    }

    suspend fun deleteMessage(messageId: String) {
        storageManager.deleteMediaForMessage(messageId)
        db.queueDao().deleteByMessageId(messageId)
        db.messageDao().deleteMessage(messageId)
    }

    suspend fun clearChatMessages(chatId: String) {
        val all = db.messageDao().observeMessagesForChat(chatId).first()
        all.forEach { msg ->
            if (msg.localMediaPath != null) storageManager.deleteMediaForMessage(msg.id)
            db.queueDao().deleteByMessageId(msg.id)
        }
        db.messageDao().deleteMessagesForChat(chatId)
    }

    suspend fun sendTextMessage(chatId: String, text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val contact = db.contactDao().getContactById(chatId) ?: return
        val prefs = prefsManager.preferencesFlow.first()
        val now = System.currentTimeMillis()
        val msgId = "m_${UUID.randomUUID().toString().take(10)}"

        val message = MessageEntity(
            id = msgId,
            chatId = chatId,
            senderId = "me",
            text = clean,
            mediaType = MediaType.NONE.name,
            timestamp = now,
            status = MessageStatus.QUEUED.name,
            queuedReason = if (prefs.strictOfflineMode) "Strict Offline Mode enabled" else "Queued for offline delivery"
        )
        db.messageDao().insertMessage(message)
        db.contactDao().touchLastSeen(chatId, now)

        val queueItem = QueueItemEntity(
            id = "q_${UUID.randomUUID().toString().take(8)}",
            messageId = msgId,
            chatId = chatId,
            targetName = contact.displayName,
            mediaType = MediaType.NONE.name,
            previewText = clean.take(90),
            state = QueueState.PENDING.name,
            priority = 0,
            payloadBytes = clean.toByteArray(Charsets.UTF_8).size.toLong(),
            createdAt = now,
            nextRetryAt = now,
            lastError = ""
        )
        db.queueDao().upsertItem(queueItem)

        attemptDeliverQueueItem(queueItem.id)
    }

    suspend fun sendMediaMessage(
        chatId: String,
        draft: PendingMediaDraft,
        caption: String,
        onProgress: (Float) -> Unit = {}
    ): CompressionResult {
        val contact = db.contactDao().getContactById(chatId)
            ?: error("Contact not found")
        val prefs = prefsManager.preferencesFlow.first()
        val now = System.currentTimeMillis()
        val msgId = "m_${UUID.randomUUID().toString().take(10)}"

        // Placeholder row while real compression runs
        db.messageDao().insertMessage(
            MessageEntity(
                id = msgId,
                chatId = chatId,
                senderId = "me",
                text = caption.trim(),
                mediaType = draft.mediaType.name,
                originalSizeBytes = draft.originalSizeBytes,
                compressedSizeBytes = draft.originalSizeBytes,
                compressionPreset = draft.selectedPreset.name,
                durationMs = draft.durationMs,
                mimeType = draft.mimeType,
                timestamp = now,
                status = MessageStatus.COMPRESSING.name,
                queuedReason = "Compressing media locally…"
            )
        )
        db.contactDao().touchLastSeen(chatId, now)

        val result = compressor.compressAndSave(draft, onProgress)

        val updated = MessageEntity(
            id = msgId,
            chatId = chatId,
            senderId = "me",
            text = caption.trim(),
            mediaType = draft.mediaType.name,
            localMediaPath = result.localMediaPath,
            thumbnailPath = result.thumbnailPath,
            originalSizeBytes = result.originalSizeBytes,
            compressedSizeBytes = result.compressedSizeBytes,
            compressionPreset = draft.selectedPreset.name,
            durationMs = result.durationMs,
            mimeType = result.mimeType,
            timestamp = now,
            status = MessageStatus.QUEUED.name,
            queuedReason = if (prefs.strictOfflineMode) "Strict Offline Mode enabled" else "Waiting for peer delivery"
        )
        db.messageDao().updateMessage(updated)

        val preview = caption.trim().ifBlank {
            if (draft.mediaType == MediaType.VIDEO) "Video (${Formatters.formatBytes(result.compressedSizeBytes)})"
            else "Photo (${Formatters.formatBytes(result.compressedSizeBytes)})"
        }
        val queueItem = QueueItemEntity(
            id = "q_${UUID.randomUUID().toString().take(8)}",
            messageId = msgId,
            chatId = chatId,
            targetName = contact.displayName,
            mediaType = draft.mediaType.name,
            previewText = preview,
            state = QueueState.PENDING.name,
            priority = 1,
            payloadBytes = result.compressedSizeBytes,
            createdAt = now,
            nextRetryAt = now,
            lastError = ""
        )
        db.queueDao().upsertItem(queueItem)

        attemptDeliverQueueItem(queueItem.id)
        return result
    }

    suspend fun attemptDeliverQueueItem(queueItemId: String): Boolean {
        val item = db.queueDao().getById(queueItemId) ?: return false
        val msg = db.messageDao().getMessageById(item.messageId) ?: run {
            db.queueDao().deleteItem(queueItemId)
            return false
        }
        val contact = db.contactDao().getContactById(item.chatId) ?: return false
        val prefs = prefsManager.preferencesFlow.first()

        if (prefs.strictOfflineMode) {
            db.queueDao().updateItemState(
                id = item.id,
                state = QueueState.WAITING_PEER.name,
                attempts = item.attempts,
                nextRetryAt = System.currentTimeMillis() + 30_000L,
                lastError = "Offline Mode active — held safely in queue"
            )
            db.messageDao().updateStatus(
                id = msg.id,
                status = MessageStatus.QUEUED.name,
                reason = "Offline Mode active",
                retryCount = item.attempts
            )
            return false
        }

        // Real Internet Relay delivery if online, allowed by mode, and relay URL is configured
        val netStatus = networkMonitor.networkStatus.value
        val allowInternet = prefs.connectivityMode != ConnectivityMode.OFFLINE_P2P_ONLY && !prefs.strictOfflineMode
        if (allowInternet && netStatus.isOnline && prefs.relayServerUrl.startsWith("https://")) {
            val relayAttempt = item.attempts + 1
            db.queueDao().updateItemState(item.id, QueueState.RETRYING.name, relayAttempt, System.currentTimeMillis(), "Sending via Internet (${netStatus.transportLabel})")
            val relayOk = sendViaHttpsRelay(
                relayUrl = prefs.relayServerUrl,
                senderName = prefs.displayName,
                senderDeviceId = prefs.deviceId,
                targetName = contact.displayName,
                message = msg
            )
            if (relayOk.isSuccess) {
                db.queueDao().updateItemState(item.id, QueueState.SENT.name, relayAttempt, System.currentTimeMillis(), "Sent via ${netStatus.transportLabel}")
                db.messageDao().updateStatus(msg.id, MessageStatus.SENT.name, "", relayAttempt)
                return true
            }
        }

        // If user selected INTERNET_FIRST only and internet is down, wait for internet
        if (prefs.connectivityMode == ConnectivityMode.INTERNET_FIRST && !netStatus.isOnline) {
            val waitReason = "Waiting for internet connection"
            db.queueDao().updateItemState(item.id, QueueState.WAITING_PEER.name, item.attempts, System.currentTimeMillis() + 20_000L, waitReason)
            db.messageDao().updateStatus(msg.id, MessageStatus.QUEUED.name, waitReason, item.attempts)
            return false
        }

        // Real TCP socket delivery if contact has a reachable LAN / Wi-Fi Direct IP
        if (contact.hostIp.isBlank()) {
            val nextReason = when {
                netStatus.isOnline && prefs.relayServerUrl.isBlank() -> "Online (${netStatus.transportLabel}) · add peer IP or relay URL"
                contact.isOnline -> "Waiting for peer Wi-Fi Direct IP handshake"
                else -> "Peer out of Wi-Fi Direct range"
            }
            db.queueDao().updateItemState(
                id = item.id,
                state = QueueState.WAITING_PEER.name,
                attempts = item.attempts,
                nextRetryAt = System.currentTimeMillis() + 25_000L,
                lastError = nextReason
            )
            db.messageDao().updateStatus(
                id = msg.id,
                status = MessageStatus.QUEUED.name,
                reason = nextReason,
                retryCount = item.attempts
            )
            return false
        }

        val newAttempts = item.attempts + 1
        db.queueDao().updateItemState(item.id, QueueState.RETRYING.name, newAttempts, System.currentTimeMillis(), "")
        db.messageDao().updateStatus(msg.id, MessageStatus.SENDING.name, "Sending via offline P2P…", newAttempts)

        val result = transport.sendPacketToPeer(
            hostIp = contact.hostIp,
            senderName = prefs.displayName,
            senderDeviceId = prefs.deviceId,
            messageId = msg.id,
            text = msg.text,
            mediaType = msg.mediaType,
            localMediaPath = msg.localMediaPath,
            mimeType = msg.mimeType,
            originalSizeBytes = msg.originalSizeBytes,
            compressedSizeBytes = msg.compressedSizeBytes,
            durationMs = msg.durationMs,
            timestamp = msg.timestamp
        )

        return if (result.isSuccess) {
            db.queueDao().updateItemState(item.id, QueueState.SENT.name, newAttempts, System.currentTimeMillis(), "")
            db.messageDao().updateStatus(msg.id, MessageStatus.DELIVERED.name, "", newAttempts)
            true
        } else {
            val err = result.exceptionOrNull()?.localizedMessage ?: "Socket connection failed"
            val backoffMs = (5_000L * (1L shl newAttempts.coerceAtMost(4))).coerceAtMost(120_000L)
            val newState = if (newAttempts >= item.maxAttempts) QueueState.FAILED else QueueState.PENDING
            db.queueDao().updateItemState(item.id, newState.name, newAttempts, System.currentTimeMillis() + backoffMs, err)
            db.messageDao().updateStatus(
                msg.id,
                if (newState == QueueState.FAILED) MessageStatus.FAILED.name else MessageStatus.QUEUED.name,
                err,
                newAttempts
            )
            false
        }
    }

    suspend fun retryAllQueued(): Pair<Int, Int> {
        val pending = db.queueDao().getDeliverableItems()
        var delivered = 0
        for (item in pending) {
            if (attemptDeliverQueueItem(item.id)) delivered++
        }
        return delivered to pending.size
    }

    /**
     * Explicit local loopback flush for testing queue drain on a single device/emulator
     * when no second Wi-Fi Direct peer is physically nearby.
     */
    suspend fun simulateLocalQueueFlush(): Int {
        val pending = db.queueDao().getDeliverableItems()
        var flushed = 0
        for (item in pending) {
            val msg = db.messageDao().getMessageById(item.messageId) ?: continue
            db.queueDao().updateItemState(item.id, QueueState.RETRYING.name, item.attempts + 1, System.currentTimeMillis(), "Local test sync")
            db.messageDao().updateStatus(msg.id, MessageStatus.SENDING.name, "Syncing…", item.attempts + 1)
            delay(260)
            db.queueDao().updateItemState(item.id, QueueState.SENT.name, item.attempts + 1, System.currentTimeMillis(), "Delivered (local loopback)")
            db.messageDao().updateStatus(msg.id, MessageStatus.DELIVERED.name, "", item.attempts + 1)
            flushed++
        }
        return flushed
    }

    suspend fun removeQueueItem(queueItemId: String) {
        db.queueDao().deleteItem(queueItemId)
    }

    suspend fun clearCompletedQueue() {
        db.queueDao().clearCompleted()
    }

    suspend fun retryDueQueuedItems(): Int {
        val prefs = prefsManager.preferencesFlow.first()
        if (prefs.strictOfflineMode || !prefs.autoRetryQueue) return 0
        val due = db.queueDao().getDueItems(System.currentTimeMillis())
        var delivered = 0
        for (item in due) {
            if (attemptDeliverQueueItem(item.id)) delivered++
        }
        return delivered
    }

    suspend fun boostQueuePriority(queueItemId: String) {
        db.queueDao().updatePriority(queueItemId, priority = 2, nextRetryAt = System.currentTimeMillis())
    }

    suspend fun deleteMultipleMedia(messageIds: List<String>): Pair<Int, Long> {
        return storageManager.deleteMultipleMedia(messageIds)
    }

    suspend fun enforceStoragePolicy(): Long {
        val prefs = prefsManager.preferencesFlow.first()
        val savings = totalSavingsFlow.first() ?: 0L
        return storageManager.enforceStoragePolicy(
            autoCleanCache = prefs.autoCleanCache,
            maxLimitMb = prefs.maxCacheLimitMb,
            savingsFromDb = savings
        )
    }

    suspend fun handleIncomingPacket(packet: IncomingOfflinePacket) {
        val contactId = "peer_${packet.senderDeviceId.lowercase()}"
        val existing = db.contactDao().getContactById(contactId)
        if (existing == null) {
            db.contactDao().upsertContact(
                ContactEntity(
                    id = contactId,
                    displayName = packet.senderName,
                    handle = "@${packet.senderDeviceId.lowercase()}.p2p",
                    about = "Connected via offline P2P",
                    isOnline = true,
                    unreadCount = 1,
                    accentIndex = (packet.senderName.hashCode() and 0x7FFFFFFF) % 5,
                    lastSeenAt = packet.timestamp
                )
            )
        } else {
            db.contactDao().incrementUnread(contactId, packet.timestamp)
            db.contactDao().setOnlineStatus(contactId, true, packet.timestamp)
        }
        db.messageDao().insertMessage(
            MessageEntity(
                id = packet.messageId,
                chatId = contactId,
                senderId = contactId,
                text = packet.text,
                mediaType = packet.mediaType,
                localMediaPath = packet.localMediaPath,
                thumbnailPath = packet.localMediaPath,
                originalSizeBytes = packet.originalSizeBytes,
                compressedSizeBytes = packet.compressedSizeBytes,
                mimeType = packet.mimeType,
                durationMs = packet.durationMs,
                timestamp = packet.timestamp,
                status = MessageStatus.DELIVERED.name
            )
        )
    }

    suspend fun updatePeerIpForContact(chatId: String, hostIp: String) {
        val contact = db.contactDao().getContactById(chatId) ?: return
        db.contactDao().updatePeerNetwork(chatId, hostIp.trim(), contact.deviceAddress, hostIp.isNotBlank())
    }

    suspend fun logCall(
        contactId: String,
        contactName: String,
        accentIndex: Int,
        callType: CallType,
        direction: CallDirection,
        statusLabel: String,
        durationSeconds: Int
    ) {
        db.callLogDao().insertCallLog(
            CallLogEntity(
                id = "call_${UUID.randomUUID().toString().take(8)}",
                contactId = contactId,
                contactName = contactName,
                accentIndex = accentIndex,
                callType = callType.name,
                direction = direction.name,
                statusLabel = statusLabel,
                durationSeconds = durationSeconds,
                timestamp = System.currentTimeMillis()
            )
        )
    }

    suspend fun deleteCallLog(id: String) {
        db.callLogDao().deleteCallLog(id)
    }

    suspend fun clearCallLogs() {
        db.callLogDao().clearAll()
    }

    private suspend fun sendViaHttpsRelay(
        relayUrl: String,
        senderName: String,
        senderDeviceId: String,
        targetName: String,
        message: MessageEntity
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL(relayUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 5000
                readTimeout = 8000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }
            val payload = JSONObject().apply {
                put("messageId", message.id)
                put("senderName", senderName)
                put("senderDeviceId", senderDeviceId)
                put("targetName", targetName)
                put("text", message.text)
                put("mediaType", message.mediaType)
                put("compressedSizeBytes", message.compressedSizeBytes)
                put("timestamp", message.timestamp)
            }.toString()
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(payload)
                writer.flush()
            }
            val code = conn.responseCode
            conn.disconnect()
            if (code !in 200..299) error("Relay returned HTTP $code")
        }
    }

    suspend fun resetAllData() {
        db.queueDao().clearAll()
        db.messageDao().deleteAllMessages()
        db.callLogDao().clearAll()
        storageManager.clearTempCache()
    }
}
