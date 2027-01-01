package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.RecordingSessionEntity
import com.example.data.model.SessionStatus
import com.example.data.storage.LocalStorageManager
import com.example.ui.components.ConfirmDialog
import com.example.ui.components.EmptyMemoriesState
import com.example.ui.components.Formatters
import com.example.ui.theme.ChildATeal
import com.example.ui.theme.ChildBRose
import com.example.ui.theme.SageSuccess
import com.example.ui.theme.SageSuccessContainer
import java.io.File

@Composable
fun MergedVideosScreen(
    childAName: String,
    childBName: String,
    completedSessions: List<RecordingSessionEntity>,
    pendingOrActiveSessions: List<RecordingSessionEntity>,
    storage: LocalStorageManager,
    onOpenMergedPlayer: (RecordingSessionEntity) -> Unit,
    onOpenPreview: (RecordingSessionEntity) -> Unit,
    onRetryMerge: (RecordingSessionEntity) -> Unit,
    onExportToUri: (RecordingSessionEntity, android.net.Uri) -> Unit,
    onDeleteSession: (RecordingSessionEntity) -> Unit,
) {
    val context = LocalContext.current
    var filter by remember { mutableStateOf("ALL") } // ALL, A, B
    var deletingSession by remember { mutableStateOf<RecordingSessionEntity?>(null) }
    var exportingSession by remember { mutableStateOf<RecordingSessionEntity?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("video/mp4"),
        onResult = { uri ->
            val target = exportingSession
            if (uri != null && target != null) {
                onExportToUri(target, uri)
            }
            exportingSession = null
        },
    )

    val filteredCompleted = remember(completedSessions, filter) {
        if (filter == "ALL") completedSessions else completedSessions.filter { it.childId == filter }
    }

    val filteredActive = remember(pendingOrActiveSessions, filter) {
        if (filter == "ALL") pendingOrActiveSessions else pendingOrActiveSessions.filter { it.childId == filter }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Video đã ghép",
                    style = MaterialTheme.typography.headlineLarge,
                )
                Text(
                    text = "Các bản ghi phản ứng được tự động đặt tên A1.mp4, B1.mp4... không bao giờ ghi đè.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = filter == "ALL",
                    onClick = { filter = "ALL" },
                    label = { Text("Tất cả (${completedSessions.size})") },
                    modifier = Modifier.testTag("filter_merged_all"),
                )
                FilterChip(
                    selected = filter == "A",
                    onClick = { filter = "A" },
                    label = { Text(childAName) },
                    modifier = Modifier.testTag("filter_merged_a"),
                )
                FilterChip(
                    selected = filter == "B",
                    onClick = { filter = "B" },
                    label = { Text(childBName) },
                    modifier = Modifier.testTag("filter_merged_b"),
                )
            }
        }

        if (filteredActive.isNotEmpty()) {
            item {
                Text(
                    text = "Đang xử lý & chờ ghép (${filteredActive.size})",
                    style = MaterialTheme.typography.titleMedium,
                )
            }

            items(filteredActive, key = { it.id }) { session ->
                val status = SessionStatus.fromName(session.status)
                val accent = if (session.childId == "B") ChildBRose else ChildATeal
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = when (status) {
                                    SessionStatus.FAILED -> Icons.Rounded.ErrorOutline
                                    SessionStatus.PREVIEW -> Icons.Rounded.Edit
                                    else -> Icons.Rounded.Movie
                                },
                                contentDescription = null,
                                tint = if (status == SessionStatus.FAILED) MaterialTheme.colorScheme.error else accent,
                                modifier = Modifier.size(26.dp),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${session.outputCode}.mp4 • ${session.memoryTitle}",
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${status.labelVi} • ${Formatters.formatDurationMs(session.durationMs)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (status == SessionStatus.MERGING || status == SessionStatus.QUEUED) {
                                Text(
                                    text = "${session.mergeProgress}%",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = SageSuccess,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }

                        if (status == SessionStatus.MERGING || status == SessionStatus.QUEUED) {
                            LinearProgressIndicator(
                                progress = { (session.mergeProgress / 100f).coerceIn(0.05f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(999.dp)),
                                color = SageSuccess,
                            )
                        }

                        if (!session.errorMessage.isNullOrBlank()) {
                            Text(
                                text = session.errorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (status == SessionStatus.PREVIEW || status == SessionStatus.FAILED) {
                                Button(
                                    onClick = { onOpenPreview(session) },
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Text("Xem trước & Sửa")
                                }
                            }
                            if (status == SessionStatus.FAILED) {
                                Button(
                                    onClick = { onRetryMerge(session) },
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Thử lại")
                                }
                            }
                            Spacer(modifier = Modifier.weight(1f))
                            if (status != SessionStatus.MERGING) {
                                IconButton(onClick = { deletingSession = session }) {
                                    Icon(
                                        Icons.Rounded.Delete,
                                        contentDescription = "Xóa bản ghi",
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Thư viện hoàn tất (${filteredCompleted.size})",
                style = MaterialTheme.typography.titleMedium,
            )
        }

        if (filteredCompleted.isEmpty()) {
            item {
                EmptyMemoriesState(
                    title = "Chưa có video ghép hoàn chỉnh",
                    subtitle = "Sau khi bé xem xong một video kỷ niệm từ ngưỡng tối thiểu trở lên, bạn có thể xem trước, chỉnh âm lượng và ghép ngay tại đây.",
                )
            }
        } else {
            items(filteredCompleted, key = { it.id }) { session ->
                val accent = if (session.childId == "B") ChildBRose else ChildATeal
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenMergedPlayer(session) }
                        .testTag("merged_card_${session.outputCode}"),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(accent.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = "Phát video",
                                    tint = accent,
                                    modifier = Modifier.size(30.dp),
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = "${session.outputCode}.mp4",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = accent,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = SageSuccessContainer,
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                        ) {
                                            Icon(
                                                Icons.Rounded.CheckCircle,
                                                contentDescription = null,
                                                tint = SageSuccess,
                                                modifier = Modifier.size(12.dp),
                                            )
                                            Spacer(modifier = Modifier.width(3.dp))
                                            Text(
                                                text = "MP4 hợp lệ",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = SageSuccess,
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = "Từ: ${session.memoryTitle} (${session.memoryCode})",
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${Formatters.formatDurationMs(session.mergedDurationMs)} • " +
                                        "${Formatters.formatBytes(session.mergedSizeBytes)} • " +
                                        Formatters.formatShortDate(session.endedAt),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(
                                onClick = {
                                    val file = session.mergedOutputPath?.let { File(it) }
                                    if (file != null && file.exists()) {
                                        val shareIntent = storage.createShareIntent(file, "${session.outputCode}.mp4")
                                        context.startActivity(
                                            android.content.Intent.createChooser(shareIntent, "Chia sẻ ${session.outputCode}.mp4")
                                        )
                                    }
                                },
                                modifier = Modifier.testTag("share_merged_${session.outputCode}"),
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = "Chia sẻ video")
                            }
                            IconButton(
                                onClick = {
                                    exportingSession = session
                                    exportLauncher.launch("${session.outputCode}.mp4")
                                },
                                modifier = Modifier.testTag("export_merged_${session.outputCode}"),
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = "Xuất ra thư mục máy")
                            }
                            IconButton(
                                onClick = { deletingSession = session },
                                modifier = Modifier.testTag("delete_merged_${session.outputCode}"),
                            ) {
                                Icon(
                                    Icons.Rounded.Delete,
                                    contentDescription = "Xóa video đã ghép",
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    deletingSession?.let { session ->
        ConfirmDialog(
            title = "Xóa video ${session.outputCode}.mp4?",
            message = "Video đã ghép và tệp ghi hình của phiên này sẽ bị xóa khỏi điện thoại. Video kỷ niệm gốc vẫn được giữ nguyên.",
            confirmText = "Xóa",
            isDestructive = true,
            onConfirm = {
                onDeleteSession(session)
                deletingSession = null
            },
            onDismiss = { deletingSession = null },
        )
    }
}
