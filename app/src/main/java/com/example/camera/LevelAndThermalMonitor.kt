package com.example.camera

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sqrt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Monitors real device sensors and hardware health:
 * 1) Electronic Horizon Level (Gravity / Accelerometer)
 * 2) Android Thermal Status API (API 29+) + Battery temperature fallback
 * 3) Available internal storage via StatFs
 */
class LevelAndThermalMonitor(private val context: Context) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager

    private val _levelState = MutableStateFlow(LevelState())
    val levelState: StateFlow<LevelState> = _levelState.asStateFlow()

    private val _thermalLevel = MutableStateFlow(ThermalLevel.NOMINAL)
    val thermalLevel: StateFlow<ThermalLevel> = _thermalLevel.asStateFlow()

    private val _batteryTempC = MutableStateFlow(0f)
    val batteryTempC: StateFlow<Float> = _batteryTempC.asStateFlow()

    private val _storageInfo = MutableStateFlow(StorageInfo())
    val storageInfo: StateFlow<StorageInfo> = _storageInfo.asStateFlow()

    private var smoothedRoll = 0f
    private var smoothedPitch = 0f
    private var thermalListener: Any? = null

    fun start() {
        refreshStorage()
        refreshBatteryTemp()

        val sensor = sensorManager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (sensor != null) {
            sensorManager?.registerListener(this, sensor, SensorManager.SENSOR_DELAY_UI)
        }

        val pm = powerManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && pm != null) {
            updateFromPowerStatus(pm.currentThermalStatus)
            val listener = PowerManager.OnThermalStatusChangedListener { status ->
                updateFromPowerStatus(status)
                refreshBatteryTemp()
            }
            thermalListener = listener
            runCatching { pm.addThermalStatusListener(listener) }
        }
    }

    fun stop() {
        sensorManager?.unregisterListener(this)
        val pm = powerManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && pm != null) {
            (thermalListener as? PowerManager.OnThermalStatusChangedListener)?.let {
                runCatching { pm.removeThermalStatusListener(it) }
            }
            thermalListener = null
        }
    }

    fun refreshStorage() {
        runCatching {
            val path = Environment.getExternalStorageDirectory()
            val stat = StatFs(path.path)
            _storageInfo.value = StorageInfo(
                availableBytes = stat.availableBytes,
                totalBytes = stat.totalBytes
            )
        }
    }

    fun refreshBatteryTemp() {
        runCatching {
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val tenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
            val tempC = tenths / 10f
            _batteryTempC.value = tempC
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                _thermalLevel.value = when {
                    tempC >= 46f -> ThermalLevel.CRITICAL
                    tempC >= 43f -> ThermalLevel.SEVERE
                    tempC >= 40f -> ThermalLevel.MODERATE
                    tempC >= 37f -> ThermalLevel.LIGHT
                    else -> ThermalLevel.NOMINAL
                }
            }
        }
    }

    fun isBatteryOptimizationIgnored(): Boolean {
        return powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true
    }

    private fun updateFromPowerStatus(status: Int) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        _thermalLevel.value = when (status) {
            PowerManager.THERMAL_STATUS_NONE -> ThermalLevel.NOMINAL
            PowerManager.THERMAL_STATUS_LIGHT -> ThermalLevel.LIGHT
            PowerManager.THERMAL_STATUS_MODERATE -> ThermalLevel.MODERATE
            PowerManager.THERMAL_STATUS_SEVERE -> ThermalLevel.SEVERE
            PowerManager.THERMAL_STATUS_CRITICAL,
            PowerManager.THERMAL_STATUS_EMERGENCY,
            PowerManager.THERMAL_STATUS_SHUTDOWN -> ThermalLevel.CRITICAL
            else -> ThermalLevel.NOMINAL
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null || event.values.size < 3) return
        val x = event.values[0]
        val y = event.values[1]
        val z = event.values[2]
        val roll = Math.toDegrees(atan2(x.toDouble(), y.toDouble())).toFloat()
        val pitch = Math.toDegrees(atan2(z.toDouble(), sqrt((x * x + y * y).toDouble()))).toFloat()

        smoothedRoll = smoothedRoll * 0.82f + roll * 0.18f
        smoothedPitch = smoothedPitch * 0.82f + pitch * 0.18f

        _levelState.value = LevelState(
            rollDegrees = smoothedRoll,
            pitchDegrees = smoothedPitch,
            isLevel = abs(smoothedRoll) < 1.5f
        )
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
