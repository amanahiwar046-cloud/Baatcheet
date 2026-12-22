package com.example.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.CompressionPreset
import com.example.data.CompressionResult
import com.example.data.MediaType
import com.example.data.PendingMediaDraft
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

class MediaCompressor(private val context: Context) {

    val imagesDir: File
        get() = File(context.filesDir, "media/images").apply { mkdirs() }

    val videosDir: File
        get() = File(context.filesDir, "media/videos").apply { mkdirs() }

    val thumbsDir: File
        get() = File(context.filesDir, "media/thumbs").apply { mkdirs() }

    suspend fun inspectPickedMedia(
        uri: Uri,
        defaultPreset: CompressionPreset
    ): PendingMediaDraft = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val mime = resolver.getType(uri) ?: "image/jpeg"
        val isVideo = mime.startsWith("video/")
        val mediaType = if (isVideo) MediaType.VIDEO else MediaType.IMAGE

        var sizeBytes = 0L
        resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (idx >= 0 && !cursor.isNull(idx)) sizeBytes = cursor.getLong(idx)
            }
        }
        if (sizeBytes <= 0L) {
            resolver.openFileDescriptor(uri, "r")?.use { pfd ->
                sizeBytes = pfd.statSize.coerceAtLeast(0L)
            }
        }

        var width = 0
        var height = 0
        var durationMs = 0L

        if (isVideo) {
            val retriever = MediaMetadataRetriever()
            runCatching {
                retriever.setDataSource(context, uri)
                width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            }
            runCatching { retriever.release() }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            width = bounds.outWidth.coerceAtLeast(0)
            height = bounds.outHeight.coerceAtLeast(0)
        }

        val estimated = estimateCompressedSize(sizeBytes, mediaType, defaultPreset)
        PendingMediaDraft(
            sourceUri = uri,
            mediaType = mediaType,
            mimeType = mime,
            originalSizeBytes = sizeBytes,
            width = width,
            height = height,
            durationMs = durationMs,
            selectedPreset = defaultPreset,
            estimatedCompressedBytes = estimated
        )
    }

    fun estimateCompressedSize(
        originalBytes: Long,
        mediaType: MediaType,
        preset: CompressionPreset
    ): Long {
        if (originalBytes <= 0L) return 0L
        val factor = when (mediaType) {
            MediaType.IMAGE -> when (preset) {
                CompressionPreset.DATA_SAVER -> 0.19
                CompressionPreset.BALANCED -> 0.36
                CompressionPreset.HIGH -> 0.64
            }
            MediaType.VIDEO -> when (preset) {
                CompressionPreset.DATA_SAVER -> 0.58
                CompressionPreset.BALANCED -> 0.78
                CompressionPreset.HIGH -> 0.96
            }
            MediaType.NONE -> 1.0
        }
        return (originalBytes * factor).roundToInt().toLong().coerceAtLeast(8_192L)
    }

    suspend fun compressAndSave(
        draft: PendingMediaDraft,
        onProgress: (Float) -> Unit = {}
    ): CompressionResult = withContext(Dispatchers.IO) {
        onProgress(0.1f)
        when (draft.mediaType) {
            MediaType.IMAGE -> compressImage(draft.sourceUri, draft.originalSizeBytes, draft.selectedPreset, onProgress)
            MediaType.VIDEO -> saveAndOptimizeVideo(draft.sourceUri, draft.originalSizeBytes, draft.selectedPreset, draft.mimeType, onProgress)
            MediaType.NONE -> error("Cannot compress NONE media type")
        }
    }

    private fun compressImage(
        uri: Uri,
        knownOriginalBytes: Long,
        preset: CompressionPreset,
        onProgress: (Float) -> Unit
    ): CompressionResult {
        val resolver = context.contentResolver
        val tempFile = File(context.cacheDir, "tmp_img_${UUID.randomUUID()}.jpg")
        resolver.openInputStream(uri)?.use { input ->
            FileOutputStream(tempFile).use { output -> input.copyTo(output) }
        } ?: error("Could not read selected image")
        onProgress(0.35f)

        val actualOriginal = if (knownOriginalBytes > 0L) knownOriginalBytes else tempFile.length()

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(tempFile.absolutePath, bounds)
        val inSample = calculateInSampleSize(bounds.outWidth, bounds.outHeight, preset.maxDimensionPx)

        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = inSample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        var bitmap = BitmapFactory.decodeFile(tempFile.absolutePath, decodeOptions)
            ?: error("Could not decode image")
        onProgress(0.6f)

        val orientation = readExifRotation(tempFile.absolutePath)
        if (orientation != 0) {
            val matrix = Matrix().apply { postRotate(orientation.toFloat()) }
            val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            if (rotated != bitmap) bitmap.recycle()
            bitmap = rotated
        }

        val maxSide = max(bitmap.width, bitmap.height)
        if (maxSide > preset.maxDimensionPx) {
            val scale = preset.maxDimensionPx.toFloat() / maxSide.toFloat()
            val targetW = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
            val targetH = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
            val scaled = Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
            if (scaled != bitmap) bitmap.recycle()
            bitmap = scaled
        }

        val outFile = File(imagesDir, "img_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.jpg")
        FileOutputStream(outFile).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, preset.jpegQuality, out)
        }
        onProgress(0.88f)

        val thumbFile = File(thumbsDir, "th_${outFile.nameWithoutExtension}.jpg")
        val thumbScale = 260f / max(bitmap.width, bitmap.height).coerceAtLeast(1)
        val tw = (bitmap.width * thumbScale).roundToInt().coerceAtLeast(1)
        val th = (bitmap.height * thumbScale).roundToInt().coerceAtLeast(1)
        val thumbBitmap = Bitmap.createScaledBitmap(bitmap, tw, th, true)
        FileOutputStream(thumbFile).use { out ->
            thumbBitmap.compress(Bitmap.CompressFormat.JPEG, 60, out)
        }
        if (thumbBitmap != bitmap) thumbBitmap.recycle()

        val finalW = bitmap.width
        val finalH = bitmap.height
        bitmap.recycle()
        tempFile.delete()
        onProgress(1f)

        return CompressionResult(
            localMediaPath = outFile.absolutePath,
            thumbnailPath = thumbFile.absolutePath,
            originalSizeBytes = actualOriginal.coerceAtLeast(outFile.length()),
            compressedSizeBytes = outFile.length(),
            width = finalW,
            height = finalH,
            durationMs = 0L,
            mimeType = "image/jpeg"
        )
    }

    private suspend fun saveAndOptimizeVideo(
        uri: Uri,
        knownOriginalBytes: Long,
        preset: CompressionPreset,
        mimeType: String,
        onProgress: (Float) -> Unit
    ): CompressionResult {
        val resolver = context.contentResolver
        val outFile = File(videosDir, "vid_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.mp4")
        resolver.openInputStream(uri)?.use { input ->
            FileOutputStream(outFile).use { output ->
                val buffer = ByteArray(64 * 1024)
                var copied = 0L
                val total = knownOriginalBytes.coerceAtLeast(1L)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    output.write(buffer, 0, read)
                    copied += read
                    onProgress((0.15f + 0.65f * (copied.toFloat() / total)).coerceAtMost(0.8f))
                }
            }
        } ?: error("Could not read selected video")

        var durationMs = 0L
        var width = 0
        var height = 0
        var thumbPath: String? = null
        val retriever = MediaMetadataRetriever()
        runCatching {
            retriever.setDataSource(outFile.absolutePath)
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val frame = retriever.getFrameAtTime(500_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.frameAtTime
            if (frame != null) {
                val thumbFile = File(thumbsDir, "vth_${outFile.nameWithoutExtension}.jpg")
                val maxSide = max(frame.width, frame.height).coerceAtLeast(1)
                val targetMax = when (preset) {
                    CompressionPreset.DATA_SAVER -> 420f
                    CompressionPreset.BALANCED -> 640f
                    CompressionPreset.HIGH -> 960f
                }
                val scaled = if (maxSide > targetMax) {
                    val s = targetMax / maxSide
                    Bitmap.createScaledBitmap(frame, (frame.width * s).roundToInt(), (frame.height * s).roundToInt(), true)
                } else frame
                FileOutputStream(thumbFile).use { out ->
                    scaled.compress(Bitmap.CompressFormat.JPEG, preset.jpegQuality, out)
                }
                if (scaled != frame) scaled.recycle()
                frame.recycle()
                thumbPath = thumbFile.absolutePath
            }
        }
        runCatching { retriever.release() }

        // Attempt real hardware/software video bitrate compression for DATA_SAVER & BALANCED
        val rawSize = outFile.length()
        if (preset != CompressionPreset.HIGH && width > 0 && height > 0 && durationMs > 0L) {
            val transcodedFile = File(context.cacheDir, "trans_${UUID.randomUUID()}.mp4")
            val ok = VideoTranscoder.transcodeVideo(
                inputFile = outFile,
                outputFile = transcodedFile,
                preset = preset,
                durationMs = durationMs,
                srcWidth = width,
                srcHeight = height,
                onProgress = onProgress
            )
            if (ok && transcodedFile.exists() && transcodedFile.length() in 1L until rawSize) {
                transcodedFile.copyTo(outFile, overwrite = true)
            }
            runCatching { transcodedFile.delete() }
        }

        onProgress(1f)

        val actualSize = outFile.length()
        return CompressionResult(
            localMediaPath = outFile.absolutePath,
            thumbnailPath = thumbPath,
            originalSizeBytes = max(knownOriginalBytes, rawSize).coerceAtLeast(actualSize),
            compressedSizeBytes = actualSize,
            width = width,
            height = height,
            durationMs = durationMs,
            mimeType = mimeType
        )
    }

    suspend fun recompressExistingImage(
        filePath: String,
        preset: CompressionPreset
    ): Long = withContext(Dispatchers.IO) {
        val file = File(filePath)
        if (!file.exists()) return@withContext 0L
        val before = file.length()
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(filePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext before

        val options = BitmapFactory.Options().apply {
            inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, preset.maxDimensionPx)
        }
        var bitmap = BitmapFactory.decodeFile(filePath, options) ?: return@withContext before
        val maxSide = max(bitmap.width, bitmap.height)
        if (maxSide > preset.maxDimensionPx) {
            val scale = preset.maxDimensionPx.toFloat() / maxSide
            val scaled = Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * scale).roundToInt().coerceAtLeast(1),
                (bitmap.height * scale).roundToInt().coerceAtLeast(1),
                true
            )
            if (scaled != bitmap) bitmap.recycle()
            bitmap = scaled
        }

        val tempOut = File(context.cacheDir, "recomp_${UUID.randomUUID()}.jpg")
        FileOutputStream(tempOut).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, preset.jpegQuality, out)
        }
        bitmap.recycle()

        return@withContext if (tempOut.length() in 1 until before) {
            tempOut.copyTo(file, overwrite = true)
            tempOut.delete()
            file.length()
        } else {
            tempOut.delete()
            before
        }
    }

    private fun readExifRotation(path: String): Int {
        return runCatching {
            val exif = ExifInterface(path)
            when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90
                ExifInterface.ORIENTATION_ROTATE_180 -> 180
                ExifInterface.ORIENTATION_ROTATE_270 -> 270
                else -> 0
            }
        }.getOrDefault(0)
    }

    private fun calculateInSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var inSampleSize = 1
        val largest = max(width, height)
        while ((largest / inSampleSize) > maxDim * 2) {
            inSampleSize *= 2
        }
        return inSampleSize
    }
}
