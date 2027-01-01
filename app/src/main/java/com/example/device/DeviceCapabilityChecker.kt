package com.example.device

import android.content.Context
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import com.example.data.model.DeviceCapabilities

class DeviceCapabilityChecker(private val context: Context) {

    fun inspect(): DeviceCapabilities {
        val pm = context.packageManager
        val hasFrontCamera = pm.hasSystemFeature(PackageManager.FEATURE_CAMERA_FRONT)
        val hasMic = pm.hasSystemFeature(PackageManager.FEATURE_MICROPHONE)
        val cameraLevel = detectFrontCameraHardwareLevel()
        val miui = readSystemProperty("ro.miui.ui.version.name")
        val abis = Build.SUPPORTED_ABIS.toList()
        val isArm64 = abis.any { it.contains("arm64", ignoreCase = true) }

        val supports720 = supportsAvcEncoder(1280, 720)
        val supports1080 = supportsAvcEncoder(1920, 1080)
        val supports4k = supportsAvcEncoder(3840, 2160)
        val supportsMediaProj = Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP

        val isXiaomiMi8Se = Build.MODEL.contains("MI 8 SE", ignoreCase = true) ||
            Build.DEVICE.equals("sirius", ignoreCase = true)

        val riskNote = when {
            isXiaomiMi8Se && miui != null ->
                "Phát hiện Xiaomi Mi 8 SE ($miui). MIUI có thể giới hạn dịch vụ chạy nền — hãy bật Tự khởi chạy và chọn Không hạn chế pin. Ứng dụng hỗ trợ cả Ghi màn hình (MediaProjection) lẫn dự phòng Đồng bộ thời gian thực."
            miui != null ->
                "Phát hiện thiết bị Xiaomi ($miui). Nếu MediaProjection bị hệ thống dừng, ứng dụng sẽ tự động giữ video camera trước + nhật ký đồng bộ để ghép chính xác."
            Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1 ->
                "Phiên bản Android thấp hơn 8.1 (${Build.VERSION.RELEASE}). Khuyến nghị nâng cấp lên Android 8.1 trở lên để ổn định nhất khi chạy CameraX + MediaProjection."
            else ->
                "Thiết bị đủ điều kiện chạy CameraX + ExoPlayer + Media3 Transformer. Luôn cấp quyền ghi màn hình khi bắt đầu nếu muốn dùng chế độ MediaProjection."
        }

        return DeviceCapabilities(
            manufacturer = Build.MANUFACTURER.ifBlank { "Không rõ" },
            model = Build.MODEL.ifBlank { "Không rõ" },
            androidRelease = Build.VERSION.RELEASE.ifBlank { "?" },
            sdkInt = Build.VERSION.SDK_INT,
            miuiVersion = miui?.takeIf { it.isNotBlank() },
            supportedAbis = abis,
            isArm64 = isArm64,
            hasFrontCamera = hasFrontCamera,
            frontCameraHardwareLevel = cameraLevel,
            hasMicrophone = hasMic,
            supportsH264_720p = supports720,
            supportsH264_1080p = supports1080,
            supportsH264_4K = supports4k,
            supportsMediaProjection = supportsMediaProj,
            simultaneousRiskNote = riskNote,
        )
    }

    private fun detectFrontCameraHardwareLevel(): String {
        return try {
            val cm = context.getSystemService(CameraManager::class.java) ?: return "Không rõ"
            val frontId = cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_FRONT
            } ?: return "Không có camera trước"

            val level = cm.getCameraCharacteristics(frontId)
                .get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)
            when (level) {
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "LEVEL_3 (Tối ưu nhất)"
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "FULL (Hỗ trợ đầy đủ)"
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "LIMITED (Hỗ trợ cơ bản)"
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY -> "LEGACY (Cần dự phòng)"
                else -> "Không xác định"
            }
        } catch (_: Throwable) {
            "Chưa kiểm tra được"
        }
    }

    private fun supportsAvcEncoder(width: Int, height: Int): Boolean {
        return try {
            val codecList = MediaCodecList(MediaCodecList.REGULAR_CODECS)
            codecList.codecInfos.any { info ->
                if (!info.isEncoder) return@any false
                info.supportedTypes.any { type ->
                    if (!type.equals(MediaFormat.MIMETYPE_VIDEO_AVC, ignoreCase = true)) {
                        return@any false
                    }
                    runCatching {
                        val caps = info.getCapabilitiesForType(type).videoCapabilities
                        caps?.isSizeSupported(width, height) == true
                    }.getOrDefault(false)
                }
            }
        } catch (_: Throwable) {
            width <= 1920 && height <= 1080
        }
    }

    private fun readSystemProperty(key: String): String? {
        return try {
            val clazz = Class.forName("android.os.SystemProperties")
            val get = clazz.getMethod("get", String::class.java)
            (get.invoke(null, key) as? String)?.takeIf { it.isNotBlank() }
        } catch (_: Throwable) {
            null
        }
    }
}
