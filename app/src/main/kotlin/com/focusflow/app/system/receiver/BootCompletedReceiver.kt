package com.focusflow.app.system.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.focusflow.app.system.service.FocusSessionService
import com.focusflow.core.domain.repository.FocusSessionRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Reconciles active persisted focus sessions when the device reboots, package updates, or the system clock shifts.
 */
@AndroidEntryPoint
class BootCompletedReceiver : BroadcastReceiver() {

    @Inject lateinit var focusSessionRepository: FocusSessionRepository

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action !in SUPPORTED_ACTIONS) return

        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                focusSessionRepository.reconcileActiveSessionAfterBootOrClockChange()
                val active = focusSessionRepository.currentSession.firstOrNull()
                val isRestartAction = action in SERVICE_RESTART_ACTIONS
                if (active?.state?.isActive == true && isRestartAction) {
                    val serviceIntent = Intent(context, FocusSessionService::class.java).apply {
                        this.action = FocusSessionService.ACTION_START
                    }
                    runCatching {
                        ContextCompat.startForegroundService(context, serviceIntent)
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private val SERVICE_RESTART_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
        )
        private val SUPPORTED_ACTIONS = SERVICE_RESTART_ACTIONS + setOf(
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
        )
    }
}
