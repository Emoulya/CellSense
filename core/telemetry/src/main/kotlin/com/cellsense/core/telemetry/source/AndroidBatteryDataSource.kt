package com.cellsense.core.telemetry.source

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import com.cellsense.core.common.di.IoDispatcher
import com.cellsense.core.common.math.OemCurrentNormalizer
import com.cellsense.core.datastore.PreferencesDataSource
import com.cellsense.core.domain.repository.BatteryHardwareSource
import com.cellsense.core.model.BatterySnapshot
import com.cellsense.core.model.ChargeStatus
import com.cellsense.core.model.DeviceCalibration
import com.cellsense.core.model.PluggedType
import com.cellsense.core.model.ThermalCondition
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

@Singleton
class AndroidBatteryDataSource @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferencesDataSource: PreferencesDataSource,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : BatteryHardwareSource {

    private val batteryManager: BatteryManager? =
        context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
    private val powerManager: PowerManager? =
        context.getSystemService(Context.POWER_SERVICE) as? PowerManager

    private var lastChargeCounterUah: Long = -1L
    private var lastChargeCounterTimeMs: Long = 0L

    override fun observeLiveSnapshots(samplingIntervalMs: Flow<Long>): Flow<BatterySnapshot> {
        val rawTickFlow: Flow<Unit> = callbackFlow {
            trySend(Unit)

            val receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    trySend(Unit)
                }
            }
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_BATTERY_CHANGED)
                addAction(Intent.ACTION_POWER_CONNECTED)
                addAction(Intent.ACTION_POWER_DISCONNECTED)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
            }
            context.registerReceiver(receiver, filter)

            var currentInterval = 1_000L
            val intervalJob = launch {
                samplingIntervalMs.distinctUntilChanged().collect { interval ->
                    currentInterval = interval.coerceIn(500L, 60_000L)
                }
            }
            val tickerJob = launch {
                while (isActive) {
                    delay(currentInterval)
                    trySend(Unit)
                }
            }

            awaitClose {
                intervalJob.cancel()
                tickerJob.cancel()
                runCatching { context.unregisterReceiver(receiver) }
            }
        }

        return combine(rawTickFlow, preferencesDataSource.userPreferences) { _, prefs ->
            captureSnapshot(prefs.calibration)
        }.flowOn(ioDispatcher)
    }

    override suspend fun readCurrentSnapshot(): BatterySnapshot = withContext(ioDispatcher) {
        val prefs = preferencesDataSource.userPreferences.first()
        captureSnapshot(prefs.calibration)
    }

    @SuppressLint("PrivateApi")
    override suspend fun detectDesignCapacityMah(): Int? = withContext(ioDispatcher) {
        val fromProfile = runCatching {
            val clazz = Class.forName("com.android.internal.os.PowerProfile")
            val ctor = clazz.getConstructor(Context::class.java)
            val instance = ctor.newInstance(context)
            val method = clazz.getMethod("getBatteryCapacity")
            val value = (method.invoke(instance) as? Double)?.roundToInt()
            value?.takeIf { it in 500..20_000 }
        }.getOrNull()

        if (fromProfile != null) return@withContext fromProfile

        val snap = readCurrentSnapshot()
        if (snap.chargeCounterUah > 0L && snap.levelPercent in 90..100) {
            return@withContext ((snap.chargeCounterUah / 1_000.0) / (snap.levelPercent / 100.0))
                .roundToInt()
                .takeIf { it in 500..20_000 }
        }
        null
    }

    private fun captureSnapshot(calibration: DeviceCalibration): BatterySnapshot {
        val now = System.currentTimeMillis()
        val stickyIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))

        val rawLevel = stickyIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val rawScale = stickyIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100)?.takeIf { it > 0 } ?: 100
        val levelFromProp = batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            ?.takeIf { it in 0..100 }
        val levelPercent = when {
            rawLevel >= 0 -> ((rawLevel * 100f) / rawScale).roundToInt().coerceIn(0, 100)
            levelFromProp != null -> levelFromProp
            else -> 0
        }

        val rawVoltage = stickyIntent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
        val voltageMv = if (rawVoltage > 20_000) rawVoltage / 1_000 else rawVoltage

        val tempDeciC = stickyIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 250) ?: 250
        val statusInt = stickyIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
            ?: BatteryManager.BATTERY_STATUS_UNKNOWN
        val pluggedInt = stickyIntent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val healthInt = stickyIntent?.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_UNKNOWN)
            ?: BatteryManager.BATTERY_HEALTH_UNKNOWN
        val technology = stickyIntent?.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY)?.ifBlank { "Li-ion" } ?: "Li-ion"

        val hardwareCycles = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            stickyIntent?.getIntExtra(BatteryManager.EXTRA_CYCLE_COUNT, -1)?.takeIf { it >= 0 }
        } else {
            null
        }

        val chargeCounterUah = batteryManager
            ?.getLongProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
            ?.takeIf { it != Long.MIN_VALUE && it > 0L }
            ?: 0L

        val energyCounterNwh = batteryManager
            ?.getLongProperty(BatteryManager.BATTERY_PROPERTY_ENERGY_COUNTER)
            ?.takeIf { it != Long.MIN_VALUE && it > 0L }
            ?: 0L

        val rawCurrentNow = batteryManager
            ?.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
            ?: 0L

        val coulombRefUa = computeCoulombReferenceUa(chargeCounterUah, now)
        val status = mapStatus(statusInt)
        val isScreenOn = powerManager?.isInteractive ?: true

        val normalized = OemCurrentNormalizer.normalize(
            rawCurrentNow = rawCurrentNow,
            voltageMv = voltageMv,
            status = status,
            isScreenOn = isScreenOn,
            calibration = calibration,
            coulombDeltaReferenceUa = coulombRefUa,
            manufacturer = Build.MANUFACTURER.orEmpty(),
            levelPercent = levelPercent,
        )

        val systemChargeRemaining = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && status == ChargeStatus.CHARGING) {
            batteryManager?.computeChargeTimeRemaining()?.takeIf { it in 1L..MAX_SYSTEM_CHARGE_TIME_MS }
        } else {
            null
        }

        return BatterySnapshot(
            timestampMs = now,
            levelPercent = levelPercent,
            voltageMv = voltageMv,
            rawCurrentUa = rawCurrentNow,
            normalizedCurrentUa = normalized.currentUa,
            powerMw = normalized.powerMw,
            tempDeciC = tempDeciC,
            chargeCounterUah = chargeCounterUah,
            energyCounterNwh = energyCounterNwh,
            status = status,
            pluggedType = mapPlugged(pluggedInt),
            healthCondition = mapThermalCondition(healthInt),
            technology = technology,
            hardwareCycleCount = hardwareCycles,
            systemChargeTimeRemainingMs = systemChargeRemaining,
            isScreenOn = isScreenOn,
        )
    }

    private fun computeCoulombReferenceUa(chargeCounterUah: Long, nowMs: Long): Long? {
        if (chargeCounterUah <= 0L) return null
        val prevQ = lastChargeCounterUah
        val prevT = lastChargeCounterTimeMs
        lastChargeCounterUah = chargeCounterUah
        lastChargeCounterTimeMs = nowMs
        if (prevQ <= 0L || nowMs <= prevT) return null
        val dtHours = (nowMs - prevT) / 3_600_000.0
        if (dtHours < (10.0 / 3600.0)) return null
        val dqUah = chargeCounterUah - prevQ
        return if (dqUah != 0L) (dqUah / dtHours).toLong() else null
    }

    private fun mapStatus(status: Int): ChargeStatus = when (status) {
        BatteryManager.BATTERY_STATUS_CHARGING -> ChargeStatus.CHARGING
        BatteryManager.BATTERY_STATUS_DISCHARGING -> ChargeStatus.DISCHARGING
        BatteryManager.BATTERY_STATUS_FULL -> ChargeStatus.FULL
        BatteryManager.BATTERY_STATUS_NOT_CHARGING -> ChargeStatus.NOT_CHARGING
        else -> ChargeStatus.UNKNOWN
    }

    private fun mapPlugged(plugged: Int): PluggedType = when (plugged) {
        BatteryManager.BATTERY_PLUGGED_AC -> PluggedType.AC
        BatteryManager.BATTERY_PLUGGED_USB -> PluggedType.USB
        BatteryManager.BATTERY_PLUGGED_WIRELESS -> PluggedType.WIRELESS
        BatteryManager.BATTERY_PLUGGED_DOCK -> PluggedType.DOCK
        else -> PluggedType.NONE
    }

    private fun mapThermalCondition(health: Int): ThermalCondition = when (health) {
        BatteryManager.BATTERY_HEALTH_GOOD -> ThermalCondition.GOOD
        BatteryManager.BATTERY_HEALTH_COLD -> ThermalCondition.COLD
        BatteryManager.BATTERY_HEALTH_OVERHEAT -> ThermalCondition.OVERHEAT
        BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> ThermalCondition.OVER_VOLTAGE
        BatteryManager.BATTERY_HEALTH_DEAD -> ThermalCondition.DEAD
        BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> ThermalCondition.FAILURE
        else -> ThermalCondition.UNKNOWN
    }

    companion object {
        private const val MAX_SYSTEM_CHARGE_TIME_MS = 12 * 3_600_000L
    }
}
