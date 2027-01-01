package com.example.processing

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.KyUcApplication
import com.example.R
import com.example.data.model.SessionStatus
import kotlinx.coroutines.CancellationException

class VideoMergeWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val sessionId = inputData.getString(KEY_SESSION_ID) ?: return Result.failure()
        val app = applicationContext as? KyUcApplication ?: return Result.failure()
        val repository = app.container.repository
        val storage = app.container.storage
        val settings = app.container.settingsStore.getSnapshot()

        val session = repository.getSessionById(sessionId) ?: return Result.failure()
        val notifId = 5000 + (sessionId.hashCode() and 0x7FFF)

        runCatching {
            setForeground(createForegroundInfo(notifId, session.outputCode, 2))
        }
        repository.updateMergeProgress(sessionId, SessionStatus.MERGING, 2, null)

        val outputFile = storage.getMergedOutputFile(session.childId, session.outputCode)
        val events = repository.getEventsForSession(sessionId)
        val engine = VideoMergeEngine(applicationContext)

        return try {
            val result = engine.mergeSession(
                session = session,
                events = events,
                outputFile = outputFile,
                onProgress = { pct ->
                    updateNotificationSafe(notifId, session.outputCode, pct)
                    // Best-effort DB progress update inside coroutine
                    kotlinx.coroutines.runBlocking {
                        repository.updateMergeProgress(sessionId, SessionStatus.MERGING, pct, null)
                    }
                },
            )

            result.fold(
                onSuccess = { file ->
                    val validation = storage.validateOutputMp4(file)
                    if (!validation.isValid) {
                        val err = validation.error ?: "Tệp MP4 đầu ra không hợp lệ."
                        repository.updateMergeProgress(sessionId, SessionStatus.FAILED, 0, err)
                        postFinalNotification(notifId + 1000, session.outputCode, success = false, err)
                        Result.failure()
                    } else {
                        repository.markMergeCompleted(
                            sessionId = sessionId,
                            outputPath = file.absolutePath,
                            durationMs = validation.durationMs,
                            sizeBytes = validation.sizeBytes,
                            keepOriginals = settings.keepOriginalFiles,
                        )
                        postFinalNotification(
                            notifId + 1000,
                            session.outputCode,
                            success = true,
                            "Đã lưu ${file.name} thành công!",
                        )
                        Result.success()
                    }
                },
                onFailure = { error ->
                    val msg = error.localizedMessage ?: "Lỗi ghép video không xác định."
                    repository.updateMergeProgress(sessionId, SessionStatus.FAILED, 0, msg)
                    postFinalNotification(notifId + 1000, session.outputCode, success = false, msg)
                    Result.failure()
                },
            )
        } catch (cancel: CancellationException) {
            repository.updateMergeProgress(
                sessionId,
                SessionStatus.FAILED,
                0,
                "Tác vụ ghép bị tạm dừng. Nhấn Thử lại để tiếp tục.",
            )
            throw cancel
        } catch (t: Throwable) {
            val msg = t.localizedMessage ?: "Lỗi khi xử lý video nền."
            repository.updateMergeProgress(sessionId, SessionStatus.FAILED, 0, msg)
            postFinalNotification(notifId + 1000, session.outputCode, success = false, msg)
            Result.failure()
        }
    }

    private fun createForegroundInfo(notifId: Int, code: String, progress: Int): ForegroundInfo {
        val notification = NotificationCompat.Builder(applicationContext, KyUcApplication.CHANNEL_MERGE)
            .setSmallIcon(R.drawable.ic_launcher_art)
            .setContentTitle("Đang ghép video $code")
            .setContentText("Tiến trình $progress% • Bạn có thể chuyển sang màn hình khác")
            .setProgress(100, progress, false)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(notifId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(notifId, notification)
        }
    }

    private fun updateNotificationSafe(notifId: Int, code: String, progress: Int) {
        val notification = NotificationCompat.Builder(applicationContext, KyUcApplication.CHANNEL_MERGE)
            .setSmallIcon(R.drawable.ic_launcher_art)
            .setContentTitle("Đang ghép video $code")
            .setContentText("Tiến trình $progress%")
            .setProgress(100, progress, false)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        runCatching {
            NotificationManagerCompat.from(applicationContext).notify(notifId, notification)
        }
    }

    private fun postFinalNotification(notifId: Int, code: String, success: Boolean, message: String) {
        val notification = NotificationCompat.Builder(applicationContext, KyUcApplication.CHANNEL_MERGE)
            .setSmallIcon(R.drawable.ic_launcher_art)
            .setContentTitle(if (success) "Ghép xong $code.mp4" else "Ghép $code thất bại")
            .setContentText(message)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        runCatching {
            NotificationManagerCompat.from(applicationContext).notify(notifId, notification)
        }
    }

    companion object {
        private const val KEY_SESSION_ID = "session_id"

        fun enqueue(context: Context, sessionId: String) {
            val request = OneTimeWorkRequestBuilder<VideoMergeWorker>()
                .setInputData(workDataOf(KEY_SESSION_ID to sessionId))
                .addTag("merge_$sessionId")
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                "ky_uc_merge_$sessionId",
                ExistingWorkPolicy.REPLACE,
                request,
            )
        }
    }
}
