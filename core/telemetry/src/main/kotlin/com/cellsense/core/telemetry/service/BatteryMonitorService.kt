package com.cellsense.core.telemetry.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.cellsense.core.common.di.IoDispatcher
import com.cellsense.core.datastore.PreferencesDataSource
import com.cellsense.core.domain.repository.BatteryHardwareSource
import com.cellsense.core.domain.repository.ForegroundAppSource
import com.cellsense.core.domain.repository.SessionRepository
import com.cellsense.core.domain.repository.UsageRepository
import com.cellsense.core.model.BatterySnapshot
import com.cellsense.core.model.TemperatureUnit
import com.cellsense.core.telemetry.R
import com.cellsense.core.telemetry.engine.SessionStateMachine
import com.cellsense.core.telemetry.engine.TelemetryWriteBuffer
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject
import kotlin.math.abs

@AndroidEntryPoint
class BatteryMonitorService : LifecycleService() {

    @Inject lateinit var hardwareSource: BatteryHardwareSource
    @Inject lateinit var foregroundAppSource: ForegroundAppSource
    @Inject lateinit var sessionRepository: SessionRepository
    @Inject lateinit var usageRepository: UsageRepository
    @Inject lateinit var preferencesDataSource: PreferencesDataSource
    @Inject lateinit var writeBuffer: TelemetryWriteBuffer
    @Inject lateinit var uiActivityMonitor: UiActivityTracker
    @Inject @IoDispatcher lateinit var ioDispatcher: CoroutineDispatcher

    private lateinit var notificationManager: NotificationManager
    private var lastNotificationUpdateMs = 0L

    override fun onCreate() {
        super.onCreate()
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        ensureNotificationChannel()
        startAsForeground(buildNotification(null, TemperatureUnit.CELSIUS))
        startTelemetryCollection()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        lifecycleScope.launch(ioDispatcher) {
            writeBuffer.flush()
            usageRepository.flushUsageBuffer()
        }
        super.onDestroy()
    }

    private fun startTelemetryCollection() {
        lifecycleScope.launch(ioDispatcher) {
            val prefs = preferencesDataSource.userPreferences.first()
            if (prefs.calibration.detectedDesignCapacityMah == null) {
                hardwareSource.detectDesignCapacityMah()?.let { detected ->
                    preferencesDataSource.setDetectedDesignCapacity(detected)
                }
            }

            val existingCharging = sessionRepository.getOngoingChargingSession()
            val existingDischarge = sessionRepository.getOngoingDischargeSession()
            val stateMachine = SessionStateMachine(
                initialChargingSession = existingCharging,
                initialDischargeSession = existingDischarge,
            )

            val intervalFlow = combine(
                uiActivityMonitor.isUiActive,
                uiActivityMonitor.isScreenInteractive,
            ) { uiActive, screenOn ->
                when {
                    uiActive -> 1_000L
                    screenOn -> 15_000L
                    else -> 60_000L
                }
            }.distinctUntilChanged()

            var lastSnapshot: BatterySnapshot? = null
            var lastSessionSaveMs = 0L
            var observedHistoryEpoch: Long? = null

            combine(
                hardwareSource.observeLiveSnapshots(intervalFlow),
                preferencesDataSource.userPreferences,
                sessionRepository.chargeHistoryEpoch,
            ) { snapshot, currentPrefs, historyEpoch ->
                Triple(snapshot, currentPrefs, historyEpoch)
            }.collect { (snapshot, currentPrefs, historyEpoch) ->
                if (observedHistoryEpoch == null) {
                    observedHistoryEpoch = historyEpoch
                } else if (historyEpoch != observedHistoryEpoch) {
                    observedHistoryEpoch = historyEpoch
                    stateMachine.clearOngoingChargingSession()
                }
                if (!currentPrefs.isBackgroundMonitorEnabled && !uiActivityMonitor.isUiActive.value) {
                    writeBuffer.flush()
                    usageRepository.flushUsageBuffer()
                    stopSelf()
                    return@collect
                }

                uiActivityMonitor.setScreenInteractive(snapshot.isScreenOn)
                val transition = stateMachine.onSnapshot(snapshot, currentPrefs.calibration)
                val forceFlush = lastSnapshot == null ||
                    lastSnapshot?.isActivelyCharging != snapshot.isActivelyCharging ||
                    lastSnapshot?.isScreenOn != snapshot.isScreenOn
                lastSnapshot = snapshot

                writeBuffer.append(snapshot, forceFlush = forceFlush)

                transition.closedChargingSession?.let { sessionRepository.saveChargingSession(it) }
                transition.closedDischargeSession?.let { sessionRepository.saveDischargeSession(it) }
                transition.healthMeasurement?.let { sessionRepository.saveHealthMeasurement(it) }

                val isNewSession = (transition.updatedChargingSession?.id == 0L) ||
                    (transition.updatedDischargeSession?.id == 0L)
                val shouldSaveOngoing = forceFlush ||
                    isNewSession ||
                    (snapshot.timestampMs - lastSessionSaveMs) >= 30_000L

                if (shouldSaveOngoing) {
                    lastSessionSaveMs = snapshot.timestampMs
                    transition.updatedChargingSession?.let { session ->
                        val savedId = sessionRepository.saveChargingSession(session)
                        if (session.id == 0L && savedId > 0L) {
                            stateMachine.attachChargingSessionId(savedId)
                        }
                    }
                    transition.updatedDischargeSession?.let { session ->
                        val savedId = sessionRepository.saveDischargeSession(session)
                        if (session.id == 0L && savedId > 0L) {
                            stateMachine.attachDischargeSessionId(savedId)
                        }
                    }
                }

                if (transition.intervalDeltaMs > 0L) {
                    val slices = foregroundAppSource.getForegroundSlices(
                        startMs = transition.intervalStartMs,
                        endMs = transition.intervalEndMs,
                        isScreenOn = transition.wasScreenOn,
                    ).map { slice ->
                        slice.copy(isDrainMeasured = transition.isDrainMeasured)
                    }
                    usageRepository.recordUsageSlices(
                        slices = slices,
                        totalDrainMah = transition.intervalDrainMah,
                        monitoredDeltaMs = transition.monitoredDeltaMs,
                    )
                    if (forceFlush) {
                        usageRepository.flushUsageBuffer()
                    }
                }

                if (forceFlush || (snapshot.timestampMs - lastNotificationUpdateMs) >= 15_000L) {
                    lastNotificationUpdateMs = snapshot.timestampMs
                    notificationManager.notify(
                        NOTIFICATION_ID,
                        buildNotification(snapshot, currentPrefs.temperatureUnit),
                    )
                }
            }
        }
    }

    private fun startAsForeground(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun ensureNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "CellSense Battery Telemetry",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Live battery electrical and thermal readout"
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }
        notificationManager.createNotificationChannel(channel)
    }

    private fun buildNotification(
        snapshot: BatterySnapshot?,
        tempUnit: TemperatureUnit,
    ): Notification {
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)?.apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = launchIntent?.let {
            PendingIntent.getActivity(
                this,
                0,
                it,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        val summaryText = if (snapshot == null) {
            "Initializing battery telemetry..."
        } else {
            val ma = snapshot.currentMa
            val maStr = when {
                ma > 0 -> "+$ma mA"
                ma < 0 -> "$ma mA"
                else -> "0 mA"
            }
            val wattsStr = String.format(Locale.US, "%.1f W", abs(snapshot.powerWatts))
            val tempValue = if (tempUnit == TemperatureUnit.FAHRENHEIT) {
                (snapshot.temperatureCelsius * 9f / 5f) + 32f
            } else {
                snapshot.temperatureCelsius
            }
            val unitSuffix = if (tempUnit == TemperatureUnit.FAHRENHEIT) "°F" else "°C"
            val tempStr = String.format(Locale.US, "%.1f %s", tempValue, unitSuffix)
            "${snapshot.levelPercent}% · $maStr · $wattsStr · $tempStr"
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_cellsense_stat)
            .setContentTitle("CellSense")
            .setContentText(summaryText)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .apply {
                if (pendingIntent != null) setContentIntent(pendingIntent)
            }
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "cellsense_telemetry_channel"
        private const val NOTIFICATION_ID = 1001
        const val ACTION_STOP = "com.cellsense.core.telemetry.ACTION_STOP"
    }
}
