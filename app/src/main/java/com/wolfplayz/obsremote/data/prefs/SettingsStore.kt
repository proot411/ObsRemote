package com.wolfplayz.obsremote.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.wolfplayz.obsremote.data.model.ObsConnConfig
import com.wolfplayz.obsremote.data.model.PreviewMode
import com.wolfplayz.obsremote.data.ws.Protocol
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "obs_remote_settings")

class SettingsStore(private val context: Context) {

    private object Keys {
        val PROFILES = stringPreferencesKey("profiles")
        val ACTIVE_PROFILE = stringPreferencesKey("active_profile")
        val PREVIEW_MODE = stringPreferencesKey("preview_mode")
        val PREVIEW_FPS = intPreferencesKey("preview_fps")
        val PREVIEW_QUALITY = intPreferencesKey("preview_quality")
        val PREVIEW_WIDTH = intPreferencesKey("preview_width")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val NOTIFY_OUTPUT_STOP = booleanPreferencesKey("notify_output_stop")
        val NDI_SOURCE_FILTER = stringPreferencesKey("ndi_source_filter")
        val NDI_EXTRA_IPS = stringPreferencesKey("ndi_extra_ips")
        // User-arranged mixer fader order; empty = automatic. Newline-separated
        // because OBS input names may contain commas.
        val MIXER_SLOTS = stringPreferencesKey("mixer_slots")
    }

    private val profileSerializer = ListSerializer(ObsConnConfig.serializer())

    val profiles: Flow<List<ObsConnConfig>> = context.dataStore.data.map { prefs ->
        prefs[Keys.PROFILES]?.let {
            runCatching { Protocol.json.decodeFromString(profileSerializer, it) }.getOrNull()
        } ?: emptyList()
    }

    val activeProfileId: Flow<String?> = context.dataStore.data.map { it[Keys.ACTIVE_PROFILE] }

    val previewMode: Flow<PreviewMode> = context.dataStore.data.map { prefs ->
        runCatching { PreviewMode.valueOf(prefs[Keys.PREVIEW_MODE] ?: PreviewMode.SCREENSHOT.name) }
            .getOrDefault(PreviewMode.SCREENSHOT)
    }

    val previewFps: Flow<Int> = context.dataStore.data.map { it[Keys.PREVIEW_FPS] ?: 2 }
    val previewQuality: Flow<Int> = context.dataStore.data.map { it[Keys.PREVIEW_QUALITY] ?: 60 }
    val previewWidth: Flow<Int> = context.dataStore.data.map { it[Keys.PREVIEW_WIDTH] ?: 1280 }
    val keepScreenOn: Flow<Boolean> = context.dataStore.data.map { it[Keys.KEEP_SCREEN_ON] ?: true }
    val notifyOutputStop: Flow<Boolean> = context.dataStore.data.map { it[Keys.NOTIFY_OUTPUT_STOP] ?: true }
    val ndiSourceFilter: Flow<String> = context.dataStore.data.map { it[Keys.NDI_SOURCE_FILTER] ?: "" }
    val ndiExtraIps: Flow<String> = context.dataStore.data.map { it[Keys.NDI_EXTRA_IPS] ?: "" }
    val mixerSlots: Flow<List<String>> = context.dataStore.data.map { prefs ->
        prefs[Keys.MIXER_SLOTS]?.split('\n')?.filter { it.isNotEmpty() } ?: emptyList()
    }

    suspend fun saveProfiles(profiles: List<ObsConnConfig>) {
        context.dataStore.edit {
            it[Keys.PROFILES] = Protocol.json.encodeToString(profileSerializer, profiles)
        }
    }

    suspend fun setActiveProfile(id: String) {
        context.dataStore.edit { it[Keys.ACTIVE_PROFILE] = id }
    }

    /** Remove a saved OBS system; clears the active pointer if it was that one. */
    suspend fun deleteProfile(id: String) {
        saveProfiles(profiles.first().filterNot { it.id == id })
        if (activeProfileId.first() == id) {
            context.dataStore.edit { it.remove(Keys.ACTIVE_PROFILE) }
        }
    }

    suspend fun setPreviewMode(mode: PreviewMode) {
        context.dataStore.edit { it[Keys.PREVIEW_MODE] = mode.name }
    }

    suspend fun setPreviewFps(fps: Int) {
        context.dataStore.edit { it[Keys.PREVIEW_FPS] = fps.coerceIn(1, 10) }
    }

    suspend fun setPreviewQuality(quality: Int) {
        context.dataStore.edit { it[Keys.PREVIEW_QUALITY] = quality.coerceIn(10, 100) }
    }

    suspend fun setPreviewWidth(width: Int) {
        context.dataStore.edit { it[Keys.PREVIEW_WIDTH] = width.coerceIn(320, 4096) }
    }

    suspend fun setKeepScreenOn(value: Boolean) {
        context.dataStore.edit { it[Keys.KEEP_SCREEN_ON] = value }
    }

    suspend fun setNotifyOutputStop(value: Boolean) {
        context.dataStore.edit { it[Keys.NOTIFY_OUTPUT_STOP] = value }
    }

    suspend fun setNdiSourceFilter(value: String) {
        context.dataStore.edit { it[Keys.NDI_SOURCE_FILTER] = value }
    }

    suspend fun setNdiExtraIps(value: String) {
        context.dataStore.edit { it[Keys.NDI_EXTRA_IPS] = value }
    }

    suspend fun setMixerSlots(slots: List<String>) {
        context.dataStore.edit { it[Keys.MIXER_SLOTS] = slots.joinToString("\n") }
    }
}
