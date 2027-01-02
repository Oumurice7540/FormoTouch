package com.formotouch.app.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import com.formotouch.app.model.TiltState
import com.formotouch.app.model.NormalizedPoint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.tan

/**
 * Monitors phone tilt angle using Android SensorManager to guard against monocular parallax error.
 *
 * Strategy:
 *  - Prefers TYPE_GAME_ROTATION_VECTOR (gyro + accel fusion, immune to magnetic interference from
 *    home appliances such as microwaves, washers, or induction stoves), with automatic fallback to
 *    TYPE_ROTATION_VECTOR and TYPE_GRAVITY / TYPE_ACCELEROMETER.
 *  - Computes true 3D geodesic angle between the current camera normal vector and either:
 *      (a) the scan-time reference plane (captured automatically when user taps "掃描面板"), or
 *      (b) the nearest canonical upright-vertical / flat-horizontal plane before first scan.
 *  - Estimates monocular parallax offset e ≈ h * tan(theta) at h = 20 mm hover height.
 */
class TiltSensorMonitor(context: Context) : SensorEventListener {

    companion object {
        private const val ASSUMED_HOVER_HEIGHT_MM = 20f
        private const val RAD_TO_DEG = (180.0 / Math.PI).toFloat()
        private const val DEG_TO_RAD = (Math.PI / 180.0).toFloat()
        private const val EMA_ALPHA = 0.25f
    }

    private val sensorManager =
        context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as SensorManager

    private val activeSensor: Sensor? =
        sensorManager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
            ?: sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
            ?: sensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    private val _tiltState = MutableStateFlow(TiltState())
    val tiltState: StateFlow<TiltState> = _tiltState.asStateFlow()

    private val rotationMatrix = FloatArray(9)
    private val orientationAngles = FloatArray(3)

    // Latest unit rear-camera forward vector (-Z device axis in world space)
    private var currentCamNormal: FloatArray? = null
    private var referenceCamNormal: FloatArray? = null
    private var referenceRollDeg: Float = 0f
    private var smoothedTiltDeg: Float = 0f
    private var isStarted = false

    fun start() {
        if (isStarted) return
        val sensor = activeSensor ?: return
        sensorManager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)
        isStarted = true
    }

    fun stop() {
        if (!isStarted) return
        sensorManager.unregisterListener(this)
        currentCamNormal=null
        isStarted = false
    }

    /**
     * Captures the phone's current orientation as the parallel reference plane for the scanned panel.
     * Works seamlessly for vertical panels (elevators/microwaves), angled panels (washers), and
     * flat horizontal panels (tablets/stoves).
     */
    fun captureScanBaseline() {
        val current = currentCamNormal
        if (current == null) {
            if (activeSensor == null) {
                // Sensorless device fallback: operate strictly in front-on mode without tilt compensation
                _tiltState.value = _tiltState.value.copy(
                    tiltAngleDeg = 0f,
                    hasScanBaseline = true,
                    isTooTilted = false,
                    estimatedParallaxMm = 0f,
                    panelNormal = null,
                    sampledAtMs = android.os.SystemClock.elapsedRealtime()
                )
            }
            return
        }
        referenceCamNormal = current.copyOf()
        referenceRollDeg = _tiltState.value.rollDeg
        smoothedTiltDeg = 0f
        _tiltState.value = _tiltState.value.copy(
            tiltAngleDeg = 0f,
            hasScanBaseline = true,
            isTooTilted = false,
            estimatedParallaxMm = 0f, panelNormal=null
        )
    }

    val hasHardwareSensor: Boolean get() = activeSensor != null

    fun clearBaseline() {
        referenceCamNormal = null
        _tiltState.value = _tiltState.value.copy(hasScanBaseline = false)
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_GAME_ROTATION_VECTOR,
            Sensor.TYPE_ROTATION_VECTOR -> handleRotationVector(event.values)

            Sensor.TYPE_GRAVITY,
            Sensor.TYPE_ACCELEROMETER -> handleGravityVector(event.values)
        }
    }

    private fun handleRotationVector(values: FloatArray) {
        SensorManager.getRotationMatrixFromVector(rotationMatrix, values)
        SensorManager.getOrientation(rotationMatrix, orientationAngles)

        // Rear camera optical axis is device -Z -> world column 2 negated: (-R[2], -R[5], -R[8])
        val camNx = -rotationMatrix[2]
        val camNy = -rotationMatrix[5]
        val camNz = -rotationMatrix[8]
        val norm = hypot(hypot(camNx.toDouble(), camNy.toDouble()), camNz.toDouble()).toFloat()
            .coerceAtLeast(1e-5f)
        val unitCam = floatArrayOf(camNx / norm, camNy / norm, camNz / norm)
        currentCamNormal = unitCam

        // Device Z-axis world vertical component R[8] = cos(angle from flat horizontal)
        val screenZWorldZ = rotationMatrix[8].coerceIn(-1f, 1f)
        // Device X-axis world vertical component R[6] = sin(lateral roll)
        val deviceXWorldZ = rotationMatrix[6].coerceIn(-1f, 1f)

        val pitchFromVerticalDeg = asin(screenZWorldZ) * RAD_TO_DEG
        val rollDeg = asin(deviceXWorldZ) * RAD_TO_DEG

        val ref = referenceCamNormal
        val rawTiltDeg = if (ref != null) {
            // 3D geodesic angle between current camera axis and scan-time panel normal
            val dot = (unitCam[0] * ref[0] + unitCam[1] * ref[1] + unitCam[2] * ref[2])
                .coerceIn(-1f, 1f)
            val normalAngleDeg = acos(dot) * RAD_TO_DEG
            // Also guard against in-plane roll twist when facing a vertical/slanted panel
            val rollDeltaDeg = if (abs(screenZWorldZ) < 0.85f) {
                abs(rollDeg - referenceRollDeg)
            } else {
                0f
            }
            max(normalAngleDeg, rollDeltaDeg)
        } else {
            // Before scan baseline: measure deviation from nearest canonical plane
            // (flat horizontal table/tablet vs upright vertical appliance panel).
            if (abs(screenZWorldZ) > 0.78f) {
                // Near-horizontal panel (e.g., flat tablet Kiosk simulator or stove)
                acos(abs(screenZWorldZ)) * RAD_TO_DEG
            } else {
                // Upright vertical panel (e.g., microwave / elevator / ATM)
                max(abs(pitchFromVerticalDeg), abs(rollDeg))
            }
        }

        // Project the scan-time forward vector onto current upright camera
        // axes. Device +X is image right and device -Y is image down.
        val normal=ref?.let { n ->
            fun dot(c:Int) = n[0]*rotationMatrix[c]+n[1]*rotationMatrix[3+c]+n[2]*rotationMatrix[6+c]
            if (-dot(2)>.60f) NormalizedPoint(dot(0),-dot(1)) else null
        }
        publishTilt(rawTiltDeg, rollDeg, pitchFromVerticalDeg, ref!=null, normal)
    }

    private fun handleGravityVector(values: FloatArray) {
        val gx = values[0]
        val gy = values[1]
        val gz = values[2]
        val gNorm = hypot(hypot(gx.toDouble(), gy.toDouble()), gz.toDouble()).toFloat()
            .coerceAtLeast(1e-5f)
        val nx = gx / gNorm
        val ny = gy / gNorm
        val nz = gz / gNorm
        val unitVec = floatArrayOf(nx, ny, nz)
        currentCamNormal = unitVec

        val pitchDeg = atan2(nz, hypot(nx, ny)) * RAD_TO_DEG
        val rollDeg = atan2(nx, hypot(ny, nz)) * RAD_TO_DEG

        val ref = referenceCamNormal
        val rawTiltDeg = if (ref != null) {
            val dot = (unitVec[0] * ref[0] + unitVec[1] * ref[1] + unitVec[2] * ref[2])
                .coerceIn(-1f, 1f)
            acos(dot) * RAD_TO_DEG
        } else {
            if (abs(nz) > 0.78f) {
                acos(abs(nz).coerceIn(-1f, 1f)) * RAD_TO_DEG
            } else {
                max(abs(pitchDeg), abs(rollDeg))
            }
        }

        publishTilt(rawTiltDeg, rollDeg, pitchDeg, hasBaseline = ref != null)
    }

    private fun publishTilt(
        rawTiltDeg: Float,
        rollDeg: Float,
        pitchDeg: Float,
        hasBaseline: Boolean,
        normal: NormalizedPoint? = null
    ) {
        smoothedTiltDeg = smoothedTiltDeg + EMA_ALPHA * (rawTiltDeg - smoothedTiltDeg)
        val clampedForTan = smoothedTiltDeg.coerceIn(0f, 75f)
        val parallaxMm = ASSUMED_HOVER_HEIGHT_MM * tan(clampedForTan * DEG_TO_RAD)

        _tiltState.value = TiltState(
            tiltAngleDeg = max(rawTiltDeg,smoothedTiltDeg),
            rollDeg = rollDeg,
            pitchDeg = pitchDeg,
            hasScanBaseline = hasBaseline,
            isTooTilted = max(rawTiltDeg,smoothedTiltDeg) > 48f,
            estimatedParallaxMm = parallaxMm,
            panelNormal=normal,
            sampledAtMs=android.os.SystemClock.elapsedRealtime()
        )
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        // No-op
    }
}
