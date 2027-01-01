package com.example.processing

import android.content.Context
import android.media.MediaMetadataRetriever
import android.media.MediaExtractor
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.OverlaySettings
import androidx.media3.effect.Presentation
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.effect.VideoCompositorSettings
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.example.data.local.RecordingSessionEntity
import com.example.data.local.TimelineEventEntity
import com.example.data.model.MergeLayoutMode
import com.example.data.model.PipPosition
import com.example.data.model.TimelineSegment
import com.example.data.model.VideoQualityPreset
import com.example.recording.SyncTimelineBuilder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Hardware-accelerated video compositor built on AndroidX Media3 Transformer.
 *
 * Output layout:
 * - Main video fills the entire frame (either recorded MediaProjection screen MP4 or original memory video)
 * - Front camera video sits in the configured corner (default bottom-right, 25% scale)
 *   preserving its natural aspect ratio so the child's face is NEVER stretched or distorted.
 * - Audio track is the sample-accurate dual mix produced by [DualAudioMixer] (original audio + child mic).
 */
@OptIn(UnstableApi::class)
class VideoMergeEngine(private val context: Context) {

    suspend fun mergeSession(
        session: RecordingSessionEntity,
        events: List<TimelineEventEntity>,
        outputFile: File,
        onProgress: (Int) -> Unit,
    ): Result<File> {
        val mainSource = File(session.mainSourcePath)
        // Never use a screen recording as the main picture: it contains player controls and UI.
        // The original memory video is always the visual source; timeline events reconstruct playback.
        val cameraFile = File(session.cameraVideoPath)

        if (!cameraFile.exists() || cameraFile.length() <= 10_240L) {
            return Result.failure(IllegalStateException("Không tìm thấy tệp video camera trước hoặc tệp quá nhỏ. Hãy quay lại ghi lại phiên."))
        }
        if (!containsVideoTrack(cameraFile)) {
            return Result.failure(IllegalStateException("Tệp camera trước không có luồng hình ảnh hợp lệ. Không xuất video chỉ có hình gốc."))
        }
        val cameraSourceMeta = readVideoMeta(cameraFile)
        if (cameraSourceMeta.durationMs < 500L || cameraSourceMeta.width < 16 || cameraSourceMeta.height < 16) {
            return Result.failure(IllegalStateException("Không đọc được thời lượng/kích thước video camera trước. Hãy ghi lại phiên."))
        }
        val mainVideoFile = mainSource
        if (!mainVideoFile.exists() || mainVideoFile.length() == 0L) {
            return Result.failure(IllegalStateException("Không tìm thấy tệp video kỷ niệm chính."))
        }

        val trimStart = session.trimStartMs.coerceAtLeast(0L)
        val trimEnd = session.trimEndMs.coerceIn(trimStart + 500L, session.durationMs.coerceAtLeast(trimStart + 500L))
        val preset = VideoQualityPreset.fromName(session.videoQuality)
        val pipPos = PipPosition.fromName(session.pipPosition)
        val pipScaleFraction = (session.pipScalePercent.coerceIn(15, 35)) / 100f
        val layoutMode = MergeLayoutMode.fromName(session.mergeLayoutMode)

        // 1. Build exact timeline segments matching the mandatory sync table
        val mainMeta = readVideoMeta(mainSource)
        val fullSegments = SyncTimelineBuilder.buildSegments(
            events = events,
            totalDurationMs = session.durationMs,
            mainVideoDurationMs = mainMeta.durationMs.takeIf { it > 0L } ?: Long.MAX_VALUE,
        )
        val trimmedSegments = SyncTimelineBuilder.trimSegments(fullSegments, trimStart, trimEnd)

        // 2. Stage A: Mix original audio + continuous mic audio into AAC .m4a (progress 0 -> 35%)
        val workDir = File(context.cacheDir, "merge_work_${session.id}").apply { mkdirs() }
        val mixedAudioFile = File(workDir, "mixed_audio.m4a")
        val mixResult = DualAudioMixer.mixToAac(
            mainVideoFile = mainSource,
            cameraVideoFile = cameraFile,
            segments = trimmedSegments,
            trimStartMs = trimStart,
            trimEndMs = trimEnd,
            originalVolume = session.originalVolume,
            micVolume = session.micVolume,
            outputM4aFile = mixedAudioFile,
            workDir = workDir,
            onProgress = { pct -> onProgress((pct * 0.35f).toInt()) },
        )

        val validMixedAudio = mixResult.getOrNull()?.takeIf { it.exists() && it.length() > 256L }

        // 3. Stage B: Compute aspect-ratio-preserving output & slot overlay geometry (progress 35 -> 100%)
        val baseVideoMeta = readVideoMeta(mainVideoFile)
        val camMeta = cameraSourceMeta
        val (outW, outH) = computeOutputCanvasSize(baseVideoMeta.width, baseVideoMeta.height, preset, layoutMode)

        // For landscape memory videos, the front phone is expected to be held upright.
        // Crop the camera source to a portrait PiP canvas so a landscape-encoded camera
        // stream with portrait content/side pillars is center-cropped instead of letterboxed.
        val portraitPip = outW > outH
        val cameraAspect = if (portraitPip) 9f / 16f else
            camMeta.width.coerceAtLeast(16).toFloat() / camMeta.height.coerceAtLeast(16).toFloat()
        // The camera item is rendered ONCE at its final slot size by Presentation.
        // VideoCompositorSettings must therefore position it at scale 1.0; scaling it
        // again by a PiP fraction made the selfie image almost invisible in the export.
        val (cameraTargetW, cameraTargetH) = when (layoutMode) {
            MergeLayoutMode.PIP_CORNER -> {
                val targetH = (outH * pipScaleFraction).toInt().coerceAtLeast(160)
                val targetW = (targetH * cameraAspect).toInt()
                    .coerceAtMost((outW * 0.35f).toInt().coerceAtLeast(90))
                    .coerceAtLeast(90)
                (targetW / 2 * 2) to (targetH / 2 * 2)
            }
            MergeLayoutMode.SPLIT_VERTICAL -> {
                (outW / 2 * 2) to (((outH - 8) / 2) / 2 * 2)
            }
            MergeLayoutMode.SPLIT_VERTICAL_70_30 -> {
                (outW / 2 * 2) to ((((outH - 8) * 0.30f).toInt()) / 2 * 2)
            }
            MergeLayoutMode.SPLIT_HORIZONTAL,
            MergeLayoutMode.SPLIT_HORIZONTAL_REVERSED -> {
                (((outW - 8) / 2) / 2 * 2) to (outH / 2 * 2)
            }
        }

        val (mainOverlaySettings, camOverlaySettings) = computeLayoutOverlays(
            layoutMode = layoutMode,
            outW = outW,
            outH = outH,
            mainW = baseVideoMeta.width,
            mainH = baseVideoMeta.height,
            camW = if (portraitPip) 9 else camMeta.width,
            camH = if (portraitPip) 16 else camMeta.height,
            pipPosition = pipPos,
            pipScaleFraction = pipScaleFraction,
        )

        return try {
            val exportResult = runMedia3Composition(
                mainVideoFile = mainVideoFile,
                cameraFile = cameraFile,
                mixedAudioFile = validMixedAudio,
                isUsingScreenCapture = false,
                layoutMode = layoutMode,
                trimmedSegments = trimmedSegments,
                trimStartMs = trimStart,
                trimEndMs = trimEnd,
                outW = outW,
                outH = outH,
                mainOverlaySettings = mainOverlaySettings,
                camOverlaySettings = camOverlaySettings,
                cameraTargetW = cameraTargetW,
                cameraTargetH = cameraTargetH,
                cameraCropZoom = session.cameraCropZoom,
                outputFile = outputFile,
                onProgress = { pct -> onProgress(35 + (pct * 0.65f).toInt().coerceIn(0, 64)) },
            )
            exportResult
        } finally {
            runCatching { workDir.deleteRecursively() }
        }
    }

    private suspend fun runMedia3Composition(
        mainVideoFile: File,
        cameraFile: File,
        mixedAudioFile: File?,
        isUsingScreenCapture: Boolean,
        layoutMode: MergeLayoutMode,
        trimmedSegments: List<TimelineSegment>,
        trimStartMs: Long,
        trimEndMs: Long,
        outW: Int,
        outH: Int,
        mainOverlaySettings: OverlaySettings,
        camOverlaySettings: OverlaySettings,
        cameraTargetW: Int,
        cameraTargetH: Int,
        cameraCropZoom: Float,
        outputFile: File,
        onProgress: (Int) -> Unit,
    ): Result<File> {
        outputFile.parentFile?.mkdirs()
        if (outputFile.exists()) outputFile.delete()

        val mainEffects = if (layoutMode.isSplitScreen) {
            Effects.EMPTY
        } else {
            Effects(
                emptyList(),
                listOf(Presentation.createForWidthAndHeight(outW, outH, Presentation.LAYOUT_SCALE_TO_FIT)),
            )
        }

        val mainSequence = if (isUsingScreenCapture) {
            val clippedMain = MediaItem.Builder()
                .setUri(Uri.fromFile(mainVideoFile))
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(trimStartMs)
                        .setEndPositionMs(trimEndMs)
                        .build()
                )
                .build()
            EditedMediaItemSequence(
                listOf(
                    EditedMediaItem.Builder(clippedMain)
                        .setRemoveAudio(true)
                        .setEffects(mainEffects)
                        .build()
                )
            )
        } else {
            // Reconstruct exact playback intervals from TimelineSegments (play & seek jumps)
            val mainItems = buildList {
                val mainDur = readVideoMeta(mainVideoFile).durationMs.coerceAtLeast(1000L)
                val sourceList = if (trimmedSegments.isEmpty()) {
                    listOf(TimelineSegment(0L, trimEndMs - trimStartMs, 0L, true))
                } else {
                    trimmedSegments
                }
                for (seg in sourceList) {
                    val segDur = seg.realDurationMs.coerceAtLeast(100L)
                    val startMs = seg.mainVideoStartMs.coerceIn(0L, (mainDur - 200L).coerceAtLeast(0L))
                    // For paused/frozen moments, keep a tiny 100ms hold window clipped cleanly without distorting audio
                    val clipEnd = if (seg.isPlaying) {
                        (startMs + segDur).coerceIn(startMs + 100L, mainDur)
                    } else {
                        (startMs + 100L).coerceIn(startMs + 50L, mainDur)
                    }
                    val item = MediaItem.Builder()
                        .setUri(Uri.fromFile(mainVideoFile))
                        .setClippingConfiguration(
                            MediaItem.ClippingConfiguration.Builder()
                                .setStartPositionMs(startMs)
                                .setEndPositionMs(clipEnd)
                                .build()
                        )
                        .build()
                    add(
                        EditedMediaItem.Builder(item)
                            .setRemoveAudio(true)
                            .setEffects(mainEffects)
                            .build()
                    )
                }
            }
            EditedMediaItemSequence(mainItems)
        }

        // CameraX may finalize slightly shorter than the master session clock.
        // Clamp the camera clip to its real duration so the compositor never gets
        // an invalid/empty second video sequence.
        val cameraDurationMs = readVideoMeta(cameraFile).durationMs
        if (cameraDurationMs < 500L) {
            return Result.failure(IllegalStateException("Video camera trước quá ngắn hoặc không đọc được."))
        }
        val cameraClipStartMs = trimStartMs.coerceIn(0L, (cameraDurationMs - 200L).coerceAtLeast(0L))
        val cameraClipEndMs = trimEndMs.coerceAtMost(cameraDurationMs)
        if (cameraClipEndMs - cameraClipStartMs < 200L) {
            return Result.failure(IllegalStateException("Video camera trước không đủ thời lượng cho đoạn đã chọn."))
        }
        val clippedCamera = MediaItem.Builder()
            .setUri(Uri.fromFile(cameraFile))
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(cameraClipStartMs)
                    .setEndPositionMs(cameraClipEndMs)
                    .build()
            )
            .build()
        val cameraSequence = EditedMediaItemSequence(
            listOf(
                EditedMediaItem.Builder(clippedCamera)
                    .setRemoveAudio(true)
                    .setEffects(
                        Effects(
                            emptyList(),
                            listOf(
                                ScaleAndRotateTransformation.Builder()
                                    .setScale(cameraCropZoom.coerceIn(1f, 3f), cameraCropZoom.coerceIn(1f, 3f))
                                    .build(),
                                // Render the camera exactly to its final PiP/split slot size.
                                // Do NOT apply another fractional compositor scale afterward.
                                Presentation.createForWidthAndHeight(
                                    cameraTargetW,
                                    cameraTargetH,
                                    Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP,
                                )
                            ),
                        )
                    )
                    .build()
            )
        )

        // IMPORTANT: Media3's default compositor draws inputs in reverse registration
        // order. The FIRST sequence is the top layer. Put the selfie camera first so it
        // appears above the full-frame memory video instead of being hidden behind it.
        val sequences = mutableListOf(cameraSequence, mainSequence)
        if (mixedAudioFile != null) {
            val audioItem = MediaItem.fromUri(Uri.fromFile(mixedAudioFile))
            sequences.add(
                EditedMediaItemSequence(
                    listOf(
                        EditedMediaItem.Builder(audioItem)
                            .setRemoveVideo(true)
                            .build()
                    )
                )
            )
        }

        val compositorSettings = object : VideoCompositorSettings {
            override fun getOutputSize(inputSizes: List<Size>): Size = Size(outW, outH)

            override fun getOverlaySettings(inputId: Int, presentationTimeUs: Long): OverlaySettings {
                return when (inputId) {
                    0 -> camOverlaySettings   // front camera: top layer
                    1 -> mainOverlaySettings  // original memory video: full-frame background
                    else -> OverlaySettings.Builder().build()
                }
            }
        }

        // Preserve two overlapping video sequences in a deterministic order:
        // input 0 = front-camera PiP (top layer), input 1 = original full-frame video.
        // The optional audio-only sequence is appended after these two.
        check(sequences.size >= 2) { "Thiếu một trong hai lớp video để ghép." }
        val composition = Composition.Builder(sequences)
            .setVideoCompositorSettings(compositorSettings)
            .setTransmuxVideo(false)
            .build()

        val deferred = CompletableDeferred<Result<File>>()
        val mainHandler = Handler(Looper.getMainLooper())
        var transformerRef: Transformer? = null
        val progressHolder = ProgressHolder()

        val progressRunnable = object : Runnable {
            override fun run() {
                val t = transformerRef ?: return
                val state = t.getProgress(progressHolder)
                if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                    onProgress(progressHolder.progress.coerceIn(0, 99))
                }
                if (!deferred.isCompleted) {
                    mainHandler.postDelayed(this, 350L)
                }
            }
        }

        withContext(Dispatchers.Main) {
            val transformer = Transformer.Builder(context)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        mainHandler.removeCallbacks(progressRunnable)
                        onProgress(100)
                        deferred.complete(Result.success(outputFile))
                    }

                    override fun onError(
                        composition: Composition,
                        exportResult: ExportResult,
                        exportException: ExportException,
                    ) {
                        mainHandler.removeCallbacks(progressRunnable)
                        deferred.complete(
                            Result.failure(
                                IllegalStateException(
                                    "Lỗi ghép video (${exportException.errorCodeName}): ${exportException.localizedMessage}"
                                )
                            )
                        )
                    }
                })
                .build()
            transformerRef = transformer
            transformer.start(composition, outputFile.absolutePath)
            mainHandler.postDelayed(progressRunnable, 350L)
        }

        return deferred.await()
    }

    private fun computeLayoutOverlays(
        layoutMode: MergeLayoutMode,
        outW: Int,
        outH: Int,
        mainW: Int,
        mainH: Int,
        camW: Int,
        camH: Int,
        pipPosition: PipPosition,
        pipScaleFraction: Float,
    ): Pair<OverlaySettings, OverlaySettings> {
        val gap = 8f
        return when (layoutMode) {
            MergeLayoutMode.PIP_CORNER -> {
                OverlaySettings.Builder().build() to computeAspectSafePipOverlay(
                    outW, outH, camW, camH, pipPosition,
                )
            }
            MergeLayoutMode.SPLIT_VERTICAL -> {
                val halfH = (outH - gap) / 2f
                val mainOv = fitVideoIntoSlot(outW, outH, mainW, mainH, 0f, 0f, outW.toFloat(), halfH)
                val camOv = placePreSizedVideoInSlot(outW, outH, 0f, halfH + gap, outW.toFloat(), halfH)
                mainOv to camOv
            }
            MergeLayoutMode.SPLIT_VERTICAL_70_30 -> {
                val topH = (outH - gap) * 0.70f
                val bottomH = (outH - gap) - topH
                val mainOv = fitVideoIntoSlot(outW, outH, mainW, mainH, 0f, 0f, outW.toFloat(), topH)
                val camOv = placePreSizedVideoInSlot(outW, outH, 0f, topH + gap, outW.toFloat(), bottomH)
                mainOv to camOv
            }
            MergeLayoutMode.SPLIT_HORIZONTAL -> {
                val halfW = (outW - gap) / 2f
                val mainOv = fitVideoIntoSlot(outW, outH, mainW, mainH, 0f, 0f, halfW, outH.toFloat())
                val camOv = placePreSizedVideoInSlot(outW, outH, halfW + gap, 0f, halfW, outH.toFloat())
                mainOv to camOv
            }
            MergeLayoutMode.SPLIT_HORIZONTAL_REVERSED -> {
                val halfW = (outW - gap) / 2f
                val camOv = placePreSizedVideoInSlot(outW, outH, 0f, 0f, halfW, outH.toFloat())
                val mainOv = fitVideoIntoSlot(outW, outH, mainW, mainH, halfW + gap, 0f, halfW, outH.toFloat())
                mainOv to camOv
            }
        }
    }

    /**
     * Fits a source video proportionally inside a pixel slot on the output canvas using NDC coords.
     * Guarantees zero stretching/distortion of the child's face or original memory video.
     */
    private fun fitVideoIntoSlot(
        outW: Int,
        outH: Int,
        srcW: Int,
        srcH: Int,
        slotLeft: Float,
        slotTop: Float,
        slotW: Float,
        slotH: Float,
    ): OverlaySettings {
        val safeW = srcW.coerceAtLeast(16).toFloat()
        val safeH = srcH.coerceAtLeast(16).toFloat()
        val srcAspect = safeW / safeH
        val slotAspect = (slotW / slotH.coerceAtLeast(1f)).coerceAtLeast(0.05f)

        val drawW: Float
        val drawH: Float
        if (srcAspect > slotAspect) {
            drawW = slotW
            drawH = slotW / srcAspect
        } else {
            drawH = slotH
            drawW = slotH * srcAspect
        }

        val scaleX = (drawW / outW.toFloat()).coerceIn(0.05f, 1.0f)
        val scaleY = (drawH / outH.toFloat()).coerceIn(0.05f, 1.0f)
        val centerPxX = slotLeft + slotW / 2f
        val centerPxY = slotTop + slotH / 2f
        val ndcX = (centerPxX / outW.toFloat()) * 2f - 1f
        val ndcY = 1f - (centerPxY / outH.toFloat()) * 2f

        return OverlaySettings.Builder()
            .setScale(scaleX, scaleY)
            .setBackgroundFrameAnchor(ndcX, ndcY)
            .setOverlayFrameAnchor(0f, 0f)
            .build()
    }

    private fun computeAspectSafePipOverlay(
        outW: Int,
        outH: Int,
        camW: Int,
        camH: Int,
        position: PipPosition,
    ): OverlaySettings {
        // Camera Presentation has already produced the final PiP-sized frame.
        // Keep compositor scale at 1x so the camera is not accidentally shrunk twice.
        val marginX = 0.05f
        val marginY = 0.05f
        val (bgX, bgY, ovX, ovY) = when (position) {
            PipPosition.TOP_LEFT -> listOf(-1f + marginX, 1f - marginY, -1f, 1f)
            PipPosition.TOP_RIGHT -> listOf(1f - marginX, 1f - marginY, 1f, 1f)
            PipPosition.BOTTOM_LEFT -> listOf(-1f + marginX, -1f + marginY, -1f, -1f)
            PipPosition.BOTTOM_RIGHT -> listOf(1f - marginX, -1f + marginY, 1f, -1f)
        }
        return OverlaySettings.Builder()
            .setScale(1f, 1f)
            .setBackgroundFrameAnchor(bgX, bgY)
            .setOverlayFrameAnchor(ovX, ovY)
            .build()
    }

    /**
     * Places a camera frame that has already been rendered to the exact slot size.
     * No second scale is applied here; only its center position is assigned.
     */
    private fun placePreSizedVideoInSlot(
        outW: Int,
        outH: Int,
        slotLeft: Float,
        slotTop: Float,
        slotW: Float,
        slotH: Float,
    ): OverlaySettings {
        val centerPxX = slotLeft + slotW / 2f
        val centerPxY = slotTop + slotH / 2f
        val ndcX = (centerPxX / outW.toFloat()) * 2f - 1f
        val ndcY = 1f - (centerPxY / outH.toFloat()) * 2f
        return OverlaySettings.Builder()
            .setScale(1f, 1f)
            .setBackgroundFrameAnchor(ndcX, ndcY)
            .setOverlayFrameAnchor(0f, 0f)
            .build()
    }

    private fun computeOutputCanvasSize(
        srcW: Int,
        srcH: Int,
        preset: VideoQualityPreset,
        layoutMode: MergeLayoutMode,
    ): Pair<Int, Int> {
        return when (layoutMode) {
            MergeLayoutMode.SPLIT_VERTICAL, MergeLayoutMode.SPLIT_VERTICAL_70_30 -> {
                // Vertical phone/Zalo friendly portrait canvas
                preset.maxHeight to preset.maxWidth
            }
            MergeLayoutMode.SPLIT_HORIZONTAL, MergeLayoutMode.SPLIT_HORIZONTAL_REVERSED -> {
                // Side-by-side landscape canvas
                preset.maxWidth to preset.maxHeight
            }
            MergeLayoutMode.PIP_CORNER -> {
                val w = srcW.coerceAtLeast(640)
                val h = srcH.coerceAtLeast(360)
                val isPortrait = h > w
                val maxW = if (isPortrait) preset.maxHeight else preset.maxWidth
                val maxH = if (isPortrait) preset.maxWidth else preset.maxHeight
                val aspect = w.toFloat() / h.toFloat()

                var outW = maxW
                var outH = (outW / aspect).toInt()
                if (outH > maxH) {
                    outH = maxH
                    outW = (outH * aspect).toInt()
                }
                // Round to even integers for Snapdragon H.264 hardware encoder compatibility
                val evenW = (outW / 2) * 2
                val evenH = (outH / 2) * 2
                evenW.coerceAtLeast(320) to evenH.coerceAtLeast(240)
            }
        }
    }

    private data class VideoMeta(val width: Int, val height: Int, val durationMs: Long)

    private fun containsVideoTrack(file: File): Boolean {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(file.absolutePath)
            (0 until extractor.trackCount).any { index ->
                val format = extractor.getTrackFormat(index)
                format.getString(android.media.MediaFormat.KEY_MIME)?.startsWith("video/") == true
            }
        } catch (_: Throwable) {
            false
        } finally {
            runCatching { extractor.release() }
        }
    }

    private fun readVideoMeta(file: File): VideoMeta {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(file.absolutePath)
            val dur = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val rw = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 1280
            val rh = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 720
            val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            if (rot == 90 || rot == 270) VideoMeta(rh, rw, dur) else VideoMeta(rw, rh, dur)
        } catch (_: Throwable) {
            VideoMeta(1280, 720, 0L)
        } finally {
            runCatching { r.release() }
        }
    }
}
