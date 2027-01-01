package com.example.processing

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import com.example.data.model.TimelineSegment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.tanh

/**
 * Low-memory streaming dual-track PCM audio mixer -> AAC LC (.m4a).
 *
 * Mixes directly from:
 * 1) Original memory video audio (aligned strictly to [TimelineSegment]s: silent during pauses,
 *    jumped accurately on seeks, scaled by [originalVolume]).
 * 2) Child microphone audio from the continuous front camera MP4 (scaled by [micVolume]).
 *
 * Uses disk-backed streaming buffers so even long family videos never cause OOM on Xiaomi Mi 8 SE.
 * Never depends on Android internal audio capture (AudioPlaybackCapture).
 */
object DualAudioMixer {

    private const val TARGET_SAMPLE_RATE = 44_100
    private const val TARGET_CHANNELS = 1 // Mono keeps voice clear & halves memory/disk usage
    private const val TARGET_BITRATE = 128_000
    private const val BYTES_PER_SAMPLE = 2 // 16-bit PCM

    suspend fun mixToAac(
        mainVideoFile: File,
        cameraVideoFile: File,
        segments: List<TimelineSegment>,
        trimStartMs: Long,
        trimEndMs: Long,
        originalVolume: Float,
        micVolume: Float,
        outputM4aFile: File,
        workDir: File,
        onProgress: (Int) -> Unit = {},
    ): Result<File> = withContext(Dispatchers.IO) {
        workDir.mkdirs()
        val mainPcm = File(workDir, "main_timeline.pcm")
        val micPcm = File(workDir, "mic_continuous.pcm")
        val mixedPcm = File(workDir, "mixed_final.pcm")

        try {
            val totalDurationMs = (trimEndMs - trimStartMs).coerceAtLeast(500L)
            val totalSamples = (totalDurationMs * TARGET_SAMPLE_RATE) / 1000L

            onProgress(5)
            // 1. Decode continuous microphone audio for [trimStartMs, trimEndMs]
            decodeRangeToPcm(
                sourceFile = cameraVideoFile,
                startMs = trimStartMs,
                endMs = trimEndMs,
                outPcmFile = micPcm,
            )
            onProgress(35)

            // 2. Decode original video audio strictly matching play/pause/seek TimelineSegments
            decodeMainTimelineToPcm(
                mainVideoFile = mainVideoFile,
                segments = segments,
                totalDurationMs = totalDurationMs,
                outPcmFile = mainPcm,
            )
            onProgress(65)

            // 3. Stream-mix sample by sample with soft-limiting so child voice never clips or vanishes
            mixPcmFiles(
                mainPcm = mainPcm,
                micPcm = micPcm,
                mixedPcm = mixedPcm,
                totalSamples = totalSamples,
                originalGain = originalVolume.coerceIn(0f, 1.5f),
                micGain = micVolume.coerceIn(0f, 2.0f),
            )
            onProgress(82)

            // 4. Encode mixed PCM -> AAC LC (.m4a)
            outputM4aFile.parentFile?.mkdirs()
            if (outputM4aFile.exists()) outputM4aFile.delete()
            encodePcmToM4a(mixedPcm, outputM4aFile)
            onProgress(100)

            check(outputM4aFile.exists() && outputM4aFile.length() > 256L) {
                "Không thể tạo luồng âm thanh AAC đã trộn."
            }
            Result.success(outputM4aFile)
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            runCatching { mainPcm.delete() }
            runCatching { micPcm.delete() }
            runCatching { mixedPcm.delete() }
        }
    }

    private fun decodeMainTimelineToPcm(
        mainVideoFile: File,
        segments: List<TimelineSegment>,
        totalDurationMs: Long,
        outPcmFile: File,
    ) {
        val totalBytes = (totalDurationMs * TARGET_SAMPLE_RATE / 1000L) * BYTES_PER_SAMPLE
        if (!hasAudioTrack(mainVideoFile) || segments.isEmpty()) {
            writeSilenceBytes(outPcmFile, totalBytes)
            return
        }

        val segmentTemp = File(outPcmFile.parentFile, "seg_tmp.pcm")
        BufferedOutputStream(FileOutputStream(outPcmFile), 32 * 1024).use { out ->
            var writtenSamples = 0L
            for (seg in segments) {
                val segSamples = (seg.realDurationMs * TARGET_SAMPLE_RATE) / 1000L
                if (segSamples <= 0L) continue
                if (!seg.isPlaying) {
                    writeSilenceSamples(out, segSamples)
                } else {
                    val endMain = seg.mainVideoStartMs + seg.realDurationMs
                    decodeRangeToPcm(
                        sourceFile = mainVideoFile,
                        startMs = seg.mainVideoStartMs,
                        endMs = endMain,
                        outPcmFile = segmentTemp,
                    )
                    copyExactSamplesPadded(segmentTemp, out, segSamples)
                    segmentTemp.delete()
                }
                writtenSamples += segSamples
            }
            val expectedSamples = (totalDurationMs * TARGET_SAMPLE_RATE) / 1000L
            if (writtenSamples < expectedSamples) {
                writeSilenceSamples(out, expectedSamples - writtenSamples)
            }
        }
        runCatching { segmentTemp.delete() }
    }

    private fun decodeRangeToPcm(
        sourceFile: File,
        startMs: Long,
        endMs: Long,
        outPcmFile: File,
    ) {
        val targetDurationMs = (endMs - startMs).coerceAtLeast(0L)
        val expectedSamples = (targetDurationMs * TARGET_SAMPLE_RATE) / 1000L
        if (!sourceFile.exists() || !hasAudioTrack(sourceFile) || expectedSamples <= 0L) {
            writeSilenceBytes(outPcmFile, expectedSamples * BYTES_PER_SAMPLE)
            return
        }

        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(sourceFile.absolutePath)
            val audioTrackIndex = findAudioTrackIndex(extractor)
            if (audioTrackIndex < 0) {
                writeSilenceBytes(outPcmFile, expectedSamples * BYTES_PER_SAMPLE)
                return
            }
            extractor.selectTrack(audioTrackIndex)
            val format = extractor.getTrackFormat(audioTrackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME)
                ?: throw IllegalStateException("Audio MIME null")
            var srcSampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var srcChannels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)

            val startUs = startMs.coerceAtLeast(0L) * 1000L
            val endUs = endMs.coerceAtLeast(startMs) * 1000L
            if (startUs > 0L) {
                extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            }

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var writtenSamples = 0L

            DataOutputStream(BufferedOutputStream(FileOutputStream(outPcmFile), 32 * 1024)).use { dos ->
                while (!outputDone && writtenSamples < expectedSamples) {
                    if (!inputDone) {
                        val inIdx = codec.dequeueInputBuffer(10_000L)
                        if (inIdx >= 0) {
                            val inBuf = codec.getInputBuffer(inIdx)!!
                            val sampleSize = extractor.readSampleData(inBuf, 0)
                            val sampleTimeUs = extractor.sampleTime
                            if (sampleSize < 0 || sampleTimeUs > endUs + 250_000L) {
                                codec.queueInputBuffer(
                                    inIdx,
                                    0,
                                    0,
                                    0,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                                )
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, sampleSize, sampleTimeUs, 0)
                                extractor.advance()
                            }
                        }
                    }

                    val outIdx = codec.dequeueOutputBuffer(info, 10_000L)
                    when {
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val outFmt = codec.outputFormat
                            srcSampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            srcChannels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                        }
                        outIdx >= 0 -> {
                            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                                outputDone = true
                            }
                            if (info.size > 0 && info.presentationTimeUs + 50_000L >= startUs) {
                                val outBuf = codec.getOutputBuffer(outIdx)!!
                                outBuf.position(info.offset)
                                outBuf.limit(info.offset + info.size)
                                val shortBuf = outBuf.slice().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                                val frameCount = shortBuf.remaining() / srcChannels
                                if (frameCount > 0) {
                                    // Downmix to mono + simple nearest/linear resample to 44.1kHz
                                    val ratio = srcSampleRate.toDouble() / TARGET_SAMPLE_RATE.toDouble()
                                    val outFrameCount = (frameCount / ratio).toInt().coerceAtLeast(1)
                                    val rawSamples = ShortArray(shortBuf.remaining())
                                    shortBuf.get(rawSamples)
                                    for (i in 0 until outFrameCount) {
                                        if (writtenSamples >= expectedSamples) break
                                        val srcIdx = (i * ratio).toInt().coerceIn(0, frameCount - 1)
                                        var sum = 0
                                        for (ch in 0 until srcChannels) {
                                            sum += rawSamples[srcIdx * srcChannels + ch].toInt()
                                        }
                                        val mono = (sum / srcChannels).toShort()
                                        val le = java.lang.Short.reverseBytes(mono)
                                        dos.writeShort(le.toInt())
                                        writtenSamples++
                                    }
                                }
                            }
                            codec.releaseOutputBuffer(outIdx, false)
                        }
                    }
                }
                while (writtenSamples < expectedSamples) {
                    dos.writeShort(0)
                    writtenSamples++
                }
            }
        } catch (_: Throwable) {
            writeSilenceBytes(outPcmFile, expectedSamples * BYTES_PER_SAMPLE)
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun mixPcmFiles(
        mainPcm: File,
        micPcm: File,
        mixedPcm: File,
        totalSamples: Long,
        originalGain: Float,
        micGain: Float,
    ) {
        val mainIn = if (mainPcm.exists()) {
            DataInputStream(BufferedInputStream(FileInputStream(mainPcm), 32 * 1024))
        } else null
        val micIn = if (micPcm.exists()) {
            DataInputStream(BufferedInputStream(FileInputStream(micPcm), 32 * 1024))
        } else null

        val outBytes = ByteArray(4096)
        val outBuf = ByteBuffer.wrap(outBytes).order(ByteOrder.LITTLE_ENDIAN)

        BufferedOutputStream(FileOutputStream(mixedPcm), 32 * 1024).use { bos ->
            try {
                var remaining = totalSamples
                while (remaining > 0L) {
                    val chunk = minOf(remaining, 2048L).toInt()
                    outBuf.clear()
                    for (i in 0 until chunk) {
                        val sMain = readSampleLe(mainIn) / 32768.0
                        val sMic = readSampleLe(micIn) / 32768.0
                        // Weighted mix + smooth tanh soft-limiter prevents distortion & preserves kid's voice
                        val sum = sMain * originalGain + sMic * micGain
                        val limited = if (sum > 0.9 || sum < -0.9) tanh(sum) else sum
                        val pcm16 = (limited * 32767.0).toInt().coerceIn(-32768, 32767).toShort()
                        outBuf.putShort(pcm16)
                    }
                    bos.write(outBytes, 0, chunk * 2)
                    remaining -= chunk
                }
            } finally {
                runCatching { mainIn?.close() }
                runCatching { micIn?.close() }
            }
        }
    }

    private fun encodePcmToM4a(pcmFile: File, outputM4a: File) {
        val format = MediaFormat.createAudioFormat(
            MediaFormat.MIMETYPE_AUDIO_AAC,
            TARGET_SAMPLE_RATE,
            TARGET_CHANNELS,
        ).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, TARGET_BITRATE)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16 * 1024)
        }

        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()

        val muxer = MediaMuxer(outputM4a.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var muxerTrackIndex = -1
        var muxerStarted = false

        val info = MediaCodec.BufferInfo()
        val readBuf = ByteArray(4096)
        var totalSamplesFed = 0L
        var inputDone = false
        var outputDone = false

        BufferedInputStream(FileInputStream(pcmFile), 32 * 1024).use { input ->
            try {
                while (!outputDone) {
                    if (!inputDone) {
                        val inIdx = codec.dequeueInputBuffer(10_000L)
                        if (inIdx >= 0) {
                            val inBuf = codec.getInputBuffer(inIdx)!!
                            inBuf.clear()
                            val bytesRead = input.read(readBuf, 0, minOf(readBuf.size, inBuf.remaining()))
                            val ptsUs = (totalSamplesFed * 1_000_000L) / TARGET_SAMPLE_RATE
                            if (bytesRead <= 0) {
                                codec.queueInputBuffer(
                                    inIdx,
                                    0,
                                    0,
                                    ptsUs,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                                )
                                inputDone = true
                            } else {
                                inBuf.put(readBuf, 0, bytesRead)
                                totalSamplesFed += (bytesRead / BYTES_PER_SAMPLE)
                                codec.queueInputBuffer(inIdx, 0, bytesRead, ptsUs, 0)
                            }
                        }
                    }

                    val outIdx = codec.dequeueOutputBuffer(info, 10_000L)
                    when {
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            muxerTrackIndex = muxer.addTrack(codec.outputFormat)
                            muxer.start()
                            muxerStarted = true
                        }
                        outIdx >= 0 -> {
                            val outBuf = codec.getOutputBuffer(outIdx)!!
                            if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) {
                                info.size = 0
                            }
                            if (info.size > 0 && muxerStarted) {
                                outBuf.position(info.offset)
                                outBuf.limit(info.offset + info.size)
                                muxer.writeSampleData(muxerTrackIndex, outBuf, info)
                            }
                            codec.releaseOutputBuffer(outIdx, false)
                            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                                outputDone = true
                            }
                        }
                    }
                }
            } finally {
                runCatching { codec.stop() }
                runCatching { codec.release() }
                if (muxerStarted) {
                    runCatching { muxer.stop() }
                }
                runCatching { muxer.release() }
            }
        }
    }

    private fun readSampleLe(input: DataInputStream?): Short {
        if (input == null) return 0
        return try {
            val b1 = input.read()
            val b2 = input.read()
            if (b1 < 0 || b2 < 0) 0 else ((b2 shl 8) or (b1 and 0xFF)).toShort()
        } catch (_: Throwable) {
            0
        }
    }

    private fun writeSilenceBytes(file: File, totalBytes: Long) {
        val zeros = ByteArray(4096)
        BufferedOutputStream(FileOutputStream(file), 32 * 1024).use { out ->
            var left = totalBytes.coerceAtLeast(0L)
            while (left > 0L) {
                val n = minOf(left, zeros.size.toLong()).toInt()
                out.write(zeros, 0, n)
                left -= n
            }
        }
    }

    private fun writeSilenceSamples(out: BufferedOutputStream, samples: Long) {
        val zeros = ByteArray(4096)
        var leftBytes = samples.coerceAtLeast(0L) * BYTES_PER_SAMPLE
        while (leftBytes > 0L) {
            val n = minOf(leftBytes, zeros.size.toLong()).toInt()
            out.write(zeros, 0, n)
            leftBytes -= n
        }
    }

    private fun copyExactSamplesPadded(src: File, out: BufferedOutputStream, targetSamples: Long) {
        val targetBytes = targetSamples * BYTES_PER_SAMPLE
        var written = 0L
        if (src.exists()) {
            val buf = ByteArray(4096)
            BufferedInputStream(FileInputStream(src), 16 * 1024).use { input ->
                while (written < targetBytes) {
                    val toRead = minOf(buf.size.toLong(), targetBytes - written).toInt()
                    val n = input.read(buf, 0, toRead)
                    if (n <= 0) break
                    out.write(buf, 0, n)
                    written += n
                }
            }
        }
        if (written < targetBytes) {
            val zeros = ByteArray(4096)
            var left = targetBytes - written
            while (left > 0L) {
                val n = minOf(left, zeros.size.toLong()).toInt()
                out.write(zeros, 0, n)
                left -= n
            }
        }
    }

    private fun hasAudioTrack(file: File): Boolean {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(file.absolutePath)
            findAudioTrackIndex(extractor) >= 0
        } catch (_: Throwable) {
            false
        } finally {
            runCatching { extractor.release() }
        }
    }

    private fun findAudioTrackIndex(extractor: MediaExtractor): Int {
        for (i in 0 until extractor.trackCount) {
            val fmt = extractor.getTrackFormat(i)
            val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
            if (mime.startsWith("audio/")) return i
        }
        return -1
    }
}
