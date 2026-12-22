package com.example

import com.example.data.CompressionResult
import com.example.data.Formatters
import com.example.data.StorageStats
import org.junit.Assert.assertEquals
import org.junit.Test

class OfflineMediaAndQueueTest {

    @Test
    fun formatBytes_scalesUnitsCleanly() {
        assertEquals("0 B", Formatters.formatBytes(0L))
        assertEquals("512 B", Formatters.formatBytes(512L))
        assertEquals("2.0 KB", Formatters.formatBytes(2048L))
        assertEquals("1.5 MB", Formatters.formatBytes((1.5 * 1024 * 1024).toLong()))
    }

    @Test
    fun savedPercent_computesAccurateCompressionRatio() {
        assertEquals(75, Formatters.savedPercent(originalBytes = 1000L, compressedBytes = 250L))
        assertEquals(0, Formatters.savedPercent(originalBytes = 500L, compressedBytes = 600L))
        assertEquals(0, Formatters.savedPercent(originalBytes = 0L, compressedBytes = 100L))
    }

    @Test
    fun formatDuration_formatsMinutesAndSeconds() {
        assertEquals("0:09", Formatters.formatDuration(9_000L))
        assertEquals("1:05", Formatters.formatDuration(65_000L))
        assertEquals("12:30", Formatters.formatDuration(750_000L))
    }

    @Test
    fun compressionResult_calculatesSavedBytes() {
        val result = CompressionResult(
            localMediaPath = "/tmp/out.jpg",
            thumbnailPath = "/tmp/th.jpg",
            originalSizeBytes = 2_000_000L,
            compressedSizeBytes = 420_000L,
            width = 1280,
            height = 960,
            durationMs = 0L,
            mimeType = "image/jpeg"
        )
        assertEquals(1_580_000L, result.savedBytes)
        assertEquals(79, result.savedPercent)
    }

    @Test
    fun storageStats_sumsAllLocalBuckets() {
        val stats = StorageStats(
            imagesBytes = 1000L,
            videosBytes = 2000L,
            thumbnailsBytes = 300L,
            databaseBytes = 400L,
            cacheBytes = 500L
        )
        assertEquals(4200L, stats.totalAppUsedBytes)
    }
}
