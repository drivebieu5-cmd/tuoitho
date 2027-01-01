package com.example.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AppSettings
import com.example.data.model.MergeLayoutMode
import com.example.data.model.PipPosition
import com.example.data.model.VideoQualityPreset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.security.MessageDigest
import java.security.SecureRandom

private val Context.settingsDataStore by preferencesDataStore(name = "ky_uc_settings")

class SettingsDataStore(private val context: Context) {

    private object Keys {
        val MIN_SAVE_DURATION_SEC = intPreferencesKey("min_save_duration_sec")
        val VIDEO_QUALITY = stringPreferencesKey("video_quality")
        val MERGE_LAYOUT_MODE = stringPreferencesKey("merge_layout_mode")
        val PIP_POSITION = stringPreferencesKey("pip_position")
        val PIP_SCALE_PERCENT = intPreferencesKey("pip_scale_percent")
        val DEFAULT_ORIGINAL_VOLUME = floatPreferencesKey("default_original_volume")
        val DEFAULT_MIC_VOLUME = floatPreferencesKey("default_mic_volume")
        val KEEP_ORIGINAL_FILES = booleanPreferencesKey("keep_original_files")
        val CUSTOM_SAVE_TREE_URI = stringPreferencesKey("custom_save_tree_uri")
        val CUSTOM_SAVE_FOLDER_LABEL = stringPreferencesKey("custom_save_folder_label")
        val PIN_ENABLED = booleanPreferencesKey("pin_enabled")
        val PIN_HASH = stringPreferencesKey("pin_hash")
        val PIN_SALT = stringPreferencesKey("pin_salt")
        val USE_MEDIA_PROJECTION = booleanPreferencesKey("use_media_projection")
    }

    val settingsFlow: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        AppSettings(
            minSaveDurationSec = prefs[Keys.MIN_SAVE_DURATION_SEC] ?: 10,
            videoQuality = VideoQualityPreset.fromName(prefs[Keys.VIDEO_QUALITY]),
            mergeLayoutMode = MergeLayoutMode.fromName(prefs[Keys.MERGE_LAYOUT_MODE]),
            pipPosition = PipPosition.fromName(prefs[Keys.PIP_POSITION]),
            pipScalePercent = prefs[Keys.PIP_SCALE_PERCENT] ?: 25,
            defaultOriginalVolume = prefs[Keys.DEFAULT_ORIGINAL_VOLUME] ?: 0.7f,
            defaultMicVolume = prefs[Keys.DEFAULT_MIC_VOLUME] ?: 1.25f,
            keepOriginalFiles = prefs[Keys.KEEP_ORIGINAL_FILES] ?: true,
            customSaveTreeUri = prefs[Keys.CUSTOM_SAVE_TREE_URI],
            customSaveFolderLabel = prefs[Keys.CUSTOM_SAVE_FOLDER_LABEL]
                ?: "Bộ nhớ trong ứng dụng (MP4)",
            pinEnabled = prefs[Keys.PIN_ENABLED] ?: false,
            useMediaProjection = prefs[Keys.USE_MEDIA_PROJECTION] ?: true,
        )
    }

    suspend fun getSnapshot(): AppSettings = settingsFlow.first()

    suspend fun setMinSaveDurationSec(seconds: Int) {
        val clamped = seconds.coerceIn(1, 600)
        context.settingsDataStore.edit { it[Keys.MIN_SAVE_DURATION_SEC] = clamped }
    }

    suspend fun setVideoQuality(preset: VideoQualityPreset) {
        context.settingsDataStore.edit { it[Keys.VIDEO_QUALITY] = preset.name }
    }

    suspend fun setMergeLayoutMode(mode: MergeLayoutMode) {
        context.settingsDataStore.edit { it[Keys.MERGE_LAYOUT_MODE] = mode.name }
    }

    suspend fun setPipPosition(position: PipPosition) {
        context.settingsDataStore.edit { it[Keys.PIP_POSITION] = position.name }
    }

    suspend fun setPipScalePercent(percent: Int) {
        val clamped = percent.coerceIn(10, 80)
        context.settingsDataStore.edit { it[Keys.PIP_SCALE_PERCENT] = clamped }
    }

    suspend fun setDefaultOriginalVolume(volume: Float) {
        context.settingsDataStore.edit { it[Keys.DEFAULT_ORIGINAL_VOLUME] = volume.coerceIn(0f, 1.5f) }
    }

    suspend fun setDefaultMicVolume(volume: Float) {
        context.settingsDataStore.edit { it[Keys.DEFAULT_MIC_VOLUME] = volume.coerceIn(0f, 2.0f) }
    }

    suspend fun setKeepOriginalFiles(keep: Boolean) {
        context.settingsDataStore.edit { it[Keys.KEEP_ORIGINAL_FILES] = keep }
    }

    suspend fun setCustomSaveFolder(uri: String?, label: String) {
        context.settingsDataStore.edit {
            if (uri == null) {
                it.remove(Keys.CUSTOM_SAVE_TREE_URI)
            } else {
                it[Keys.CUSTOM_SAVE_TREE_URI] = uri
            }
            it[Keys.CUSTOM_SAVE_FOLDER_LABEL] = label
        }
    }

    suspend fun setUseMediaProjection(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.USE_MEDIA_PROJECTION] = enabled }
    }

    suspend fun enablePin(pin: String) {
        val saltBytes = ByteArray(16)
        SecureRandom().nextBytes(saltBytes)
        val saltHex = saltBytes.joinToString("") { "%02x".format(it) }
        val hash = sha256Hex("$saltHex:$pin")
        context.settingsDataStore.edit {
            it[Keys.PIN_SALT] = saltHex
            it[Keys.PIN_HASH] = hash
            it[Keys.PIN_ENABLED] = true
        }
    }

    suspend fun disablePin() {
        context.settingsDataStore.edit {
            it[Keys.PIN_ENABLED] = false
            it.remove(Keys.PIN_HASH)
            it.remove(Keys.PIN_SALT)
        }
    }

    suspend fun verifyPin(pin: String): Boolean {
        val prefs = context.settingsDataStore.data.first()
        val salt = prefs[Keys.PIN_SALT] ?: return false
        val expected = prefs[Keys.PIN_HASH] ?: return false
        val actual = sha256Hex("$salt:$pin")
        return MessageDigest.isEqual(actual.toByteArray(), expected.toByteArray())
    }

    private fun sha256Hex(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
