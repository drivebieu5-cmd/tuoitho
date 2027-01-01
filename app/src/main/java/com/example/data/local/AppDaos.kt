package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ChildDao {
    @Query("SELECT * FROM children ORDER BY id ASC")
    fun observeChildren(): Flow<List<ChildEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(children: List<ChildEntity>)

    @Query("UPDATE children SET displayName = :name WHERE id = :id")
    suspend fun updateChildName(id: String, name: String)
}

@Dao
interface MemoryVideoDao {
    @Query("SELECT * FROM memory_videos WHERE childId = :childId ORDER BY sequenceNumber ASC, createdAt DESC")
    fun observeVideosForChild(childId: String): Flow<List<MemoryVideoEntity>>

    @Query("SELECT * FROM memory_videos WHERE id = :id LIMIT 1")
    fun observeVideoById(id: String): Flow<MemoryVideoEntity?>

    @Query("SELECT * FROM memory_videos WHERE id = :id LIMIT 1")
    suspend fun getVideoById(id: String): MemoryVideoEntity?

    @Query("SELECT COALESCE(MAX(sequenceNumber), 0) FROM memory_videos WHERE childId = :childId")
    suspend fun getMaxSequenceForChild(childId: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(video: MemoryVideoEntity)

    @Update
    suspend fun update(video: MemoryVideoEntity)

    @Query("DELETE FROM memory_videos WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface RecordingSessionDao {
    @Query("SELECT * FROM recording_sessions ORDER BY startedAt DESC")
    fun observeAllSessions(): Flow<List<RecordingSessionEntity>>

    @Query("SELECT * FROM recording_sessions WHERE memoryVideoId = :memoryVideoId ORDER BY startedAt DESC")
    fun observeSessionsForMemory(memoryVideoId: String): Flow<List<RecordingSessionEntity>>

    @Query("SELECT * FROM recording_sessions WHERE status IN ('QUEUED', 'MERGING', 'FAILED', 'PREVIEW') ORDER BY startedAt DESC")
    fun observePendingOrActiveSessions(): Flow<List<RecordingSessionEntity>>

    @Query("SELECT * FROM recording_sessions WHERE status = 'COMPLETED' ORDER BY endedAt DESC")
    fun observeCompletedSessions(): Flow<List<RecordingSessionEntity>>

    @Query("SELECT * FROM recording_sessions WHERE id = :id LIMIT 1")
    fun observeSessionById(id: String): Flow<RecordingSessionEntity?>

    @Query("SELECT * FROM recording_sessions WHERE id = :id LIMIT 1")
    suspend fun getSessionById(id: String): RecordingSessionEntity?

    @Query("SELECT * FROM recording_sessions WHERE status = 'MERGING'")
    suspend fun getStuckMergingSessions(): List<RecordingSessionEntity>

    @Query("SELECT outputCode FROM recording_sessions WHERE childId = :childId")
    suspend fun getAllOutputCodesForChild(childId: String): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(session: RecordingSessionEntity)

    @Update
    suspend fun update(session: RecordingSessionEntity)

    @Query("UPDATE recording_sessions SET status = :status, mergeProgress = :progress, errorMessage = :error WHERE id = :id")
    suspend fun updateMergeStatus(id: String, status: String, progress: Int, error: String? = null)

    @Query(
        "UPDATE recording_sessions SET status = 'COMPLETED', mergeProgress = 100, " +
            "mergedOutputPath = :outputPath, mergedDurationMs = :durationMs, " +
            "mergedSizeBytes = :sizeBytes, errorMessage = NULL WHERE id = :id"
    )
    suspend fun markMergeCompleted(id: String, outputPath: String, durationMs: Long, sizeBytes: Long)

    @Query("DELETE FROM recording_sessions WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface TimelineEventDao {
    @Query("SELECT * FROM timeline_events WHERE sessionId = :sessionId ORDER BY monotonicTimeMs ASC, id ASC")
    suspend fun getEventsForSession(sessionId: String): List<TimelineEventEntity>

    @Query("SELECT * FROM timeline_events WHERE sessionId = :sessionId ORDER BY monotonicTimeMs ASC, id ASC")
    fun observeEventsForSession(sessionId: String): Flow<List<TimelineEventEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(events: List<TimelineEventEntity>)
}
