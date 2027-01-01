package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.data.local.RecordingSessionEntity
import com.example.data.local.TimelineEventEntity
import com.example.data.model.MergeLayoutMode
import com.example.data.model.PipPosition
import com.example.data.model.VideoQualityPreset
import com.example.recording.SyncTimelineBuilder
import com.example.ui.components.Formatters
import kotlinx.coroutines.delay
import java.io.File
import kotlin.math.abs

private enum class PreviewTab(val label: String) {
    COMBINED("Ghép thử"),
    MAIN("Video chính"),
    CAMERA("Camera bé"),
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PreviewEditScreen(
    session: RecordingSessionEntity?,
    events: List<TimelineEventEntity>,
    onStartMerge: (
        sessionId: String,
        trimStartMs: Long,
        trimEndMs: Long,
        originalVolume: Float,
        micVolume: Float,
        pipPosition: PipPosition,
        pipScalePercent: Int,
        videoQuality: VideoQualityPreset,
        mergeLayoutMode: MergeLayoutMode,
        cameraCropZoom: Float,
    ) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current

    var previewTab by remember { mutableStateOf(PreviewTab.COMBINED) }
    var isPlaying by remember { mutableStateOf(false) }

    val totalDurMs = (session?.durationMs ?: 1000L).coerceAtLeast(1000L)
    var trimStartMs by remember(session?.id) { mutableLongStateOf(session?.trimStartMs ?: 0L) }
    var trimEndMs by remember(session?.id) {
        mutableLongStateOf((session?.trimEndMs ?: totalDurMs).coerceIn(500L, totalDurMs))
    }
    var originalVolume by remember(session?.id) { mutableFloatStateOf(session?.originalVolume ?: 0.7f) }
    var micVolume by remember(session?.id) { mutableFloatStateOf(session?.micVolume ?: 1.25f) }
    var layoutMode by remember(session?.id) { mutableStateOf(MergeLayoutMode.fromName(session?.mergeLayoutMode)) }
    var pipPosition by remember(session?.id) { mutableStateOf(PipPosition.fromName(session?.pipPosition)) }
    var pipScalePercent by remember(session?.id) { mutableIntStateOf(session?.pipScalePercent ?: 25) }
    var cameraCropZoom by remember(session?.id) { mutableFloatStateOf(session?.cameraCropZoom ?: 1f) }
    val videoQuality = remember(session?.id) { VideoQualityPreset.fromName(session?.videoQuality) }

    var currentRealPosMs by remember { mutableLongStateOf(trimStartMs) }

    val segments = remember(events, totalDurMs) {
        SyncTimelineBuilder.buildSegments(events, totalDurMs)
    }

    // Preview the same original memory video that the merge engine exports.
    val mainFile = remember(session?.id, session?.mainSourcePath) {
        session?.mainSourcePath?.let { File(it) }?.takeIf { it.exists() && it.length() > 10_240L }
    }
    val camFile = remember(session?.id, session?.cameraVideoPath) {
        session?.cameraVideoPath?.let { File(it) }?.takeIf { it.exists() && it.length() > 10_240L }
    }
    val canMerge = mainFile != null && camFile != null

    val mainPlayer = remember(mainFile?.absolutePath) {
        if (mainFile == null) null
        else ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.fromFile(mainFile)))
            prepare()
            volume = originalVolume.coerceIn(0f, 1f)
            playWhenReady = false
        }
    }

    val camPlayer = remember(camFile?.absolutePath) {
        if (camFile == null) null
        else ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.fromFile(camFile)))
            prepare()
            volume = micVolume.coerceIn(0f, 1f)
            playWhenReady = false
        }
    }

    // Apply live volume preview immediately
    LaunchedEffect(originalVolume, previewTab) {
        mainPlayer?.volume = if (previewTab == PreviewTab.CAMERA) 0f else originalVolume.coerceIn(0f, 1f)
    }
    LaunchedEffect(micVolume, previewTab) {
        camPlayer?.volume = if (previewTab == PreviewTab.MAIN) 0f else micVolume.coerceIn(0f, 1f)
    }

    DisposableEffect(mainPlayer, camPlayer) {
        onDispose {
            mainPlayer?.release()
            camPlayer?.release()
        }
    }

    // Synchronize dual players continuously using SyncTimelineBuilder rules!
    LaunchedEffect(isPlaying, trimStartMs, trimEndMs, segments) {
        if (!isPlaying) {
            camPlayer?.pause()
            mainPlayer?.pause()
            return@LaunchedEffect
        }
        camPlayer?.seekTo(currentRealPosMs.coerceIn(trimStartMs, trimEndMs))
        camPlayer?.play()

        while (isPlaying) {
            val realPos = camPlayer?.currentPosition ?: currentRealPosMs
            currentRealPosMs = realPos

            if (realPos >= trimEndMs) {
                isPlaying = false
                camPlayer?.pause()
                mainPlayer?.pause()
                currentRealPosMs = trimStartMs
                camPlayer?.seekTo(trimStartMs)
                break
            }

            // The exported visual source is always the original memory video.
            // Rebuild its playback position from the recorded timeline events.
            val (expectedMainPos, shouldPlayMain) = SyncTimelineBuilder.resolveMainStateAt(segments, realPos)
            mainPlayer?.let { mp ->
                if (abs(mp.currentPosition - expectedMainPos) > 450L) {
                    mp.seekTo(expectedMainPos)
                }
                if (shouldPlayMain && !mp.isPlaying) {
                    mp.play()
                } else if (!shouldPlayMain && mp.isPlaying) {
                    mp.pause()
                }
            }
            delay(150L)
        }
    }

    val pipAlignment = when (pipPosition) {
        PipPosition.TOP_LEFT -> Alignment.TopStart
        PipPosition.TOP_RIGHT -> Alignment.TopEnd
        PipPosition.BOTTOM_LEFT -> Alignment.BottomStart
        PipPosition.BOTTOM_RIGHT -> Alignment.BottomEnd
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Xem trước & Chỉnh sửa",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        if (session != null) {
                            Text(
                                text = "Sẽ xuất thành ${session.outputCode}.mp4 • ${videoQuality.shortLabel}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("preview_back_button")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Quay lại")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        if (session == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                Text("Không tìm thấy dữ liệu bản ghi.")
            }
            return@Scaffold
        }

        BoxWithConstraints(
            modifier = Modifier.fillMaxSize().padding(innerPadding)
        ) {
            val isLandscape = maxWidth > maxHeight
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = if (isLandscape) 12.dp else 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(if (isLandscape) 8.dp else 14.dp),
            ) {
            // View mode switch tabs
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PreviewTab.entries.forEach { tab ->
                    FilterChip(
                        selected = previewTab == tab,
                        onClick = { previewTab = tab },
                        label = { Text(tab.label) },
                        modifier = Modifier.testTag("preview_tab_${tab.name.lowercase()}"),
                    )
                }
            }

            // Combined (PiP or Split-screen!) / Main / Camera live preview stage
            val stageAspect = when {
                previewTab == PreviewTab.COMBINED &&
                    (layoutMode == MergeLayoutMode.SPLIT_VERTICAL || layoutMode == MergeLayoutMode.SPLIT_VERTICAL_70_30) -> 3f / 4f
                isLandscape -> 16f / 9f
                else -> 16f / 10f
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .aspectRatio(stageAspect)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.Black),
            ) {
                when {
                    previewTab == PreviewTab.MAIN && mainPlayer != null -> {
                        AndroidView(
                            factory = { ctx -> PlayerView(ctx).apply { player = mainPlayer; useController = false } },
                            update = { it.player = mainPlayer },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    previewTab == PreviewTab.CAMERA && camPlayer != null -> {
                        AndroidView(
                            factory = { ctx -> PlayerView(ctx).apply {
                                player = camPlayer
                                useController = false
                                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                            } },
                            update = {
                                it.player = camPlayer
                                it.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                            },
                            modifier = Modifier.fillMaxSize().graphicsLayer(scaleX = cameraCropZoom, scaleY = cameraCropZoom),
                        )
                    }
                    previewTab == PreviewTab.COMBINED && layoutMode == MergeLayoutMode.SPLIT_VERTICAL -> {
                        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                mainPlayer?.let { mp ->
                                    AndroidView(
                                        factory = { ctx -> PlayerView(ctx).apply { player = mp; useController = false } },
                                        update = { it.player = mp },
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                camPlayer?.let { cp ->
                                    AndroidView(
                                        factory = { ctx -> PlayerView(ctx).apply {
                                            player = cp
                                            useController = false
                                            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                        } },
                                        update = {
                                            it.player = cp
                                            it.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                        },
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                        }
                    }
                    previewTab == PreviewTab.COMBINED && layoutMode == MergeLayoutMode.SPLIT_VERTICAL_70_30 -> {
                        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Box(modifier = Modifier.weight(0.7f).fillMaxWidth()) {
                                mainPlayer?.let { mp ->
                                    AndroidView(
                                        factory = { ctx -> PlayerView(ctx).apply { player = mp; useController = false } },
                                        update = { it.player = mp },
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                            Box(modifier = Modifier.weight(0.3f).fillMaxWidth()) {
                                camPlayer?.let { cp ->
                                    AndroidView(
                                        factory = { ctx -> PlayerView(ctx).apply { player = cp; useController = false } },
                                        update = { it.player = cp },
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                        }
                    }
                    previewTab == PreviewTab.COMBINED && layoutMode == MergeLayoutMode.SPLIT_HORIZONTAL -> {
                        Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                mainPlayer?.let { mp ->
                                    AndroidView(
                                        factory = { ctx -> PlayerView(ctx).apply { player = mp; useController = false } },
                                        update = { it.player = mp },
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                camPlayer?.let { cp ->
                                    AndroidView(
                                        factory = { ctx -> PlayerView(ctx).apply { player = cp; useController = false } },
                                        update = { it.player = cp },
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                        }
                    }
                    previewTab == PreviewTab.COMBINED && layoutMode == MergeLayoutMode.SPLIT_HORIZONTAL_REVERSED -> {
                        Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                camPlayer?.let { cp ->
                                    AndroidView(
                                        factory = { ctx -> PlayerView(ctx).apply { player = cp; useController = false } },
                                        update = { it.player = cp },
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                mainPlayer?.let { mp ->
                                    AndroidView(
                                        factory = { ctx -> PlayerView(ctx).apply { player = mp; useController = false } },
                                        update = { it.player = mp },
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                        }
                    }
                    else -> {
                        mainPlayer?.let { mp ->
                            AndroidView(
                                factory = { ctx -> PlayerView(ctx).apply { player = mp; useController = false } },
                                update = { it.player = mp },
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        camPlayer?.let { cp ->
                            val fraction = (pipScalePercent.coerceIn(15, 35) / 100f)
                            Box(
                                modifier = Modifier
                                    .align(pipAlignment)
                                    .padding(10.dp)
                                    .fillMaxWidth(fraction)
                                    .aspectRatio(9f / 16f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .border(2.dp, Color.White.copy(alpha = 0.85f), RoundedCornerShape(10.dp))
                                    .background(Color.Black),
                            ) {
                                AndroidView(
                                    factory = { ctx -> PlayerView(ctx).apply {
                                        player = cp
                                        useController = false
                                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                    } },
                                    update = {
                                        it.player = cp
                                        it.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                    },
                                    modifier = Modifier.fillMaxSize().graphicsLayer(scaleX = cameraCropZoom, scaleY = cameraCropZoom),
                                )
                            }
                        }
                    }
                }
            }

            // Crop/zoom controls are placed BESIDE the preview, never underneath it.
            if (layoutMode == MergeLayoutMode.PIP_CORNER) {
                Surface(
                    modifier = Modifier.width(76.dp).height(190.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("CROP", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall)
                        Text("${"%.1f".format(cameraCropZoom)}x", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        Box(modifier = Modifier.width(64.dp).height(112.dp), contentAlignment = Alignment.Center) {
                            Slider(
                                value = cameraCropZoom,
                                onValueChange = { cameraCropZoom = it },
                                valueRange = 1f..3f,
                                modifier = Modifier.width(112.dp).height(44.dp)
                                    .graphicsLayer(rotationZ = 270f)
                                    .testTag("preview_camera_crop_zoom"),
                            )
                        }
                        Text("ZOOM", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            }

            if (!canMerge) {
                Text(
                    "Không thể ghép: thiếu video gốc hoặc video camera trước. Hãy quay lại và ghi lại phiên.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            // Play / Pause + realtime preview scrubber
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = { isPlaying = !isPlaying },
                        modifier = Modifier.testTag("preview_play_pause_button"),
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = "Xem trước",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                    Slider(
                        value = (currentRealPosMs.toFloat() / totalDurMs.toFloat()).coerceIn(0f, 1f),
                        onValueChange = { f ->
                            val pos = (f * totalDurMs).toLong().coerceIn(trimStartMs, trimEndMs)
                            currentRealPosMs = pos
                            camPlayer?.seekTo(pos)
                            val (expectedMain, _) = SyncTimelineBuilder.resolveMainStateAt(segments, pos)
                            mainPlayer?.seekTo(expectedMain)
                        },
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = Formatters.formatDurationMs(currentRealPosMs),
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(end = 6.dp),
                    )
                }
            }

            // Trim section (keeps full image + audio sync!)
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.ContentCut, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Cắt đoạn đầu / đoạn cuối", style = MaterialTheme.typography.titleSmall)
                        Spacer(modifier = Modifier.weight(1f))
                        Text(
                            text = "${Formatters.formatDurationMs(trimStartMs)} – ${Formatters.formatDurationMs(trimEndMs)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    RangeSlider(
                        value = (trimStartMs.toFloat() / totalDurMs.toFloat()).coerceIn(0f, 0.95f)..
                            (trimEndMs.toFloat() / totalDurMs.toFloat()).coerceIn(0.05f, 1f),
                        onValueChange = { range ->
                            val s = (range.start * totalDurMs).toLong()
                            val e = (range.endInclusive * totalDurMs).toLong()
                            if (e - s >= 1000L) {
                                trimStartMs = s
                                trimEndMs = e
                                if (currentRealPosMs < s) currentRealPosMs = s
                                if (currentRealPosMs > e) currentRealPosMs = e
                            }
                        },
                        modifier = Modifier.testTag("preview_trim_slider"),
                    )
                    Text(
                        text = "Thời lượng sau khi cắt: ${Formatters.formatDurationMs(trimEndMs - trimStartMs)} (hình & tiếng giữ nguyên đồng bộ)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Independent Dual Audio Mixing Sliders
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Trộn âm thanh độc lập", style = MaterialTheme.typography.titleSmall)

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.VolumeUp, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Âm lượng video gốc", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Text("${(originalVolume * 100).toInt()}%", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    }
                    Slider(
                        value = originalVolume,
                        onValueChange = { originalVolume = it },
                        valueRange = 0f..1.5f,
                        modifier = Modifier.testTag("preview_orig_vol_slider"),
                    )

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Mic, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Âm lượng micro (tiếng bé)", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Text("${(micVolume * 100).toInt()}%", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                    }
                    Slider(
                        value = micVolume,
                        onValueChange = { micVolume = it },
                        valueRange = 0f..2.0f,
                        modifier = Modifier.testTag("preview_mic_vol_slider"),
                    )
                }
            }

            // Quick Layout & PiP Adjustment
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Bố cục ghép: ${layoutMode.labelVi}", style = MaterialTheme.typography.titleSmall)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        MergeLayoutMode.entries.forEach { mode ->
                            FilterChip(
                                selected = layoutMode == mode,
                                onClick = { layoutMode = mode },
                                label = { Text(mode.labelVi, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag("preview_layout_${mode.name.lowercase()}"),
                            )
                        }
                    }

                    if (layoutMode == MergeLayoutMode.PIP_CORNER) {
                        Text("Khung camera: $pipScalePercent% • Crop/Zoom: ${"%.1f".format(cameraCropZoom)}x", style = MaterialTheme.typography.labelMedium)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            PipPosition.entries.forEach { pos ->
                                FilterChip(
                                    selected = pipPosition == pos,
                                    onClick = { pipPosition = pos },
                                    label = { Text(pos.labelVi, style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            listOf(15, 20, 25, 30, 35).forEach { pct ->
                                FilterChip(
                                    selected = pipScalePercent == pct,
                                    onClick = { pipScalePercent = pct },
                                    label = { Text("$pct%") },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }

            // Primary action buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onBack,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(0.4f)
                        .height(54.dp),
                ) {
                    Text("Quay lại")
                }
                Button(
                    onClick = {
                        if (!canMerge) return@Button
                        isPlaying = false
                        onStartMerge(
                            session.id,
                            trimStartMs,
                            trimEndMs,
                            originalVolume,
                            micVolume,
                            pipPosition,
                            pipScalePercent,
                            videoQuality,
                            layoutMode,
                            cameraCropZoom,
                        )
                    },
                    enabled = canMerge,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(0.6f)
                        .height(54.dp)
                        .testTag("preview_start_merge_button"),
                ) {
                    Icon(Icons.Rounded.MovieCreation, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Ghép video", fontWeight = FontWeight.Bold)
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            }
    }
}
}
