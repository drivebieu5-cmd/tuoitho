package com.example.recording

import android.Manifest
import android.app.Activity
import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import android.util.DisplayMetrics
import android.view.Display
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.KyUcApplication
import com.example.R
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

/**
 * Real MediaProjection foreground service that records the fullscreen playback screen
 * alongside the silent front camera recording. Properly handles Android 8.1+ (API 27)
 * through Android 14/15/16 foregroundServiceType rules and MIUI stability.
 */
class ScreenCaptureService : Service() {

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var mediaRecorder: MediaRecorder? = null
    private var currentOutputFile: File? = null

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            stopCaptureInternal()
            stopSelf()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val outputPath = intent.getStringExtra(EXTRA_OUTPUT_PATH)
                val width = intent.getIntExtra(EXTRA_WIDTH, 720)
                val height = intent.getIntExtra(EXTRA_HEIGHT, 1280)
                val dpi = intent.getIntExtra(EXTRA_DPI, DisplayMetrics.DENSITY_HIGH)
                @Suppress("DEPRECATION")
                val dataIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA)
                }

                startForegroundSafe(buildNotification())

                if (resultCode != Activity.RESULT_OK || dataIntent == null || outputPath.isNullOrBlank()) {
                    _lastError.value = "Quyền ghi màn hình chưa hợp lệ."
                    _isRecording.value = false
                    stopSelf()
                    return START_NOT_STICKY
                }

                startCapture(resultCode, dataIntent, File(outputPath), width, height, dpi)
            }
            ACTION_STOP -> {
                stopCaptureInternal()
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun startForegroundSafe(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
            ) {
                type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
            }
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
            ) {
                type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            }
            startForeground(NOTIF_ID, notification, type)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIF_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION,
            )
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    private fun startCapture(
        resultCode: Int,
        data: Intent,
        outputFile: File,
        rawWidth: Int,
        rawHeight: Int,
        dpi: Int,
    ) {
        try {
            outputFile.parentFile?.mkdirs()
            if (outputFile.exists()) outputFile.delete()
            currentOutputFile = outputFile

            // Ensure even dimensions capped neatly for Snapdragon 710 H.264 encoder stability
            val (encW, encH) = normalizeEvenResolution(rawWidth, rawHeight, maxLongSide = 1280)

            val mpm = getSystemService(MediaProjectionManager::class.java)
                ?: error("Thiết bị không hỗ trợ MediaProjectionManager.")
            val projection = mpm.getMediaProjection(resultCode, data)
                ?: error("Không thể khởi tạo MediaProjection.")
            mediaProjection = projection
            projection.registerCallback(projectionCallback, null)

            val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(this)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }

            // Video only! We intentionally mix original file audio + mic audio directly during merge
            // to guarantee reliability on Android 8.1+ and MIUI (never rely on internal audio capture).
            recorder.apply {
                setVideoSource(MediaRecorder.VideoSource.SURFACE)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setOutputFile(outputFile.absolutePath)
                setVideoEncoder(MediaRecorder.VideoEncoder.H264)
                setVideoSize(encW, encH)
                setVideoFrameRate(30)
                setVideoEncodingBitRate(6_000_000)
                prepare()
            }
            mediaRecorder = recorder

            virtualDisplay = projection.createVirtualDisplay(
                "KyUcScreenCapture",
                encW,
                encH,
                dpi.coerceIn(120, 480),
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                recorder.surface,
                null,
                null,
            )

            recorder.start()
            _lastError.value = null
            _isRecording.value = true
        } catch (t: Throwable) {
            _lastError.value = "MediaProjection không khả dụng: ${t.localizedMessage ?: "lỗi phần cứng"}"
            _isRecording.value = false
            stopCaptureInternal()
            stopSelf()
        }
    }

    private fun stopCaptureInternal() {
        val output = currentOutputFile
        currentOutputFile = null
        _isRecording.value = false

        runCatching { mediaRecorder?.stop() }
        runCatching { mediaRecorder?.reset() }
        runCatching { mediaRecorder?.release() }
        mediaRecorder = null

        runCatching { virtualDisplay?.release() }
        virtualDisplay = null

        runCatching {
            mediaProjection?.unregisterCallback(projectionCallback)
            mediaProjection?.stop()
        }
        mediaProjection = null

        val completed = output?.takeIf { it.exists() && it.length() > 10_240L }
        pendingStopDeferred?.complete(completed)
        pendingStopDeferred = null
    }

    override fun onDestroy() {
        stopCaptureInternal()
        super.onDestroy()
    }

    private fun buildNotification(): Notification {
        return NotificationCompat.Builder(this, KyUcApplication.CHANNEL_CAPTURE)
            .setSmallIcon(R.drawable.ic_launcher_art)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.recording_banner_screen_active))
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun normalizeEvenResolution(width: Int, height: Int, maxLongSide: Int): Pair<Int, Int> {
        val w = width.coerceAtLeast(360)
        val h = height.coerceAtLeast(360)
        val longSide = maxOf(w, h)
        val scale = if (longSide > maxLongSide) maxLongSide.toFloat() / longSide.toFloat() else 1f
        val nw = ((w * scale).toInt() / 2) * 2
        val nh = ((h * scale).toInt() / 2) * 2
        return nw.coerceAtLeast(240) to nh.coerceAtLeast(240)
    }

    companion object {
        private const val ACTION_START = "com.example.recording.START_SCREEN_CAPTURE"
        private const val ACTION_STOP = "com.example.recording.STOP_SCREEN_CAPTURE"
        private const val EXTRA_RESULT_CODE = "result_code"
        private const val EXTRA_RESULT_DATA = "result_data"
        private const val EXTRA_OUTPUT_PATH = "output_path"
        private const val EXTRA_WIDTH = "width"
        private const val EXTRA_HEIGHT = "height"
        private const val EXTRA_DPI = "dpi"
        private const val NOTIF_ID = 4201

        private val _isRecording = MutableStateFlow(false)
        val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

        private val _lastError = MutableStateFlow<String?>(null)
        val lastError: StateFlow<String?> = _lastError.asStateFlow()

        private var pendingStopDeferred: CompletableDeferred<File?>? = null

        fun start(
            context: Context,
            resultCode: Int,
            data: Intent,
            outputFile: File,
        ) {
            val dm = context.getSystemService(DisplayManager::class.java)
            val display = dm?.getDisplay(Display.DEFAULT_DISPLAY)
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            display?.getRealMetrics(metrics)
            val width = if (metrics.widthPixels > 0) metrics.widthPixels else 1080
            val height = if (metrics.heightPixels > 0) metrics.heightPixels else 2244
            val dpi = if (metrics.densityDpi > 0) metrics.densityDpi else DisplayMetrics.DENSITY_XHIGH

            val intent = Intent(context, ScreenCaptureService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, data)
                putExtra(EXTRA_OUTPUT_PATH, outputFile.absolutePath)
                putExtra(EXTRA_WIDTH, width)
                putExtra(EXTRA_HEIGHT, height)
                putExtra(EXTRA_DPI, dpi)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        suspend fun stopAndAwaitOutput(context: Context, timeoutMs: Long = 6000L): File? {
            if (!_isRecording.value) return null
            val deferred = CompletableDeferred<File?>()
            pendingStopDeferred = deferred
            val intent = Intent(context, ScreenCaptureService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.startService(intent) }
            return withTimeoutOrNull(timeoutMs) { deferred.await() }
        }
    }
}
