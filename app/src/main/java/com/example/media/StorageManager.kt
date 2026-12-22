package com.example.media

import android.content.Context
import android.os.StatFs
import com.example.data.CompressionPreset
import com.example.data.StorageStats
import com.example.data.local.AppDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class StorageManager(
    private val context: Context,
    private val db: AppDatabase,
    private val compressor: MediaCompressor
) {

    suspend fun computeStats(savingsFromDb: Long): StorageStats = withContext(Dispatchers.IO) {
        val images = directorySizeAndCount(File(context.filesDir, "media/images"))
        val videos = directorySizeAndCount(File(context.filesDir, "media/videos"))
        val thumbs = directorySizeAndCount(File(context.filesDir, "media/thumbs"))
        val cacheBytes = directorySizeAndCount(context.cacheDir).first
        val dbFile = context.getDatabasePath(AppDatabase.DB_NAME)
        val dbWal = File(dbFile.absolutePath + "-wal")
        val dbShm = File(dbFile.absolutePath + "-shm")
        val dbBytes = (if (dbFile.exists()) dbFile.length() else 0L) +
            (if (dbWal.exists()) dbWal.length() else 0L) +
            (if (dbShm.exists()) dbShm.length() else 0L)

        val statFs = runCatching { StatFs(context.filesDir.absolutePath) }.getOrNull()
        val freeBytes = statFs?.availableBytes ?: 0L
        val totalBytes = statFs?.totalBytes ?: 0L

        StorageStats(
            imagesBytes = images.first,
            videosBytes = videos.first,
            thumbnailsBytes = thumbs.first,
            databaseBytes = dbBytes,
            cacheBytes = cacheBytes,
            freeDeviceBytes = freeBytes,
            totalDeviceBytes = totalBytes,
            totalSavedByCompressionBytes = savingsFromDb,
            imageCount = images.second,
            videoCount = videos.second,
            totalMediaCount = images.second + videos.second
        )
    }

    suspend fun clearTempCache(): Long = withContext(Dispatchers.IO) {
        val before = directorySizeAndCount(context.cacheDir).first
        context.cacheDir.listFiles()?.forEach { child ->
            runCatching { child.deleteRecursively() }
        }
        before
    }

    suspend fun deleteMediaForMessage(messageId: String): Long = withContext(Dispatchers.IO) {
        val msg = db.messageDao().getMessageById(messageId) ?: return@withContext 0L
        var freed = 0L
        msg.localMediaPath?.let { path ->
            val f = File(path)
            if (f.exists()) {
                freed += f.length()
                f.delete()
            }
        }
        msg.thumbnailPath?.let { path ->
            if (path != msg.localMediaPath) {
                val f = File(path)
                if (f.exists()) {
                    freed += f.length()
                    f.delete()
                }
            }
        }
        val label = if (msg.mediaType == "VIDEO") "Video removed from storage" else "Photo removed from storage"
        db.messageDao().clearMediaPath(messageId, msg.text.ifBlank { label })
        freed
    }

    suspend fun deleteMediaOlderThanDays(days: Int): Pair<Int, Long> = withContext(Dispatchers.IO) {
        val cutoff = System.currentTimeMillis() - (days.toLong() * 24L * 60L * 60L * 1000L)
        val oldItems = db.messageDao().getMediaOlderThan(cutoff)
        var freed = 0L
        oldItems.forEach { msg ->
            freed += deleteMediaForMessage(msg.id)
        }
        oldItems.size to freed
    }

    suspend fun recompressAllImages(preset: CompressionPreset): Pair<Int, Long> = withContext(Dispatchers.IO) {
        val images = db.messageDao().getAllImageMessages()
        var optimizedCount = 0
        var totalFreed = 0L
        for (msg in images) {
            val path = msg.localMediaPath ?: continue
            val file = File(path)
            if (!file.exists()) continue
            val before = file.length()
            val after = compressor.recompressExistingImage(path, preset)
            if (after in 1 until before) {
                optimizedCount++
                totalFreed += (before - after)
                db.messageDao().updateCompressedMedia(msg.id, path, after)
            }
        }
        return@withContext optimizedCount to totalFreed
    }

    suspend fun deleteMultipleMedia(messageIds: List<String>): Pair<Int, Long> = withContext(Dispatchers.IO) {
        var deletedCount = 0
        var totalFreed = 0L
        messageIds.forEach { id ->
            totalFreed += deleteMediaForMessage(id)
            deletedCount++
        }
        deletedCount to totalFreed
    }

    suspend fun enforceStoragePolicy(
        autoCleanCache: Boolean,
        maxLimitMb: Int,
        savingsFromDb: Long
    ): Long = withContext(Dispatchers.IO) {
        if (!autoCleanCache) return@withContext 0L
        var freed = 0L
        val stats = computeStats(savingsFromDb)
        val limitBytes = maxLimitMb.toLong() * 1024L * 1024L
        // Always clean stale temp files when over 10 MB or over the user limit
        if (stats.cacheBytes > 10L * 1024L * 1024L || stats.totalAppUsedBytes > limitBytes) {
            freed += clearTempCache()
        }
        // If still over limit, remove oldest orphaned thumbnails
        val updated = computeStats(savingsFromDb)
        if (updated.totalAppUsedBytes > limitBytes) {
            val thumbsDir = File(context.filesDir, "media/thumbs")
            thumbsDir.listFiles()
                ?.filter { it.isFile }
                ?.sortedBy { it.lastModified() }
                ?.forEach { thumb ->
                    if (computeStats(savingsFromDb).totalAppUsedBytes <= limitBytes) return@forEach
                    freed += thumb.length()
                    thumb.delete()
                }
        }
        freed
    }

    private fun directorySizeAndCount(dir: File): Pair<Long, Int> {
        if (!dir.exists()) return 0L to 0
        var total = 0L
        var count = 0
        dir.walkTopDown().filter { it.isFile }.forEach { file ->
            total += file.length()
            count++
        }
        return total to count
    }
}
