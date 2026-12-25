package com.focusflow.core.data.repository

import com.focusflow.core.common.time.Clock
import com.focusflow.core.data.local.dao.FocusSessionDao
import com.focusflow.core.data.local.dao.UsageDao
import com.focusflow.core.data.local.entity.AppUsageEntity
import com.focusflow.core.data.local.entity.DailyUsageEntity
import com.focusflow.core.data.local.entity.FocusSessionEntity
import com.focusflow.core.data.local.entity.UserEssentialAppEntity
import com.focusflow.core.data.usage.AndroidUsageStatsReader
import com.focusflow.core.data.usage.RawDailyUsage
import com.focusflow.core.domain.usage.model.AppUsageSummary
import com.focusflow.core.domain.usage.repository.AppListRepository
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class OfflineUsageStatsRepositoryTest {

    private class FakeUsageDao : UsageDao {
        val dailyFlow = MutableStateFlow<Map<Long, DailyUsageEntity>>(emptyMap())
        val appUsageFlow = MutableStateFlow<List<AppUsageEntity>>(emptyList())
        val essentialsFlow = MutableStateFlow<List<UserEssentialAppEntity>>(emptyList())

        override fun observeDailyUsage(epochDay: Long): Flow<DailyUsageEntity?> =
            flowOf(dailyFlow.value[epochDay])

        override fun observeDateRangeUsage(startEpochDay: Long, endEpochDay: Long): Flow<List<DailyUsageEntity>> =
            flowOf(dailyFlow.value.values.filter { it.epochDay in startEpochDay..endEpochDay })

        override suspend fun insertDailyUsage(entity: DailyUsageEntity) {
            dailyFlow.value = dailyFlow.value + (entity.epochDay to entity)
        }

        override fun observeAppUsagesForDay(epochDay: Long): Flow<List<AppUsageEntity>> =
            flowOf(appUsageFlow.value.filter { it.epochDay == epochDay })

        override fun observeAppUsagesForDateRange(startEpochDay: Long, endEpochDay: Long): Flow<List<AppUsageEntity>> =
            flowOf(appUsageFlow.value.filter { it.epochDay in startEpochDay..endEpochDay })

        override suspend fun insertAppUsages(entities: List<AppUsageEntity>) {
            appUsageFlow.value = entities
        }

        override fun observeUserEssentials(): Flow<List<UserEssentialAppEntity>> = essentialsFlow
        override suspend fun insertUserEssential(entity: UserEssentialAppEntity) {}
        override suspend fun deleteUserEssential(packageName: String) {}
    }

    @Test
    fun refreshUsageForDay_persistsWithInjectedClock_andObserveRangeAggregatesApps() = runBlocking {
        val dao = FakeUsageDao()
        val sessionDao = mockk<FocusSessionDao>(relaxed = true) {
            every { observeFocusDurationBetween(any(), any()) } returns flowOf(1_800_000L)
        }
        val usageReader = mockk<AndroidUsageStatsReader>()
        every { usageReader.readUsageForDay(20_000L, setOf("com.essential.app")) } returns RawDailyUsage(
            totalScreenTimeMs = 3_000_000L,
            unlockCount = 14,
            appSummaries = listOf(
                AppUsageSummary("com.social.app", "Social", 1_800_000L, 4, 5_000L, false),
                AppUsageSummary("com.video.app", "Video", 1_200_000L, 2, 6_000L, false),
            ),
        )
        val appListRepo = mockk<AppListRepository> {
            every { getUserEssentials() } returns flowOf(setOf("com.essential.app"))
        }
        val clock = object : Clock {
            override fun now(): Long = 1_750_000_000_000L
        }

        val repo = OfflineUsageStatsRepository(
            usageDao = dao,
            focusSessionDao = sessionDao,
            usageReader = usageReader,
            appListRepository = appListRepo,
            clock = clock,
        )

        repo.refreshUsageForDay(20_000L)

        assertEquals(1_750_000_000_000L, dao.dailyFlow.value[20_000L]?.updatedAtEpochMs)
        val stats = repo.observeRangeUsage(20_000L, 20_000L).first()
        assertEquals(3_000_000L, stats.totalScreenTimeMs)
        assertEquals(1_800_000L, stats.totalFocusTimeMs)
        assertEquals(14, stats.unlockCount)
        assertEquals(2, stats.topApps.size)
        assertEquals("com.social.app", stats.topApps.first().packageName)
    }
}
