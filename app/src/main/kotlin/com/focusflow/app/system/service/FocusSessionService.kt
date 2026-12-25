package com.focusflow.app.system.service

import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import com.focusflow.app.system.blocking.ForegroundAppDetector
import com.focusflow.app.system.notification.FocusNotificationManager
import com.focusflow.core.common.time.Clock
import com.focusflow.core.domain.audio.AmbientAudioPlayer
import com.focusflow.core.domain.model.FocusSession
import com.focusflow.core.domain.model.SessionState
import com.focusflow.core.domain.repository.FocusSessionRepository
import com.focusflow.core.domain.repository.UserPreferencesRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Foreground service hosting the active focus session.
 *
 * Rules:
 * - Single authoritative driver of session countdown auto-completion, foreground notification updates,
 *   ambient sound lifecycle, and foreground app blocking monitor.
 * - Complies with Android 14+ foreground service type declarations (specialUse + mediaPlayback).
 */
@AndroidEntryPoint
class FocusSessionService : Service() {

    @Inject lateinit var focusSessionRepository: FocusSessionRepository
    @Inject lateinit var clock: Clock
    @Inject lateinit var notificationManager: FocusNotificationManager
    @Inject lateinit var ambientAudioPlayer: AmbientAudioPlayer
    @Inject lateinit var foregroundAppDetector: ForegroundAppDetector
    @Inject lateinit var userPreferencesRepository: UserPreferencesRepository

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var tickerJob: Job? = null
    private var isForegroundActive = false

    override fun onCreate() {
        super.onCreate()
        serviceScope.launch {
            focusSessionRepository.reconcileActiveSessionAfterBootOrClockChange()
            observeSession()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PAUSE -> serviceScope.launch {
                val isStrict = userPreferencesRepository.getStrictFocusModeEnabled().first()
                if (!isStrict) {
                    focusSessionRepository.pauseSession()
                }
            }
            ACTION_RESUME -> serviceScope.launch { focusSessionRepository.resumeSession() }
            ACTION_STOP -> serviceScope.launch {
                val isStrict = userPreferencesRepository.getStrictFocusModeEnabled().first()
                val session = focusSessionRepository.currentSession.first() ?: run {
                    handleNoActiveSession()
                    return@launch
                }
                val isTargetReached = session.isTargetReached(clock.now(), clock.elapsedRealtime())
                if (isStrict && !isTargetReached) {
                    return@launch
                }
                if (isTargetReached) {
                    focusSessionRepository.completeSession()
                } else {
                    focusSessionRepository.abortSession()
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private suspend fun observeSession() {
        focusSessionRepository.currentSession.collectLatest { session ->
            if (session != null && session.state.isActive) {
                handleActiveSession(session)
            } else {
                handleNoActiveSession()
            }
        }
    }

    private suspend fun handleActiveSession(session: FocusSession) {
        val isStrict = userPreferencesRepository.getStrictFocusModeEnabled().first()
        val nowEpoch = clock.now()
        val nowElapsed = clock.elapsedRealtime()
        val notification = notificationManager.buildNotification(
            session = session,
            currentEpochMs = nowEpoch,
            currentElapsedMs = nowElapsed,
            isStrictFocusMode = isStrict,
        )
        if (!isForegroundActive) {
            val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE or
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            } else {
                0
            }
            ServiceCompat.startForeground(
                this@FocusSessionService,
                FocusNotificationManager.NOTIFICATION_ID,
                notification,
                serviceType,
            )
            isForegroundActive = true
        } else {
            val systemNotificationManager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            systemNotificationManager.notify(FocusNotificationManager.NOTIFICATION_ID, notification)
        }

        if (session.state == SessionState.RUNNING) {
            startTicker(session)
            foregroundAppDetector.startMonitoring()
        } else {
            stopTicker()
            ambientAudioPlayer.pause()
            foregroundAppDetector.stopMonitoring()
        }
    }

    private fun handleNoActiveSession() {
        stopTicker()
        ambientAudioPlayer.stop()
        foregroundAppDetector.stopMonitoring()
        if (isForegroundActive) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            isForegroundActive = false
        }
        stopSelf()
    }

    private fun startTicker(session: FocusSession) {
        tickerJob?.cancel()
        tickerJob = serviceScope.launch {
            val systemNotificationManager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            val isStrict = userPreferencesRepository.getStrictFocusModeEnabled().first()
            while (isActive) {
                delay(TICK_INTERVAL_MS)
                val currentNow = clock.now()
                val currentElapsed = clock.elapsedRealtime()
                if (session.isTargetReached(currentNow, currentElapsed)) {
                    focusSessionRepository.completeSession()
                    break
                }
                val updatedNotification = notificationManager.buildNotification(
                    session = session,
                    currentEpochMs = currentNow,
                    currentElapsedMs = currentElapsed,
                    isStrictFocusMode = isStrict,
                )
                systemNotificationManager.notify(FocusNotificationManager.NOTIFICATION_ID, updatedNotification)
            }
        }
    }

    private fun stopTicker() {
        tickerJob?.cancel()
        tickerJob = null
    }

    override fun onDestroy() {
        super.onDestroy()
        stopTicker()
        foregroundAppDetector.stopMonitoring()
        ambientAudioPlayer.release()
        serviceScope.cancel()
    }

    companion object {
        const val ACTION_START = "com.focusflow.action.START"
        const val ACTION_PAUSE = "com.focusflow.action.PAUSE"
        const val ACTION_RESUME = "com.focusflow.action.RESUME"
        const val ACTION_STOP = "com.focusflow.action.STOP"

        private const val TICK_INTERVAL_MS = 1000L
    }
}
