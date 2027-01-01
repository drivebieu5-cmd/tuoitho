package com.example.data.model

enum class PipPosition(val labelVi: String) {
    TOP_LEFT("Trên trái"),
    TOP_RIGHT("Trên phải"),
    BOTTOM_LEFT("Dưới trái"),
    BOTTOM_RIGHT("Dưới phải");

    companion object {
        fun fromName(name: String?): PipPosition = BOTTOM_RIGHT
    }
}

enum class PipAspectRatio(val labelVi: String, val widthOverHeight: Float) {
    LANDSCAPE_16_9("16:9 ngang", 16f / 9f),
    PORTRAIT_9_16("9:16 dọc", 9f / 16f);

    companion object {
        fun fromName(name: String?): PipAspectRatio =
            entries.firstOrNull { it.name == name } ?: PORTRAIT_9_16
    }
}

enum class MergeLayoutMode(val labelVi: String, val subtitleVi: String) {
    PIP_CORNER("Khung nhỏ góc (PiP)", "Video gốc toàn màn, camera bé ở góc"),
    SPLIT_VERTICAL("Trên – Dưới (50/50)", "Video gốc ở trên, camera bé ở dưới"),
    SPLIT_VERTICAL_70_30("Trên 70% – Dưới 30%", "Video gốc lớn ở trên, camera bé ngang bên dưới"),
    SPLIT_HORIZONTAL("Trái – Phải (50/50)", "Video gốc bên trái, camera bé bên phải"),
    SPLIT_HORIZONTAL_REVERSED("Bé trái – Gốc phải", "Camera bé bên trái, video gốc bên phải");

    val isSplitScreen: Boolean get() = this != PIP_CORNER

    companion object {
        fun fromName(name: String?): MergeLayoutMode = PIP_CORNER
    }
}

enum class VideoQualityPreset(
    val labelVi: String,
    val shortLabel: String,
    val maxWidth: Int,
    val maxHeight: Int,
    val videoBitrateBps: Int,
) {
    HD_720P("720p HD", "720p", 1280, 720, 4_500_000),
    FHD_1080P("1080p Full HD", "1080p", 1920, 1080, 8_000_000),
    UHD_4K("4K Ultra HD", "4K", 3840, 2160, 18_000_000);

    companion object {
        fun fromName(name: String?): VideoQualityPreset =
            entries.firstOrNull { it.name == name } ?: FHD_1080P
    }
}

enum class CaptureMode(val labelVi: String) {
    MEDIA_PROJECTION_AND_CAMERA("Ghi màn hình + Camera trước"),
    TIMELINE_AND_CAMERA("Đồng bộ thời gian + Camera trước");

    companion object {
        fun fromName(name: String?): CaptureMode =
            entries.firstOrNull { it.name == name } ?: TIMELINE_AND_CAMERA
    }
}

enum class SessionStatus(val labelVi: String) {
    PREVIEW("Chờ xem trước & ghép"),
    QUEUED("Đang chờ ghép"),
    MERGING("Đang ghép nền"),
    COMPLETED("Hoàn tất"),
    FAILED("Ghép thất bại"),
    DISCARDED("Đã bỏ qua (< ngưỡng)");

    companion object {
        fun fromName(name: String?): SessionStatus =
            entries.firstOrNull { it.name == name } ?: PREVIEW
    }
}

enum class TimelineEventType {
    SESSION_START,
    PLAY,
    PAUSE,
    SEEK,
    STOP,
    END,
    ERROR,
}

/**
 * A deterministic playback interval derived from real-time monotonic clock events.
 * Camera always runs continuously over [realStartMs, realEndMs].
 */
data class TimelineSegment(
    val realStartMs: Long,
    val realEndMs: Long,
    val mainVideoStartMs: Long,
    val isPlaying: Boolean,
) {
    val realDurationMs: Long get() = (realEndMs - realStartMs).coerceAtLeast(0L)
}

data class AppSettings(
    val minSaveDurationSec: Int = 10,
    val videoQuality: VideoQualityPreset = VideoQualityPreset.FHD_1080P,
    val mergeLayoutMode: MergeLayoutMode = MergeLayoutMode.PIP_CORNER,
    val pipPosition: PipPosition = PipPosition.BOTTOM_RIGHT,
    val pipScalePercent: Int = 25,
    val defaultOriginalVolume: Float = 0.7f,
    val defaultMicVolume: Float = 1.25f,
    val keepOriginalFiles: Boolean = true,
    val customSaveTreeUri: String? = null,
    val customSaveFolderLabel: String = "Bộ nhớ trong ứng dụng (MP4)",
    val pinEnabled: Boolean = false,
    val useMediaProjection: Boolean = true,
)

data class StorageStats(
    val internalFreeBytes: Long = 0L,
    val internalTotalBytes: Long = 0L,
    val appMemoriesBytes: Long = 0L,
    val appCapturesBytes: Long = 0L,
    val appMergedBytes: Long = 0L,
) {
    val appTotalBytes: Long get() = appMemoriesBytes + appCapturesBytes + appMergedBytes
    val isLowSpace: Boolean get() = internalFreeBytes in 1L..500_000_000L
    val isCriticalSpace: Boolean get() = internalFreeBytes in 1L..150_000_000L
}

data class DeviceCapabilities(
    val manufacturer: String,
    val model: String,
    val androidRelease: String,
    val sdkInt: Int,
    val miuiVersion: String?,
    val supportedAbis: List<String>,
    val isArm64: Boolean,
    val hasFrontCamera: Boolean,
    val frontCameraHardwareLevel: String,
    val hasMicrophone: Boolean,
    val supportsH264_720p: Boolean,
    val supportsH264_1080p: Boolean,
    val supportsH264_4K: Boolean,
    val supportsMediaProjection: Boolean,
    val simultaneousRiskNote: String,
)
