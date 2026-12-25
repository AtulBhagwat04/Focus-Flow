package com.focusflow.core.data.social

import com.focusflow.core.common.dispatcher.DispatcherProvider
import com.focusflow.core.data.local.dao.SocialDao
import com.focusflow.core.data.local.entity.LeaderboardEntryEntity
import com.focusflow.core.domain.auth.repository.AuthRepository
import com.focusflow.core.domain.social.model.LeaderboardEntry
import com.focusflow.core.domain.social.model.LeaderboardScope
import com.focusflow.core.domain.social.repository.LeaderboardRepository
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.Calendar
import javax.inject.Inject
import javax.inject.Singleton

private const val MAX_LEADERBOARD_ENTRIES = 50L

@Singleton
class FirestoreLeaderboardRepository @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val socialDao: SocialDao,
    private val authRepository: AuthRepository,
    private val dispatcherProvider: DispatcherProvider,
) : LeaderboardRepository {

    private fun getCurrentWeekId(): String {
        val calendar = Calendar.getInstance()
        val year = calendar.get(Calendar.YEAR)
        val week = calendar.get(Calendar.WEEK_OF_YEAR)
        return "${year}_W${week}"
    }

    override fun getWeeklyLeaderboard(scope: LeaderboardScope): Flow<List<LeaderboardEntry>> = callbackFlow {
        val localJob = launch(dispatcherProvider.io) {
            socialDao.getLeaderboard(scope.name).collect { entities ->
                trySend(entities.map { it.toDomain() })
            }
        }

        val weekId = getCurrentWeekId()
        val currentUserId = authRepository.currentUser.value?.id

        val listener = firestore.collection("leaderboards")
            .document("${scope.name.lowercase()}_$weekId")
            .collection("entries")
            .orderBy("totalFocusMinutes", Query.Direction.DESCENDING)
            .limit(MAX_LEADERBOARD_ENTRIES)
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) return@addSnapshotListener
                val entries = snapshot.documents.mapIndexed { index, doc ->
                    val userId = doc.id
                    val displayName = doc.getString("displayName") ?: "Focus Achiever"
                    val focusMinutes = (doc.getLong("totalFocusMinutes") ?: 0L).coerceAtLeast(0L)
                    val streakDays = (doc.getLong("streakDays")?.toInt() ?: 0).coerceAtLeast(0)
                    val xp = (doc.getLong("xp") ?: 0L).coerceAtLeast(0L)

                    LeaderboardEntryEntity(
                        id = "${scope.name}_$userId",
                        scope = scope.name,
                        userId = userId,
                        displayName = displayName,
                        rank = index + 1,
                        totalFocusMinutes = focusMinutes,
                        streakDays = streakDays,
                        xp = xp,
                        isCurrentUser = userId == currentUserId,
                    )
                }

                launch(dispatcherProvider.io) {
                    socialDao.clearLeaderboard(scope.name)
                    if (entries.isNotEmpty()) {
                        socialDao.insertLeaderboard(entries)
                    }
                }
            }

        awaitClose {
            localJob.cancel()
            listener.remove()
        }
    }

    override suspend fun refreshLeaderboard(scope: LeaderboardScope): Result<Unit> = runCatching {
        val weekId = getCurrentWeekId()
        val currentUserId = authRepository.currentUser.value?.id
        val snapshot = firestore.collection("leaderboards")
            .document("${scope.name.lowercase()}_$weekId")
            .collection("entries")
            .orderBy("totalFocusMinutes", Query.Direction.DESCENDING)
            .limit(MAX_LEADERBOARD_ENTRIES)
            .get()
            .await()

        val entries = snapshot.documents.mapIndexed { index, doc ->
            val userId = doc.id
            val displayName = doc.getString("displayName") ?: "Focus Achiever"
            val focusMinutes = (doc.getLong("totalFocusMinutes") ?: 0L).coerceAtLeast(0L)
            val streakDays = (doc.getLong("streakDays")?.toInt() ?: 0).coerceAtLeast(0)
            val xp = (doc.getLong("xp") ?: 0L).coerceAtLeast(0L)

            LeaderboardEntryEntity(
                id = "${scope.name}_$userId",
                scope = scope.name,
                userId = userId,
                displayName = displayName,
                rank = index + 1,
                totalFocusMinutes = focusMinutes,
                streakDays = streakDays,
                xp = xp,
                isCurrentUser = userId == currentUserId,
            )
        }
        socialDao.clearLeaderboard(scope.name)
        if (entries.isNotEmpty()) {
            socialDao.insertLeaderboard(entries)
        }
    }

    private fun LeaderboardEntryEntity.toDomain() = LeaderboardEntry(
        userId = userId,
        displayName = displayName,
        rank = rank,
        totalFocusMinutes = totalFocusMinutes,
        streakDays = streakDays,
        xp = xp,
        isCurrentUser = isCurrentUser,
    )
}
