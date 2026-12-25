package com.focusflow.core.data.repository

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.focusflow.core.domain.repository.UserPreferencesRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.userPreferencesDataStore by preferencesDataStore(name = "user_preferences")

private const val DEFAULT_WEEKLY_GOAL_HOURS = 16
private const val DEFAULT_REMINDERS_ENABLED = true
private const val DEFAULT_APPEARANCE_THEME = "Light"
private const val DEFAULT_STRICT_FOCUS_MODE = false

@Singleton
class OfflineUserPreferencesRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) : UserPreferencesRepository {

    override fun getWeeklyGoalHours(): Flow<Int> =
        context.userPreferencesDataStore.data.map { prefs ->
            prefs[KEY_WEEKLY_GOAL_HOURS] ?: DEFAULT_WEEKLY_GOAL_HOURS
        }

    override suspend fun setWeeklyGoalHours(hours: Int) {
        context.userPreferencesDataStore.edit { prefs ->
            prefs[KEY_WEEKLY_GOAL_HOURS] = hours
        }
    }

    override fun getRemindersEnabled(): Flow<Boolean> =
        context.userPreferencesDataStore.data.map { prefs ->
            prefs[KEY_REMINDERS_ENABLED] ?: DEFAULT_REMINDERS_ENABLED
        }

    override suspend fun setRemindersEnabled(enabled: Boolean) {
        context.userPreferencesDataStore.edit { prefs ->
            prefs[KEY_REMINDERS_ENABLED] = enabled
        }
    }

    override fun getStrictFocusModeEnabled(): Flow<Boolean> =
        context.userPreferencesDataStore.data.map { prefs ->
            prefs[KEY_STRICT_FOCUS_MODE] ?: DEFAULT_STRICT_FOCUS_MODE
        }

    override suspend fun setStrictFocusModeEnabled(enabled: Boolean) {
        context.userPreferencesDataStore.edit { prefs ->
            prefs[KEY_STRICT_FOCUS_MODE] = enabled
        }
    }

    override fun getAppearanceTheme(): Flow<String> =
        context.userPreferencesDataStore.data.map { prefs ->
            prefs[KEY_APPEARANCE_THEME] ?: DEFAULT_APPEARANCE_THEME
        }

    override suspend fun setAppearanceTheme(theme: String) {
        context.userPreferencesDataStore.edit { prefs ->
            prefs[KEY_APPEARANCE_THEME] = theme
        }
    }

    override suspend fun getLastSignedInUid(): String? =
        context.userPreferencesDataStore.data.first()[KEY_LAST_SIGNED_IN_UID]

    override suspend fun setLastSignedInUid(uid: String?) {
        context.userPreferencesDataStore.edit { prefs ->
            if (uid.isNullOrBlank()) {
                prefs.remove(KEY_LAST_SIGNED_IN_UID)
            } else {
                prefs[KEY_LAST_SIGNED_IN_UID] = uid
            }
        }
    }

    override suspend fun clearAccountScopedPreferences(resetAll: Boolean) {
        context.userPreferencesDataStore.edit { prefs ->
            if (resetAll) {
                prefs.clear()
            } else {
                prefs.remove(KEY_LAST_SIGNED_IN_UID)
                prefs.remove(KEY_STRICT_FOCUS_MODE)
                prefs.remove(KEY_WEEKLY_GOAL_HOURS)
                prefs.remove(KEY_REMINDERS_ENABLED)
            }
        }
    }

    override fun getAccessibilityDisclosureAcceptedAtEpochMs(): Flow<Long> =
        context.userPreferencesDataStore.data.map { prefs ->
            prefs[KEY_ACCESSIBILITY_DISCLOSURE_ACCEPTED_AT] ?: 0L
        }

    override suspend fun setAccessibilityDisclosureAcceptedAtEpochMs(epochMs: Long) {
        context.userPreferencesDataStore.edit { prefs ->
            prefs[KEY_ACCESSIBILITY_DISCLOSURE_ACCEPTED_AT] = epochMs.coerceAtLeast(0L)
        }
    }

    override fun hasCompletedOnboarding(): Flow<Boolean> =
        context.userPreferencesDataStore.data.map { prefs ->
            prefs[KEY_ONBOARDING_COMPLETED] ?: false
        }

    override suspend fun setOnboardingCompleted(completed: Boolean) {
        context.userPreferencesDataStore.edit { prefs ->
            prefs[KEY_ONBOARDING_COMPLETED] = completed
        }
    }

    private companion object {
        val KEY_WEEKLY_GOAL_HOURS = intPreferencesKey("weekly_goal_hours")
        val KEY_REMINDERS_ENABLED = booleanPreferencesKey("reminders_enabled")
        val KEY_APPEARANCE_THEME = stringPreferencesKey("appearance_theme")
        val KEY_STRICT_FOCUS_MODE = booleanPreferencesKey("strict_focus_mode_enabled")
        val KEY_LAST_SIGNED_IN_UID = stringPreferencesKey("last_signed_in_uid")
        val KEY_ACCESSIBILITY_DISCLOSURE_ACCEPTED_AT = longPreferencesKey("accessibility_disclosure_accepted_at")
        val KEY_ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
    }
}
