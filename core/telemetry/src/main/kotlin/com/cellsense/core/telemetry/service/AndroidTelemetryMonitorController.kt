package com.cellsense.core.telemetry.service

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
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

    override fun setUiActive(isActive: Boolean) {
        uiActivityTracker.setUiActive(isActive)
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
