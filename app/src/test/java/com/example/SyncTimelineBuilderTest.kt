package com.example

import com.example.data.local.TimelineEventEntity
import com.example.data.model.TimelineEventType
import com.example.recording.SyncTimelineBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncTimelineBuilderTest {

    private fun evt(monoMs: Long, type: TimelineEventType, videoPosMs: Long) =
        TimelineEventEntity(
            sessionId = "s1",
            monotonicTimeMs = monoMs,
            eventType = type.name,
            videoPositionMs = videoPosMs,
        )

    @Test
    fun playPauseSeekStop_keepsContinuousCameraTimeline() {
        val events = listOf(
            evt(0L, TimelineEventType.SESSION_START, 0L),
            evt(0L, TimelineEventType.PLAY, 0L),
            evt(5_000L, TimelineEventType.PAUSE, 5_000L),
            evt(10_000L, TimelineEventType.PLAY, 5_000L),
            evt(15_000L, TimelineEventType.SEEK, 30_000L),
            evt(20_000L, TimelineEventType.STOP, 35_000L),
        )

        val segments = SyncTimelineBuilder.buildSegments(events, totalDurationMs = 24_000L)
        assertEquals(5, segments.size)

        // At t = 2s -> main playing at 2s
        assertEquals(2_000L to true, SyncTimelineBuilder.resolveMainStateAt(segments, 2_000L))
        // At t = 7s (during pause!) -> main frozen at 5s while camera still runs
        assertEquals(5_000L to false, SyncTimelineBuilder.resolveMainStateAt(segments, 7_000L))
        // At t = 12s -> resumed from 5s -> now at 7s
        assertEquals(7_000L to true, SyncTimelineBuilder.resolveMainStateAt(segments, 12_000L))
        // At t = 17s (after seek to 30s!) -> main at 32s
        assertEquals(32_000L to true, SyncTimelineBuilder.resolveMainStateAt(segments, 17_000L))
        // At t = 22s (after stop!) -> main holds last frame 35s
        assertEquals(35_000L to false, SyncTimelineBuilder.resolveMainStateAt(segments, 22_000L))
    }

    @Test
    fun trimSegments_preservesExactSyncOffsets() {
        val events = listOf(
            evt(0L, TimelineEventType.PLAY, 0L),
            evt(10_000L, TimelineEventType.PAUSE, 10_000L),
            evt(16_000L, TimelineEventType.PLAY, 10_000L),
        )
        val full = SyncTimelineBuilder.buildSegments(events, totalDurationMs = 25_000L)
        val trimmed = SyncTimelineBuilder.trimSegments(full, trimStartMs = 4_000L, trimEndMs = 20_000L)

        // Trimmed timeline runs [0, 16_000]:
        // [0..6000]: play from 4000
        // [6000..12000]: pause at 10000
        // [12000..16000]: play from 10000
        assertEquals(3, trimmed.size)
        assertEquals(4_000L, trimmed[0].mainVideoStartMs)
        assertEquals(6_000L, trimmed[0].realDurationMs)
        assertFalse(trimmed[1].isPlaying)
        assertEquals(10_000L, trimmed[1].mainVideoStartMs)
        assertTrue(trimmed[2].isPlaying)
        assertEquals(10_000L, trimmed[2].mainVideoStartMs)
    }

    @Test
    fun minSaveThreshold_enforcesBoundaryProperly() {
        assertFalse(SyncTimelineBuilder.meetsSaveThreshold(9_999L, 10))
        assertTrue(SyncTimelineBuilder.meetsSaveThreshold(10_000L, 10))
        assertTrue(SyncTimelineBuilder.meetsSaveThreshold(15_200L, 10))
        assertFalse(SyncTimelineBuilder.meetsSaveThreshold(2_500L, 3))
        assertTrue(SyncTimelineBuilder.meetsSaveThreshold(3_000L, 3))
    }
}
