package com.focusflow.core.domain.blocking.model

data class RemoteDetectionSelectors(
    val youtubeShortsViewIds: List<String> = listOf(
        "shorts_container",
        "reel_recycler_view",
        "shorts_pivot_item",
        "reel_player_page_container",
    ),
    val instagramReelsViewIds: List<String> = listOf(
        "clips_video_container",
        "reel_viewer_root",
        "clips_viewer_view_pager",
    ),
    val youtubeChannelViewIds: List<String> = listOf(
        "com.google.android.youtube:id/channel_title",
        "com.google.android.youtube:id/owner_name",
    ),
    val killSwitchEnabled: Boolean = false,
    val studyModeKillSwitchEnabled: Boolean = false,
)
