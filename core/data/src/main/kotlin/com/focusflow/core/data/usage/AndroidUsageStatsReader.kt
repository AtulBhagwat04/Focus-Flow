package com.focusflow.core.data.usage

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.focusflow.core.common.time.Clock
import com.focusflow.core.domain.safelist.SafeListPolicy
import com.focusflow.core.domain.usage.model.AppUsageSummary
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Raw usage metrics extracted from Android's [UsageStatsManager].
 */
data class RawDailyUsage(
    val totalScreenTimeMs: Long,
    val unlockCount: Int,
    val appSummaries: List<AppUsageSummary>,
)

internal enum class AppEventKind {
    RESUMED,
    PAUSED,
    KEYGUARD_HIDDEN,
    SCREEN_INTERACTIVE,
}

internal data class UsageEventRecord(
    val packageName: String?,
    val timestampMs: Long,
    val kind: AppEventKind,
)

internal data class PackageUsageStatsRaw(
    val foregroundMs: Long,
    val launchCount: Int,
    val lastTimeUsedMs: Long,
)

internal data class AggregatedDayUsage(
    val unlockCount: Int,
    val packages: Map<String, PackageUsageStatsRaw>,
)

/**
 * Pure Kotlin aggregator clamping app foreground sessions strictly within `[windowStartMs, windowEndMs]`
 * to eliminate cumulative multi-day `INTERVAL_DAILY` bucket overlap.
 */
internal object UsageEventAggregator {

    fun aggregateWindow(
        events: List<UsageEventRecord>,
        windowStartMs: Long,
        windowEndMs: Long,
    ): AggregatedDayUsage {
        if (windowEndMs <= windowStartMs) {
            return AggregatedDayUsage(unlockCount = 0, packages = emptyMap())
        }

        val durations = mutableMapOf<String, Long>()
        val launches = mutableMapOf<String, Int>()
        val lastUsed = mutableMapOf<String, Long>()
        val activeStartByPkg = mutableMapOf<String, Long>()
        var rawUnlockSignals = 0

        for (record in events.sortedBy { it.timestampMs }) {
            val ts = record.timestampMs
            when (record.kind) {
                AppEventKind.KEYGUARD_HIDDEN,
                AppEventKind.SCREEN_INTERACTIVE -> {
                    if (ts in windowStartMs..windowEndMs) {
                        rawUnlockSignals++
                    }
                }
                AppEventKind.RESUMED -> {
                    val pkg = record.packageName?.takeIf { it.isNotBlank() } ?: continue
                    val clampedTs = ts.coerceIn(windowStartMs, windowEndMs)
                    if (!activeStartByPkg.containsKey(pkg)) {
                        activeStartByPkg[pkg] = clampedTs
                        if (ts in windowStartMs..windowEndMs) {
                            launches[pkg] = (launches[pkg] ?: 0) + 1
                        }
                    }
                    lastUsed[pkg] = maxOf(lastUsed[pkg] ?: 0L, clampedTs)
                }
                AppEventKind.PAUSED -> {
                    val pkg = record.packageName?.takeIf { it.isNotBlank() } ?: continue
                    val clampedTs = ts.coerceIn(windowStartMs, windowEndMs)
                    val startedAt = activeStartByPkg.remove(pkg)
                    if (startedAt != null && clampedTs > startedAt) {
                        durations[pkg] = (durations[pkg] ?: 0L) + (clampedTs - startedAt)
                    } else if (startedAt == null && ts > windowStartMs && durations[pkg] == null) {
                        // App was already in foreground across windowStartMs boundary before first event
                        durations[pkg] = (clampedTs - windowStartMs).coerceAtLeast(0L)
                    }
                    lastUsed[pkg] = maxOf(lastUsed[pkg] ?: 0L, clampedTs)
                }
            }
        }

        // Close still-active apps up to windowEndMs
        for ((pkg, startedAt) in activeStartByPkg) {
            if (windowEndMs > startedAt) {
                durations[pkg] = (durations[pkg] ?: 0L) + (windowEndMs - startedAt)
                lastUsed[pkg] = maxOf(lastUsed[pkg] ?: 0L, windowEndMs)
            }
        }

        val allPackages = (durations.keys + launches.keys + lastUsed.keys)
        val merged = buildMap {
            for (pkg in allPackages) {
                val fgMs = (durations[pkg] ?: 0L).coerceAtLeast(0L)
                val count = (launches[pkg] ?: 0).coerceAtLeast(0)
                val last = (lastUsed[pkg] ?: 0L).coerceAtLeast(0L)
                if (fgMs > 0L || count > 0) {
                    put(pkg, PackageUsageStatsRaw(foregroundMs = fgMs, launchCount = count, lastTimeUsedMs = last))
                }
            }
        }

        return AggregatedDayUsage(
            unlockCount = (rawUnlockSignals / 2).coerceAtLeast(0),
            packages = merged,
        )
    }
}

/**
 * Reads device usage events directly from [UsageStatsManager] with strict day-boundary interval clamping.
 */
@Singleton
class AndroidUsageStatsReader @Inject constructor(
    @ApplicationContext private val context: Context,
    private val clock: Clock,
) {

    private val usageStatsManager = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
    private val packageManager: PackageManager = context.packageManager

    /**
     * Reads usage metrics for a given epoch day.
     */
    fun readUsageForDay(epochDay: Long, userEssentials: Set<String> = emptySet()): RawDailyUsage {
        if (usageStatsManager == null) {
            return RawDailyUsage(totalScreenTimeMs = 0L, unlockCount = 0, appSummaries = emptyList())
        }

        val zoneId = ZoneId.systemDefault()
        val date = LocalDate.ofEpochDay(epochDay)
        val startOfDayMs = date.atStartOfDay(zoneId).toInstant().toEpochMilli()
        val endOfDayMs = date.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
        val nowMs = clock.now()
        val actualEndMs = minOf(endOfDayMs, nowMs)

        if (actualEndMs <= startOfDayMs) {
            return RawDailyUsage(totalScreenTimeMs = 0L, unlockCount = 0, appSummaries = emptyList())
        }

        val aggregated = queryAndAggregateWindow(startOfDayMs, actualEndMs)
        val ownPackages = SafeListPolicy.OWN_PACKAGE_NAMES + context.packageName

        val summaries = aggregated.packages
            .filterValues { it.foregroundMs > 0L }
            .map { (pkg, raw) ->
                val label = try {
                    val appInfo = packageManager.getApplicationInfo(pkg, 0)
                    packageManager.getApplicationLabel(appInfo).toString()
                } catch (_: Exception) {
                    pkg
                }
                val isSafe = SafeListPolicy.isSafeListed(
                    packageName = pkg,
                    userEssentials = userEssentials,
                    ownPackageNames = ownPackages,
                )
                AppUsageSummary(
                    packageName = pkg,
                    appName = label,
                    totalTimeForegroundMs = raw.foregroundMs,
                    launchCount = raw.launchCount.coerceAtLeast(1),
                    lastTimeUsedEpochMs = raw.lastTimeUsedMs,
                    isSafeListed = isSafe,
                )
            }
            .sortedByDescending { it.totalTimeForegroundMs }

        val totalScreenTimeMs = summaries.sumOf { it.totalTimeForegroundMs }

        return RawDailyUsage(
            totalScreenTimeMs = totalScreenTimeMs,
            unlockCount = aggregated.unlockCount,
            appSummaries = summaries,
        )
    }

    /**
     * Reads today's per-package foreground duration (ms) and launch count map for real-time limit enforcement.
     */
    fun readTodayPackageUsageMap(nowMs: Long = clock.now()): Map<String, Pair<Long, Int>> {
        if (usageStatsManager == null) return emptyMap()
        val zoneId = ZoneId.systemDefault()
        val startOfDayMs = LocalDate.ofEpochDay(
            java.time.Instant.ofEpochMilli(nowMs).atZone(zoneId).toLocalDate().toEpochDay(),
        ).atStartOfDay(zoneId).toInstant().toEpochMilli()
        if (nowMs <= startOfDayMs) return emptyMap()

        val aggregated = queryAndAggregateWindow(startOfDayMs, nowMs)
        return aggregated.packages.mapValues { (_, stats) ->
            stats.foregroundMs to stats.launchCount
        }
    }

    private fun queryAndAggregateWindow(startMs: Long, endMs: Long): AggregatedDayUsage {
        val manager = usageStatsManager ?: return AggregatedDayUsage(0, emptyMap())
        val records = mutableListOf<UsageEventRecord>()

        try {
            val events = manager.queryEvents(startMs, endMs) ?: return AggregatedDayUsage(0, emptyMap())
            val event = UsageEvents.Event()
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                val kind = mapEventType(event.eventType) ?: continue
                records += UsageEventRecord(
                    packageName = event.packageName,
                    timestampMs = event.timeStamp,
                    kind = kind,
                )
            }
        } catch (_: Exception) {
            return AggregatedDayUsage(0, emptyMap())
        }

        return UsageEventAggregator.aggregateWindow(records, startMs, endMs)
    }

    private fun mapEventType(eventType: Int): AppEventKind? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            when (eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> return AppEventKind.RESUMED
                UsageEvents.Event.ACTIVITY_PAUSED,
                UsageEvents.Event.ACTIVITY_STOPPED -> return AppEventKind.PAUSED
            }
        }
        return when (eventType) {
            1 -> AppEventKind.RESUMED // MOVE_TO_FOREGROUND
            2 -> AppEventKind.PAUSED  // MOVE_TO_BACKGROUND
            UsageEvents.Event.KEYGUARD_HIDDEN -> AppEventKind.KEYGUARD_HIDDEN
            UsageEvents.Event.SCREEN_INTERACTIVE -> AppEventKind.SCREEN_INTERACTIVE
            else -> null
        }
    }
}
