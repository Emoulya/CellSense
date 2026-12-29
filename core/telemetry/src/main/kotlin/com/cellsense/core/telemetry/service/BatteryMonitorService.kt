package com.cellsense.core.telemetry.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.cellsense.core.common.di.ApplicationScope
import com.cellsense.core.common.di.IoDispatcher
import com.cellsense.core.datastore.PreferencesDataSource
import com.cellsense.core.domain.repository.BatteryHardwareSource
import com.cellsense.core.domain.repository.ForegroundAppSource
import com.cellsense.core.domain.repository.SessionRepository
import com.cellsense.core.domain.repository.UsageRepository
import com.cellsense.core.domain.repository.WidgetRefresher
import com.cellsense.core.model.AppLanguage
import com.cellsense.core.model.BatterySnapshot
import com.cellsense.core.model.TemperatureUnit
import com.cellsense.core.model.UserPreferences
import com.cellsense.core.telemetry.R
import com.cellsense.core.telemetry.engine.SessionStateMachine
import com.cellsense.core.telemetry.engine.TelemetryWriteBuffer
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
    @Inject lateinit var widgetRefresher: WidgetRefresher
    @Inject @IoDispatcher lateinit var ioDispatcher: CoroutineDispatcher
    @Inject @ApplicationScope lateinit var applicationScope: CoroutineScope

    private lateinit var notificationManager: NotificationManager
    private var lastNotificationUpdateMs = 0L

    override fun onCreate() {
        super.onCreate()
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        ensureNotificationChannel()
        startAsForeground(buildNotification(null, TemperatureUnit.CELSIUS, AppLanguage.fromSystemDefault()))
        startTelemetryCollection()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        return START_STICKY
    }

    override fun onDestroy() {
        applicationScope.launch(ioDispatcher) {
            withContext(NonCancellable) {
                runCatching { writeBuffer.flush() }
                    .onFailure { Log.w(TAG, "Final telemetry buffer flush failed", it) }
                runCatching { usageRepository.flushUsageBuffer() }
                    .onFailure { Log.w(TAG, "Final usage buffer flush failed", it) }
            }
        }
        super.onDestroy()
    }

    private fun startTelemetryCollection() {
        lifecycleScope.launch(ioDispatcher) {
            val prefs = try {
                preferencesDataSource.userPreferences.first()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Failed to read initial user preferences", e)
                UserPreferences()
            }
            if (prefs.calibration.detectedDesignCapacityMah == null) {
                runCatching {
                    hardwareSource.detectDesignCapacityMah()?.let { detected ->
                        preferencesDataSource.setDetectedDesignCapacity(detected)
                    }
                }.onFailure { Log.w(TAG, "Design capacity detection failed", it) }
            }

            val existingCharging = runCatching { sessionRepository.getOngoingChargingSession() }.getOrNull()
            val existingDischarge = runCatching { sessionRepository.getOngoingDischargeSession() }.getOrNull()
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
            }.retryWhen { cause, _ ->
                if (cause is CancellationException) {
                    false
                } else {
                    Log.w(TAG, "Telemetry stream failed, retrying", cause)
                    delay(5_000L)
                    true
                }
            }.collect { (snapshot, currentPrefs, historyEpoch) ->
                try {
                    if (observedHistoryEpoch == null) {
                        observedHistoryEpoch = historyEpoch
                    } else if (historyEpoch != observedHistoryEpoch) {
                        observedHistoryEpoch = historyEpoch
                        stateMachine.clearOngoingChargingSession()
                    }

                    uiActivityMonitor.setScreenInteractive(snapshot.isScreenOn)
                    val transition = stateMachine.onSnapshot(snapshot, currentPrefs.calibration)
                    val forceFlush = lastSnapshot == null ||
                        lastSnapshot?.isActivelyCharging != snapshot.isActivelyCharging ||
                        lastSnapshot?.isScreenOn != snapshot.isScreenOn
                    lastSnapshot = snapshot

                    try {
                        writeBuffer.append(snapshot, forceFlush = forceFlush)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w(TAG, "Telemetry buffer append failed", e)
                    }

                    transition.closedChargingSession?.let { sessionRepository.saveChargingSession(it) }
                    transition.closedDischargeSession?.let { sessionRepository.saveDischargeSession(it) }
                    transition.healthMeasurement?.let { sessionRepository.saveHealthMeasurement(it) }

                    val clockMs = if (snapshot.elapsedRealtimeMs > 0L) snapshot.elapsedRealtimeMs else snapshot.timestampMs
                    val isNewSession = (transition.updatedChargingSession?.id == 0L) ||
                        (transition.updatedDischargeSession?.id == 0L)
                    val shouldSaveOngoing = forceFlush ||
                        isNewSession ||
                        (clockMs - lastSessionSaveMs) >= 30_000L ||
                        clockMs < lastSessionSaveMs

                    if (shouldSaveOngoing) {
                        lastSessionSaveMs = clockMs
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

                    if (forceFlush || (clockMs - lastNotificationUpdateMs) >= 15_000L || clockMs < lastNotificationUpdateMs) {
                        lastNotificationUpdateMs = clockMs
                        notificationManager.notify(
                            NOTIFICATION_ID,
                            buildNotification(snapshot, currentPrefs.temperatureUnit, currentPrefs.language),
                        )
                    }

                    val forceWidget = forceFlush ||
                        transition.closedChargingSession != null ||
                        transition.closedDischargeSession != null ||
                        transition.healthMeasurement != null
                    runCatching {
                        widgetRefresher.onTelemetrySnapshot(snapshot = snapshot, force = forceWidget)
                    }.onFailure { Log.w(TAG, "Widget refresh failed", it) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Telemetry tick failed", e)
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
            getString(R.string.telemetry_notif_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.telemetry_notif_channel_desc)
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }
        notificationManager.createNotificationChannel(channel)
    }

    private fun localizedNotificationContext(language: AppLanguage): Context {
        val tag = if (language == AppLanguage.INDONESIAN) "in" else "en"
        val config = Configuration(resources.configuration)
        config.setLocale(Locale.forLanguageTag(tag))
        return createConfigurationContext(config)
    }

    private fun buildNotification(
        snapshot: BatterySnapshot?,
        tempUnit: TemperatureUnit,
        language: AppLanguage,
    ): Notification {
        val lCtx = localizedNotificationContext(language)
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
            lCtx.getString(R.string.telemetry_notif_initializing)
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
        private const val TAG = "BatteryMonitorService"
        private const val CHANNEL_ID = "cellsense_telemetry_channel"
        private const val NOTIFICATION_ID = 1001
    }
}
