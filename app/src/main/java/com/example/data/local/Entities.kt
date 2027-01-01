package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "children")
data class ChildEntity(
    @PrimaryKey val id: String, // "A" or "B"
    val displayName: String,
    val codePrefix: String,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "memory_videos",
    foreignKeys = [
        ForeignKey(
            entity = ChildEntity::class,
            parentColumns = ["id"],
            childColumns = ["childId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("childId")],
)
data class MemoryVideoEntity(
    @PrimaryKey val id: String,
    val childId: String,
    val sequenceNumber: Int,
    val code: String, // e.g. A1, A2, B1
    val title: String,
    val internalPath: String,
    val thumbnailPath: String?,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val fileSizeBytes: Long,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "recording_sessions",
    foreignKeys = [
        ForeignKey(
            entity = MemoryVideoEntity::class,
            parentColumns = ["id"],
            childColumns = ["memoryVideoId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("memoryVideoId"), Index("childId"), Index("status")],
)
data class RecordingSessionEntity(
    @PrimaryKey val id: String,
    val memoryVideoId: String,
    val childId: String,
    val memoryCode: String,
    val memoryTitle: String,
    val outputCode: String, // e.g. A1, A2, B1 (for merged file name A1.mp4)
    val captureMode: String,
    val mainSourcePath: String,
    val screenVideoPath: String?,
    val cameraVideoPath: String,
    val mixedAudioPath: String?,
    val durationMs: Long,
    val startedAt: Long,
    val endedAt: Long,
    val minDurationThresholdSec: Int,
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = durationMs,
    val originalVolume: Float = 0.7f,
    val micVolume: Float = 1.25f,
    val pipPosition: String = "BOTTOM_RIGHT",
    val pipScalePercent: Int = 20,
    val pipAspectRatio: String = "PORTRAIT_9_16",
    val videoQuality: String = "FHD_1080P",
    val mergeLayoutMode: String = "PIP_CORNER",
    val cameraCropZoom: Float = 1.0f,
    val status: String = "PREVIEW",
    val mergeProgress: Int = 0,
    val mergedOutputPath: String? = null,
    val mergedDurationMs: Long = 0L,
    val mergedSizeBytes: Long = 0L,
    val errorMessage: String? = null,
)

@Entity(
    tableName = "timeline_events",
    foreignKeys = [
        ForeignKey(
            entity = RecordingSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("sessionId")],
)
data class TimelineEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val sessionId: String,
    val monotonicTimeMs: Long,
    val eventType: String,
    val videoPositionMs: Long,
    val note: String? = null,
)
