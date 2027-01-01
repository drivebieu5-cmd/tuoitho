package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ScreenShare
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.VideoSettings
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.model.AppSettings
import com.example.data.model.DeviceCapabilities
import com.example.data.model.MergeLayoutMode
import com.example.data.model.PipPosition
import com.example.data.model.StorageStats
import com.example.data.model.VideoQualityPreset
import com.example.ui.components.Formatters
import com.example.ui.components.PinEntryOverlay
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.AmberWarningContainer
import com.example.ui.theme.SageSuccess

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    storageStats: StorageStats,
    deviceCapabilities: DeviceCapabilities?,
    onSetMinDuration: (Int) -> Unit,
    onSetVideoQuality: (VideoQualityPreset) -> Unit,
    onSetMergeLayoutMode: (MergeLayoutMode) -> Unit,
    onSetPipPosition: (PipPosition) -> Unit,
    onSetPipScale: (Int) -> Unit,
    onSetOriginalVolume: (Float) -> Unit,
    onSetMicVolume: (Float) -> Unit,
    onSetKeepOriginals: (Boolean) -> Unit,
    onSetUseMediaProjection: (Boolean) -> Unit,
    onSetCustomFolder: (String?, String) -> Unit,
    onEnablePin: (String) -> Unit,
    onDisablePin: () -> Unit,
    onCleanCache: () -> Unit,
    onRefreshDiagnostics: () -> Unit,
    onOpenCameraTest: () -> Unit,
) {
    var showCustomDurationDialog by remember { mutableStateOf(false) }
    var showSetPinModal by remember { mutableStateOf(false) }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            val label = uri.lastPathSegment?.substringAfterLast(':')?.ifBlank { "Thư mục đã chọn" }
                ?: "Thư mục đã chọn"
            onSetCustomFolder(uri.toString(), label)
        }
    }

    if (showSetPinModal) {
        PinEntryOverlay(
            title = if (settings.pinEnabled) "Đặt mã PIN mới (4 số)" else "Tạo mã PIN bảo vệ (4 số)",
            subtitle = "Mã PIN giúp bảo vệ thư viện video riêng tư của hai bé",
            showCancel = true,
            onCancel = { showSetPinModal = false },
            onPinComplete = { pin ->
                onEnablePin(pin)
                showSetPinModal = false
            },
        )
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Cài đặt", style = MaterialTheme.typography.headlineLarge)
                Text(
                    text = "Tùy chỉnh bố cục ghép, kiểm tra camera, chất lượng video và bảo mật offline.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Quick Camera & Mic pre-recording check shortcut
        item {
            SettingsCard(
                icon = Icons.Rounded.Videocam,
                title = "Kiểm tra nhanh camera & micro",
                subtitle = "Xem thử góc mặt bé, ánh sáng và độ nhạy micro trước khi quay",
            ) {
                Button(
                    onClick = onOpenCameraTest,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("setting_open_camera_test_button"),
                ) {
                    Icon(Icons.Rounded.Videocam, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Mở màn kiểm tra camera & micro", fontWeight = FontWeight.Bold)
                }
            }
        }

        // Low storage warning if needed
        if (storageStats.isLowSpace) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (storageStats.isCriticalSpace) MaterialTheme.colorScheme.errorContainer
                    else AmberWarningContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = if (storageStats.isCriticalSpace) MaterialTheme.colorScheme.error else AmberWarning,
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Bộ nhớ máy sắp đầy (còn ${Formatters.formatBytes(storageStats.internalFreeBytes)}). Hãy dọn bộ nhớ tạm hoặc xuất bớt video đã ghép!",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }

        // 1. Minimum save duration threshold
        item {
            SettingsCard(
                icon = Icons.Rounded.Timer,
                title = "1. Thời gian tối thiểu để lưu",
                subtitle = "Hiện tại: ${settings.minSaveDurationSec} giây (dưới ngưỡng sẽ không lưu)",
            ) {
                val presets = listOf(3, 5, 10, 15, 20, 30, 60)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    presets.forEach { sec ->
                        FilterChip(
                            selected = settings.minSaveDurationSec == sec,
                            onClick = { onSetMinDuration(sec) },
                            label = { Text("${sec}s") },
                            modifier = Modifier.testTag("setting_min_sec_$sec"),
                        )
                    }
                    FilterChip(
                        selected = settings.minSaveDurationSec !in presets,
                        onClick = { showCustomDurationDialog = true },
                        label = {
                            Text(
                                if (settings.minSaveDurationSec !in presets) {
                                    "Tùy chỉnh (${settings.minSaveDurationSec}s)"
                                } else "Tùy chỉnh"
                            )
                        },
                        modifier = Modifier.testTag("setting_min_sec_custom"),
                    )
                }
            }
        }

        // 2. Output Video Quality
        item {
            val supports4k = deviceCapabilities?.supportsH264_4K ?: false
            SettingsCard(
                icon = Icons.Rounded.VideoSettings,
                title = "2. Chất lượng video xuất",
                subtitle = "Mặc định 1080p Full HD (MP4, H.264/AAC)",
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VideoQualityPreset.entries.forEach { preset ->
                        val is4kBlocked = preset == VideoQualityPreset.UHD_4K && !supports4k
                        FilterChip(
                            selected = settings.videoQuality == preset,
                            onClick = {
                                if (!is4kBlocked) onSetVideoQuality(preset)
                            },
                            enabled = !is4kBlocked,
                            label = {
                                Text(
                                    if (is4kBlocked) "${preset.shortLabel} (Ko hỗ trợ)"
                                    else preset.shortLabel
                                )
                            },
                            modifier = Modifier.testTag("setting_quality_${preset.shortLabel}"),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Lưu ý: Nếu video gốc có độ phân giải thấp hơn (ví dụ 720p), nâng lên 1080p không tạo thêm chi tiết thực.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // 3 & 4. Merge Layout Mode (PiP + multiple Split-screen presets!) & Position/Size
        item {
            SettingsCard(
                icon = Icons.Rounded.PictureInPictureAlt,
                title = "3 & 4. Bố cục ghép video",
                subtitle = "${settings.mergeLayoutMode.labelVi} — ${settings.mergeLayoutMode.subtitleVi}",
            ) {
                // Live miniature layout preview reflecting exact selected mode!
                LayoutMiniaturePreview(
                    mode = settings.mergeLayoutMode,
                    pipPosition = settings.pipPosition,
                    pipScalePercent = settings.pipScalePercent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(132.dp),
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Chọn kiểu bố cục ghép (áp dụng mặc định khi xuất video):",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    MergeLayoutMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.mergeLayoutMode == mode,
                            onClick = { onSetMergeLayoutMode(mode) },
                            label = { Text(mode.labelVi) },
                            modifier = Modifier.testTag("setting_layout_${mode.name.lowercase()}"),
                        )
                    }
                }

                if (settings.mergeLayoutMode == MergeLayoutMode.PIP_CORNER) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Vị trí góc camera bé (${settings.pipPosition.labelVi}):",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        PipPosition.entries.forEach { pos ->
                            FilterChip(
                                selected = settings.pipPosition == pos,
                                onClick = { onSetPipPosition(pos) },
                                label = { Text(pos.labelVi) },
                                modifier = Modifier.testTag("setting_pip_${pos.name.lowercase()}"),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Kích thước khung camera (${settings.pipScalePercent}%):",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(15, 20, 25, 30, 35).forEach { pct ->
                            FilterChip(
                                selected = settings.pipScalePercent == pct,
                                onClick = { onSetPipScale(pct) },
                                label = { Text("$pct%") },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("setting_pip_scale_$pct"),
                            )
                        }
                    }
                } else {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Mẹo: Chế độ chia đôi màn hình luôn giữ nguyên tỷ lệ gốc của cả hai video để không làm méo mặt bé.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // 5. Default Audio Mixing Volumes
        item {
            SettingsCard(
                icon = Icons.Rounded.VolumeUp,
                title = "5. Âm lượng trộn mặc định",
                subtitle = "Tự động cân bằng để tiếng bé luôn rõ ràng",
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Âm lượng video gốc", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Text("${(settings.defaultOriginalVolume * 100).toInt()}%", fontWeight = FontWeight.Bold)
                }
                Slider(
                    value = settings.defaultOriginalVolume,
                    onValueChange = onSetOriginalVolume,
                    valueRange = 0f..1.5f,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Mic, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Âm lượng micro (bé)", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Text("${(settings.defaultMicVolume * 100).toInt()}%", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                }
                Slider(
                    value = settings.defaultMicVolume,
                    onValueChange = onSetMicVolume,
                    valueRange = 0f..2.0f,
                )
            }
        }

        // MediaProjection recording toggle
        item {
            SettingsCard(
                icon = Icons.Rounded.ScreenShare,
                title = "Chế độ ghi màn hình (MediaProjection)",
                subtitle = "Ghi lại đúng 1:1 màn hình phát video cùng lúc với camera trước",
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (settings.useMediaProjection) "Bật (Khuyến nghị)" else "Chỉ dùng Đồng bộ thời gian",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = settings.useMediaProjection,
                        onCheckedChange = onSetUseMediaProjection,
                        modifier = Modifier.testTag("setting_mediaprojection_switch"),
                    )
                }
                Text(
                    text = "Âm thanh luôn lấy trực tiếp từ file video gốc + micro (không phụ thuộc ghi âm thanh nội bộ Android).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // 6. Storage Management
        item {
            SettingsCard(
                icon = Icons.Rounded.Storage,
                title = "6. Lưu trữ & dung lượng",
                subtitle = "Còn trống ${Formatters.formatBytes(storageStats.internalFreeBytes)} trên máy",
            ) {
                val usedRatio = if (storageStats.internalTotalBytes > 0L) {
                    (1f - storageStats.internalFreeBytes.toFloat() / storageStats.internalTotalBytes.toFloat()).coerceIn(0f, 1f)
                } else 0f
                LinearProgressIndicator(
                    progress = { usedRatio },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(999.dp)),
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Video gốc: ${Formatters.formatBytes(storageStats.appMemoriesBytes)} • " +
                        "Bản quay thô: ${Formatters.formatBytes(storageStats.appCapturesBytes)} • " +
                        "Đã ghép: ${Formatters.formatBytes(storageStats.appMergedBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Giữ lại file quay gốc sau khi ghép",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = settings.keepOriginalFiles,
                        onCheckedChange = onSetKeepOriginals,
                        modifier = Modifier.testTag("setting_keep_originals_switch"),
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { folderPicker.launch(null) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("setting_pick_folder_button"),
                    ) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Chọn thư mục", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onCleanCache,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("setting_clean_cache_button"),
                    ) {
                        Icon(Icons.Rounded.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Dọn tạm", maxLines = 1)
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Thư mục xuất tùy chọn: ${settings.customSaveFolderLabel}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // 7. Security (PIN Lock)
        item {
            SettingsCard(
                icon = Icons.Rounded.Lock,
                title = "7. Bảo mật (mã PIN)",
                subtitle = if (settings.pinEnabled) "Đang bật khóa PIN bảo vệ thư viện hai bé" else "Chưa đặt mã PIN",
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { showSetPinModal = true },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("setting_enable_pin_button"),
                    ) {
                        Text(if (settings.pinEnabled) "Đổi mã PIN" else "Đặt mã PIN")
                    }
                    if (settings.pinEnabled) {
                        OutlinedButton(
                            onClick = onDisablePin,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("setting_disable_pin_button"),
                        ) {
                            Text("Tắt PIN")
                        }
                    }
                }
            }
        }

        // Xiaomi Mi 8 SE & Hardware Compatibility Diagnostics
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.PhoneAndroid,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Kiểm tra tương thích thiết bị",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = onRefreshDiagnostics) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Kiểm tra lại")
                        }
                    }

                    if (deviceCapabilities != null) {
                        DiagLine("Thiết bị", "${deviceCapabilities.manufacturer} ${deviceCapabilities.model}")
                        DiagLine("Android", "${deviceCapabilities.androidRelease} (API ${deviceCapabilities.sdkInt})")
                        deviceCapabilities.miuiVersion?.let { DiagLine("MIUI", it) }
                        DiagLine("CPU / ABI", deviceCapabilities.supportedAbis.joinToString(", "))
                        DiagLine("Camera trước", if (deviceCapabilities.hasFrontCamera) deviceCapabilities.frontCameraHardwareLevel else "Không tìm thấy")
                        DiagLine("Micro", if (deviceCapabilities.hasMicrophone) "Hỗ trợ" else "Không tìm thấy")
                        DiagLine(
                            "Mã hóa H.264",
                            buildString {
                                if (deviceCapabilities.supportsH264_720p) append("720p ✓ ")
                                if (deviceCapabilities.supportsH264_1080p) append("1080p ✓ ")
                                append(if (deviceCapabilities.supportsH264_4K) "4K ✓" else "4K ✕")
                            },
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Icon(
                                    Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = SageSuccess,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = deviceCapabilities.simultaneousRiskNote,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(24.dp)) }
    }

    if (showCustomDurationDialog) {
        var input by remember { mutableStateOf(settings.minSaveDurationSec.toString()) }
        AlertDialog(
            onDismissRequest = { showCustomDurationDialog = false },
            title = { Text("Thời gian tối thiểu tùy chỉnh") },
            text = {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it.filter { ch -> ch.isDigit() }.take(3) },
                    label = { Text("Số giây (1 – 600)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(onClick = {
                    val value = input.toIntOrNull()?.coerceIn(1, 600) ?: 10
                    onSetMinDuration(value)
                    showCustomDurationDialog = false
                }) { Text("Lưu") }
            },
            dismissButton = {
                TextButton(onClick = { showCustomDurationDialog = false }) { Text("Hủy") }
            },
        )
    }
}

@Composable
private fun SettingsCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    content: @Composable () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun LayoutMiniaturePreview(
    mode: MergeLayoutMode,
    pipPosition: PipPosition,
    pipScalePercent: Int,
    modifier: Modifier = Modifier,
) {
    val mainBg = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f)
    val mainText = MaterialTheme.colorScheme.onSecondaryContainer
    val camBg = MaterialTheme.colorScheme.primary.copy(alpha = 0.88f)

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
            .padding(8.dp),
    ) {
        when (mode) {
            MergeLayoutMode.PIP_CORNER -> {
                val align = when (pipPosition) {
                    PipPosition.TOP_LEFT -> Alignment.TopStart
                    PipPosition.TOP_RIGHT -> Alignment.TopEnd
                    PipPosition.BOTTOM_LEFT -> Alignment.BottomStart
                    PipPosition.BOTTOM_RIGHT -> Alignment.BottomEnd
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(10.dp))
                        .background(mainBg),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Video gốc", style = MaterialTheme.typography.labelMedium, color = mainText, fontWeight = FontWeight.SemiBold)
                }
                val frac = (pipScalePercent / 100f).coerceIn(0.15f, 0.35f)
                Box(
                    modifier = Modifier
                        .align(align)
                        .padding(6.dp)
                        .fillMaxWidth(frac)
                        .fillMaxHeight(frac.coerceAtLeast(0.30f))
                        .clip(RoundedCornerShape(8.dp))
                        .background(camBg)
                        .border(1.5.dp, Color.White, RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Bé", style = MaterialTheme.typography.labelSmall, color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
            MergeLayoutMode.SPLIT_VERTICAL -> {
                Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(
                        modifier = Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(mainBg),
                        contentAlignment = Alignment.Center,
                    ) { Text("Video gốc (50%)", style = MaterialTheme.typography.labelSmall, color = mainText, fontWeight = FontWeight.SemiBold) }
                    Box(
                        modifier = Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(camBg),
                        contentAlignment = Alignment.Center,
                    ) { Text("Camera bé (50%)", style = MaterialTheme.typography.labelSmall, color = Color.White, fontWeight = FontWeight.Bold) }
                }
            }
            MergeLayoutMode.SPLIT_VERTICAL_70_30 -> {
                Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(
                        modifier = Modifier.weight(0.7f).fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(mainBg),
                        contentAlignment = Alignment.Center,
                    ) { Text("Video gốc (70%)", style = MaterialTheme.typography.labelSmall, color = mainText, fontWeight = FontWeight.SemiBold) }
                    Box(
                        modifier = Modifier.weight(0.3f).fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(camBg),
                        contentAlignment = Alignment.Center,
                    ) { Text("Camera bé (30%)", style = MaterialTheme.typography.labelSmall, color = Color.White, fontWeight = FontWeight.Bold) }
                }
            }
            MergeLayoutMode.SPLIT_HORIZONTAL -> {
                Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(
                        modifier = Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(8.dp)).background(mainBg),
                        contentAlignment = Alignment.Center,
                    ) { Text("Video gốc\n(50%)", style = MaterialTheme.typography.labelSmall, color = mainText, fontWeight = FontWeight.SemiBold) }
                    Box(
                        modifier = Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(8.dp)).background(camBg),
                        contentAlignment = Alignment.Center,
                    ) { Text("Camera bé\n(50%)", style = MaterialTheme.typography.labelSmall, color = Color.White, fontWeight = FontWeight.Bold) }
                }
            }
            MergeLayoutMode.SPLIT_HORIZONTAL_REVERSED -> {
                Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(
                        modifier = Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(8.dp)).background(camBg),
                        contentAlignment = Alignment.Center,
                    ) { Text("Camera bé\n(50%)", style = MaterialTheme.typography.labelSmall, color = Color.White, fontWeight = FontWeight.Bold) }
                    Box(
                        modifier = Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(8.dp)).background(mainBg),
                        contentAlignment = Alignment.Center,
                    ) { Text("Video gốc\n(50%)", style = MaterialTheme.typography.labelSmall, color = mainText, fontWeight = FontWeight.SemiBold) }
                }
            }
        }
    }
}

@Composable
private fun DiagLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
    }
}
