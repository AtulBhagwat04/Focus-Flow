package com.focusflow.app.system.accessibility

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.Context
import android.os.PowerManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.focusflow.app.system.blocking.BlockerOverlayManager
import com.focusflow.core.common.time.Clock
import com.focusflow.core.domain.blocking.engine.BlockingRulesEngine
import com.focusflow.core.domain.blocking.engine.BlockingSignals
import com.focusflow.core.domain.blocking.model.AdvancedBlockingConfig
import com.focusflow.core.domain.blocking.model.AppBlockRule
import com.focusflow.core.domain.blocking.model.BlockReason
import com.focusflow.core.domain.blocking.model.BlockingDecision
import com.focusflow.core.domain.blocking.model.EmergencyPass
import com.focusflow.core.domain.blocking.model.RemoteDetectionSelectors
import com.focusflow.core.domain.blocking.model.StudyModeConfig
import com.focusflow.core.domain.blocking.repository.AdvancedBlockingRepository
import com.focusflow.core.domain.blocking.repository.BlockRuleRepository
import com.focusflow.core.domain.blocking.repository.EmergencyPassRepository
import com.focusflow.core.domain.blocking.repository.StudyModeRepository
import com.focusflow.core.domain.model.SessionState
import com.focusflow.core.domain.repository.FocusSessionRepository
import com.focusflow.core.domain.repository.UserPreferencesRepository
import com.focusflow.core.domain.usage.repository.AppListRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import javax.inject.Inject

private const val PKG_YOUTUBE = "com.google.android.youtube"
private const val PKG_INSTAGRAM = "com.instagram.android"
private const val ACTION_DEBOUNCE_MS = 800L
private const val MINUTES_PER_HOUR = 60

@AndroidEntryPoint
class FocusAccessibilityService : AccessibilityService() {

    @Inject lateinit var advancedBlockingRepository: AdvancedBlockingRepository
    @Inject lateinit var studyModeRepository: StudyModeRepository
    @Inject lateinit var focusSessionRepository: FocusSessionRepository
    @Inject lateinit var blockerOverlayManager: BlockerOverlayManager
    @Inject lateinit var emergencyPassRepository: EmergencyPassRepository
    @Inject lateinit var appListRepository: AppListRepository
    @Inject lateinit var blockRuleRepository: BlockRuleRepository
    @Inject lateinit var userPreferencesRepository: UserPreferencesRepository
    @Inject lateinit var clock: Clock

    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var collectorsJob: Job? = null

    @Volatile private var advancedConfig = AdvancedBlockingConfig()
    @Volatile private var studyConfig = StudyModeConfig()
    @Volatile private var remoteSelectors = RemoteDetectionSelectors()
    @Volatile private var sessionState = SessionState.IDLE
    @Volatile private var emergencyPass = EmergencyPass()
    @Volatile private var userEssentials: Set<String> = emptySet()
    @Volatile private var blockRulesByPkg: Map<String, AppBlockRule> = emptyMap()
    @Volatile private var isStrictFocusMode = false

    private var lastActionTimestamp = 0L

    private val powerManager by lazy { getSystemService(Context.POWER_SERVICE) as? PowerManager }
    private val keyguardManager by lazy { getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager }

    override fun onServiceConnected() {
        super.onServiceConnected()
        collectorsJob?.cancel()
        collectorsJob = serviceScope.launch {
            launch { advancedBlockingRepository.getConfig().collect { advancedConfig = it } }
            launch { studyModeRepository.getStudyModeConfig().collect { studyConfig = it } }
            launch { advancedBlockingRepository.getRemoteSelectors().collect { remoteSelectors = it } }
            launch {
                focusSessionRepository.currentSession.collect { session ->
                    sessionState = session?.state ?: SessionState.IDLE
                }
            }
            launch { emergencyPassRepository.emergencyPass.collect { emergencyPass = it } }
            launch { appListRepository.getUserEssentials().collect { userEssentials = it } }
            launch {
                blockRuleRepository.observeAllRules().collect { rules ->
                    blockRulesByPkg = rules.associateBy { it.packageName }
                }
            }
            launch {
                userPreferencesRepository.getStrictFocusModeEnabled().collect { isStrictFocusMode = it }
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val packageName = event.packageName?.toString() ?: return

        // Strictly monitor only configured distraction-feed video surfaces
        if (packageName != PKG_YOUTUBE && packageName != PKG_INSTAGRAM) return

        // Pause monitoring when screen is off or device is locked
        val locked = keyguardManager?.isKeyguardLocked == true || keyguardManager?.isDeviceLocked == true
        if (powerManager?.isInteractive == false || locked) return

        // Respect remote kill switch
        val selectors = remoteSelectors
        if (selectors.killSwitchEnabled) return

        val now = clock.now()
        if (now - lastActionTimestamp < ACTION_DEBOUNCE_MS) return

        val rootNode = rootInActiveWindow ?: return

        try {
            var isFeedDetected = false
            var detectedChannelName: String? = null

            // 1. Shorts / Reels Detection using Remote Config identifiers
            val targetViewIds = if (packageName == PKG_YOUTUBE) {
                selectors.youtubeShortsViewIds
            } else {
                selectors.instagramReelsViewIds
            }

            for (viewId in targetViewIds) {
                if (viewId.isBlank()) continue
                val nodes = rootNode.findAccessibilityNodeInfosByViewId(viewId)
                val matched = nodes.isNotEmpty()
                nodes.forEach { @Suppress("DEPRECATION") it.recycle() }
                if (matched) {
                    isFeedDetected = true
                    break
                }
            }

            // Secondary structural label fallback for feed tabs only (ephemeral, never stored/logged)
            if (!isFeedDetected) {
                val desc = event.contentDescription?.toString()?.lowercase() ?: ""
                val text = event.text.joinToString(separator = " ").lowercase()
                if (desc.contains("shorts") || desc.contains("reels") || text.contains("shorts") || text.contains("reels")) {
                    isFeedDetected = true
                }
            }

            // 2. YouTube Study Mode: inspect video channel name transiently using Remote Config IDs
            if (packageName == PKG_YOUTUBE &&
                studyConfig.isEnabled &&
                !studyConfig.isKillSwitchActive &&
                !selectors.studyModeKillSwitchEnabled &&
                !isFeedDetected
            ) {
                detectedChannelName = findYouTubeChannelName(rootNode, selectors.youtubeChannelViewIds)
            }

            // 3. Evaluate with pure domain Rules Engine including SafeList & Emergency Pass
            val localDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(now), ZoneId.systemDefault())
            val signals = BlockingSignals(
                packageName = packageName,
                nowEpochMs = now,
                dayOfWeek = localDateTime.dayOfWeek.value,
                minuteOfDay = localDateTime.hour * MINUTES_PER_HOUR + localDateTime.minute,
                sessionState = sessionState,
                emergencyPass = emergencyPass,
                userEssentials = userEssentials,
                blockRule = blockRulesByPkg[packageName],
                isStrictFocusMode = isStrictFocusMode,
                isShortFormFeedDetected = isFeedDetected,
                detectedChannelName = detectedChannelName,
                advancedBlockingConfig = advancedConfig,
                studyModeConfig = studyConfig,
            )

            val decision = BlockingRulesEngine.evaluate(signals)

            if (decision is BlockingDecision.Block) {
                lastActionTimestamp = now
                when (decision.reason) {
                    BlockReason.SHORT_FORM_FEED -> {
                        performGlobalAction(GLOBAL_ACTION_BACK)
                    }
                    BlockReason.STUDY_MODE_CHANNEL_NOT_ALLOWLISTED -> {
                        performGlobalAction(GLOBAL_ACTION_BACK)
                        serviceScope.launch {
                            blockerOverlayManager.showOverlay(
                                packageName = packageName,
                                decision = decision,
                                onEmergencyPass = { emergencyPassRepository.requestPass() },
                            )
                        }
                    }
                    else -> Unit
                }
            }
        } finally {
            @Suppress("DEPRECATION")
            rootNode.recycle()
        }
    }

    private fun findYouTubeChannelName(
        root: AccessibilityNodeInfo,
        configuredViewIds: List<String>,
    ): String? {
        for (viewId in configuredViewIds) {
            if (viewId.isBlank()) continue
            val candidateNodes = root.findAccessibilityNodeInfosByViewId(viewId)
            val foundName = candidateNodes.firstOrNull()?.text?.toString()?.trim()?.takeIf { it.isNotBlank() }
            candidateNodes.forEach { @Suppress("DEPRECATION") it.recycle() }
            if (foundName != null) return foundName
        }
        return null
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        super.onDestroy()
        collectorsJob?.cancel()
        serviceScope.cancel()
    }
}
