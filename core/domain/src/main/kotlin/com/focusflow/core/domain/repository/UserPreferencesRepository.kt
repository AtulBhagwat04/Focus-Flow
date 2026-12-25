package com.focusflow.core.domain.repository

import kotlinx.coroutines.flow.Flow

/**
 * Access and modification of user application preferences and goals.
 *
 * Persisted locally so that settings such as the weekly focus goal are
 * preserved across app launches and shared reactively across features.
 */
interface UserPreferencesRepository {

    /**
     * Observes the target weekly focus goal in hours (default 16).
     */
    fun getWeeklyGoalHours(): Flow<Int>

    /**
     * Updates the target weekly focus goal in hours.
     */
    suspend fun setWeeklyGoalHours(hours: Int)

    /**
     * Observes whether focus session reminders are enabled.
     */
    fun getRemindersEnabled(): Flow<Boolean>

    /**
     * Updates the focus session reminder setting.
     */
    suspend fun setRemindersEnabled(enabled: Boolean)

    /**
     * Observes whether Strict Focus Mode is enabled.
     *
     * When enabled, the user can only stay inside FocusFlow during an active focus session.
     * All other apps are blocked.
     * When disabled (selective mode), only explicitly selected apps are blocked.
     */
    fun getStrictFocusModeEnabled(): Flow<Boolean>

    /**
     * Enables or disables Strict Focus Mode.
     */
    suspend fun setStrictFocusModeEnabled(enabled: Boolean)

    /**
     * Observes the active appearance theme name.
     */
    fun getAppearanceTheme(): Flow<String>

    /**
     * Updates the active appearance theme name.
     */
    suspend fun setAppearanceTheme(theme: String)

    /**
     * Returns the UID of the last authenticated user whose local data is stored on this device.
     */
    suspend fun getLastSignedInUid(): String? = null

    /**
     * Persists the UID of the currently active authenticated user (or null when signed out).
     */
    suspend fun setLastSignedInUid(uid: String?) {}

    /**
     * Clears account-scoped preferences during sign-out or account deletion.
     */
    suspend fun clearAccountScopedPreferences(resetAll: Boolean = false) {}

    /**
     * Observes the timestamp when the user acknowledged the prominent Accessibility disclosure (0L if never).
     */
    fun getAccessibilityDisclosureAcceptedAtEpochMs(): Flow<Long> = kotlinx.coroutines.flow.flowOf(0L)

    /**
     * Records the timestamp when the user confirmed the prominent Accessibility disclosure dialog.
     */
    suspend fun setAccessibilityDisclosureAcceptedAtEpochMs(epochMs: Long) {}

    /**
     * Observes whether onboarding has been completed or explicitly skipped on this device.
     */
    fun hasCompletedOnboarding(): Flow<Boolean> = kotlinx.coroutines.flow.flowOf(false)

    /**
     * Persists completion state for the first-run onboarding flow.
     */
    suspend fun setOnboardingCompleted(completed: Boolean) {}
}
