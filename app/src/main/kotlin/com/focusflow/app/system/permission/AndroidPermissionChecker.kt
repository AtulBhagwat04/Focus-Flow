package com.focusflow.app.system.permission

import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import com.focusflow.app.system.accessibility.FocusAccessibilityService
import com.focusflow.core.domain.permission.AppPermission
import com.focusflow.core.domain.permission.PermissionState
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Android implementation for checking system permission states.
 * Handles Android 8 through 16/17 compatibility.
 */
@Singleton
class AndroidPermissionChecker @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    /**
     * Checks the current state of a given [AppPermission].
     */
    fun checkPermission(permission: AppPermission): PermissionState {
        return when (permission) {
            AppPermission.USAGE_ACCESS -> checkUsageAccess()
            AppPermission.OVERLAY -> checkOverlay()
            AppPermission.NOTIFICATIONS -> checkNotifications()
            AppPermission.BATTERY_OPTIMIZATION -> checkBatteryOptimization()
            AppPermission.ACCESSIBILITY -> checkAccessibility()
        }
    }

    /**
     * Checks all permissions and returns a mapped result.
     */
    fun checkAll(): Map<AppPermission, PermissionState> {
        return AppPermission.entries.associateWith { checkPermission(it) }
    }

    /**
     * Pure specification of a settings navigation target, decoupled from Android framework stubs for unit testing.
     */
    internal data class SettingIntentSpec(
        val action: String,
        val dataUriString: String? = null,
        val extras: Map<String, String> = emptyMap(),
    )

    internal fun buildSettingIntentSpec(permission: AppPermission): SettingIntentSpec {
        return when (permission) {
            AppPermission.USAGE_ACCESS -> SettingIntentSpec(
                action = Settings.ACTION_USAGE_ACCESS_SETTINGS,
            )
            AppPermission.OVERLAY -> SettingIntentSpec(
                action = Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                dataUriString = "package:${context.packageName}",
            )
            AppPermission.NOTIFICATIONS -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    SettingIntentSpec(
                        action = Settings.ACTION_APP_NOTIFICATION_SETTINGS,
                        extras = mapOf(Settings.EXTRA_APP_PACKAGE to context.packageName),
                    )
                } else {
                    SettingIntentSpec(
                        action = Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        dataUriString = "package:${context.packageName}",
                    )
                }
            }
            AppPermission.BATTERY_OPTIMIZATION -> SettingIntentSpec(
                action = Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS,
            )
            AppPermission.ACCESSIBILITY -> SettingIntentSpec(
                action = Settings.ACTION_ACCESSIBILITY_SETTINGS,
                extras = mapOf(
                    "extra_accessibility_service" to
                        "${context.packageName}/${FocusAccessibilityService::class.java.name}",
                ),
            )
        }
    }

    /**
     * Creates an Intent to navigate the user directly to the relevant system settings screen.
     */
    fun createSettingIntent(permission: AppPermission): Intent {
        val spec = buildSettingIntentSpec(permission)
        val uri = spec.dataUriString?.let(Uri::parse)
        return Intent(spec.action, uri).apply {
            spec.extras.forEach { (key, value) -> putExtra(key, value) }
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
    }

    /**
     * Creates an Intent to open the app's system App Info page.
     */
    fun createAppDetailsIntent(): Intent {
        return Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}"),
        ).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
    }

    private fun checkUsageAccess(): PermissionState {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
            ?: return PermissionState.Denied
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName,
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName,
            )
        }
        return if (mode == AppOpsManager.MODE_ALLOWED) PermissionState.Granted else PermissionState.Denied
    }

    private fun checkOverlay(): PermissionState {
        return if (Settings.canDrawOverlays(context)) {
            PermissionState.Granted
        } else {
            PermissionState.Denied
        }
    }

    private fun checkNotifications(): PermissionState {
        return if (NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            PermissionState.Granted
        } else {
            PermissionState.Denied
        }
    }

    private fun checkBatteryOptimization(): PermissionState {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            ?: return PermissionState.NotRequired
        return if (powerManager.isIgnoringBatteryOptimizations(context.packageName)) {
            PermissionState.Granted
        } else {
            PermissionState.Denied
        }
    }

    private fun checkAccessibility(): PermissionState {
        val enabledServices = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ) ?: return PermissionState.Denied

        val isEnabled = isAccessibilityServiceEnabledInSetting(
            enabledServices = enabledServices,
            packageName = context.packageName,
            serviceClassName = FocusAccessibilityService::class.java.name,
        )
        return if (isEnabled) PermissionState.Granted else PermissionState.Denied
    }

    internal companion object {
        fun isAccessibilityServiceEnabledInSetting(
            enabledServices: String?,
            packageName: String,
            serviceClassName: String,
        ): Boolean {
            if (enabledServices.isNullOrBlank()) return false
            val shortName = if (serviceClassName.startsWith(packageName)) {
                serviceClassName.removePrefix(packageName)
            } else {
                serviceClassName
            }
            val expectedFull = "$packageName/$serviceClassName"
            val expectedShort = "$packageName/$shortName"
            val entries = enabledServices.split(':')
            return entries.any { entry ->
                val trimmed = entry.trim()
                trimmed == expectedFull || trimmed == expectedShort
            }
        }
    }
}
