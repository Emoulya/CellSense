package com.cellsense.core.telemetry.service

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.cellsense.core.domain.repository.TelemetryMonitorController
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class UiActivityTracker @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager

    val isUiActive: StateFlow<Boolean> field = MutableStateFlow(false)
    val isScreenInteractive: StateFlow<Boolean> field = MutableStateFlow(powerManager?.isInteractive ?: true)

    fun setUiActive(active: Boolean) {
        isUiActive.value = active
        isScreenInteractive.value = powerManager?.isInteractive ?: true
    }

    fun setScreenInteractive(interactive: Boolean) {
        isScreenInteractive.value = interactive
    }
}

@Singleton
class AndroidTelemetryMonitorController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val uiActivityTracker: UiActivityTracker,
) : TelemetryMonitorController {

    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    private val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager

    override fun setUiActive(isActive: Boolean) {
        uiActivityTracker.setUiActive(isActive)
    }

    override fun isIgnoringBatteryOptimizations(): Boolean =
        powerManager?.isIgnoringBatteryOptimizations(context.packageName) ?: true

    override fun hasNotificationPermission(): Boolean {
        val notificationsEnabled = notificationManager?.areNotificationsEnabled() ?: true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            return granted && notificationsEnabled
        }
        return notificationsEnabled
    }

    override fun syncMonitoringPreference(enabled: Boolean) {
        val intent = Intent(context, BatteryMonitorService::class.java)
        if (enabled) {
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        } else {
            runCatching { context.stopService(intent) }
        }
    }
}
