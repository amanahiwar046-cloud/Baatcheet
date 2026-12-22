package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ContactDao {
    @Query("SELECT * FROM contacts ORDER BY isPinned DESC, lastSeenAt DESC")
    fun observeContacts(): Flow<List<ContactEntity>>

    @Query("SELECT * FROM contacts WHERE id = :id LIMIT 1")
    fun observeContact(id: String): Flow<ContactEntity?>

    @Query("SELECT * FROM contacts WHERE id = :id LIMIT 1")
    suspend fun getContactById(id: String): ContactEntity?

    @Query("SELECT COUNT(*) FROM contacts")
    suspend fun countContacts(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertContact(contact: ContactEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertContacts(contacts: List<ContactEntity>)

    @Query("UPDATE contacts SET unreadCount = 0 WHERE id = :chatId")
    suspend fun clearUnread(chatId: String)

    @Query("UPDATE contacts SET unreadCount = unreadCount + 1, lastSeenAt = :timestamp WHERE id = :chatId")
    suspend fun incrementUnread(chatId: String, timestamp: Long)

    @Query("UPDATE contacts SET isPinned = :pinned WHERE id = :chatId")
    suspend fun setPinned(chatId: String, pinned: Boolean)

    @Query("UPDATE contacts SET isOnline = :online, lastSeenAt = :timestamp WHERE id = :chatId")
    suspend fun setOnlineStatus(chatId: String, online: Boolean, timestamp: Long)

    @Query("UPDATE contacts SET lastSeenAt = :timestamp WHERE id = :chatId")
    suspend fun touchLastSeen(chatId: String, timestamp: Long)

    @Query("UPDATE contacts SET hostIp = :hostIp, deviceAddress = :deviceAddress, isOnline = :isOnline WHERE id = :chatId")
    suspend fun updatePeerNetwork(chatId: String, hostIp: String, deviceAddress: String, isOnline: Boolean)

    @Query("DELETE FROM contacts WHERE id = :chatId")
    suspend fun deleteContact(chatId: String)
}

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE chatId = :chatId ORDER BY timestamp ASC")
    fun observeMessagesForChat(chatId: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages ORDER BY timestamp DESC")
    fun observeAllMessages(): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE mediaType != 'NONE' AND localMediaPath IS NOT NULL ORDER BY timestamp DESC")
    fun observeMediaMessages(): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE id = :id LIMIT 1")
    suspend fun getMessageById(id: String): MessageEntity?

    @Query("SELECT * FROM messages WHERE mediaType = 'IMAGE' AND localMediaPath IS NOT NULL")
    suspend fun getAllImageMessages(): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE mediaType != 'NONE' AND localMediaPath IS NOT NULL AND timestamp < :cutoffMillis")
    suspend fun getMediaOlderThan(cutoffMillis: Long): List<MessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: MessageEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessages(messages: List<MessageEntity>)

    @Update
    suspend fun updateMessage(message: MessageEntity)

    @Query("UPDATE messages SET status = :status, queuedReason = :reason, retryCount = :retryCount WHERE id = :id")
    suspend fun updateStatus(id: String, status: String, reason: String, retryCount: Int)

    @Query("UPDATE messages SET localMediaPath = :localPath, compressedSizeBytes = :compressedBytes WHERE id = :id")
    suspend fun updateCompressedMedia(id: String, localPath: String, compressedBytes: Long)

    @Query("UPDATE messages SET localMediaPath = NULL, thumbnailPath = NULL, text = :fallbackText WHERE id = :id")
    suspend fun clearMediaPath(id: String, fallbackText: String)

    @Query("DELETE FROM messages WHERE id = :id")
    suspend fun deleteMessage(id: String)

    @Query("DELETE FROM messages WHERE chatId = :chatId")
    suspend fun deleteMessagesForChat(chatId: String)

    @Query("DELETE FROM messages")
    suspend fun deleteAllMessages()

    @Query("SELECT SUM(CASE WHEN originalSizeBytes > compressedSizeBytes THEN (originalSizeBytes - compressedSizeBytes) ELSE 0 END) FROM messages WHERE mediaType != 'NONE'")
    fun observeTotalCompressionSavings(): Flow<Long?>
}

@Dao
interface QueueDao {
    @Query("SELECT * FROM queue_items ORDER BY CASE state WHEN 'RETRYING' THEN 0 WHEN 'PENDING' THEN 1 WHEN 'WAITING_PEER' THEN 2 WHEN 'FAILED' THEN 3 ELSE 4 END, createdAt ASC")
    fun observeQueueItems(): Flow<List<QueueItemEntity>>

    @Query("SELECT * FROM queue_items WHERE state IN ('WAITING_PEER', 'PENDING', 'FAILED') ORDER BY priority DESC, createdAt ASC")
    suspend fun getDeliverableItems(): List<QueueItemEntity>

    @Query("SELECT * FROM queue_items WHERE state IN ('WAITING_PEER', 'PENDING') AND nextRetryAt <= :nowMillis ORDER BY priority DESC, createdAt ASC")
    suspend fun getDueItems(nowMillis: Long): List<QueueItemEntity>

    @Query("UPDATE queue_items SET priority = :priority, nextRetryAt = :nextRetryAt WHERE id = :id")
    suspend fun updatePriority(id: String, priority: Int, nextRetryAt: Long)

    @Query("SELECT * FROM queue_items WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): QueueItemEntity?

    @Query("SELECT * FROM queue_items WHERE messageId = :messageId LIMIT 1")
    suspend fun getByMessageId(messageId: String): QueueItemEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertItem(item: QueueItemEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertItems(items: List<QueueItemEntity>)

    @Query("UPDATE queue_items SET state = :state, attempts = :attempts, nextRetryAt = :nextRetryAt, lastError = :lastError WHERE id = :id")
    suspend fun updateItemState(id: String, state: String, attempts: Int, nextRetryAt: Long, lastError: String)

    @Query("DELETE FROM queue_items WHERE id = :id")
    suspend fun deleteItem(id: String)

    @Query("DELETE FROM queue_items WHERE messageId = :messageId")
    suspend fun deleteByMessageId(messageId: String)

    @Query("DELETE FROM queue_items WHERE state = 'SENT'")
    suspend fun clearCompleted()

    @Query("DELETE FROM queue_items")
    suspend fun clearAll()
}

@Dao
interface CallLogDao {
    @Query("SELECT * FROM call_logs ORDER BY timestamp DESC")
    fun observeCallLogs(): Flow<List<CallLogEntity>>

    @Query("SELECT COUNT(*) FROM call_logs")
    suspend fun countCalls(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCallLog(log: CallLogEntity)

    @Query("DELETE FROM call_logs WHERE id = :id")
    suspend fun deleteCallLog(id: String)

    @Query("DELETE FROM call_logs")
    suspend fun clearAll()
}
