package com.focusflow.core.data.repository

import android.content.Context
import com.google.android.gms.tasks.Tasks
import com.google.firebase.remoteconfig.ConfigUpdateListener
import com.google.firebase.remoteconfig.ConfigUpdateListenerRegistration
import com.google.firebase.remoteconfig.FirebaseRemoteConfig
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineAdvancedBlockingRepositoryTest {

    @Test
    fun getRemoteSelectors_readsRemoteConfigOverridesAndKillSwitches() = runTest {
        val context = mockk<Context>(relaxed = true)
        val remoteConfig = mockk<FirebaseRemoteConfig>(relaxed = true)
        every { remoteConfig.setConfigSettingsAsync(any()) } returns Tasks.forResult(null)
        every { remoteConfig.setDefaultsAsync(any<Map<String, Any>>()) } returns Tasks.forResult(null)
        every { remoteConfig.fetchAndActivate() } returns Tasks.forResult(true)
        every { remoteConfig.addOnConfigUpdateListener(any<ConfigUpdateListener>()) } returns mockk<ConfigUpdateListenerRegistration>(relaxed = true)

        every { remoteConfig.getString("youtube_shorts_view_ids") } returns "custom_shorts_id, another_shorts_id"
        every { remoteConfig.getString("instagram_reels_view_ids") } returns "custom_reels_id"
        every { remoteConfig.getString("youtube_channel_view_ids") } returns "channel_v2"
        every { remoteConfig.getBoolean("remote_selectors_kill_switch") } returns true
        every { remoteConfig.getBoolean("study_mode_kill_switch") } returns false

        val repo = OfflineAdvancedBlockingRepository(
            context = context,
            remoteConfigProvider = { remoteConfig },
        )

        val selectors = repo.getRemoteSelectors().first()
        assertTrue(selectors.killSwitchEnabled)
        assertFalse(selectors.studyModeKillSwitchEnabled)
        assertEquals(listOf("custom_shorts_id", "another_shorts_id"), selectors.youtubeShortsViewIds)
        assertEquals(listOf("custom_reels_id"), selectors.instagramReelsViewIds)
        assertEquals(listOf("channel_v2"), selectors.youtubeChannelViewIds)
    }

    @Test
    fun getRemoteSelectors_whenRemoteConfigUnavailable_emitsSafeDefaults() = runTest {
        val context = mockk<Context>(relaxed = true)
        val repo = OfflineAdvancedBlockingRepository(
            context = context,
            remoteConfigProvider = { null },
        )

        val selectors = repo.getRemoteSelectors().first()
        assertFalse(selectors.killSwitchEnabled)
        assertTrue(selectors.youtubeShortsViewIds.isNotEmpty())
        assertTrue(selectors.instagramReelsViewIds.isNotEmpty())
        assertTrue(selectors.youtubeChannelViewIds.isNotEmpty())
    }
}
