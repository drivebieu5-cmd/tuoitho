package com.example.recording

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.view.Surface
import android.view.WindowManager
import androidx.camera.core.CameraSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Records continuous front camera video + microphone audio via CameraX
 * WITHOUT displaying any camera preview window on screen.
 */
class FrontCameraRecorder(private val context: Context) {

    private var cameraProvider: ProcessCameraProvider? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var activeRecording: Recording? = null
    private var finalizeDeferred: CompletableDeferred<Result<File>>? = null
    private var currentOutputFile: File? = null

    fun hasRequiredPermissions(): Boolean {
        val cam = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        val mic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        return cam && mic
    }

    suspend fun prepareAndBind(lifecycleOwner: LifecycleOwner): Result<Unit> = runCatching {
        check(hasRequiredPermissions()) {
            "Chưa được cấp quyền Camera và Micro. Không thể tự động quay camera trước."
        }
        val provider = awaitCameraProvider()
        cameraProvider = provider

        val qualitySelector = QualitySelector.fromOrderedList(
            listOf(Quality.HD, Quality.SD, Quality.FHD, Quality.LOWEST),
            FallbackStrategy.lowerQualityOrHigherThan(Quality.SD),
        )
        val recorder = Recorder.Builder()
            .setQualitySelector(qualitySelector)
            .build()
        val capture = VideoCapture.withOutput(recorder)
        // Keep CameraX's encoded orientation in sync with the physical display rotation.
        // Without this, a portrait selfie recording can be stored as a landscape frame
        // with the portrait image letterboxed in the middle, which later creates black bars in PiP.
        val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        capture.targetRotation = windowManager.defaultDisplay.rotation
        videoCapture = capture

        val selector = when {
            provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) -> CameraSelector.DEFAULT_FRONT_CAMERA
            else -> error("Không tìm thấy camera trước trên thiết bị này.")
        }

        provider.unbindAll()
        // Intentionally bind VideoCapture ONLY (no Preview UI shown during playback)
        provider.bindToLifecycle(lifecycleOwner, selector, capture)
    }

    @SuppressLint("MissingPermission")
    fun startRecording(
        outputFile: File,
        onStarted: () -> Unit = {},
        onError: (String) -> Unit = {},
    ): Result<Unit> = runCatching {
        check(hasRequiredPermissions()) { "Thiếu quyền Camera hoặc Micro." }
        val capture = videoCapture ?: error("Camera trước chưa được khởi tạo.")

        outputFile.parentFile?.mkdirs()
        if (outputFile.exists()) outputFile.delete()
        currentOutputFile = outputFile

        val deferred = CompletableDeferred<Result<File>>()
        finalizeDeferred = deferred

        val fileOptions = FileOutputOptions.Builder(outputFile).build()
        val pending = capture.output
            .prepareRecording(context, fileOptions)
            .withAudioEnabled()

        activeRecording = pending.start(ContextCompat.getMainExecutor(context)) { event ->
            when (event) {
                is VideoRecordEvent.Start -> onStarted()
                is VideoRecordEvent.Finalize -> {
                    if (event.hasError()) {
                        val msg = "Lỗi quay camera trước (mã ${event.error}): ${event.cause?.localizedMessage ?: "Không rõ"}"
                        deferred.complete(Result.failure(IllegalStateException(msg)))
                        onError(msg)
                    } else if (outputFile.exists() && outputFile.length() > 0L) {
                        deferred.complete(Result.success(outputFile))
                    } else {
                        deferred.complete(Result.failure(IllegalStateException("Tệp video camera trước bị rỗng.")))
                    }
                }
                else -> Unit
            }
        }
    }

    /**
     * Stops the recording cleanly and waits for CameraX to flush and finalize the MP4 container.
     */
    suspend fun stopAndAwaitFile(timeoutMs: Long = 8000L): Result<File> {
        val recording = activeRecording
        val deferred = finalizeDeferred
        activeRecording = null

        if (recording == null || deferred == null) {
            val file = currentOutputFile
            return if (file != null && file.exists() && file.length() > 0L) {
                Result.success(file)
            } else {
                Result.failure(IllegalStateException("Không có phiên quay camera trước đang hoạt động."))
            }
        }

        recording.stop()
        val result = withTimeoutOrNull(timeoutMs) { deferred.await() }
        return result ?: run {
            val file = currentOutputFile
            if (file != null && file.exists() && file.length() > 10_000L) {
                Result.success(file)
            } else {
                Result.failure(IllegalStateException("Quá thời gian chờ lưu video camera trước."))
            }
        }
    }

    fun release() {
        runCatching { activeRecording?.stop() }
        activeRecording = null
        runCatching { cameraProvider?.unbindAll() }
        cameraProvider = null
        videoCapture = null
    }

    private suspend fun awaitCameraProvider(): ProcessCameraProvider =
        suspendCancellableCoroutine { cont ->
            val future = ProcessCameraProvider.getInstance(context)
            future.addListener(
                {
                    try {
                        cont.resume(future.get())
                    } catch (t: Throwable) {
                        cont.resumeWithException(t)
                    }
                },
                ContextCompat.getMainExecutor(context),
            )
        }
}
