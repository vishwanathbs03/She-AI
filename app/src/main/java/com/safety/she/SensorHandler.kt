package com.safety.she

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.util.Log
import kotlin.math.sqrt

class SensorHandler(private val context: Context) : SensorEventListener {

    companion object {
        private const val TAG = "SensorHandler"
    }

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val accelerometer: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    var onShake: (() -> Unit)? = null

    // Shake detection tuning
    private val shakeThreshold = 15f           // Acceleration change threshold
    private val shakeCooldownMs = 2500L        // Minimum time between shake triggers
    private val stillThreshold = 0.5f           // Deviation from gravity to consider "still"
    private val stillnessRequiredMs = 800L      // Time device must be still before shake counts

    // State tracking
    private var lastShakeTime: Long = 0
    private var stillStartTime: Long = 0
    private var wasStillBeforeShake = false

    // For stillness detection
    private var lastX = 0f
    private var lastY = 0f
    private var lastZ = 0f
    private var isStill = false

    fun start() {
        if (accelerometer == null) {
            Log.e(TAG, "Accelerometer sensor not available on this device")
            return
        }
        sensorManager.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_UI)
        Log.d(TAG, "Sensor listener registered")
    }

    fun stop() {
        sensorManager.unregisterListener(this)
        Log.d(TAG, "Sensor listener unregistered")
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type != Sensor.TYPE_ACCELEROMETER) return

        val x = event.values[0]
        val y = event.values[1]
        val z = event.values[2]

        // Calculate change from last reading
        val deltaX = x - lastX
        val deltaY = y - lastY
        val deltaZ = z - lastZ
        lastX = x
        lastY = y
        lastZ = z

        // Check if device appears still (gravitational force with minimal deviation)
        val totalAccel = sqrt(x * x + y * y + z * z)
        val deviation = kotlin.math.abs(totalAccel - SensorManager.GRAVITY_EARTH)
        val currentlyStill = deviation < stillThreshold

        // Track stillness state
        if (currentlyStill && !isStill) {
            isStill = true
            stillStartTime = System.currentTimeMillis()
            Log.d(TAG, "Device is still")
        } else if (!currentlyStill) {
            isStill = false
        }

        // Calculate acceleration magnitude of CHANGE (not total acceleration)
        val acceleration = sqrt(deltaX * deltaX + deltaY * deltaY + deltaZ * deltaZ)

        val now = System.currentTimeMillis()

        // Enforce cooldown between triggers
        if (now - lastShakeTime < shakeCooldownMs) {
            return
        }

        // Detect shake: sudden acceleration while previously still
        if (acceleration > shakeThreshold) {
            Log.d(TAG, "Acceleration spike detected: $acceleration (threshold: $shakeThreshold)")
            val timeSinceStillnessStarted = now - stillStartTime
            val wasStillLongEnough = timeSinceStillnessStarted >= stillnessRequiredMs

            // Only trigger if device was still, or became still just before
            if (isStill || wasStillLongEnough || wasStillBeforeShake) {
                Log.d(TAG, "Shake TRIGGERED! still=$isStill, wasStillLongEnough=$wasStillLongEnough")
                lastShakeTime = now
                wasStillBeforeShake = false
                onShake?.invoke()
            } else {
                Log.d(TAG, "Shake ignored - device not still enough (isStill=$isStill, wasStillLongEnough=$wasStillLongEnough)")
            }

            wasStillBeforeShake = isStill
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        // Not needed for shake detection
    }
}
