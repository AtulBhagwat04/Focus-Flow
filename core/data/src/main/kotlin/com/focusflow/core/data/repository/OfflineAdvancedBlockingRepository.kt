package com.focusflow.core.data.repository

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import com.focusflow.core.domain.blocking.model.AdvancedBlockingConfig
import com.focusflow.core.domain.blocking.model.RemoteDetectionSelectors
import com.focusflow.core.domain.blocking.repository.AdvancedBlockingRepository
import com.google.firebase.remoteconfig.ConfigUpdate
import com.google.firebase.remoteconfig.ConfigUpdateListener
import com.google.firebase.remoteconfig.FirebaseRemoteConfig
import com.google.firebase.remoteconfig.FirebaseRemoteConfigException
import com.google.firebase.remoteconfig.FirebaseRemoteConfigSettings
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.advancedBlockingDataStore by preferencesDataStore(name = "advanced_blocking_prefs")

private const val KEY_REMOTE_KILL_SWITCH = "remote_selectors_kill_switch"
private const val KEY_STUDY_KILL_SWITCH = "study_mode_kill_switch"
private const val KEY_YOUTUBE_SHORTS_IDS = "youtube_shorts_view_ids"
private const val KEY_INSTAGRAM_REELS_IDS = "instagram_reels_view_ids"
private const val KEY_YOUTUBE_CHANNEL_IDS = "youtube_channel_view_ids"
private const val MINIMUM_FETCH_INTERVAL_SECONDS = 43_200L // 12 hours

@Singleton
class OfflineAdvancedBlockingRepository internal constructor(
    @ApplicationContext private val context: Context,
    private val remoteConfigProvider: () -> FirebaseRemoteConfig?,
) : AdvancedBlockingRepository {

    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : this(
        context = context,
        remoteConfigProvider = DEFAULT_REMOTE_CONFIG_PROVIDER,
    )

    companion object {
        private val DEFAULT_REMOTE_CONFIG_PROVIDER: () -> FirebaseRemoteConfig? = {
            try {
                FirebaseRemoteConfig.getInstance()
            } catch (_: Exception) {
                null
            }
        }
    }

    private val KEY_SHORTS_BLOCKED = booleanPreferencesKey("shorts_blocking_enabled")
    private val KEY_REELS_BLOCKED = booleanPreferencesKey("reels_blocking_enabled")
    private val KEY_FOCUS_ONLY = booleanPreferencesKey("feed_focus_only")

    override fun getConfig(): Flow<AdvancedBlockingConfig> {
        val prefsFlow = context.advancedBlockingDataStore.data.map { prefs ->
            Triple(
                prefs[KEY_SHORTS_BLOCKED] ?: false,
                prefs[KEY_REELS_BLOCKED] ?: false,
                prefs[KEY_FOCUS_ONLY] ?: true,
            )
        }
        return combine(prefsFlow, getRemoteSelectors()) { (shorts, reels, focusOnly), selectors ->
            AdvancedBlockingConfig(
                isShortsBlockingEnabled = shorts,
                isReelsBlockingEnabled = reels,
                blockDuringFocusOnly = focusOnly,
                isKillSwitchActive = selectors.killSwitchEnabled,
            )
        }
    }

    override suspend fun setShortsBlockingEnabled(enabled: Boolean): Result<Unit> = runCatching {
        context.advancedBlockingDataStore.edit { prefs ->
            prefs[KEY_SHORTS_BLOCKED] = enabled
        }
    }

    override suspend fun setReelsBlockingEnabled(enabled: Boolean): Result<Unit> = runCatching {
        context.advancedBlockingDataStore.edit { prefs ->
            prefs[KEY_REELS_BLOCKED] = enabled
        }
    }

    override suspend fun setBlockDuringFocusOnly(focusOnly: Boolean): Result<Unit> = runCatching {
        context.advancedBlockingDataStore.edit { prefs ->
            prefs[KEY_FOCUS_ONLY] = focusOnly
        }
    }

    override fun getRemoteSelectors(): Flow<RemoteDetectionSelectors> = callbackFlow {
        val defaults = RemoteDetectionSelectors()
        val remoteConfig = remoteConfigProvider()
        if (remoteConfig == null) {
            trySend(defaults)
            awaitClose {}
            return@callbackFlow
        }

        val defaultMap = mapOf<String, Any>(
            KEY_REMOTE_KILL_SWITCH to false,
            KEY_STUDY_KILL_SWITCH to false,
            KEY_YOUTUBE_SHORTS_IDS to defaults.youtubeShortsViewIds.joinToString(","),
            KEY_INSTAGRAM_REELS_IDS to defaults.instagramReelsViewIds.joinToString(","),
            KEY_YOUTUBE_CHANNEL_IDS to defaults.youtubeChannelViewIds.joinToString(","),
        )
        runCatching {
            val settings = FirebaseRemoteConfigSettings.Builder()
                .setMinimumFetchIntervalInSeconds(MINIMUM_FETCH_INTERVAL_SECONDS)
                .build()
            remoteConfig.setConfigSettingsAsync(settings)
            remoteConfig.setDefaultsAsync(defaultMap)
        }

        fun emitCurrentConfig() {
            val selectors = readSelectors(remoteConfig, defaults)
            trySend(selectors)
        }

        emitCurrentConfig()

        runCatching {
            remoteConfig.fetchAndActivate().addOnCompleteListener {
                emitCurrentConfig()
            }
        }

        val registration = runCatching {
            remoteConfig.addOnConfigUpdateListener(
                object : ConfigUpdateListener {
                    override fun onUpdate(configUpdate: ConfigUpdate) {
                        remoteConfig.activate().addOnCompleteListener {
                            emitCurrentConfig()
                        }
                    }

                    override fun onError(error: FirebaseRemoteConfigException) {
                        // Safe fallback: retain last known / default selectors
                    }
                },
            )
        }.getOrNull()

        awaitClose {
            registration?.remove()
        }
    }

    private fun readSelectors(
        remoteConfig: FirebaseRemoteConfig,
        defaults: RemoteDetectionSelectors,
    ): RemoteDetectionSelectors = runCatching {
        RemoteDetectionSelectors(
            youtubeShortsViewIds = parseIdList(
                raw = remoteConfig.getString(KEY_YOUTUBE_SHORTS_IDS),
                fallback = defaults.youtubeShortsViewIds,
            ),
            instagramReelsViewIds = parseIdList(
                raw = remoteConfig.getString(KEY_INSTAGRAM_REELS_IDS),
                fallback = defaults.instagramReelsViewIds,
            ),
            youtubeChannelViewIds = parseIdList(
                raw = remoteConfig.getString(KEY_YOUTUBE_CHANNEL_IDS),
                fallback = defaults.youtubeChannelViewIds,
            ),
            killSwitchEnabled = remoteConfig.getBoolean(KEY_REMOTE_KILL_SWITCH),
            studyModeKillSwitchEnabled = remoteConfig.getBoolean(KEY_STUDY_KILL_SWITCH),
        )
    }.getOrDefault(defaults)

    private fun parseIdList(raw: String, fallback: List<String>): List<String> {
        val parsed = raw
            .removePrefix("[")
            .removeSuffix("]")
            .split(',', ';', '\n')
            .map { it.trim().trim('"', '\'') }
            .filter { it.isNotBlank() && it.length <= 120 }
            .distinct()
        return parsed.ifEmpty { fallback }
    }
}
