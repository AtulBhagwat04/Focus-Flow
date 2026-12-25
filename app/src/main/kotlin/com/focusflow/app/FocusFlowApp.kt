package com.focusflow.app

import android.app.Application
import android.os.StrictMode
import com.focusflow.app.system.blocking.ForegroundAppDetector
import com.focusflow.app.system.service.FocusSessionServiceManager
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class FocusFlowApp : Application() {

    @Inject
    lateinit var focusSessionServiceManager: FocusSessionServiceManager

    @Inject
    lateinit var foregroundAppDetector: ForegroundAppDetector

    override fun onCreate() {
        super.onCreate()

        focusSessionServiceManager.startObserving()
        foregroundAppDetector.observeAndMonitor()

        if (BuildConfig.DEBUG) {
            StrictMode.setThreadPolicy(
                StrictMode.ThreadPolicy.Builder()
                    .detectAll()
                    .penaltyLog()
                    .build()
            )
            StrictMode.setVmPolicy(
                StrictMode.VmPolicy.Builder()
                    .detectAll()
                    .penaltyLog()
                    .build()
            )
        }
    }
}
