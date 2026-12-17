package com.dsr.guerilla.sensors

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import com.google.android.gms.maps.model.LatLng
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sqrt

data class TelemetryState(
    val speedKmh: Int = 0,
    val maxSpeedKmh: Int = 0,
    val tripDistanceKm: Double = 0.0,
    val leanAngleDeg: Int = 0,
    val maxLeanAngleDeg: Int = 0,
    val gForce: Float = 1.0f,
    val isRecording: Boolean = false,
    val crashAlertTriggered: Boolean = false,
    val lastLat: Double = 18.5204,
    val lastLon: Double = 73.8567,
    val trackPointCount: Int = 0,
    val routePoints: List<LatLng> = emptyList()
)

class RideTelemetryManager(context: Context) : SensorEventListener, LocationListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val accelSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    private val _telemetry = MutableStateFlow(TelemetryState())
    val telemetry: StateFlow<TelemetryState> = _telemetry

    private var lastLocation: Location? = null
    private val gpxPoints = mutableListOf<Triple<Double, Double, Long>>()
    private val liveLatLngs = mutableListOf<LatLng>()
    var crashDetectionEnabled: Boolean = true

    @SuppressLint("MissingPermission")
    fun startSensors() {
        accelSensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }
        runCatching {
            if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 1f, this)
            }
        }
    }

    fun stopSensors() {
        sensorManager.unregisterListener(this)
        runCatching { locationManager.removeUpdates(this) }
    }

    fun toggleRecording() {
        val nowRecording = !_telemetry.value.isRecording
        if (nowRecording) {
            gpxPoints.clear()
            liveLatLngs.clear()
            lastLocation = null
            _telemetry.value = _telemetry.value.copy(
                isRecording = true,
                tripDistanceKm = 0.0,
                maxSpeedKmh = 0,
                maxLeanAngleDeg = 0,
                trackPointCount = 0,
                routePoints = emptyList()
            )
        } else {
            _telemetry.value = _telemetry.value.copy(isRecording = false)
        }
    }

    fun dismissCrashAlert() {
        _telemetry.value = _telemetry.value.copy(crashAlertTriggered = false)
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event?.sensor?.type != Sensor.TYPE_ACCELEROMETER) return
        val ax = event.values[0]
        val ay = event.values[1]
        val az = event.values[2]

        val g = sqrt(ax * ax + ay * ay + az * az) / 9.81f
        val lean = Math.toDegrees(atan2(ax.toDouble(), ay.toDouble())).toInt().coerceIn(-60, 60)
        val absLean = abs(lean)
        val prevMaxLean = _telemetry.value.maxLeanAngleDeg

        val crash = crashDetectionEnabled && g > 4.2f
        _telemetry.value = _telemetry.value.copy(
            leanAngleDeg = lean,
            maxLeanAngleDeg = maxOf(prevMaxLean, absLean),
            gForce = (g * 10f).toInt() / 10f,
            crashAlertTriggered = _telemetry.value.crashAlertTriggered || crash
        )
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    override fun onLocationChanged(location: Location) {
        val speedKmh = (location.speed * 3.6f).toInt().coerceAtLeast(0)
        var dist = _telemetry.value.tripDistanceKm
        if (_telemetry.value.isRecording) {
            lastLocation?.let { prev ->
                val deltaMeters = prev.distanceTo(location)
                if (deltaMeters > 2f) {
                    dist += deltaMeters / 1000.0
                }
            }
            gpxPoints.add(Triple(location.latitude, location.longitude, System.currentTimeMillis()))
            liveLatLngs.add(LatLng(location.latitude, location.longitude))
        }
        lastLocation = location
        _telemetry.value = _telemetry.value.copy(
            speedKmh = speedKmh,
            maxSpeedKmh = maxOf(_telemetry.value.maxSpeedKmh, speedKmh),
            tripDistanceKm = dist,
            lastLat = location.latitude,
            lastLon = location.longitude,
            trackPointCount = gpxPoints.size,
            routePoints = liveLatLngs.toList()
        )
    }
}
