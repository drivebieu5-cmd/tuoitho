package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.local.MemoryVideoEntity
import com.example.data.local.RecordingSessionEntity
import com.example.ui.components.ActiveMergeBanner
import com.example.ui.components.ChildHeroBanner
import com.example.ui.components.ConfirmDialog
import com.example.ui.components.EmptyMemoriesState
import com.example.ui.components.MemoryVideoCard
import com.example.ui.theme.ChildATeal
import com.example.ui.theme.ChildATealContainer
import com.example.ui.theme.ChildBRose
import com.example.ui.theme.ChildBRoseContainer

@Composable
fun ChildLibraryScreen(
    childId: String,
    childName: String,
    videos: List<MemoryVideoEntity>,
    allSessions: List<RecordingSessionEntity>,
    pendingOrActiveSessions: List<RecordingSessionEntity>,
    isImporting: Boolean,
    onImportVideo: (android.net.Uri) -> Unit,
    onRenameChild: (String) -> Unit,
    onRenameVideo: (MemoryVideoEntity, String, Int) -> Unit,
    onDeleteVideo: (MemoryVideoEntity) -> Unit,
    onOpenMemoryDetail: (MemoryVideoEntity) -> Unit,
    onQuickWatch: (MemoryVideoEntity) -> Unit,
    onOpenMergedTab: () -> Unit,
) {
    val accentColor: Color = if (childId == "A") ChildATeal else ChildBRose
    val containerColor: Color = if (childId == "A") ChildATealContainer else ChildBRoseContainer

    var searchQuery by remember { mutableStateOf("") }
    var editingVideo by remember { mutableStateOf<MemoryVideoEntity?>(null) }
    var deletingVideo by remember { mutableStateOf<MemoryVideoEntity?>(null) }
    var showRenameChildDialog by remember { mutableStateOf(false) }

    // Zero-permission Android Photo Picker (Google Play compliant!)
    val videoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri ->
            if (uri != null) {
                onImportVideo(uri)
            }
        },
    )

    val launchPicker = {
        videoPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
        )
    }

    val watchCountsByMemory = remember(allSessions) {
        allSessions.groupingBy { it.memoryVideoId }.eachCount()
    }

    val filteredVideos = remember(videos, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) videos
        else videos.filter {
            it.title.lowercase().contains(q) || it.code.lowercase().contains(q)
        }
    }

    val totalWatchCount = remember(videos, watchCountsByMemory) {
        videos.sumOf { watchCountsByMemory[it.id] ?: 0 }
    }

    Scaffold(
        containerColor = Color.Transparent,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = launchPicker,
                containerColor = accentColor,
                contentColor = Color.White,
                icon = {
                    if (isImporting) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(20.dp),
                        )
                    } else {
                        Icon(Icons.Rounded.Add, contentDescription = "Thêm video từ điện thoại")
                    }
                },
                text = { Text(if (isImporting) "Đang thêm..." else "Thêm video") },
                modifier = Modifier.testTag("add_video_fab_$childId"),
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 12.dp,
                bottom = 96.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                ChildHeroBanner(
                    childId = childId,
                    childName = childName,
                    videoCount = videos.size,
                    watchCount = totalWatchCount,
                    accentColor = accentColor,
                    containerColor = containerColor,
                    onRenameChild = { showRenameChildDialog = true },
                )
            }

            if (pendingOrActiveSessions.any { it.status == "MERGING" || it.status == "QUEUED" }) {
                item {
                    ActiveMergeBanner(
                        activeSessions = pendingOrActiveSessions,
                        onClick = onOpenMergedTab,
                    )
                }
            }

            if (videos.size >= 3) {
                item {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Tìm theo tên hoặc mã ${childId}1, ${childId}2...") },
                        leadingIcon = {
                            Icon(Icons.Rounded.Search, contentDescription = null)
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("search_videos_input_$childId"),
                    )
                }
            }

            if (isImporting) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = containerColor.copy(alpha = 0.7f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(14.dp),
                        ) {
                            CircularProgressIndicator(
                                color = accentColor,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(22.dp),
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = "Đang sao chép video vào bộ nhớ trong an toàn...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }

            if (filteredVideos.isEmpty()) {
                item {
                    EmptyMemoriesState(
                        title = if (searchQuery.isBlank()) {
                            "Chưa có video kỷ niệm của $childName"
                        } else {
                            "Không tìm thấy video phù hợp"
                        },
                        subtitle = if (searchQuery.isBlank()) {
                            "Nhấn \"Thêm video\" để chọn những thước phim lúc bé còn nhỏ từ điện thoại. Mọi dữ liệu đều lưu riêng tư ngay trên máy."
                        } else {
                            "Thử nhập từ khóa khác hoặc xóa ô tìm kiếm."
                        },
                        actionLabel = if (searchQuery.isBlank()) "Chọn video từ điện thoại" else null,
                        onAction = if (searchQuery.isBlank()) launchPicker else null,
                    )
                }
            } else {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Thư viện video kỷ niệm",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "${filteredVideos.size} mục",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                items(filteredVideos, key = { it.id }) { video ->
                    MemoryVideoCard(
                        video = video,
                        watchCount = watchCountsByMemory[video.id] ?: 0,
                        accentColor = accentColor,
                        accentContainer = containerColor,
                        onOpenDetail = { onOpenMemoryDetail(video) },
                        onQuickWatch = { onQuickWatch(video) },
                        onEdit = { editingVideo = video },
                        onDelete = { deletingVideo = video },
                    )
                }
            }
        }
    }

    if (showRenameChildDialog) {
        var newName by remember(childName) { mutableStateOf(childName) }
        AlertDialog(
            onDismissRequest = { showRenameChildDialog = false },
            title = { Text("Đổi tên $childName", style = MaterialTheme.typography.titleLarge) },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it.take(24) },
                    label = { Text("Tên hiển thị") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(onClick = {
                    if (newName.trim().isNotEmpty()) {
                        onRenameChild(newName.trim())
                    }
                    showRenameChildDialog = false
                }) {
                    Text("Lưu")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameChildDialog = false }) { Text("Hủy") }
            },
        )
    }

    editingVideo?.let { video ->
        var titleText by remember(video.id) { mutableStateOf(video.title) }
        var seqText by remember(video.id) { mutableStateOf(video.sequenceNumber.toString()) }
        AlertDialog(
            onDismissRequest = { editingVideo = null },
            title = { Text("Sửa video ${video.code}", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = titleText,
                        onValueChange = { titleText = it },
                        label = { Text("Tên kỷ niệm") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = seqText,
                        onValueChange = { input -> seqText = input.filter { it.isDigit() }.take(4) },
                        label = { Text("Số thứ tự (mã ${video.childId}${seqText.ifEmpty { "?" }})") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val seq = seqText.toIntOrNull() ?: video.sequenceNumber
                    onRenameVideo(video, titleText, seq)
                    editingVideo = null
                }) { Text("Lưu thay đổi") }
            },
            dismissButton = {
                TextButton(onClick = { editingVideo = null }) { Text("Hủy") }
            },
        )
    }

    deletingVideo?.let { video ->
        ConfirmDialog(
            title = "Xóa video ${video.code}?",
            message = "Video gốc \"${video.title}\" và các lịch sử xem liên quan sẽ bị xóa khỏi ứng dụng. Hành động này không thể hoàn tác.",
            confirmText = "Xóa",
            isDestructive = true,
            onConfirm = {
                onDeleteVideo(video)
                deletingVideo = null
            },
            onDismiss = { deletingVideo = null },
        )
    }
}
