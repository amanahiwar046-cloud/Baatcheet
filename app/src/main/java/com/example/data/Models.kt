package com.example.data

import android.net.Uri
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class MediaType {
    NONE,
    IMAGE,
    VIDEO
}

enum class MessageStatus {
    COMPRESSING,
    QUEUED,
    SENDING,
    SENT,
    DELIVERED,
    READ,
    FAILED
}

enum class CompressionPreset(
    val label: String,
    val description: String,
    val maxDimensionPx: Int,
    val jpegQuality: Int,
    val targetRatioHint: String
) {
    DATA_SAVER(
        label = "Data Saver",
        description = "800px · Smallest size for slow offline transfers",
        maxDimensionPx = 800,
        jpegQuality = 56,
        targetRatioHint = "~82% smaller"
    ),
    BALANCED(
        label = "Balanced",
        description = "1280px · Crisp photos with fast P2P sharing",
        maxDimensionPx = 1280,
        jpegQuality = 76,
        targetRatioHint = "~65% smaller"
    ),
    HIGH(
        label = "High Quality",
        description = "1920px · High detail for memorable moments",
        maxDimensionPx = 1920,
        jpegQuality = 88,
        targetRatioHint = "~35% smaller"
    )
}

enum class QueueState {
    WAITING_PEER,
    PENDING,
    RETRYING,
    SENT,
    FAILED
}

enum class ChatFilter(val label: String) {
    ALL("All"),
    UNREAD("Unread"),
    QUEUED("Queued"),
    PINNED("Pinned")
}

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

enum class StorageCategory(val label: String) {
    ALL("All"),
    IMAGES("Photos"),
    VIDEOS("Videos"),
    LARGE("Large (>500 KB)")
}

enum class QueueFilter(val label: String) {
    ALL("All"),
    PENDING("Pending"),
    FAILED("Failed"),
    SENT("Delivered")
}

enum class CallType {
    VOICE,
    VIDEO
}

enum class CallDirection {
    OUTGOING,
    INCOMING,
    MISSED
}

enum class CallFilter(val label: String) {
    ALL("All"),
    MISSED("Missed"),
    VIDEO("Video")
}

enum class CallPhase {
    IDLE,
    RINGING,
    CONNECTED,
    NO_PEER_REACHABLE,
    ENDED
}

data class ActiveCallSession(
    val contactId: String,
    val contactName: String,
    val accentIndex: Int,
    val hostIp: String,
    val callType: CallType,
    val phase: CallPhase = CallPhase.RINGING,
    val isMuted: Boolean = false,
    val isSpeakerOn: Boolean = false,
    val isVideoEnabled: Boolean = (callType == CallType.VIDEO),
    val useFrontCamera: Boolean = true,
    val elapsedSeconds: Int = 0,
    val statusNote: String = "Connecting over local Wi-Fi Direct…",
    val micLevel: Float = 0f
)

enum class ConnectivityMode(val label: String, val description: String) {
    AUTO_HYBRID("Auto (Hybrid)", "Use Internet when available, switch to Offline P2P automatically"),
    INTERNET_FIRST("Internet Mode", "Prefer internet & queue messages when offline"),
    OFFLINE_P2P_ONLY("Offline P2P Only", "Never use mobile data — Wi-Fi Direct / LAN only")
}

data class UserPreferences(
    val displayName: String = "Aarav Sharma",
    val aboutText: String = "Available online & offline",
    val deviceId: String = "",
    val defaultCompression: CompressionPreset = CompressionPreset.BALANCED,
    val connectivityMode: ConnectivityMode = ConnectivityMode.AUTO_HYBRID,
    val relayServerUrl: String = "",
    val strictOfflineMode: Boolean = false,
    val autoCleanCache: Boolean = true,
    val maxCacheLimitMb: Int = 250,
    val autoRetryQueue: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.SYSTEM
)

data class PendingMediaDraft(
    val sourceUri: Uri,
    val mediaType: MediaType,
    val mimeType: String,
    val originalSizeBytes: Long,
    val width: Int = 0,
    val height: Int = 0,
    val durationMs: Long = 0L,
    val selectedPreset: CompressionPreset = CompressionPreset.BALANCED,
    val estimatedCompressedBytes: Long = 0L
)

data class CompressionResult(
    val localMediaPath: String,
    val thumbnailPath: String?,
    val originalSizeBytes: Long,
    val compressedSizeBytes: Long,
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val mimeType: String
) {
    val savedBytes: Long get() = (originalSizeBytes - compressedSizeBytes).coerceAtLeast(0L)
    val savedPercent: Int
        get() = if (originalSizeBytes <= 0L) 0
        else (((originalSizeBytes - compressedSizeBytes).coerceAtLeast(0L) * 100L) / originalSizeBytes).toInt()
}

data class StorageStats(
    val imagesBytes: Long = 0L,
    val videosBytes: Long = 0L,
    val thumbnailsBytes: Long = 0L,
    val databaseBytes: Long = 0L,
    val cacheBytes: Long = 0L,
    val freeDeviceBytes: Long = 0L,
    val totalDeviceBytes: Long = 0L,
    val totalSavedByCompressionBytes: Long = 0L,
    val imageCount: Int = 0,
    val videoCount: Int = 0,
    val totalMediaCount: Int = 0
) {
    val totalAppUsedBytes: Long
        get() = imagesBytes + videosBytes + thumbnailsBytes + databaseBytes + cacheBytes
}

data class MediaAssetItem(
    val messageId: String,
    val chatId: String,
    val contactName: String,
    val mediaType: MediaType,
    val localMediaPath: String,
    val thumbnailPath: String?,
    val sizeBytes: Long,
    val originalSizeBytes: Long,
    val durationMs: Long,
    val timestamp: Long,
    val isOutgoing: Boolean,
    val caption: String
) {
    val savedPercent: Int
        get() = if (originalSizeBytes <= 0L) 0
        else (((originalSizeBytes - sizeBytes).coerceAtLeast(0L) * 100L) / originalSizeBytes).toInt()
}

data class NearbyPeer(
    val deviceAddress: String,
    val deviceName: String,
    val hostIp: String? = null,
    val port: Int = 45888,
    val isConnected: Boolean = false,
    val signalLabel: String = "Wi-Fi Direct"
)

object Formatters {
    private val timeFormatter = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("h:mm a", Locale.getDefault())
    }
    private val dayMonthFormatter = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("dd MMM", Locale.getDefault())
    }
    private val fullDayFormatter = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("d MMMM yyyy", Locale.getDefault())
    }

    fun formatBytes(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe < 1024L -> "$safe B"
            safe < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", safe / 1024.0)
            safe < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f MB", safe / (1024.0 * 1024.0))
            else -> String.format(Locale.US, "%.2f GB", safe / (1024.0 * 1024.0 * 1024.0))
        }
    }

    fun formatDuration(durationMs: Long): String {
        val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        return String.format(Locale.US, "%d:%02d", minutes, seconds)
    }

    fun formatTime(timestamp: Long): String {
        return timeFormatter.get()?.format(Date(timestamp)) ?: ""
    }

    fun formatChatListTime(timestamp: Long): String {
        val now = Calendar.getInstance()
        val then = Calendar.getInstance().apply { timeInMillis = timestamp }
        return when {
            now.get(Calendar.YEAR) == then.get(Calendar.YEAR) &&
                now.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR) -> {
                timeFormatter.get()?.format(Date(timestamp)) ?: ""
            }
            now.get(Calendar.YEAR) == then.get(Calendar.YEAR) &&
                now.get(Calendar.DAY_OF_YEAR) - then.get(Calendar.DAY_OF_YEAR) == 1 -> {
                "Yesterday"
            }
            else -> dayMonthFormatter.get()?.format(Date(timestamp)) ?: ""
        }
    }

    fun formatDayLabel(timestamp: Long): String {
        val now = Calendar.getInstance()
        val then = Calendar.getInstance().apply { timeInMillis = timestamp }
        return when {
            now.get(Calendar.YEAR) == then.get(Calendar.YEAR) &&
                now.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR) -> "Today"
            now.get(Calendar.YEAR) == then.get(Calendar.YEAR) &&
                now.get(Calendar.DAY_OF_YEAR) - then.get(Calendar.DAY_OF_YEAR) == 1 -> "Yesterday"
            else -> fullDayFormatter.get()?.format(Date(timestamp)) ?: ""
        }
    }

    fun savedPercent(originalBytes: Long, compressedBytes: Long): Int {
        if (originalBytes <= 0L || compressedBytes >= originalBytes) return 0
        return (((originalBytes - compressedBytes) * 100L) / originalBytes).toInt()
    }
}
