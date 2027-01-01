package com.example.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.KyUcApplication
import com.example.data.local.ChildEntity
import com.example.data.local.MemoryVideoEntity
import com.example.data.local.RecordingSessionEntity
import com.example.data.local.TimelineEventEntity
import com.example.data.model.AppSettings
import com.example.data.model.CaptureMode
import com.example.data.model.DeviceCapabilities
import com.example.data.model.MergeLayoutMode
import com.example.data.model.PipPosition
import com.example.data.model.PipAspectRatio
import com.example.data.model.SessionStatus
import com.example.data.model.StorageStats
import com.example.data.model.VideoQualityPreset
import com.example.processing.VideoMergeWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as KyUcApplication).container
    val repository = container.repository
    val storage = container.storage
    val settingsStore = container.settingsStore

    val children: StateFlow<List<ChildEntity>> = repository.observeChildren()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val videosA: StateFlow<List<MemoryVideoEntity>> = repository.observeVideosForChild("A")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val videosB: StateFlow<List<MemoryVideoEntity>> = repository.observeVideosForChild("B")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allSessions: StateFlow<List<RecordingSessionEntity>> = repository.observeAllSessions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val completedSessions: StateFlow<List<RecordingSessionEntity>> = repository.observeCompletedSessions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val pendingOrActiveSessions: StateFlow<List<RecordingSessionEntity>> =
        repository.observePendingOrActiveSessions()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val settings: StateFlow<AppSettings> = settingsStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

    private val _storageStats = MutableStateFlow(StorageStats())
    val storageStats: StateFlow<StorageStats> = _storageStats.asStateFlow()

    private val _deviceCapabilities = MutableStateFlow<DeviceCapabilities?>(null)
    val deviceCapabilities: StateFlow<DeviceCapabilities?> = _deviceCapabilities.asStateFlow()

    private val _isImporting = MutableStateFlow(false)
    val isImporting: StateFlow<Boolean> = _isImporting.asStateFlow()

    private val _isPinUnlocked = MutableStateFlow(false)
    val isPinUnlocked: StateFlow<Boolean> = _isPinUnlocked.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events.asSharedFlow()

    init {
        viewModelScope.launch {
            repository.ensureChildrenSeeded()
            val recovered = repository.recoverStuckMergingSessions()
            if (recovered > 0) {
                emitMessage("Có $recovered tác vụ ghép nền bị gián đoạn trước đó. Bạn có thể nhấn Thử lại trong mục Đã ghép.")
            }
            refreshDiagnostics()
        }
    }

    fun emitMessage(msg: String) {
        _events.tryEmit(msg)
    }

    fun refreshDiagnostics() {
        viewModelScope.launch(Dispatchers.IO) {
            _storageStats.value = storage.getStorageStats()
            _deviceCapabilities.value = container.deviceChecker.inspect()
        }
    }

    fun unlockPin() {
        _isPinUnlocked.value = true
    }

    fun lockPin() {
        _isPinUnlocked.value = false
    }

    suspend fun verifyPin(pin: String): Boolean {
        val ok = settingsStore.verifyPin(pin)
        if (ok) _isPinUnlocked.value = true
        return ok
    }

    fun enablePin(pin: String) {
        viewModelScope.launch {
            settingsStore.enablePin(pin)
            _isPinUnlocked.value = true
            emitMessage("Đã bật mã PIN bảo vệ thư viện của hai bé.")
        }
    }

    fun disablePin() {
        viewModelScope.launch {
            settingsStore.disablePin()
            _isPinUnlocked.value = true
            emitMessage("Đã tắt mã PIN bảo vệ.")
        }
    }

    fun updateChildName(childId: String, name: String) {
        viewModelScope.launch {
            repository.updateChildName(childId, name)
            emitMessage("Đã cập nhật tên thành \"${name.trim()}\".")
        }
    }

    fun importVideo(childId: String, uri: Uri, title: String? = null) {
        if (_isImporting.value) return
        viewModelScope.launch {
            _isImporting.value = true
            val result = repository.importMemoryVideo(childId, uri, title)
            _isImporting.value = false
            result.fold(
                onSuccess = { video ->
                    emitMessage("Đã thêm video ${video.code}: ${video.title}")
                    refreshDiagnostics()
                },
                onFailure = { err ->
                    emitMessage("Không thể thêm video: ${err.localizedMessage ?: "tệp không hợp lệ"}")
                },
            )
        }
    }

    fun renameMemoryVideo(video: MemoryVideoEntity, newTitle: String, newSequence: Int) {
        viewModelScope.launch {
            repository.renameOrRenumberMemory(video, newTitle, newSequence)
            emitMessage("Đã cập nhật thông tin video.")
        }
    }

    fun deleteMemoryVideo(video: MemoryVideoEntity) {
        viewModelScope.launch {
            repository.deleteMemoryVideo(video)
            emitMessage("Đã xóa video kỷ niệm ${video.code}.")
            refreshDiagnostics()
        }
    }

    suspend fun saveRecordedSession(
        sessionId: String,
        memory: MemoryVideoEntity,
        captureMode: CaptureMode,
        screenVideoPath: String?,
        cameraVideoPath: String,
        durationMs: Long,
        startedAt: Long,
        endedAt: Long,
        timelineEvents: List<TimelineEventEntity>,
    ): RecordingSessionEntity {
        val currentSettings = settingsStore.getSnapshot()
        val saved = repository.saveRecordedSession(
            sessionId = sessionId,
            memory = memory,
            captureMode = captureMode,
            screenVideoPath = screenVideoPath,
            cameraVideoPath = cameraVideoPath,
            durationMs = durationMs,
            startedAt = startedAt,
            endedAt = endedAt,
            settings = currentSettings,
            events = timelineEvents,
        )
        refreshDiagnostics()
        return saved
    }

    fun startBackgroundMerge(
        sessionId: String,
        trimStartMs: Long,
        trimEndMs: Long,
        originalVolume: Float,
        micVolume: Float,
        pipPosition: PipPosition,
        pipScalePercent: Int,
        pipAspectRatio: PipAspectRatio,
        videoQuality: VideoQualityPreset,
        mergeLayoutMode: MergeLayoutMode,
        cameraCropZoom: Float,
    ) {
        viewModelScope.launch {
            try {
                val current = repository.getSessionById(sessionId)
                    ?: throw IllegalStateException("Không tìm thấy phiên quay cần ghép.")
                val mainFile = File(current.mainSourcePath)
                val cameraFile = File(current.cameraVideoPath)
                check(mainFile.exists() && mainFile.length() > 10_240L) {
                    "Không tìm thấy video gốc hoặc video gốc bị lỗi."
                }
                check(cameraFile.exists() && cameraFile.length() > 10_240L) {
                    "Không tìm thấy video camera trước. Không thể ghép chỉ video gốc."
                }
                repository.updateSessionEditParams(
                sessionId = sessionId,
                trimStartMs = trimStartMs,
                trimEndMs = trimEndMs,
                originalVolume = originalVolume,
                micVolume = micVolume,
                pipPosition = pipPosition.name,
                pipScalePercent = pipScalePercent,
                pipAspectRatio = pipAspectRatio.name,
                videoQuality = videoQuality.name,
                mergeLayoutMode = mergeLayoutMode.name,
                cameraCropZoom = cameraCropZoom,
            )
            repository.updateMergeProgress(sessionId, SessionStatus.QUEUED, 0, null)
            VideoMergeWorker.enqueue(getApplication(), sessionId)
                emitMessage("Đã đưa video gốc + camera trước vào hàng đợi ghép. Có thể chuyển màn hình.")
            } catch (error: Throwable) {
                emitMessage("Không thể bắt đầu ghép: ${error.localizedMessage ?: "lỗi không xác định"}")
            }
        }
    }

    fun retryMerge(sessionId: String) {
        viewModelScope.launch {
            repository.updateMergeProgress(sessionId, SessionStatus.QUEUED, 0, null)
            VideoMergeWorker.enqueue(getApplication(), sessionId)
            emitMessage("Đang thử ghép lại video ở chế độ nền...")
        }
    }

    fun deleteSession(session: RecordingSessionEntity) {
        viewModelScope.launch {
            repository.deleteSession(session)
            emitMessage("Đã xóa bản ghi ${session.outputCode}.")
            refreshDiagnostics()
        }
    }

    fun exportMergedVideoToUri(session: RecordingSessionEntity, targetUri: Uri) {
        val path = session.mergedOutputPath ?: return
        viewModelScope.launch {
            val res = storage.exportToSingleUri(File(path), targetUri)
            res.fold(
                onSuccess = { emitMessage("Đã xuất ${session.outputCode}.mp4 thành công!") },
                onFailure = { err -> emitMessage("Không thể xuất tệp: ${err.localizedMessage}") },
            )
        }
    }

    fun setMinSaveDuration(seconds: Int) = viewModelScope.launch {
        settingsStore.setMinSaveDurationSec(seconds)
    }

    fun setVideoQuality(preset: VideoQualityPreset) = viewModelScope.launch {
        settingsStore.setVideoQuality(preset)
    }

    fun setMergeLayoutMode(mode: MergeLayoutMode) = viewModelScope.launch {
        settingsStore.setMergeLayoutMode(mode)
    }

    fun setPipPosition(position: PipPosition) = viewModelScope.launch {
        settingsStore.setPipPosition(position)
    }

    fun setPipScale(percent: Int) = viewModelScope.launch {
        settingsStore.setPipScalePercent(percent)
    }

    fun setDefaultOriginalVolume(volume: Float) = viewModelScope.launch {
        settingsStore.setDefaultOriginalVolume(volume)
    }

    fun setDefaultMicVolume(volume: Float) = viewModelScope.launch {
        settingsStore.setDefaultMicVolume(volume)
    }

    fun setKeepOriginalFiles(keep: Boolean) = viewModelScope.launch {
        settingsStore.setKeepOriginalFiles(keep)
    }

    fun setUseMediaProjection(enabled: Boolean) = viewModelScope.launch {
        settingsStore.setUseMediaProjection(enabled)
    }

    fun setCustomSaveFolder(uri: String?, label: String) = viewModelScope.launch {
        settingsStore.setCustomSaveFolder(uri, label)
    }

    fun cleanupDiscardedTempCache() = viewModelScope.launch {
        val bytesFreed = withContext(Dispatchers.IO) {
            val cacheDir = getApplication<Application>().cacheDir
            val before = cacheDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
            cacheDir.listFiles()?.forEach { child ->
                if (child.name.startsWith("merge_work_")) {
                    runCatching { child.deleteRecursively() }
                }
            }
            val after = cacheDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
            (before - after).coerceAtLeast(0L)
        }
        refreshDiagnostics()
        emitMessage(
            if (bytesFreed > 0L) "Đã dọn bộ nhớ tạm (${com.example.ui.components.Formatters.formatBytes(bytesFreed)})."
            else "Bộ nhớ tạm hiện đã sạch sẽ."
        )
    }
}
