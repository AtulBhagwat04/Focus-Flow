package com.focusflow.core.data.auth

import android.app.NotificationManager
import android.content.Context
import androidx.work.WorkManager
import com.focusflow.core.common.dispatcher.DispatcherProvider
import com.focusflow.core.data.local.FocusFlowDatabase
import com.focusflow.core.domain.repository.UserPreferencesRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

private const val SYNC_WORK_NAME = "focus_flow_cloud_sync"

/**
 * Coordinates complete local isolation when switching accounts, signing out, or deleting an account.
 */
interface AccountCleanupCoordinator {
    suspend fun getLastActiveUid(): String?
    suspend fun recordActiveUser(uid: String?)
    suspend fun clearAccountScopedData(resetAllPreferences: Boolean)
}

@Singleton
class RoomAccountCleanupCoordinator internal constructor(
    @ApplicationContext private val context: Context,
    private val database: FocusFlowDatabase,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val dispatcherProvider: DispatcherProvider,
    private val workCanceller: (Context, String) -> Unit,
) : AccountCleanupCoordinator {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        database: FocusFlowDatabase,
        userPreferencesRepository: UserPreferencesRepository,
        dispatcherProvider: DispatcherProvider,
    ) : this(
        context = context,
        database = database,
        userPreferencesRepository = userPreferencesRepository,
        dispatcherProvider = dispatcherProvider,
        workCanceller = { appContext, workName ->
            WorkManager.getInstance(appContext).cancelUniqueWork(workName)
        },
    )

    override suspend fun getLastActiveUid(): String? =
        userPreferencesRepository.getLastSignedInUid()

    override suspend fun recordActiveUser(uid: String?) {
        userPreferencesRepository.setLastSignedInUid(uid)
    }

    override suspend fun clearAccountScopedData(resetAllPreferences: Boolean) {
        withContext(dispatcherProvider.io) {
            runCatching {
                workCanceller(context, SYNC_WORK_NAME)
            }
            runCatching {
                val notificationManager =
                    context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                notificationManager?.cancelAll()
            }
            database.accountCleanupDao().clearAllUserScopedData()
            userPreferencesRepository.clearAccountScopedPreferences(resetAll = resetAllPreferences)
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class AccountCleanupModule {
    @Binds
    @Singleton
    abstract fun bindAccountCleanupCoordinator(
        impl: RoomAccountCleanupCoordinator,
    ): AccountCleanupCoordinator
}
