package com.example.data.local

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

@Database(
    entities = [ContactEntity::class, MessageEntity::class, QueueItemEntity::class, CallLogEntity::class],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun contactDao(): ContactDao
    abstract fun messageDao(): MessageDao
    abstract fun queueDao(): QueueDao
    abstract fun callLogDao(): CallLogDao

    companion object {
        const val DB_NAME = "baatcheet_offline.db"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `call_logs` (
                        `id` TEXT NOT NULL,
                        `contactId` TEXT NOT NULL,
                        `contactName` TEXT NOT NULL,
                        `accentIndex` INTEGER NOT NULL,
                        `callType` TEXT NOT NULL,
                        `direction` TEXT NOT NULL,
                        `statusLabel` TEXT NOT NULL,
                        `durationSeconds` INTEGER NOT NULL,
                        `timestamp` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_call_logs_timestamp` ON `call_logs` (`timestamp`)")
            }
        }

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    DB_NAME
                ).addMigrations(MIGRATION_1_2)
                    .build().also { INSTANCE = it }
            }
        }

        suspend fun seedIfEmpty(context: Context, db: AppDatabase) = withContext(Dispatchers.IO) {
            if (db.callLogDao().countCalls() == 0) {
                val now = System.currentTimeMillis()
                val min = 60_000L
                val hr = 60 * min
                listOf(
                    CallLogEntity(
                        id = "call_1",
                        contactId = "c_rohan",
                        contactName = "Rohan Verma",
                        accentIndex = 0,
                        callType = "VOICE",
                        direction = "OUTGOING",
                        statusLabel = "Wi-Fi Direct · Connected",
                        durationSeconds = 184,
                        timestamp = now - 35 * min
                    ),
                    CallLogEntity(
                        id = "call_2",
                        contactId = "c_priya",
                        contactName = "Priya Patel",
                        accentIndex = 1,
                        callType = "VIDEO",
                        direction = "MISSED",
                        statusLabel = "Missed offline call",
                        durationSeconds = 0,
                        timestamp = now - 3 * hr
                    ),
                    CallLogEntity(
                        id = "call_3",
                        contactId = "c_family",
                        contactName = "Home Family Group",
                        accentIndex = 2,
                        callType = "VOICE",
                        direction = "INCOMING",
                        statusLabel = "Local LAN · Connected",
                        durationSeconds = 76,
                        timestamp = now - 20 * hr
                    )
                ).forEach { db.callLogDao().insertCallLog(it) }
            }

            if (db.contactDao().countContacts() > 0) return@withContext

            val imagesDir = File(context.filesDir, "media/images").apply { mkdirs() }
            val sunsetFile = writeDrawableAsJpeg(context, R.drawable.img_sample_sunset, File(imagesDir, "seed_sunset.jpg"), 74)
            val chaiFile = writeDrawableAsJpeg(context, R.drawable.img_sample_chai, File(imagesDir, "seed_chai.jpg"), 76)

            val now = System.currentTimeMillis()
            val min = 60_000L
            val hr = 60 * min

            val contacts = listOf(
                ContactEntity(
                    id = "c_rohan",
                    displayName = "Rohan Verma",
                    handle = "@rohan.p2p",
                    about = "Nearby on hostel Wi-Fi Direct",
                    isOnline = true,
                    isPinned = true,
                    unreadCount = 2,
                    accentIndex = 0,
                    lastSeenAt = now - 3 * min
                ),
                ContactEntity(
                    id = "c_priya",
                    displayName = "Priya Patel",
                    handle = "@priya.local",
                    about = "Field trip photos — offline mode",
                    isOnline = false,
                    isPinned = true,
                    unreadCount = 0,
                    accentIndex = 1,
                    lastSeenAt = now - 22 * min
                ),
                ContactEntity(
                    id = "c_family",
                    displayName = "Home Family Group",
                    handle = "mesh://family",
                    about = "Local LAN group · 4 members",
                    isOnline = true,
                    isPinned = false,
                    unreadCount = 1,
                    accentIndex = 2,
                    lastSeenAt = now - 2 * hr
                ),
                ContactEntity(
                    id = "c_kabir",
                    displayName = "Kabir Singh",
                    handle = "@kabir.note",
                    about = "Always keep battery saver off for mesh",
                    isOnline = false,
                    isPinned = false,
                    unreadCount = 0,
                    accentIndex = 3,
                    lastSeenAt = now - 26 * hr
                )
            )

            val messages = listOf(
                MessageEntity(
                    id = "m_r1",
                    chatId = "c_rohan",
                    senderId = "c_rohan",
                    text = "Bhai bina internet ke bhi ye kaam kar raha hai!",
                    timestamp = now - 48 * min,
                    status = "READ"
                ),
                MessageEntity(
                    id = "m_r2",
                    chatId = "c_rohan",
                    senderId = "me",
                    text = "Haan! Direct Wi-Fi se text aur compressed photo dono jaa rahe hain.",
                    timestamp = now - 42 * min,
                    status = "DELIVERED"
                ),
                MessageEntity(
                    id = "m_r3",
                    chatId = "c_rohan",
                    senderId = "me",
                    text = "Subah ki chai aur notes — Data Saver se 72% space bacha",
                    mediaType = "IMAGE",
                    localMediaPath = chaiFile?.absolutePath,
                    thumbnailPath = chaiFile?.absolutePath,
                    originalSizeBytes = (chaiFile?.length() ?: 160_000L) * 3 + 48_000L,
                    compressedSizeBytes = chaiFile?.length() ?: 160_000L,
                    compressionPreset = "BALANCED",
                    mimeType = "image/jpeg",
                    timestamp = now - 15 * min,
                    status = "READ"
                ),
                MessageEntity(
                    id = "m_r4",
                    chatId = "c_rohan",
                    senderId = "c_rohan",
                    text = "Waah photo bilkul sharp hai! Shaam ko milte hain terrace par.",
                    timestamp = now - 5 * min,
                    status = "READ"
                ),
                MessageEntity(
                    id = "m_r5",
                    chatId = "c_rohan",
                    senderId = "c_rohan",
                    text = "Kal ki video clip bhi bhej dena compress karke.",
                    timestamp = now - 3 * min,
                    status = "READ"
                ),
                MessageEntity(
                    id = "m_p1",
                    chatId = "c_priya",
                    senderId = "c_priya",
                    text = "Ghat ke paas sunset ka photo liya tha, dekho!",
                    mediaType = "IMAGE",
                    localMediaPath = sunsetFile?.absolutePath,
                    thumbnailPath = sunsetFile?.absolutePath,
                    originalSizeBytes = (sunsetFile?.length() ?: 210_000L) * 3 + 95_000L,
                    compressedSizeBytes = sunsetFile?.length() ?: 210_000L,
                    compressionPreset = "BALANCED",
                    mimeType = "image/jpeg",
                    timestamp = now - 40 * min,
                    status = "READ"
                ),
                MessageEntity(
                    id = "m_p2",
                    chatId = "c_priya",
                    senderId = "me",
                    text = "Mast photo hai! Network aate hi baaki clip bhi deliver ho jayegi.",
                    timestamp = now - 22 * min,
                    status = "QUEUED",
                    queuedReason = "Peer out of Wi-Fi Direct range"
                ),
                MessageEntity(
                    id = "m_f1",
                    chatId = "c_family",
                    senderId = "c_family",
                    text = "Maa: Sab log ghar pahunch gaye? Offline message bhej do.",
                    timestamp = now - 2 * hr,
                    status = "READ"
                ),
                MessageEntity(
                    id = "m_k1",
                    chatId = "c_kabir",
                    senderId = "me",
                    text = "Assignment PDF ka photo compress karke queue me daal diya hai.",
                    timestamp = now - 26 * hr,
                    status = "FAILED",
                    retryCount = 2,
                    queuedReason = "Peer socket timed out"
                )
            )

            val queueItems = listOf(
                QueueItemEntity(
                    id = "q_p2",
                    messageId = "m_p2",
                    chatId = "c_priya",
                    targetName = "Priya Patel",
                    mediaType = "NONE",
                    previewText = "Mast photo hai! Network aate hi baaki clip bhi deliver ho jayegi.",
                    state = "WAITING_PEER",
                    priority = 0,
                    attempts = 0,
                    payloadBytes = 148L,
                    createdAt = now - 22 * min,
                    nextRetryAt = now + 60_000L,
                    lastError = "Peer out of Wi-Fi Direct range"
                ),
                QueueItemEntity(
                    id = "q_k1",
                    messageId = "m_k1",
                    chatId = "c_kabir",
                    targetName = "Kabir Singh",
                    mediaType = "NONE",
                    previewText = "Assignment PDF ka photo compress karke queue me daal diya hai.",
                    state = "FAILED",
                    priority = 0,
                    attempts = 2,
                    payloadBytes = 186L,
                    createdAt = now - 26 * hr,
                    nextRetryAt = now,
                    lastError = "Peer socket timed out"
                )
            )

            db.contactDao().upsertContacts(contacts)
            db.messageDao().insertMessages(messages)
            db.queueDao().upsertItems(queueItems)
        }

        private fun writeDrawableAsJpeg(
            context: Context,
            resId: Int,
            targetFile: File,
            quality: Int
        ): File? {
            return try {
                val bitmap = BitmapFactory.decodeResource(context.resources, resId) ?: return null
                FileOutputStream(targetFile).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
                }
                bitmap.recycle()
                targetFile
            } catch (_: Exception) {
                null
            }
        }
    }
}
