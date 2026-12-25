package com.focusflow.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.focusflow.core.common.time.Clock
import com.focusflow.core.domain.auth.model.UserProfile
import com.focusflow.core.domain.auth.repository.AuthRepository
import com.focusflow.core.domain.model.FocusSession
import com.focusflow.core.domain.model.SessionMode
import com.focusflow.core.domain.model.SessionState
import com.focusflow.core.domain.repository.FocusSessionRepository
import com.focusflow.core.domain.repository.UserPreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import javax.inject.Inject

private const val TICK_INTERVAL_MS = 1_000L
private const val MILLIS_PER_MINUTE = 60_000L

enum class FocusMode {
    WORK,
    STUDY,
    PERSONAL,
}

/**
 * UI state for the Home screen.
 *
 * Immutable data class representing the complete screen state.
 */
data class HomeUiState(
    val isLoading: Boolean = false,
    val title: String = "FocusFlow",
    val subtitle: String = "M1 Foundation ✓",
    val initializedAtEpochMs: Long = 0L,
    val selectedMode: FocusMode = FocusMode.WORK,
    val todayFocusTimeMinutes: Int = 0,
    val currentStreakDays: Int = 0,
    val selectedDurationMinutes: Int = 25,
    val availableDurations: List<Int> = listOf(25, 50, 90),
    val weeklyFocusFormatted: String = "0m",
    val weeklyGoalPercent: Int = 0,
    val weeklyDailyHours: List<Pair<String, Float>> = listOf(
        "Mon" to 0f,
        "Tue" to 0f,
        "Wed" to 0f,
        "Thu" to 0f,
        "Fri" to 0f,
        "Sat" to 0f,
        "Sun" to 0f,
    ),
    val greeting: String = "Good Morning ☀️",
    val quote: String = "A focused mind can achieve anything.",
    val activeSession: FocusSession? = null,
    val isSessionActive: Boolean = false,
    val isSessionRunning: Boolean = false,
    val isSessionPaused: Boolean = false,
    val sessionRemainingMs: Long = 0L,
    val sessionElapsedMs: Long = 0L,
    val sessionProgress: Float = 0f,
) {
    val formattedSessionTime: String
        get() {
            val totalSeconds = (sessionRemainingMs / 1000L).coerceAtLeast(0L)
            val minutes = totalSeconds / 60L
            val seconds = totalSeconds % 60L
            val hours = minutes / 60L
            return if (hours > 0) {
                String.format(Locale.getDefault(), "%d:%02d:%02d", hours, minutes % 60L, seconds)
            } else {
                String.format(Locale.getDefault(), "%02d:%02d", minutes, seconds)
            }
        }
}

private data class HomeStaticInputs(
    val session: FocusSession?,
    val completedSessions: List<FocusSession>,
    val weeklyGoalHours: Int,
    val profile: UserProfile?,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val focusSessionRepository: FocusSessionRepository,
    private val clock: Clock,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val authRepository: AuthRepository,
) : ViewModel() {

    private val initializedAtEpochMs = clock.now()
    private val selectedModeFlow = MutableStateFlow(FocusMode.WORK)
    private val selectedDurationFlow = MutableStateFlow(25)

    private val runningTickFlow: Flow<Unit> = focusSessionRepository.currentSession
        .map { it?.state == SessionState.RUNNING }
        .distinctUntilChanged()
        .flatMapLatest { running ->
            if (!running) {
                flowOf(Unit)
            } else {
                flow {
                    emit(Unit)
                    while (currentCoroutineContext().isActive) {
                        delay(TICK_INTERVAL_MS)
                        emit(Unit)
                    }
                }
            }
        }

    private val inputsFlow = combine(
        focusSessionRepository.currentSession,
        focusSessionRepository.observeAllCompletedSessions(),
        userPreferencesRepository.getWeeklyGoalHours(),
        authRepository.userProfile,
    ) { session, completedSessions, weeklyGoal, profile ->
        HomeStaticInputs(session, completedSessions, weeklyGoal, profile)
    }

    val uiState: StateFlow<HomeUiState> = combine(
        inputsFlow,
        selectedModeFlow,
        selectedDurationFlow,
        runningTickFlow,
    ) { inputs, selectedMode, selectedDuration, _ ->
        val now = clock.now()
        val elapsedClock = clock.elapsedRealtime()
        val session = inputs.session
        val isRunning = session?.state == SessionState.RUNNING
        val isPaused = session?.state == SessionState.PAUSED
        val isActive = session?.state?.isActive == true
        val elapsed = session?.elapsedDurationMs(now, elapsedClock) ?: 0L
        val remaining = session?.remainingDurationMs(now, elapsedClock) ?: 0L
        val progress = session?.progressFraction(now, elapsedClock) ?: 0f

        val sessionMinutes = session?.let { s ->
            when (val mode = s.mode) {
                is SessionMode.Pomodoro -> (mode.workDurationMs / MILLIS_PER_MINUTE).toInt()
                is SessionMode.Custom -> (mode.durationMs / MILLIS_PER_MINUTE).toInt()
                else -> null
            }
        }

        val stats = calculateWeeklyStats(
            now = now,
            elapsedClock = elapsedClock,
            completedSessions = inputs.completedSessions,
            activeSession = session,
            weeklyGoalHours = inputs.weeklyGoalHours,
            userProfile = inputs.profile,
        )

        HomeUiState(
            isLoading = false,
            initializedAtEpochMs = initializedAtEpochMs,
            selectedMode = selectedMode,
            selectedDurationMinutes = sessionMinutes ?: selectedDuration,
            weeklyFocusFormatted = stats.weeklyFocusFormatted,
            weeklyGoalPercent = stats.weeklyGoalPercent,
            weeklyDailyHours = stats.weeklyDailyHours,
            todayFocusTimeMinutes = stats.todayFocusTimeMinutes,
            currentStreakDays = stats.currentStreakDays,
            greeting = stats.greeting,
            quote = stats.quote,
            activeSession = session,
            isSessionActive = isActive,
            isSessionRunning = isRunning,
            isSessionPaused = isPaused,
            sessionRemainingMs = remaining,
            sessionElapsedMs = elapsed,
            sessionProgress = progress,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(),
        initialValue = HomeUiState(initializedAtEpochMs = initializedAtEpochMs),
    )

    private fun calculateWeeklyStats(
        now: Long,
        elapsedClock: Long,
        completedSessions: List<FocusSession>,
        activeSession: FocusSession?,
        weeklyGoalHours: Int,
        userProfile: UserProfile?,
    ): DynamicWeeklyStats {
        val zoneId = ZoneId.systemDefault()
        val today = LocalDate.ofInstant(Instant.ofEpochMilli(now), zoneId)
        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val startOfWeekMs = monday.atStartOfDay(zoneId).toInstant().toEpochMilli()
        val endOfWeekMs = monday.plusWeeks(1).atStartOfDay(zoneId).toInstant().toEpochMilli()

        val thisWeekSessions = completedSessions.filter {
            it.startedAtEpochMs in startOfWeekMs until endOfWeekMs
        }

        val dayLabels = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
        var totalWeekMs = 0L
        var todayFocusMs = 0L

        val dailyHours = (0L..6L).map { dayOffset ->
            val date = monday.plusDays(dayOffset)
            val dayStartMs = date.atStartOfDay(zoneId).toInstant().toEpochMilli()
            val dayEndMs = date.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()

            var dayMs = thisWeekSessions
                .filter { it.startedAtEpochMs in dayStartMs until dayEndMs }
                .sumOf { s ->
                    s.elapsedDurationMs(now, elapsedClock).coerceAtLeast(0L)
                }

            if (date == today && activeSession != null && activeSession.state.isActive) {
                dayMs += activeSession.elapsedDurationMs(now, elapsedClock).coerceAtLeast(0L)
            }

            if (date == today) {
                todayFocusMs = dayMs
            }
            totalWeekMs += dayMs

            val hours = dayMs.toFloat() / (1000f * 60f * 60f)
            dayLabels[dayOffset.toInt()] to hours
        }

        val totalWeekMinutes = totalWeekMs / MILLIS_PER_MINUTE
        val weeklyHours = totalWeekMinutes / 60L
        val weeklyMins = totalWeekMinutes % 60L
        val weeklyFocusFormatted = when {
            weeklyHours > 0L && weeklyMins > 0L -> "${weeklyHours}h ${weeklyMins}m"
            weeklyHours > 0L -> "${weeklyHours}h"
            weeklyMins > 0L -> "${weeklyMins}m"
            totalWeekMs > 0L -> "<1m"
            else -> "0m"
        }

        val targetGoalMinutes = (weeklyGoalHours * 60).coerceAtLeast(1)
        val weeklyGoalPercent = ((totalWeekMinutes.toFloat() / targetGoalMinutes.toFloat()) * 100)
            .toInt()
            .coerceIn(0, 100)

        val todayFocusTimeMinutes = if (todayFocusMs > 0L && todayFocusMs < MILLIS_PER_MINUTE) {
            1
        } else {
            (todayFocusMs / MILLIS_PER_MINUTE).toInt()
        }

        val sessionDates = completedSessions.map {
            LocalDate.ofInstant(Instant.ofEpochMilli(it.startedAtEpochMs), zoneId)
        }.toSet()

        var streak = 0
        var checkDate = when {
            sessionDates.contains(today) -> today
            sessionDates.contains(today.minusDays(1)) -> today.minusDays(1)
            else -> null
        }

        while (checkDate != null && sessionDates.contains(checkDate)) {
            streak++
            checkDate = checkDate.minusDays(1)
        }

        val currentStreakDays = maxOf(streak, userProfile?.currentStreakDays ?: 0)

        val hour = LocalTime.ofInstant(Instant.ofEpochMilli(now), zoneId).hour
        val greeting = when (hour) {
            in 5..11 -> "Good Morning ☀️"
            in 12..16 -> "Good Afternoon ☀️"
            in 17..21 -> "Good Evening 🌙"
            else -> "Good Night 🌙"
        }

        val quotes = listOf(
            "A focused mind can achieve anything.",
            "Small daily disciplines lead to massive long-term results.",
            "Deep work is the superpower of the modern age.",
            "Your focus determines your reality.",
            "Energy flows where attention goes.",
            "Simplicity is the prerequisite for focus.",
            "Great acts are made up of small daily efforts.",
        )
        val quoteIndex = (today.toEpochDay() % quotes.size).toInt().let { if (it < 0) it + quotes.size else it }
        val quote = quotes[quoteIndex]

        return DynamicWeeklyStats(
            weeklyFocusFormatted = weeklyFocusFormatted,
            weeklyGoalPercent = weeklyGoalPercent,
            weeklyDailyHours = dailyHours,
            todayFocusTimeMinutes = todayFocusTimeMinutes,
            currentStreakDays = currentStreakDays,
            greeting = greeting,
            quote = quote,
        )
    }

    fun selectMode(mode: FocusMode) {
        selectedModeFlow.value = mode
    }

    fun selectDuration(minutes: Int) {
        if (uiState.value.isSessionActive) return
        val clamped = minutes.coerceIn(1, 720)
        selectedDurationFlow.value = clamped
    }

    fun startFocus(customMinutes: Int? = null) {
        viewModelScope.launch {
            val minutes = (customMinutes ?: selectedDurationFlow.value).coerceIn(1, 720)
            val durationMs = minutes * MILLIS_PER_MINUTE
            val mode = if (minutes == 25) {
                SessionMode.Pomodoro(workDurationMs = durationMs)
            } else {
                SessionMode.Custom(durationMs)
            }
            if (customMinutes != null) {
                selectedDurationFlow.value = minutes
            }
            focusSessionRepository.startSession(mode = mode)
        }
    }

    fun pauseFocus() {
        viewModelScope.launch {
            val isStrict = userPreferencesRepository.getStrictFocusModeEnabled().first()
            if (isStrict) return@launch
            focusSessionRepository.pauseSession()
        }
    }

    fun resumeFocus() {
        viewModelScope.launch {
            focusSessionRepository.resumeSession()
        }
    }

    fun stopFocus() {
        viewModelScope.launch {
            val isStrict = userPreferencesRepository.getStrictFocusModeEnabled().first()
            val session = focusSessionRepository.currentSession.first()
            if (isStrict && session != null && !session.isTargetReached(clock.now(), clock.elapsedRealtime())) {
                return@launch
            }
            focusSessionRepository.completeSession() ?: focusSessionRepository.abortSession()
        }
    }

    fun completeFocus() {
        viewModelScope.launch {
            focusSessionRepository.completeSession()
        }
    }
}

private data class DynamicWeeklyStats(
    val weeklyFocusFormatted: String,
    val weeklyGoalPercent: Int,
    val weeklyDailyHours: List<Pair<String, Float>>,
    val todayFocusTimeMinutes: Int,
    val currentStreakDays: Int,
    val greeting: String,
    val quote: String,
)
