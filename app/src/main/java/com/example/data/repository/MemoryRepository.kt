package com.example.data.repository

import android.net.Uri
import com.example.data.local.AppDatabase
import com.example.data.local.ChildEntity
import com.example.data.local.MemoryVideoEntity
import com.example.data.local.RecordingSessionEntity
import com.example.data.local.TimelineEventEntity
import com.example.data.model.AppSettings
import com.example.data.model.CaptureMode
import com.example.data.model.SessionStatus
import com.example.data.storage.LocalStorageManager
import kotlinx.coroutines.flow.Flow
import java.io.File
import java.util.UUID

class MemoryRepository(
    private val db: AppDatabase,
    val storage: LocalStorageManager,
) {
    private val childDao = db.childDao()
    private val memoryDao = db.memoryVideoDao()
    private val sessionDao = db.recordingSessionDao()
    private val eventDao = db.timelineEventDao()

    fun observeChildren(): Flow<List<ChildEntity>> = childDao.observeChildren()

    suspend fun ensureChildrenSeeded() {
        childDao.insertAll(
            listOf(
                ChildEntity(id = "A", displayName = "Bé A", codePrefix = "A"),
                ChildEntity(id = "B", displayName = "Bé B", codePrefix = "B"),
            )
        )
    }

    suspend fun updateChildName(childId: String, name: String) {
        val clean = name.trim().take(24)
        if (clean.isNotEmpty()) {
            childDao.updateChildName(childId, clean)
        }
    }

    fun observeVideosForChild(childId: String): Flow<List<MemoryVideoEntity>> =
        memoryDao.observeVideosForChild(childId)

    fun observeVideoById(id: String): Flow<MemoryVideoEntity?> =
        memoryDao.observeVideoById(id)

    suspend fun getVideoById(id: String): MemoryVideoEntity? = memoryDao.getVideoById(id)

    fun observeAllSessions(): Flow<List<RecordingSessionEntity>> =
        sessionDao.observeAllSessions()

    fun observeSessionsForMemory(memoryVideoId: String): Flow<List<RecordingSessionEntity>> =
        sessionDao.observeSessionsForMemory(memoryVideoId)

    fun observePendingOrActiveSessions(): Flow<List<RecordingSessionEntity>> =
        sessionDao.observePendingOrActiveSessions()

    fun observeCompletedSessions(): Flow<List<RecordingSessionEntity>> =
        sessionDao.observeCompletedSessions()

    fun observeSessionById(sessionId: String): Flow<RecordingSessionEntity?> =
        sessionDao.observeSessionById(sessionId)

    suspend fun getSessionById(sessionId: String): RecordingSessionEntity? =
        sessionDao.getSessionById(sessionId)

    suspend fun getEventsForSession(sessionId: String): List<TimelineEventEntity> =
        eventDao.getEventsForSession(sessionId)

    fun observeEventsForSession(sessionId: String): Flow<List<TimelineEventEntity>> =
        eventDao.observeEventsForSession(sessionId)

    suspend fun importMemoryVideo(
        childId: String,
        uri: Uri,
        customTitle: String? = null,
    ): Result<MemoryVideoEntity> {
        val nextSeq = memoryDao.getMaxSequenceForChild(childId) + 1
        val code = "$childId$nextSeq"
        val imported = storage.importVideoFromUri(uri, childId, code)
        return imported.map { info ->
            val entity = MemoryVideoEntity(
                id = UUID.randomUUID().toString(),
                childId = childId,
                sequenceNumber = nextSeq,
                code = code,
                title = customTitle?.trim()?.takeIf { it.isNotEmpty() } ?: "Kỷ niệm $code",
                internalPath = info.internalPath,
                thumbnailPath = info.thumbnailPath,
                durationMs = info.durationMs,
                width = info.width,
                height = info.height,
                fileSizeBytes = info.fileSizeBytes,
            )
            memoryDao.insert(entity)
            entity
        }
    }

    suspend fun renameOrRenumberMemory(
        video: MemoryVideoEntity,
        newTitle: String,
        newSequenceNumber: Int,
    ) {
        val safeSeq = newSequenceNumber.coerceAtLeast(1)
        val newCode = "${video.childId}$safeSeq"
        memoryDao.update(
            video.copy(
                title = newTitle.trim().ifEmpty { video.title },
                sequenceNumber = safeSeq,
                code = newCode,
            )
        )
    }

    suspend fun deleteMemoryVideo(video: MemoryVideoEntity) {
        // Delete child session files only when user confirms deleting the memory
        val sessions = sessionDao.getAllOutputCodesForChild(video.childId)
        val _ignored = sessions
        storage.safeDeleteFile(video.internalPath)
        storage.safeDeleteFile(video.thumbnailPath)
        memoryDao.deleteById(video.id)
    }

    suspend fun saveRecordedSession(
        sessionId: String,
        memory: MemoryVideoEntity,
        captureMode: CaptureMode,
        screenVideoPath: String?,
        cameraVideoPath: String,
        durationMs: Long,
        startedAt: Long,
        endedAt: Long,
        settings: AppSettings,
        events: List<TimelineEventEntity>,
    ): RecordingSessionEntity {
        val existingCodes = sessionDao.getAllOutputCodesForChild(memory.childId)
        val outputCode = storage.allocateNextOutputCode(memory.childId, existingCodes)
        val session = RecordingSessionEntity(
            id = sessionId,
            memoryVideoId = memory.id,
            childId = memory.childId,
            memoryCode = memory.code,
            memoryTitle = memory.title,
            outputCode = outputCode,
            captureMode = captureMode.name,
            mainSourcePath = memory.internalPath,
            screenVideoPath = screenVideoPath,
            cameraVideoPath = cameraVideoPath,
            mixedAudioPath = null,
            durationMs = durationMs,
            startedAt = startedAt,
            endedAt = endedAt,
            minDurationThresholdSec = settings.minSaveDurationSec,
            trimStartMs = 0L,
            trimEndMs = durationMs,
            originalVolume = settings.defaultOriginalVolume,
            micVolume = settings.defaultMicVolume,
            pipPosition = settings.pipPosition.name,
            pipScalePercent = settings.pipScalePercent,
            videoQuality = settings.videoQuality.name,
            mergeLayoutMode = settings.mergeLayoutMode.name,
            status = SessionStatus.PREVIEW.name,
        )
        sessionDao.insert(session)
        if (events.isNotEmpty()) {
            eventDao.insertAll(events.map { it.copy(sessionId = sessionId) })
        }
        return session
    }

    suspend fun updateSessionEditParams(
        sessionId: String,
        trimStartMs: Long,
        trimEndMs: Long,
        originalVolume: Float,
        micVolume: Float,
        pipPosition: String,
        pipScalePercent: Int,
        pipAspectRatio: String,
        videoQuality: String,
        mergeLayoutMode: String,
        cameraCropZoom: Float,
    ) {
        val current = sessionDao.getSessionById(sessionId) ?: return
        sessionDao.update(
            current.copy(
                trimStartMs = trimStartMs.coerceAtLeast(0L),
                trimEndMs = trimEndMs.coerceAtLeast(trimStartMs + 500L),
                originalVolume = originalVolume.coerceIn(0f, 1.5f),
                micVolume = micVolume.coerceIn(0f, 2.0f),
                pipPosition = pipPosition,
                pipScalePercent = pipScalePercent.coerceIn(10, 80),
                pipAspectRatio = pipAspectRatio,
                videoQuality = videoQuality,
                mergeLayoutMode = mergeLayoutMode,
                cameraCropZoom = cameraCropZoom.coerceIn(1f, 3f),
            )
        )
    }

    suspend fun updateMergeProgress(sessionId: String, status: SessionStatus, progress: Int, error: String? = null) {
        sessionDao.updateMergeStatus(sessionId, status.name, progress.coerceIn(0, 100), error)
    }

    suspend fun markMergeCompleted(
        sessionId: String,
        outputPath: String,
        durationMs: Long,
        sizeBytes: Long,
        keepOriginals: Boolean,
    ) {
        val validation = storage.validateOutputMp4(File(outputPath))
        require(validation.isValid) { validation.error ?: "Tệp MP4 đầu ra không hợp lệ." }
        sessionDao.markMergeCompleted(sessionId, outputPath, durationMs, sizeBytes)
        if (!keepOriginals) {
            storage.safeDeleteSessionCaptures(sessionId)
        }
    }

    suspend fun recoverStuckMergingSessions(): Int {
        val stuck = sessionDao.getStuckMergingSessions()
        stuck.forEach { s ->
            sessionDao.updateMergeStatus(
                s.id,
                SessionStatus.FAILED.name,
                s.mergeProgress,
                "Tác vụ ghép nền bị gián đoạn khi đóng ứng dụng. Nhấn Thử lại để tiếp tục.",
            )
        }
        return stuck.size
    }

    suspend fun deleteSession(session: RecordingSessionEntity) {
        storage.safeDeleteFile(session.mergedOutputPath)
        storage.safeDeleteSessionCaptures(session.id)
        sessionDao.deleteById(session.id)
    }
}
