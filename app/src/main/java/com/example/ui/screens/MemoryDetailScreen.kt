package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.local.MemoryVideoEntity
import com.example.data.local.RecordingSessionEntity
import com.example.data.model.CaptureMode
import com.example.data.model.SessionStatus
import com.example.ui.components.Formatters
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.AmberWarningContainer
import com.example.ui.theme.ChildATeal
import com.example.ui.theme.ChildBRose
import com.example.ui.theme.SageSuccess
import com.example.ui.theme.SageSuccessContainer
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemoryDetailScreen(
    video: MemoryVideoEntity?,
    sessions: List<RecordingSessionEntity>,
    minSaveDurationSec: Int,
    onBack: () -> Unit,
    onWatchAndRecord: (MemoryVideoEntity) -> Unit,
    onOpenPreview: (RecordingSessionEntity) -> Unit,
    onOpenMergedPlayer: (RecordingSessionEntity) -> Unit,
) {
    BackHandler(onBack = onBack)

    val accent = if (video?.childId == "B") ChildBRose else ChildATeal

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(video?.code ?: "Chi tiết video") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("detail_back_button")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Quay lại")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        if (video == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                Text("Không tìm thấy video kỷ niệm.")
            }
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(22.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    val thumb = video.thumbnailPath?.let { File(it) }?.takeIf { it.exists() }
                    if (thumb != null) {
                        AsyncImage(
                            model = thumb,
                            contentDescription = video.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Videocam,
                            contentDescription = null,
                            tint = accent.copy(alpha = 0.5f),
                            modifier = Modifier.size(56.dp),
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = accent,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(12.dp),
                    ) {
                        Text(
                            text = video.code,
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(text = video.title, style = MaterialTheme.typography.headlineMedium)
                    Text(
                        text = "Thời lượng ${Formatters.formatDurationMs(video.durationMs)} • " +
                            "${video.width}×${video.height} • ${Formatters.formatBytes(video.fileSizeBytes)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "Thêm lúc: ${Formatters.formatDateTime(video.createdAt)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = AmberWarningContainer.copy(alpha = 0.7f),
                    border = BorderStroke(1.dp, AmberWarning.copy(alpha = 0.25f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Khi nhấn \"Xem & Ghi hình\", ứng dụng sẽ xin quyền camera, micro và ghi màn hình (nếu bật). " +
                            "Camera trước ghi liên tục ngay cả khi tạm dừng hoặc tua. " +
                            "Lượt xem từ ${minSaveDurationSec} giây trở lên sẽ tự động được giữ lại để ghép.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }

            item {
                Button(
                    onClick = { onWatchAndRecord(video) },
                    colors = ButtonDefaults.buttonColors(containerColor = accent),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(58.dp)
                        .testTag("start_watch_record_button"),
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(26.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Xem & Ghi hình biểu cảm",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            item {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = "Lịch sử những lần đã xem (${sessions.size})",
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }

            if (sessions.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "Bé chưa xem lại video này lần nào. Hãy cho bé xem để lưu giữ biểu cảm đầu tiên!",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(18.dp),
                        )
                    }
                }
            } else {
                items(sessions, key = { it.id }) { session ->
                    val status = SessionStatus.fromName(session.status)
                    val mode = CaptureMode.fromName(session.captureMode)
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (status == SessionStatus.COMPLETED) onOpenMergedPlayer(session)
                                else onOpenPreview(session)
                            },
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = when (status) {
                                    SessionStatus.COMPLETED -> Icons.Rounded.CheckCircle
                                    SessionStatus.FAILED -> Icons.Rounded.ErrorOutline
                                    else -> Icons.Rounded.Videocam
                                },
                                contentDescription = null,
                                tint = when (status) {
                                    SessionStatus.COMPLETED -> SageSuccess
                                    SessionStatus.FAILED -> MaterialTheme.colorScheme.error
                                    else -> accent
                                },
                                modifier = Modifier.size(28.dp),
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Bản ghi ${session.outputCode}.mp4",
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                Text(
                                    text = "${Formatters.formatDateTime(session.startedAt)} • ${Formatters.formatDurationMs(session.durationMs)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = mode.labelVi,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (status == SessionStatus.COMPLETED) SageSuccessContainer
                                else MaterialTheme.colorScheme.surfaceVariant,
                            ) {
                                Text(
                                    text = status.labelVi,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (status == SessionStatus.COMPLETED) SageSuccess
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
