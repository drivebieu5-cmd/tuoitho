package com.example.data.storage

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.StatFs
import android.provider.DocumentsContract
import androidx.core.content.FileProvider
import com.example.data.model.StorageStats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

data class ImportedVideoInfo(
    val internalPath: String,
    val thumbnailPath: String?,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val fileSizeBytes: Long,
)

data class ValidatedVideoInfo(
    val isValid: Boolean,
    val durationMs: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
    val sizeBytes: Long = 0L,
    val error: String? = null,
)

class LocalStorageManager(private val context: Context) {

    val memoriesDir: File get() = File(context.filesDir, "memories").apply { mkdirs() }
    val capturesDir: File get() = File(context.filesDir, "captures").apply { mkdirs() }
    val mergedDir: File get() = File(context.filesDir, "merged").apply { mkdirs() }
    val thumbnailsDir: File get() = File(context.filesDir, "thumbnails").apply { mkdirs() }

    fun getMemoryDirForChild(childId: String): File =
        File(memoriesDir, childId).apply { mkdirs() }

    fun getMergedDirForChild(childId: String): File =
        File(mergedDir, childId).apply { mkdirs() }

    fun createSessionDir(sessionId: String): File =
        File(capturesDir, sessionId).apply { mkdirs() }

    /**
     * Generates a non-overwriting output code like A1, A2, A3 or B1, B2, B3
     * by checking both Room database codes AND existing files on disk.
     */
    fun allocateNextOutputCode(childId: String, existingCodes: List<String>): String {
        val dir = getMergedDirForChild(childId)
        val pattern = Regex("^${Regex.escape(childId)}(\\d+)$", RegexOption.IGNORE_CASE)
        val usedNumbers = mutableSetOf<Int>()
        existingCodes.forEach { code ->
            pattern.matchEntire(code)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let {
                usedNumbers.add(it)
            }
        }
        dir.listFiles()?.forEach { file ->
            val base = file.nameWithoutExtension
            pattern.matchEntire(base)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let {
                usedNumbers.add(it)
            }
        }
        var next = 1
        while (usedNumbers.contains(next)) {
            next++
        }
        return "$childId$next"
    }

    fun getMergedOutputFile(childId: String, outputCode: String): File {
        val dir = getMergedDirForChild(childId)
        var candidate = File(dir, "$outputCode.mp4")
        var suffix = 1
        while (candidate.exists() && candidate.length() > 0L) {
            candidate = File(dir, "${outputCode}_$suffix.mp4")
            suffix++
        }
        return candidate
    }

    /**
     * Safely copies a video selected through the zero-permission Android Photo Picker
     * into internal app storage and extracts metadata + JPEG thumbnail.
     */
    suspend fun importVideoFromUri(
        uri: Uri,
        childId: String,
        code: String,
    ): Result<ImportedVideoInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val destDir = getMemoryDirForChild(childId)
            val safeName = "${code}_${System.currentTimeMillis()}_source.mp4"
            val destFile = File(destDir, safeName)

            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
            } ?: error("Không thể đọc tệp video đã chọn.")

            if (!destFile.exists() || destFile.length() == 0L) {
                destFile.delete()
                error("Tệp video đã nhập bị rỗng.")
            }

            val meta = extractMetadataAndThumbnail(destFile, "${childId}_${code}_${System.currentTimeMillis()}")
            if (meta.durationMs <= 0L) {
                destFile.delete()
                error("Tệp không phải là video hợp lệ hoặc bị hỏng.")
            }

            ImportedVideoInfo(
                internalPath = destFile.absolutePath,
                thumbnailPath = meta.thumbnailPath,
                durationMs = meta.durationMs,
                width = meta.width,
                height = meta.height,
                fileSizeBytes = destFile.length(),
            )
        }
    }

    data class VideoMetaWithThumb(
        val durationMs: Long,
        val width: Int,
        val height: Int,
        val thumbnailPath: String?,
    )

    fun extractMetadataAndThumbnail(videoFile: File, thumbPrefix: String): VideoMetaWithThumb {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(videoFile.absolutePath)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            val rawW = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: 0
            val rawH = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: 0
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                ?.toIntOrNull() ?: 0

            val width = if (rotation == 90 || rotation == 270) rawH else rawW
            val height = if (rotation == 90 || rotation == 270) rawW else rawH

            val frameTimeUs = (durationMs.coerceAtLeast(1000L) / 4L) * 1000L
            val thumbBitmap = retriever.getFrameAtTime(frameTimeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)

            val thumbFile = thumbBitmap?.let { bmp ->
                val scaled = scaleDownBitmap(bmp, 480)
                val out = File(thumbnailsDir, "${thumbPrefix}.jpg")
                FileOutputStream(out).use { fos ->
                    scaled.compress(Bitmap.CompressFormat.JPEG, 82, fos)
                }
                if (scaled !== bmp) scaled.recycle()
                bmp.recycle()
                out.absolutePath
            }
            VideoMetaWithThumb(durationMs, width, height, thumbFile)
        } catch (_: Throwable) {
            VideoMetaWithThumb(0L, 0, 0, null)
        } finally {
            runCatching { retriever.release() }
        }
    }

    /**
     * Verifies a merged MP4 output is genuinely created, non-trivial, and playable.
     */
    fun validateOutputMp4(file: File): ValidatedVideoInfo {
        if (!file.exists()) return ValidatedVideoInfo(false, error = "Tệp MP4 đầu ra không tồn tại.")
        val size = file.length()
        if (size < 10_240L) {
            return ValidatedVideoInfo(false, sizeBytes = size, error = "Tệp MP4 đầu ra quá nhỏ ($size bytes), có thể bị lỗi.")
        }
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val hasVideo = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: 0
            val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: 0
            if (hasVideo != "yes" || durationMs <= 0L || w <= 0 || h <= 0) {
                ValidatedVideoInfo(false, durationMs, w, h, size, "MP4 thiếu luồng hình ảnh hợp lệ.")
            } else {
                ValidatedVideoInfo(true, durationMs, w, h, size, null)
            }
        } catch (t: Throwable) {
            ValidatedVideoInfo(false, sizeBytes = size, error = "Không thể kiểm tra MP4: ${t.localizedMessage}")
        } finally {
            runCatching { retriever.release() }
        }
    }

    fun getStorageStats(): StorageStats {
        val statFs = runCatching { StatFs(context.filesDir.absolutePath) }.getOrNull()
        val freeBytes = statFs?.availableBytes ?: 0L
        val totalBytes = statFs?.totalBytes ?: 0L
        return StorageStats(
            internalFreeBytes = freeBytes,
            internalTotalBytes = totalBytes,
            appMemoriesBytes = dirSize(memoriesDir),
            appCapturesBytes = dirSize(capturesDir),
            appMergedBytes = dirSize(mergedDir),
        )
    }

    fun createShareIntent(file: File, title: String): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        return Intent(Intent.ACTION_SEND).apply {
            type = "video/mp4"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    /**
     * Copies a merged MP4 into a user-chosen SAF folder tree URI (e.g. DCIM/KyUcTuoiTho)
     * without requiring broad storage permissions.
     */
    suspend fun exportToSafTree(sourceFile: File, treeUri: Uri, displayName: String): Result<Uri> =
        withContext(Dispatchers.IO) {
            runCatching {
                val docId = DocumentsContract.getTreeDocumentId(treeUri)
                val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                val targetUri = DocumentsContract.createDocument(
                    context.contentResolver,
                    parentUri,
                    "video/mp4",
                    displayName,
                ) ?: error("Không thể tạo tệp mới trong thư mục đã chọn.")
                context.contentResolver.openOutputStream(targetUri)?.use { out ->
                    sourceFile.inputStream().use { input ->
                        input.copyTo(out, bufferSize = 64 * 1024)
                    }
                } ?: error("Không thể ghi dữ liệu vào thư mục đã chọn.")
                targetUri
            }
        }

    suspend fun exportToSingleUri(sourceFile: File, targetUri: Uri): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openOutputStream(targetUri)?.use { out ->
                    sourceFile.inputStream().use { input ->
                        input.copyTo(out, bufferSize = 64 * 1024)
                    }
                } ?: error("Không thể ghi tệp video.")
                Unit
            }
        }

    fun safeDeleteFile(path: String?) {
        if (path.isNullOrBlank()) return
        runCatching {
            val f = File(path)
            if (f.exists()) f.delete()
        }
    }

    fun safeDeleteSessionCaptures(sessionId: String) {
        runCatching {
            val dir = File(capturesDir, sessionId)
            if (dir.exists()) dir.deleteRecursively()
        }
    }

    private fun dirSize(dir: File): Long {
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    private fun scaleDownBitmap(source: Bitmap, maxDim: Int): Bitmap {
        val w = source.width
        val h = source.height
        val longest = maxOf(w, h)
        if (longest <= maxDim) return source
        val scale = maxDim.toFloat() / longest.toFloat()
        return Bitmap.createScaledBitmap(source, (w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1), true)
    }
}
