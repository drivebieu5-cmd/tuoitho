package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.ScreenShare
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.example.data.local.MemoryVideoEntity
import com.example.data.local.RecordingSessionEntity
import com.example.data.local.TimelineEventEntity
import com.example.data.model.AppSettings
import com.example.data.model.CaptureMode
import com.example.data.model.TimelineEventType
import com.example.data.storage.LocalStorageManager
import com.example.recording.FrontCameraRecorder
import com.example.recording.ScreenCaptureService
import com.example.recording.SyncTimelineBuilder
import com.example.ui.components.Formatters
import com.example.ui.theme.AlertRed
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

private enum class WatchStage {
    CONSENT,
    PREPARING,
    RECORDING,
    FINALIZING,
}

@Composable
fun WatchRecordScreen(
    memory: MemoryVideoEntity?,
    settings: AppSettings,
    storage: LocalStorageManager,
    onSaveSession: suspend (
        sessionId: String,
        memory: MemoryVideoEntity,
        captureMode: CaptureMode,
        screenVideoPath: String?,
        cameraVideoPath: String,
        durationMs: Long,
        startedAt: Long,
        endedAt: Long,
        events: List<TimelineEventEntity>,
    ) -> RecordingSessionEntity,
    onDiscardedShort: (String) -> Unit,
    onNavigateToPreview: (String) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()

    var stage by remember { mutableStateOf(WatchStage.CONSENT) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val sessionId = remember { UUID.randomUUID().toString() }
    val sessionDir = remember(sessionId) { storage.createSessionDir(sessionId) }
    val cameraFile = remember(sessionDir) { File(sessionDir, "camera.mp4") }
    val screenFile = remember(sessionDir) { File(sessionDir, "screen.mp4") }

    val cameraRecorder = remember { FrontCameraRecorder(context) }
    val timelineEvents = remember { mutableStateListOf<TimelineEventEntity>() }

    var sessionStartMonoMs by remember { mutableLongStateOf(0L) }
    var sessionStartWallMs by remember { mutableLongStateOf(0L) }
    var elapsedRealMs by remember { mutableLongStateOf(0L) }
    var captureMode by remember { mutableStateOf(CaptureMode.TIMELINE_AND_CAMERA) }

    var isMainPlaying by remember { mutableStateOf(false) }
    var mainPositionMs by remember { mutableLongStateOf(0L) }
    var mainDurationMs by remember { mutableLongStateOf(memory?.durationMs ?: 0L) }
    var showControls by remember { mutableStateOf(true) }
    var isFinishing by remember { mutableStateOf(false) }

    fun logEvent(type: TimelineEventType, videoPosMs: Long, note: String? = null) {
        if (sessionStartMonoMs == 0L) return
        val relMono = (SystemClock.elapsedRealtime() - sessionStartMonoMs).coerceAtLeast(0L)
        timelineEvents.add(
            TimelineEventEntity(
                sessionId = sessionId,
                monotonicTimeMs = relMono,
                eventType = type.name,
                videoPositionMs = videoPosMs.coerceAtLeast(0L),
                note = note,
            )
        )
    }

    // Keep screen awake during playback & recording
    DisposableEffect(view) {
        val window = (view.context as? Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            cameraRecorder.release()
        }
    }

    // Main video player (never touches camera recorder!)
    val exoPlayer = remember(memory?.internalPath) {
        if (memory == null) null
        else ExoPlayer.Builder(context).build().apply {
            val file = File(memory.internalPath)
            setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
            prepare()
            playWhenReady = false
        }
    }

    fun finishSessionAndEvaluate(reason: String) {
        if (isFinishing || memory == null) return
        isFinishing = true
        stage = WatchStage.FINALIZING
        statusMessage = "Đang dừng ghi và lưu bản ghi..."

        val finalPos = exoPlayer?.currentPosition ?: mainPositionMs
        logEvent(TimelineEventType.STOP, finalPos, reason)
        exoPlayer?.pause()

        val endedWallMs = System.currentTimeMillis()
        val totalRecordedMs = if (sessionStartMonoMs > 0L) {
            (SystemClock.elapsedRealtime() - sessionStartMonoMs).coerceAtLeast(0L)
        } else 0L

        scope.launch {
            val savedScreen = if (captureMode == CaptureMode.MEDIA_PROJECTION_AND_CAMERA) {
                ScreenCaptureService.stopAndAwaitOutput(context)
            } else {
                null
            }
            val camResult = cameraRecorder.stopAndAwaitFile()
            cameraRecorder.release()

            val meetsThreshold = SyncTimelineBuilder.meetsSaveThreshold(
                totalRecordedMs,
                settings.minSaveDurationSec,
            )

            if (!meetsThreshold) {
                storage.safeDeleteSessionCaptures(sessionId)
                onDiscardedShort(
                    "Lượt xem dài ${totalRecordedMs / 1000}s (< ngưỡng ${settings.minSaveDurationSec}s) nên không lưu bản ghi."
                )
                return@launch
            }

            val camFile = camResult.getOrNull()
            if (camFile == null || !camFile.exists() || camFile.length() == 0L) {
                storage.safeDeleteSessionCaptures(sessionId)
                onDiscardedShort(
                    camResult.exceptionOrNull()?.localizedMessage
                        ?: "Không thể lưu video camera trước."
                )
                return@launch
            }

            val actualMode = if (savedScreen != null && savedScreen.exists() && savedScreen.length() > 10_240L) {
                CaptureMode.MEDIA_PROJECTION_AND_CAMERA
            } else {
                CaptureMode.TIMELINE_AND_CAMERA
            }

            val savedSession = onSaveSession(
                sessionId,
                memory,
                actualMode,
                savedScreen?.absolutePath,
                camFile.absolutePath,
                totalRecordedMs,
                sessionStartWallMs,
                endedWallMs,
                timelineEvents.toList(),
            )
            onNavigateToPreview(savedSession.id)
        }
    }

    // Bind player listener for accurate monotonic event logging
    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                isMainPlaying = isPlaying
                if (stage == WatchStage.RECORDING) {
                    val pos = exoPlayer?.currentPosition ?: 0L
                    logEvent(if (isPlaying) TimelineEventType.PLAY else TimelineEventType.PAUSE, pos)
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    val dur = exoPlayer?.duration ?: 0L
                    if (dur > 0L) mainDurationMs = dur
                } else if (playbackState == Player.STATE_ENDED && stage == WatchStage.RECORDING) {
                    val dur = exoPlayer?.duration ?: mainDurationMs
                    logEvent(TimelineEventType.END, dur, "video_ended")
                    // Give the child 1.2s to capture final expression after video ends before wrapping up
                    scope.launch {
                        delay(1200L)
                        if (!isFinishing) {
                            finishSessionAndEvaluate("completed")
                        }
                    }
                }
            }
        }
        exoPlayer?.addListener(listener)
        onDispose {
            exoPlayer?.removeListener(listener)
            exoPlayer?.release()
        }
    }

    // Real-time monotonic clock ticker (drives UI timer & position bar; camera stays untouched)
    LaunchedEffect(stage) {
        while (stage == WatchStage.RECORDING) {
            if (sessionStartMonoMs > 0L) {
                elapsedRealMs = (SystemClock.elapsedRealtime() - sessionStartMonoMs).coerceAtLeast(0L)
            }
            exoPlayer?.let { p ->
                mainPositionMs = p.currentPosition.coerceAtLeast(0L)
                if (p.duration > 0L) mainDurationMs = p.duration
            }
            delay(200L)
        }
    }

    fun beginRecording(screenResultCode: Int?, screenResultData: android.content.Intent?) {
        if (memory == null) return
        stage = WatchStage.PREPARING
        errorMessage = null
        statusMessage = "Đang khởi động camera trước và micro..."

        scope.launch {
            val bindResult = cameraRecorder.prepareAndBind(lifecycleOwner)
            if (bindResult.isFailure) {
                errorMessage = bindResult.exceptionOrNull()?.localizedMessage
                    ?: "Không thể khởi tạo camera trước."
                stage = WatchStage.CONSENT
                return@launch
            }

            // Optional MediaProjection screen capture when granted
            var startedScreenCapture = false
            if (screenResultCode == Activity.RESULT_OK && screenResultData != null) {
                statusMessage = "Đang khởi động ghi màn hình (MediaProjection)..."
                runCatching {
                    ScreenCaptureService.start(context, screenResultCode, screenResultData, screenFile)
                    // Wait briefly to confirm service actually started
                    delay(450L)
                    startedScreenCapture = ScreenCaptureService.isRecording.value
                }
            }

            captureMode = if (startedScreenCapture) {
                CaptureMode.MEDIA_PROJECTION_AND_CAMERA
            } else {
                CaptureMode.TIMELINE_AND_CAMERA
            }

            // Start shared monotonic master clock
            sessionStartMonoMs = SystemClock.elapsedRealtime()
            sessionStartWallMs = System.currentTimeMillis()
            timelineEvents.clear()
            logEvent(TimelineEventType.SESSION_START, 0L, captureMode.name)

            val startResult = cameraRecorder.startRecording(
                outputFile = cameraFile,
                onStarted = {
                    // Main playback starts ONLY once camera recording is confirmed running!
                    stage = WatchStage.RECORDING
                    statusMessage = null
                    exoPlayer?.playWhenReady = true
                    exoPlayer?.play()
                },
                onError = { err ->
                    errorMessage = err
                },
            )
            if (startResult.isFailure) {
                if (startedScreenCapture) {
                    ScreenCaptureService.stopAndAwaitOutput(context, 1500L)
                }
                errorMessage = startResult.exceptionOrNull()?.localizedMessage
                    ?: "Không thể bắt đầu quay camera trước."
                stage = WatchStage.CONSENT
            }
        }
    }

    // Screen capture (MediaProjection) consent launcher
    val screenCaptureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            beginRecording(result.resultCode, result.data)
        } else {
            // User declined screen capture -> truthfully switch to timeline sync + front camera mode
            beginRecording(null, null)
        }
    }

    fun requestScreenCaptureOrStart() {
        if (settings.useMediaProjection) {
            val mpm = context.getSystemService(MediaProjectionManager::class.java)
            if (mpm != null) {
                screenCaptureLauncher.launch(mpm.createScreenCaptureIntent())
                return
            }
        }
        beginRecording(null, null)
    }

    // Runtime Camera + Microphone (+ Notification on API 33+) permissions launcher
    val permissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        val camGranted = results[Manifest.permission.CAMERA] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        val micGranted = results[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

        if (camGranted && micGranted) {
            requestScreenCaptureOrStart()
        } else {
            errorMessage = "Cần cấp đầy đủ quyền Camera và Micro để ghi lại biểu cảm và giọng nói của bé."
        }
    }

    fun startPermissionFlow() {
        val required = mutableListOf(
            Manifest.permission.CAMERA,
            Manifest.permission.RECORD_AUDIO,
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            required.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val missing = required.filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) {
            requestScreenCaptureOrStart()
        } else {
            permissionsLauncher.launch(missing.toTypedArray())
        }
    }

    BackHandler {
        when (stage) {
            WatchStage.RECORDING -> finishSessionAndEvaluate("user_back")
            WatchStage.FINALIZING, WatchStage.PREPARING -> Unit
            WatchStage.CONSENT -> onBack()
        }
    }

    val pulseAlpha by rememberInfiniteTransition(label = "recPulse").animateFloat(
        initialValue = 1f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(tween(750), RepeatMode.Reverse),
        label = "pulseAlpha",
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        if (memory == null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("Không tìm thấy video kỷ niệm.", color = Color.White)
                Spacer(modifier = Modifier.height(12.dp))
                Button(onClick = onBack) { Text("Quay lại") }
            }
            return@Box
        }

        // Fullscreen main video surface — NO camera preview window is ever shown here!
        if (exoPlayer != null && (stage == WatchStage.RECORDING || stage == WatchStage.FINALIZING)) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        player = exoPlayer
                        useController = false
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { showControls = !showControls },
            )
        }

        // Transparent, unmistakable recording notice badge at top edge
        if (stage == WatchStage.RECORDING) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color.Black.copy(alpha = 0.65f),
                    border = BorderStroke(1.dp, AlertRed.copy(alpha = 0.7f)),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FiberManualRecord,
                            contentDescription = "Đang ghi hình",
                            tint = AlertRed,
                            modifier = Modifier
                                .size(12.dp)
                                .alpha(pulseAlpha),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (captureMode == CaptureMode.MEDIA_PROJECTION_AND_CAMERA) {
                                "Đang ghi màn hình, camera & micro"
                            } else {
                                "Đang ghi camera trước & micro"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color.Black.copy(alpha = 0.65f),
                ) {
                    Text(
                        text = Formatters.formatDurationMs(elapsedRealMs),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (elapsedRealMs >= settings.minSaveDurationSec * 1000L) {
                            Color(0xFFA7F3B5)
                        } else Color.White,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }

            // Playback controls overlay (auto-toggled on tap)
            AnimatedVisibility(
                visible = showControls,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                            )
                        )
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    val dur = mainDurationMs.coerceAtLeast(1L)
                    Slider(
                        value = (mainPositionMs.toFloat() / dur.toFloat()).coerceIn(0f, 1f),
                        onValueChange = { fraction ->
                            val target = (fraction * dur).toLong()
                            mainPositionMs = target
                        },
                        onValueChangeFinished = {
                            val fromPos = exoPlayer?.currentPosition ?: 0L
                            exoPlayer?.seekTo(mainPositionMs)
                            // Record exact SEEK jump while front camera keeps recording uninterrupted!
                            logEvent(TimelineEventType.SEEK, mainPositionMs, "from:$fromPos")
                        },
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = MaterialTheme.colorScheme.primary,
                            inactiveTrackColor = Color.White.copy(alpha = 0.35f),
                        ),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "${Formatters.formatDurationMs(mainPositionMs)} / ${Formatters.formatDurationMs(mainDurationMs)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.85f),
                        )
                        if (elapsedRealMs < settings.minSaveDurationSec * 1000L) {
                            Text(
                                text = "Tối thiểu ${settings.minSaveDurationSec}s để lưu",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFFFD699),
                            )
                        } else {
                            Text(
                                text = "Đã đạt ngưỡng lưu ✓",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFA7F3B5),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        IconButton(
                            onClick = {
                                val from = exoPlayer?.currentPosition ?: 0L
                                val target = (from - 10_000L).coerceAtLeast(0L)
                                exoPlayer?.seekTo(target)
                                mainPositionMs = target
                                logEvent(TimelineEventType.SEEK, target, "rew10_from:$from")
                            },
                            modifier = Modifier.testTag("watch_rewind_button"),
                        ) {
                            Icon(
                                Icons.Rounded.Replay10,
                                contentDescription = "Tua lùi 10 giây",
                                tint = Color.White,
                                modifier = Modifier.size(30.dp),
                            )
                        }

                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .size(60.dp)
                                .clickable {
                                    exoPlayer?.let { p ->
                                        if (p.isPlaying) {
                                            p.pause()
                                        } else {
                                            if (p.playbackState == Player.STATE_ENDED) {
                                                p.seekTo(0L)
                                                logEvent(TimelineEventType.SEEK, 0L, "replay")
                                            }
                                            p.play()
                                        }
                                    }
                                }
                                .testTag("watch_play_pause_button"),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (isMainPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (isMainPlaying) "Tạm dừng" else "Phát tiếp",
                                    tint = Color.White,
                                    modifier = Modifier.size(34.dp),
                                )
                            }
                        }

                        IconButton(
                            onClick = {
                                val from = exoPlayer?.currentPosition ?: 0L
                                val target = (from + 10_000L).coerceAtMost(mainDurationMs.coerceAtLeast(0L))
                                exoPlayer?.seekTo(target)
                                mainPositionMs = target
                                logEvent(TimelineEventType.SEEK, target, "fwd10_from:$from")
                            },
                            modifier = Modifier.testTag("watch_forward_button"),
                        ) {
                            Icon(
                                Icons.Rounded.Forward10,
                                contentDescription = "Tua nhanh 10 giây",
                                tint = Color.White,
                                modifier = Modifier.size(30.dp),
                            )
                        }

                        Button(
                            onClick = { finishSessionAndEvaluate("user_stop") },
                            colors = ButtonDefaults.buttonColors(containerColor = AlertRed),
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("watch_stop_finish_button"),
                        ) {
                            Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Kết thúc")
                        }
                    }
                }
            }
        }

        // Pre-recording explicit permission & privacy consent screen
        if (stage == WatchStage.CONSENT) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp, vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = onBack, modifier = Modifier.testTag("consent_back_button")) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Quay lại")
                        }
                        Text(
                            text = "Chuẩn bị ghi hình phản ứng",
                            style = MaterialTheme.typography.titleLarge,
                        )
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(84.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Rounded.Videocam,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(40.dp),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))
                    Text(
                        text = "${memory.code} • ${memory.title}",
                        style = MaterialTheme.typography.headlineMedium,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Ứng dụng sẽ phát video toàn màn hình và đồng thời ghi lại biểu cảm hiện tại của bé qua camera trước (không hiển thị khung camera để bé không bị phân tâm).",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )

                    Spacer(modifier = Modifier.height(20.dp))

                    PermissionInfoRow(Icons.Rounded.Videocam, "Camera trước", "Chỉ quay khi bạn bấm bắt đầu bên dưới.")
                    Spacer(modifier = Modifier.height(10.dp))
                    PermissionInfoRow(Icons.Rounded.Mic, "Micro thu tiếng bé", "Thu trực tiếp tiếng cười, lời nói để trộn cùng âm thanh gốc.")
                    Spacer(modifier = Modifier.height(10.dp))
                    PermissionInfoRow(
                        Icons.Rounded.ScreenShare,
                        "Ghi màn hình (tùy chọn)",
                        if (settings.useMediaProjection) {
                            "Giúp ghi đúng 1:1 lúc tạm dừng/tua. Nếu từ chối, ứng dụng vẫn đồng bộ chính xác theo nhật ký thời gian."
                        } else {
                            "Đang dùng chế độ Đồng bộ thời gian thực (bật MediaProjection trong Cài đặt nếu muốn)."
                        },
                    )

                    if (errorMessage != null) {
                        Spacer(modifier = Modifier.height(14.dp))
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = errorMessage ?: "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    Button(
                        onClick = { startPermissionFlow() },
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .testTag("consent_start_recording_button"),
                    ) {
                        Icon(Icons.Rounded.FiberManualRecord, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Cấp quyền & Bắt đầu xem",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = onBack,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                    ) {
                        Text("Quay lại")
                    }
                }
            }
        }

        // Preparing / Finalizing progress overlay
        if (stage == WatchStage.PREPARING || stage == WatchStage.FINALIZING) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.85f)),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = Color.White)
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = statusMessage ?: "Đang xử lý...",
                        color = Color.White,
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 32.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun PermissionInfoRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    description: String,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                modifier = Modifier.size(40.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
