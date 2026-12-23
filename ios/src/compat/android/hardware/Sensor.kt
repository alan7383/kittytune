@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package android.hardware

import kotlinx.cinterop.useContents
import platform.CoreMotion.CMMotionManager
import platform.Foundation.NSOperationQueue

class Sensor internal constructor(val type: Int) { companion object { const val TYPE_ACCELEROMETER = 1; const val TYPE_GYROSCOPE = 4; const val TYPE_GRAVITY = 9; const val TYPE_ROTATION_VECTOR = 11; const val TYPE_GAME_ROTATION_VECTOR = 15; const val TYPE_LIGHT = 5 } }
class SensorEvent internal constructor(val sensor: Sensor, val values: FloatArray, val timestamp: Long)
interface SensorEventListener { fun onSensorChanged(event: SensorEvent); fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) }

/** One motion manager for the whole app, as Apple asks, giving Android's axes and units. */
class SensorManager internal constructor() {
    private val motion = CMMotionManager()
    private val asked = LinkedHashSet<Pair<SensorEventListener, Sensor>>()
    fun getDefaultSensor(type: Int): Sensor? = if (motion.deviceMotionAvailable && type in listOf(Sensor.TYPE_GYROSCOPE, Sensor.TYPE_GAME_ROTATION_VECTOR, Sensor.TYPE_ROTATION_VECTOR, Sensor.TYPE_GRAVITY)) Sensor(type) else null
    fun registerListener(listener: SensorEventListener, sensor: Sensor, delay: Int): Boolean {
        asked += listener to sensor
        if (motion.deviceMotionActive) return true
        motion.deviceMotionUpdateInterval = 0.02
        motion.startDeviceMotionUpdatesToQueue(NSOperationQueue.mainQueue) { m, _ ->
            if (m == null) return@startDeviceMotionUpdatesToQueue
            val at = (m.timestamp * 1e9).toLong()
            for ((to, sensor) in asked.toList()) to.onSensorChanged(SensorEvent(sensor, when (sensor.type) {
                Sensor.TYPE_GYROSCOPE -> m.rotationRate.useContents { floatArrayOf(x.toFloat(), y.toFloat(), z.toFloat()) }
                // Apple counts gravity in g and towards the ground, Android in m/s² and away from it.
                Sensor.TYPE_GRAVITY -> m.gravity.useContents { floatArrayOf((-9.81 * x).toFloat(), (-9.81 * y).toFloat(), (-9.81 * z).toFloat()) }
                else -> m.attitude.quaternion.useContents { floatArrayOf(x.toFloat(), y.toFloat(), z.toFloat(), w.toFloat()) }
            }, at))
        }
        return true
    }
    fun unregisterListener(listener: SensorEventListener) { asked.removeAll { it.first === listener }; if (asked.isEmpty()) motion.stopDeviceMotionUpdates() }
    companion object {
        const val SENSOR_DELAY_GAME = 1; const val SENSOR_DELAY_UI = 2; const val SENSOR_DELAY_NORMAL = 3
        fun getRotationMatrixFromVector(r: FloatArray, v: FloatArray) {
            val x = v[0]; val y = v[1]; val z = v[2]; val w = if (v.size > 3) v[3] else kotlin.math.sqrt((1 - x * x - y * y - z * z).coerceAtLeast(0f))
            val m = floatArrayOf(1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w), 2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w), 2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y))
            if (r.size == 9) m.copyInto(r) else for (row in 0..3) for (c in 0..3) r[row * 4 + c] = if (row < 3 && c < 3) m[row * 3 + c] else if (row == c) 1f else 0f
        }
        fun getOrientation(r: FloatArray, out: FloatArray): FloatArray {
            val n = if (r.size == 9) 3 else 4
            out[0] = kotlin.math.atan2(r[1], r[n + 1]); out[1] = kotlin.math.asin(-r[2 * n + 1]); out[2] = kotlin.math.atan2(-r[2 * n], r[2 * n + 2])
            return out
        }
    }
}
