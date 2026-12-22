package com.example.util

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Zero-permission saver for photos, videos, and the offline APK using MediaStore on Android 10+.
 */
object MediaDownloadHelper {

    suspend fun saveMediaToDevice(
        context: Context,
        filePath: String,
        isVideo: Boolean
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val source = File(filePath)
            if (!source.exists() || !source.isFile) {
                error("Media file not found on device")
            }

            val ext = source.extension.lowercase().ifBlank { if (isVideo) "mp4" else "jpg" }
            val mimeType = resolveMimeType(ext, isVideo)
            val prefix = if (isVideo) "BaatCheet_VID_" else "BaatCheet_IMG_"
            val displayName = "${prefix}${System.currentTimeMillis()}.$ext"

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val collection = if (isVideo) {
                    MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                } else {
                    MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                }
                val relativePath = if (isVideo) {
                    "${Environment.DIRECTORY_MOVIES}/BaatCheet/"
                } else {
                    "${Environment.DIRECTORY_PICTURES}/BaatCheet/"
                }

                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                    put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }

                val resolver = context.contentResolver
                val uri = resolver.insert(collection, values)
                    ?: error("Could not create Gallery entry")

                try {
                    resolver.openOutputStream(uri)?.use { output ->
                        source.inputStream().use { input -> input.copyTo(output) }
                    } ?: error("Could not open output stream")

                    val done = ContentValues().apply {
                        put(MediaStore.MediaColumns.IS_PENDING, 0)
                    }
                    resolver.update(uri, done, null, null)
                } catch (e: Exception) {
                    resolver.delete(uri, null, null)
                    throw e
                }

                "Saved to Gallery (${relativePath.trimEnd('/')})"
            } else {
                val baseDir = context.getExternalFilesDir(
                    if (isVideo) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES
                ) ?: File(context.filesDir, if (isVideo) "Movies" else "Pictures")
                val targetDir = File(baseDir, "BaatCheet").apply { mkdirs() }
                val destFile = File(targetDir, displayName)
                source.inputStream().use { input ->
                    destFile.outputStream().use { output -> input.copyTo(output) }
                }
                MediaScannerConnection.scanFile(
                    context,
                    arrayOf(destFile.absolutePath),
                    arrayOf(mimeType),
                    null
                )
                "Saved to BaatCheet/${destFile.name}"
            }
        }
    }

    suspend fun saveApkToDownloads(context: Context): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val sourceApk = File(context.applicationInfo.sourceDir)
            if (!sourceApk.exists()) error("App installer package not accessible")

            val displayName = "BaatCheet_${System.currentTimeMillis()}.apk"
            val mimeType = "application/vnd.android.package-archive"

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val relativePath = "${Environment.DIRECTORY_DOWNLOADS}/BaatCheet/"
                val savedViaMediaStore = runCatching {
                    val values = ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                        put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                        put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                        put(MediaStore.MediaColumns.IS_PENDING, 1)
                    }

                    val resolver = context.contentResolver
                    val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                        ?: error("Could not create Downloads entry")

                    try {
                        resolver.openOutputStream(uri)?.use { output ->
                            sourceApk.inputStream().use { input -> input.copyTo(output) }
                        } ?: error("Could not open Downloads stream")

                        val done = ContentValues().apply {
                            put(MediaStore.MediaColumns.IS_PENDING, 0)
                        }
                        resolver.update(uri, done, null, null)
                    } catch (e: Exception) {
                        resolver.delete(uri, null, null)
                        throw e
                    }
                    "Saved to Downloads (${relativePath.trimEnd('/')}/$displayName)"
                }.getOrNull()

                if (savedViaMediaStore != null) {
                    return@runCatching savedViaMediaStore
                }
            }

            // Fallback to app-specific Downloads folder when MediaStore rejects APK MIME type
            val baseDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                ?: File(context.filesDir, "Downloads")
            val targetDir = File(baseDir, "BaatCheet").apply { mkdirs() }
            val destFile = File(targetDir, "BaatCheet.apk")
            sourceApk.copyTo(destFile, overwrite = true)
            "Saved to Downloads/BaatCheet/${destFile.name}"
        }
    }

    private fun resolveMimeType(ext: String, isVideo: Boolean): String {
        return when (ext) {
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "jpg", "jpeg" -> "image/jpeg"
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "3gp" -> "video/3gpp"
            "mp4" -> "video/mp4"
            else -> if (isVideo) "video/mp4" else "image/jpeg"
        }
    }
}
