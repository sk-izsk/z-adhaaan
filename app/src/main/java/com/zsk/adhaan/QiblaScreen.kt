package com.zsk.adhaan

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.*
import android.location.*
import android.os.*
import android.view.Surface
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.*
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.util.concurrent.TimeUnit
import kotlin.math.*

@Composable
fun QiblaScreen(places: List<Place>) {
    val now by rememberNow()
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var origin by rememberSaveable { mutableStateOf<Location?>(null) }
    var preview by remember { mutableStateOf<Place?>(null) }
    var request by rememberSaveable { mutableIntStateOf(0) }
    var locating by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val permission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            grants ->
            if (grants.values.any { it }) {
                preview = null
                request++
            } else
                message = "Location permission declined. You can preview a saved place's bearing."
        }
    DisposableEffect(request) {
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        var listener: LocationListener? = null
        val handler = Handler(Looper.getMainLooper())
        val timeout = Runnable {
            listener?.let { manager.removeUpdates(it) }
            locating = false
            message = "Couldn't get a fresh location. Enable location services and try outdoors."
        }
        if (request > 0) {
            locating = true
            message = null
            val callback =
                object : LocationListener {
                    override fun onLocationChanged(location: Location) {
                        if (
                            TimeUnit.NANOSECONDS.toSeconds(
                                SystemClock.elapsedRealtimeNanos() - location.elapsedRealtimeNanos
                            ) > 120
                        )
                            return
                        origin = location
                        preview = null
                        locating = false
                        manager.removeUpdates(this)
                        handler.removeCallbacks(timeout)
                    }

                    override fun onProviderEnabled(provider: String) {}

                    override fun onProviderDisabled(provider: String) {}

                    @Deprecated("Legacy callback")
                    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
                }
            listener = callback
            try {
                val fine =
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.ACCESS_FINE_LOCATION,
                    ) == PackageManager.PERMISSION_GRANTED
                val providers =
                    manager.getProviders(true).filter {
                        it == LocationManager.NETWORK_PROVIDER ||
                            (fine && it == LocationManager.GPS_PROVIDER)
                    }
                check(providers.isNotEmpty()) {
                    "Turn on location services to find your Qibla direction."
                }
                providers.forEach {
                    manager.requestLocationUpdates(it, 1000L, 0f, callback, Looper.getMainLooper())
                }
                handler.postDelayed(timeout, 25000)
            } catch (e: Exception) {
                locating = false
                message = e.message
            }
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                listener?.let { manager.removeUpdates(it) }
                handler.removeCallbacks(timeout)
                locating = false
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            listener?.let { manager.removeUpdates(it) }
            handler.removeCallbacks(timeout)
            lifecycle.removeObserver(observer)
        }
    }
    val lat = preview?.latitude ?: origin?.latitude
    val lon = preview?.longitude ?: origin?.longitude
    val target = if (lat != null && lon != null) bearingToKaaba(lat, lon) else null
    var heading by remember { mutableStateOf<Double?>(null) }
    var accuracy by remember { mutableIntStateOf(SensorManager.SENSOR_STATUS_UNRELIABLE) }
    var sensorAvailable by remember { mutableStateOf(true) }
    DisposableEffect(origin, preview, lifecycle) {
        val manager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val rotation =
            manager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
                ?: manager.getDefaultSensor(Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR)
        val magnetic = manager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
        val accelerometer = manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        sensorAvailable = rotation != null || (magnetic != null && accelerometer != null)
        heading = null
        var gravity: FloatArray? = null
        var field: FloatArray? = null
        var smooth: Double? = null
        val declination =
            if (origin != null)
                GeomagneticField(
                        origin!!.latitude.toFloat(),
                        origin!!.longitude.toFloat(),
                        origin!!.altitude.toFloat(),
                        System.currentTimeMillis(),
                    )
                    .declination
                    .toDouble()
            else 0.0
        val listener =
            object : SensorEventListener {
                override fun onAccuracyChanged(sensor: Sensor?, value: Int) {
                    if (sensor?.type != Sensor.TYPE_ACCELEROMETER) accuracy = value
                }

                override fun onSensorChanged(event: SensorEvent) {
                    val matrix = FloatArray(9)
                    if (rotation != null) {
                        SensorManager.getRotationMatrixFromVector(matrix, event.values)
                        accuracy = event.accuracy
                    } else {
                        if (event.sensor.type == Sensor.TYPE_ACCELEROMETER)
                            gravity = event.values.clone()
                        if (event.sensor.type == Sensor.TYPE_MAGNETIC_FIELD) {
                            field = event.values.clone()
                            accuracy = event.accuracy
                        }
                        if (
                            gravity == null ||
                                field == null ||
                                !SensorManager.getRotationMatrix(matrix, null, gravity, field)
                        )
                            return
                    }
                    @Suppress("DEPRECATION")
                    val displayRotation =
                        (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager)
                            .defaultDisplay
                            .rotation
                    val axes =
                        when (displayRotation) {
                            Surface.ROTATION_90 ->
                                SensorManager.AXIS_Y to SensorManager.AXIS_MINUS_X
                            Surface.ROTATION_180 ->
                                SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Y
                            Surface.ROTATION_270 ->
                                SensorManager.AXIS_MINUS_Y to SensorManager.AXIS_X
                            else -> SensorManager.AXIS_X to SensorManager.AXIS_Y
                        }
                    val remapped = FloatArray(9)
                    SensorManager.remapCoordinateSystem(matrix, axes.first, axes.second, remapped)
                    val orientation = SensorManager.getOrientation(remapped, FloatArray(3))
                    val degrees =
                        (Math.toDegrees(orientation[0].toDouble()) + declination + 360) % 360
                    smooth =
                        smooth?.let { (it + angleDifference(degrees, it) * .16 + 360) % 360 }
                            ?: degrees
                    heading = smooth
                }
            }
        fun register() {
            if (origin != null && preview == null) {
                if (rotation != null)
                    manager.registerListener(listener, rotation, SensorManager.SENSOR_DELAY_UI)
                else {
                    magnetic?.let {
                        manager.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI)
                    }
                    accelerometer?.let {
                        manager.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI)
                    }
                }
            }
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) register()
            else if (event == Lifecycle.Event.ON_PAUSE) {
                manager.unregisterListener(listener)
                heading = null
            }
        }
        lifecycle.addObserver(observer)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) register()
        onDispose {
            manager.unregisterListener(listener)
            lifecycle.removeObserver(observer)
        }
    }
    val delta = if (target != null && heading != null) angleDifference(target, heading!!) else null
    val freshOrigin =
        origin?.let {
            java.time.Duration.between(java.time.Instant.ofEpochMilli(it.time), now).seconds in
                0..600
        } ?: false
    val reliable = accuracy >= SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM && freshOrigin
    val aligned = delta != null && abs(delta) < 4 && reliable
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(aligned) {
        if (aligned) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Text("Find your Qibla", style = MaterialTheme.typography.headlineMedium)
        SmallText(
            if (preview != null) "Saved-place preview · ${preview!!.name}"
            else if (origin != null) "Current location · accuracy ±${origin!!.accuracy.toInt()} m"
            else "Use your current location for live direction."
        )
        val primary = MaterialTheme.colorScheme.primary
        val outline = MaterialTheme.colorScheme.outline
        val gold = MaterialTheme.colorScheme.secondary
        Box(Modifier.fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize().padding(12.dp)) {
                val r = size.minDimension / 2 - 12
                val c = center
                drawCircle(outline.copy(alpha = .4f), r, style = Stroke(2.dp.toPx()))
                for (i in 0 until 72) {
                    val a = Math.toRadians(i * 5.0)
                    val len = if (i % 18 == 0) 22 else if (i % 6 == 0) 14 else 6
                    drawLine(
                        outline,
                        Offset(
                            c.x + sin(a).toFloat() * (r - len),
                            c.y - cos(a).toFloat() * (r - len),
                        ),
                        Offset(c.x + sin(a).toFloat() * r, c.y - cos(a).toFloat() * r),
                        if (i % 18 == 0) 3.dp.toPx() else 1.dp.toPx(),
                    )
                }
                if (delta != null) {
                    val a = Math.toRadians(delta)
                    val end =
                        Offset(c.x + sin(a).toFloat() * r * .75f, c.y - cos(a).toFloat() * r * .75f)
                    drawLine(if (aligned) primary else gold, c, end, 5.dp.toPx())
                    drawCircle(if (aligned) primary else gold, 10.dp.toPx(), end)
                }
                drawCircle(primary, 7.dp.toPx())
            }
            Column(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 56.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    target?.let { "${it.roundToInt()}°" } ?: "—",
                    style = MaterialTheme.typography.headlineLarge,
                )
                SmallText("from true north")
            }
            Text(
                "PHONE TOP",
                Modifier.align(Alignment.TopCenter),
                style = MaterialTheme.typography.labelSmall,
            )
        }
        Text(
            when {
                preview != null -> "Bearing preview"
                !sensorAvailable -> "Compass sensor unavailable"
                origin == null -> "Location needed"
                !freshOrigin -> "Refresh your location"
                heading == null -> "Waiting for compass…"
                !reliable -> "Compass needs calibration"
                aligned -> "You're facing Qibla"
                delta!! < 0 -> "Turn left ${abs(delta).roundToInt()}°"
                else -> "Turn right ${delta.roundToInt()}°"
            },
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        Button(
            {
                preview = null
                if (
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.ACCESS_COARSE_LOCATION,
                    ) == PackageManager.PERMISSION_GRANTED
                )
                    request++
                else
                    permission.launch(
                        arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION,
                        )
                    )
            },
            enabled = !locating,
        ) {
            Icon(Icons.Outlined.MyLocation, null)
            Spacer(Modifier.width(8.dp))
            Text(if (locating) "Finding location…" else "Use current location")
        }
        if (places.isNotEmpty())
            Choice(
                "Preview another place",
                preview?.name ?: "Choose a saved place",
                places.map { it.id to it.name },
            ) { id ->
                preview = places.first { it.id == id }
            }
        message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        SmallText(
            "Qibla points toward the Kaaba in Makkah. Hold your phone flat and away from magnets or metal. Move it in a figure eight if calibration is needed. A saved-place preview shows a bearing, not live guidance at your current position."
        )
    }
}
