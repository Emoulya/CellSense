package com.cellsense.core.telemetry.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.cellsense.core.common.di.ApplicationScope
import com.cellsense.core.datastore.PreferencesDataSource
import com.cellsense.core.domain.repository.TelemetryMonitorController
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class BootCompletedReceiver : BroadcastReceiver() {

    @Inject lateinit var preferencesDataSource: PreferencesDataSource
    @Inject lateinit var monitorController: TelemetryMonitorController
    @Inject @ApplicationScope lateinit var applicationScope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val pendingResult = goAsync()
        applicationScope.launch {
            try {
                val prefs = preferencesDataSource.userPreferences.first()
                if (prefs.isBackgroundMonitorEnabled) {
                    monitorController.syncMonitoringPreference(true)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
