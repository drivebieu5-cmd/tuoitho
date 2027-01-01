package com.example.recording

import com.example.data.local.TimelineEventEntity
import com.example.data.model.TimelineEventType
import com.example.data.model.TimelineSegment

/**
 * Deterministic synchronization engine based on a single monotonic clock.
 *
 * Mandatory rules:
 * - PLAY: main video advances in real time; front camera records continuously.
 * - PAUSE: main video holds current frame (silent audio); front camera records continuously.
 * - SEEK: main video jumps to new position immediately; front camera records continuously.
 * - STOP / END: main video holds last frame (silent audio); front camera records continuously.
 */
object SyncTimelineBuilder {

    /**
     * Converts raw monotonic events into contiguous, non-overlapping [TimelineSegment]s
     * covering [0, totalDurationMs].
     */
    fun buildSegments(
        events: List<TimelineEventEntity>,
        totalDurationMs: Long,
        mainVideoDurationMs: Long = Long.MAX_VALUE,
    ): List<TimelineSegment> {
        val safeTotal = totalDurationMs.coerceAtLeast(0L)
        if (safeTotal == 0L) return emptyList()
        if (events.isEmpty()) {
            return listOf(
                TimelineSegment(
                    realStartMs = 0L,
                    realEndMs = safeTotal,
                    mainVideoStartMs = 0L,
                    isPlaying = true,
                )
            )
        }

        val sorted = events.sortedWith(compareBy<TimelineEventEntity> { it.monotonicTimeMs }.thenBy { it.id })
        val segments = mutableListOf<TimelineSegment>()

        var cursorRealMs = 0L
        var cursorMainMs = 0L
        var isPlaying = false

        fun clampMain(ms: Long): Long = ms.coerceIn(0L, mainVideoDurationMs.coerceAtLeast(0L))

        fun emitUntil(nextRealMsRaw: Long) {
            val nextRealMs = nextRealMsRaw.coerceIn(cursorRealMs, safeTotal)
            if (nextRealMs > cursorRealMs) {
                segments.add(
                    TimelineSegment(
                        realStartMs = cursorRealMs,
                        realEndMs = nextRealMs,
                        mainVideoStartMs = clampMain(cursorMainMs),
                        isPlaying = isPlaying,
                    )
                )
                if (isPlaying) {
                    cursorMainMs = clampMain(cursorMainMs + (nextRealMs - cursorRealMs))
                }
                cursorRealMs = nextRealMs
            }
        }

        for (event in sorted) {
            val type = runCatching { TimelineEventType.valueOf(event.eventType) }.getOrNull() ?: continue
            emitUntil(event.monotonicTimeMs)
            when (type) {
                TimelineEventType.SESSION_START -> {
                    cursorMainMs = clampMain(event.videoPositionMs)
                }
                TimelineEventType.PLAY -> {
                    cursorMainMs = clampMain(event.videoPositionMs)
                    isPlaying = true
                }
                TimelineEventType.PAUSE -> {
                    cursorMainMs = clampMain(event.videoPositionMs)
                    isPlaying = false
                }
                TimelineEventType.SEEK -> {
                    cursorMainMs = clampMain(event.videoPositionMs)
                    // Keeps current isPlaying state! Camera never seeks.
                }
                TimelineEventType.STOP, TimelineEventType.END -> {
                    cursorMainMs = clampMain(event.videoPositionMs)
                    isPlaying = false
                }
                TimelineEventType.ERROR -> {
                    isPlaying = false
                }
            }
        }

        emitUntil(safeTotal)
        return segments
    }

    /**
     * Slices the timeline segments to match a user trim range [trimStartMs, trimEndMs],
     * shifting realStartMs/realEndMs so the trimmed timeline begins at 0.
     */
    fun trimSegments(
        segments: List<TimelineSegment>,
        trimStartMs: Long,
        trimEndMs: Long,
    ): List<TimelineSegment> {
        if (segments.isEmpty() || trimEndMs <= trimStartMs) return emptyList()
        val result = mutableListOf<TimelineSegment>()
        for (seg in segments) {
            val overlapStart = maxOf(seg.realStartMs, trimStartMs)
            val overlapEnd = minOf(seg.realEndMs, trimEndMs)
            if (overlapEnd > overlapStart) {
                val delta = overlapStart - seg.realStartMs
                val mainStart = if (seg.isPlaying) seg.mainVideoStartMs + delta else seg.mainVideoStartMs
                result.add(
                    TimelineSegment(
                        realStartMs = overlapStart - trimStartMs,
                        realEndMs = overlapEnd - trimStartMs,
                        mainVideoStartMs = mainStart,
                        isPlaying = seg.isPlaying,
                    )
                )
            }
        }
        return result
    }

    /**
     * Resolves the exact main video timestamp and playing state for any real-time camera timestamp.
     * Used by the synchronized dual-player Preview & Edit screen!
     */
    fun resolveMainStateAt(
        segments: List<TimelineSegment>,
        realTimeMs: Long,
    ): Pair<Long, Boolean> {
        if (segments.isEmpty()) return 0L to false
        val clamped = realTimeMs.coerceAtLeast(0L)
        val seg = segments.firstOrNull { clamped in it.realStartMs until it.realEndMs }
            ?: segments.last()
        val delta = (clamped - seg.realStartMs).coerceIn(0L, seg.realDurationMs)
        val mainPos = if (seg.isPlaying) seg.mainVideoStartMs + delta else seg.mainVideoStartMs
        return mainPos to seg.isPlaying
    }

    fun meetsSaveThreshold(actualRecordedMs: Long, thresholdSeconds: Int): Boolean {
        return actualRecordedMs >= thresholdSeconds.coerceAtLeast(1) * 1000L
    }
}
