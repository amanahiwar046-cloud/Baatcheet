package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "contacts")
data class ContactEntity(
    @PrimaryKey val id: String,
    val displayName: String,
    val handle: String,
    val deviceAddress: String = "",
    val hostIp: String = "",
    val about: String = "Hey there! Using BaatCheet offline.",
    val isOnline: Boolean = false,
    val isPinned: Boolean = false,
    val isMuted: Boolean = false,
    val unreadCount: Int = 0,
    val accentIndex: Int = 0,
    val lastSeenAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "messages",
    indices = [
        Index(value = ["chatId", "timestamp"]),
        Index(value = ["status"])
    ]
)
data class MessageEntity(
    @PrimaryKey val id: String,
    val chatId: String,
    val senderId: String, // "me" or contactId
    val text: String,
    val mediaType: String = "NONE", // NONE, IMAGE, VIDEO
    val localMediaPath: String? = null,
    val thumbnailPath: String? = null,
    val originalSizeBytes: Long = 0L,
    val compressedSizeBytes: Long = 0L,
    val compressionPreset: String = "BALANCED",
    val durationMs: Long = 0L,
    val mimeType: String = "",
    val timestamp: Long = System.currentTimeMillis(),
    val status: String = "QUEUED", // COMPRESSING, QUEUED, SENDING, SENT, DELIVERED, READ, FAILED
    val retryCount: Int = 0,
    val queuedReason: String = ""
)

@Entity(
    tableName = "queue_items",
    indices = [
        Index(value = ["messageId"], unique = true),
        Index(value = ["state", "nextRetryAt"])
    ]
)
data class QueueItemEntity(
    @PrimaryKey val id: String,
    val messageId: String,
    val chatId: String,
    val targetName: String,
    val mediaType: String = "NONE",
    val previewText: String = "",
    val state: String = "WAITING_PEER", // WAITING_PEER, PENDING, RETRYING, SENT, FAILED
    val priority: Int = 0, // 0 normal text, 1 compressed media
    val attempts: Int = 0,
    val maxAttempts: Int = 5,
    val payloadBytes: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
    val nextRetryAt: Long = System.currentTimeMillis(),
    val lastError: String = ""
)

@Entity(
    tableName = "call_logs",
    indices = [Index(value = ["timestamp"])]
)
data class CallLogEntity(
    @PrimaryKey val id: String,
    val contactId: String,
    val contactName: String,
    val accentIndex: Int = 0,
    val callType: String = "VOICE",     // VOICE, VIDEO
    val direction: String = "OUTGOING", // OUTGOING, INCOMING, MISSED
    val statusLabel: String = "Offline · No Peer",
    val durationSeconds: Int = 0,
    val timestamp: Long = System.currentTimeMillis()
)
