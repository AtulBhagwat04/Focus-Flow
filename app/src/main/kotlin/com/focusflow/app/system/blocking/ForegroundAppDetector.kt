package com.focusflow.app.system.blocking

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.telecom.TelecomManager
import android.util.Log
import com.focusflow.core.common.dispatcher.DispatcherProvider
import com.focusflow.core.common.time.Clock
import com.focusflow.core.data.usage.AndroidUsageStatsReader
import com.focusflow.core.domain.blocking.engine.BlockingRulesEngine
import com.focusflow.core.domain.blocking.engine.BlockingSignals
import com.focusflow.core.domain.blocking.model.AppBlockRule
import com.focusflow.core.domain.blocking.model.BlockSchedule
import com.focusflow.core.domain.blocking.model.BlockingDecision
import com.focusflow.core.domain.blocking.model.DailyAppLimit
import com.focusflow.core.domain.blocking.model.EmergencyPass
import com.focusflow.core.domain.blocking.repository.AppLimitRepository
import com.focusflow.core.domain.blocking.repository.BlockRuleRepository
import com.focusflow.core.domain.blocking.repository.EmergencyPassRepository
import com.focusflow.core.domain.model.FocusSession
import com.focusflow.core.domain.model.SessionState
import com.focusflow.core.domain.repository.FocusSessionRepository
import com.focusflow.core.domain.repository.UserPreferencesRepository
import com.focusflow.core.domain.usage.repository.AppListRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "ForegroundAppDetector"
private const val DETECTOR_POLL_INTERVAL_MS = 800L
private const val USAGE_LOOKBACK_WINDOW_MS = 300_000L
private const val SYSTEM_PKG_CACHE_TTL_MS = 30_000L
private const val USAGE_CACHE_TTL_MS = 5_000L
private const val MINUTES_PER_HOUR = 60

internal data class CachedBlockingPolicy(
    val session: FocusSession? = null,
    val rulesByPackage: Map<String, AppBlockRule> = emptyMap(),
    val limitsByPackage: Map<String, DailyAppLimit> = emptyMap(),
    val schedules: List<BlockSchedule> = emptyList(),
    val emergencyPass: EmergencyPass = EmergencyPass(),
    val userEssentials: Set<String> = emptySet(),
    val isStrictFocusMode: Boolean = false,
) {
    val requiresMonitoring: Boolean
        get() = session?.state == SessionState.RUNNING ||
            rulesByPackage.values.any { it.isAlwaysBlocked || it.blockDuringFocus } ||
            limitsByPackage.values.any { it.hasActiveLimits } ||
            schedules.any { it.isEnabled }
}

@Singleton
class ForegroundAppDetector @Inject constructor(
    @ApplicationContext private val context: Context,
    private val screenStateReceiver: ScreenStateReceiver,
    private val overlayManager: BlockerOverlayManager,
    private val sessionRepository: FocusSessionRepository,
    private val blockRuleRepository: BlockRuleRepository,
    private val appLimitRepository: AppLimitRepository,
    private val emergencyPassRepository: EmergencyPassRepository,
    private val appListRepository: AppListRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val usageStatsReader: AndroidUsageStatsReader,
    private val clock: Clock,
    private val dispatcherProvider: DispatcherProvider,
) {

    private val usageStatsManager = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
    private val scope = CoroutineScope(SupervisorJob() + dispatcherProvider.default)
    private val monitorLock = Any()

    private var policyCollectorJob: Job? = null
    private var detectionJob: Job? = null
    private var policyMonitorStarted = false

    @Volatile private var forceSessionMonitoring = false
    @Volatile private var cachedPolicy = CachedBlockingPolicy()
    @Volatile private var cachedLauncherPkg: String? = null
    @Volatile private var cachedDialerPkg: String? = null
    @Volatile private var lastSystemPkgRefreshMs = 0L
    @Volatile private var cachedUsageMap: Map<String, Pair<Long, Int>> = emptyMap()
    @Volatile private var lastUsageRefreshMs = 0L
    @Volatile private var lastForegroundPackage: String? = null

    private val basePolicyFlow = combine(
        sessionRepository.currentSession,
        blockRuleRepository.observeAllRules(),
        appLimitRepository.observeAllLimits(),
        blockRuleRepository.observeAllSchedules(),
    ) { session, rules, limits, schedules ->
        CachedBlockingPolicy(
            session = session,
            rulesByPackage = rules.associateBy { it.packageName },
            limitsByPackage = limits.associateBy { it.packageName },
            schedules = schedules,
        )
    }

    private val reactivePolicyFlow = combine(
        basePolicyFlow,
        emergencyPassRepository.emergencyPass,
        appListRepository.getUserEssentials(),
        userPreferencesRepository.getStrictFocusModeEnabled(),
    ) { base, pass, essentials, isStrict ->
        base.copy(
            emergencyPass = pass,
            userEssentials = essentials,
            isStrictFocusMode = isStrict,
        )
    }

    /**
     * Observes active session AND always-blocked / schedule / daily-limit policies continuously,
     * keeping background monitoring running only when needed and display is unlocked.
     */
    fun observeAndMonitor() {
        synchronized(monitorLock) {
            if (policyMonitorStarted) return
            policyMonitorStarted = true
        }

        policyCollectorJob = scope.launch {
            launch {
                reactivePolicyFlow.collect { policy ->
                    cachedPolicy = policy
                    reconcileMonitoringStateLocked()
                }
            }
            launch {
                screenStateReceiver.isScreenInteractive.collect {
                    reconcileMonitoringStateLocked()
                }
            }
        }
    }

    fun startMonitoring() {
        synchronized(monitorLock) {
            forceSessionMonitoring = true
            ensurePolicyCollectorStartedLocked()
            reconcileMonitoringStateLocked()
        }
    }

    fun stopMonitoring() {
        synchronized(monitorLock) {
            forceSessionMonitoring = false
            reconcileMonitoringStateLocked()
        }
    }

    private fun ensurePolicyCollectorStartedLocked() {
        if (!policyMonitorStarted) {
            observeAndMonitor()
        }
    }

    private fun reconcileMonitoringStateLocked() {
        synchronized(monitorLock) {
            val needMonitoring = forceSessionMonitoring || cachedPolicy.requiresMonitoring
            val isUnlockedAndOn = screenStateReceiver.isScreenInteractive.value
            if (needMonitoring && isUnlockedAndOn) {
                if (detectionJob?.isActive != true) {
                    detectionJob = scope.launch { runDetectionLoop() }
                }
            } else {
                detectionJob?.cancel()
                detectionJob = null
                scope.launch { overlayManager.hideOverlay() }
            }
        }
    }

    private suspend fun CoroutineScope.runDetectionLoop() {
        while (isActive && screenStateReceiver.isScreenUnlockedAndInteractive()) {
            try {
                evaluateForegroundApp()
            } catch (e: CancellationException) {
                throw e
            } catch (e: SecurityException) {
                Log.w(TAG, "Permission revoked during foreground evaluation", e)
            } catch (e: IllegalStateException) {
                Log.w(TAG, "Invalid state during foreground evaluation", e)
            }
            delay(DETECTOR_POLL_INTERVAL_MS)
        }
        overlayManager.hideOverlay()
    }

    private suspend fun evaluateForegroundApp() {
        if (usageStatsManager == null) return

        val nowMs = clock.now()
        val nowElapsedMs = clock.elapsedRealtime()
        val foregroundPackage = getForegroundPackage(nowMs) ?: return
        if (foregroundPackage == context.packageName) {
            lastForegroundPackage = foregroundPackage
            overlayManager.hideOverlay()
            return
        }

        val packageSwitched = foregroundPackage != lastForegroundPackage
        lastForegroundPackage = foregroundPackage

        if (nowMs - lastSystemPkgRefreshMs >= SYSTEM_PKG_CACHE_TTL_MS || lastSystemPkgRefreshMs == 0L) {
            cachedLauncherPkg = resolveDefaultLauncherPackage()
            cachedDialerPkg = resolveDefaultDialerPackage()
            lastSystemPkgRefreshMs = nowMs
        }

        val policy = cachedPolicy
        val hasLimitsConfigured = policy.limitsByPackage.containsKey(foregroundPackage)
        if (hasLimitsConfigured && (packageSwitched || nowMs - lastUsageRefreshMs >= USAGE_CACHE_TTL_MS)) {
            cachedUsageMap = usageStatsReader.readTodayPackageUsageMap(nowMs)
            lastUsageRefreshMs = nowMs
        }

        val usageStats = cachedUsageMap[foregroundPackage]
        val localDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(nowMs), ZoneId.systemDefault())
        val signals = buildSignalsForPackage(
            packageName = foregroundPackage,
            nowMs = nowMs,
            nowElapsedMs = nowElapsedMs,
            dayOfWeek = localDateTime.dayOfWeek.value,
            minuteOfDay = localDateTime.hour * MINUTES_PER_HOUR + localDateTime.minute,
            policy = policy,
            consumedDurationTodayMs = usageStats?.first ?: 0L,
            launchCountToday = usageStats?.second ?: 0,
            isDefaultLauncher = foregroundPackage == cachedLauncherPkg,
            isDefaultDialer = foregroundPackage == cachedDialerPkg,
        )

        val decision = BlockingRulesEngine.evaluate(signals)
        when (decision) {
            is BlockingDecision.Block -> {
                overlayManager.showOverlay(
                    packageName = foregroundPackage,
                    decision = decision,
                    onEmergencyPass = { emergencyPassRepository.requestPass() },
                )
            }
            is BlockingDecision.Allow,
            is BlockingDecision.WarnNearLimit -> {
                overlayManager.hideOverlay()
            }
        }
    }

    internal fun buildSignalsForPackage(
        packageName: String,
        nowMs: Long,
        nowElapsedMs: Long,
        dayOfWeek: Int,
        minuteOfDay: Int,
        policy: CachedBlockingPolicy,
        consumedDurationTodayMs: Long,
        launchCountToday: Int,
        isDefaultLauncher: Boolean,
        isDefaultDialer: Boolean,
    ): BlockingSignals {
        val session = policy.session
        return BlockingSignals(
            packageName = packageName,
            nowEpochMs = nowMs,
            dayOfWeek = dayOfWeek,
            minuteOfDay = minuteOfDay,
            sessionState = session?.state ?: SessionState.IDLE,
            remainingSessionDurationMs = session?.remainingDurationMs(nowMs, nowElapsedMs),
            consumedDurationTodayMs = consumedDurationTodayMs,
            launchCountToday = launchCountToday,
            emergencyPass = policy.emergencyPass,
            isDefaultLauncher = isDefaultLauncher,
            isDefaultDialer = isDefaultDialer,
            userEssentials = policy.userEssentials,
            blockRule = policy.rulesByPackage[packageName],
            dailyLimit = policy.limitsByPackage[packageName],
            activeSchedules = policy.schedules,
            isStrictFocusMode = policy.isStrictFocusMode,
        )
    }

    private fun resolveDefaultLauncherPackage(): String? {
        return try {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            val resolveInfo = context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
            resolveInfo?.activityInfo?.packageName
        } catch (_: Exception) {
            null
        }
    }

    private fun resolveDefaultDialerPackage(): String? {
        return try {
            val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            telecomManager?.defaultDialerPackage
        } catch (_: Exception) {
            null
        }
    }

    private fun getForegroundPackage(nowMs: Long): String? {
        val manager = usageStatsManager
        var resolvedPackage: String? = null
        if (manager != null) {
            try {
                val usageEvents = manager.queryEvents(nowMs - USAGE_LOOKBACK_WINDOW_MS, nowMs)
                if (usageEvents != null) {
                    resolvedPackage = extractLastResumedPackage(usageEvents)
                }
            } catch (e: SecurityException) {
                Log.w(TAG, "Usage access denied while querying foreground events", e)
            } catch (e: IllegalStateException) {
                Log.w(TAG, "Failed to query usage events", e)
            }
        }
        return resolvedPackage
    }

    private fun extractLastResumedPackage(usageEvents: UsageEvents): String? {
        var lastResumedPackage: String? = null
        var lastResumedTime = 0L
        val event = UsageEvents.Event()
        while (usageEvents.hasNextEvent()) {
            usageEvents.getNextEvent(event)
            val isResumed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                event.eventType == UsageEvents.Event.ACTIVITY_RESUMED ||
                    event.eventType == 1 // MOVE_TO_FOREGROUND
            } else {
                event.eventType == 1 // MOVE_TO_FOREGROUND
            }
            if (isResumed && event.timeStamp >= lastResumedTime) {
                lastResumedTime = event.timeStamp
                lastResumedPackage = event.packageName
            }
        }
        return lastResumedPackage?.takeIf { it.isNotBlank() }
    }
}
