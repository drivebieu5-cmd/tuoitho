package com.example

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.example.data.local.AppDatabase
import com.example.data.preferences.SettingsDataStore
import com.example.data.repository.MemoryRepository
import com.example.data.storage.LocalStorageManager
import com.example.device.DeviceCapabilityChecker

class AppContainer(application: Application) {
    val database: AppDatabase by lazy { AppDatabase.getInstance(application) }
    val storage: LocalStorageManager by lazy { LocalStorageManager(application) }
    val settingsStore: SettingsDataStore by lazy { SettingsDataStore(application) }
    val repository: MemoryRepository by lazy { MemoryRepository(database, storage) }
    val deviceChecker: DeviceCapabilityChecker by lazy { DeviceCapabilityChecker(application) }
}

class KyUcApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            val captureChannel = NotificationChannel(
                CHANNEL_CAPTURE,
                getString(R.string.notif_channel_capture_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = getString(R.string.notif_channel_capture_desc)
                setShowBadge(false)
            }
            val mergeChannel = NotificationChannel(
                CHANNEL_MERGE,
                getString(R.string.notif_channel_merge_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = getString(R.string.notif_channel_merge_desc)
            }
            nm.createNotificationChannel(captureChannel)
            nm.createNotificationChannel(mergeChannel)
        }
    }

    companion object {
        const val CHANNEL_CAPTURE = "ky_uc_capture_channel"
        const val CHANNEL_MERGE = "ky_uc_merge_channel"
    }
}
