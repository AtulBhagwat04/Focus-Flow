package com.focusflow.app.system.blocking

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Monitors screen interactive and keyguard states to pause blocking evaluation when display is off
 * or the device is locked.
 */
@Singleton
class ScreenStateReceiver @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    private val keyguardManager = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager

    private val _isScreenInteractive = MutableStateFlow(computeUnlockedInteractiveState())
    val isScreenInteractive: StateFlow<Boolean> = _isScreenInteractive.asStateFlow()

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> _isScreenInteractive.value = false
                Intent.ACTION_SCREEN_ON -> _isScreenInteractive.value = computeUnlockedInteractiveState()
                Intent.ACTION_USER_PRESENT -> _isScreenInteractive.value = powerManager?.isInteractive != false
            }
        }
    }

    init {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    fun isScreenUnlockedAndInteractive(): Boolean {
        val state = computeUnlockedInteractiveState()
        _isScreenInteractive.value = state
        return state
    }

    private fun computeUnlockedInteractiveState(): Boolean {
        val interactive = powerManager?.isInteractive != false
        val locked = keyguardManager?.isKeyguardLocked == true || keyguardManager?.isDeviceLocked == true
        return interactive && !locked
    }
}
