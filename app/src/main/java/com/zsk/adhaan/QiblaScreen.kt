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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
    val target by remember {
        derivedStateOf {
            val lat = preview?.latitude ?: origin?.latitude
            val lon = preview?.longitude ?: origin?.longitude
            if (lat != null && lon != null) bearingToKaaba(lat, lon) else null
        }
    }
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
    // The sensor reports many times a second. Only the dial follows every reading; the text below
    // recomposes when its wording changes.
    fun delta() = target?.let { t -> heading?.let { angleDifference(t, it) } }
    val freshOrigin by remember {
        derivedStateOf {
            // Now is only updated once a minute, so a new location may be slightly ahead of it.
            origin?.let {
                java.time.Duration.between(java.time.Instant.ofEpochMilli(it.time), now).seconds in
                    -60..600
            } ?: false
        }
    }
    val reliable by remember {
        derivedStateOf { accuracy >= SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM && freshOrigin }
    }
    val aligned by remember {
        derivedStateOf { delta()?.let { abs(it) < 4 && reliable } ?: false }
    }
    val status by remember {
        derivedStateOf {
            val turn = delta()
            when {
                preview != null -> "Bearing preview"
                !sensorAvailable -> "Compass sensor unavailable"
                origin == null -> "Location needed"
                !freshOrigin -> "Refresh your location"
                turn == null -> "Waiting for compass…"
                !reliable -> "Compass needs calibration"
                aligned -> "You're facing Qibla"
                turn < 0 -> "Turn left ${abs(turn).roundToInt()}°"
                else -> "Turn right ${turn.roundToInt()}°"
            }
        }
    }
    val live by remember { derivedStateOf { heading != null } }
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(aligned) {
        if (aligned) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }
    Column(
        Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SmallText(
            preview?.let { "Saved-place preview, ${it.name}" }
                ?: origin?.let { "Current location, accurate to ${it.accuracy.toInt()} m" }
                ?: "Use your current location for live direction."
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            // Without a live heading the dial shows north at the top, not the phone's direction.
            Text(
                if (live) "Phone top" else "North up",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
            )
            CompassDial({ heading }, ::delta, aligned)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                status,
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
            target?.let {
                Text(
                    "${it.roundToInt()}° from true north",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        message?.let {
            Text(it, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
        }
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
            Modifier.fillMaxWidth().heightIn(min = 50.dp),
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
        SmallText(
            "Qibla points toward the Kaaba in Makkah. Hold your phone flat and away from magnets or metal. Move it in a figure eight if calibration is needed. A saved-place preview shows a bearing, not live guidance at your current position."
        )
    }
}

/** A compass rose that turns with the phone. The Kaaba is marked only while a heading is live. */
@Composable
private fun CompassDial(heading: () -> Double?, delta: () -> Double?, aligned: Boolean) {
    val colors = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.titleMedium
    Spacer(
        Modifier.widthIn(max = 340.dp)
            .fillMaxWidth()
            .aspectRatio(1f)
            .semantics { contentDescription = "Compass" }
            .drawWithCache {
                val unit = size.minDimension / 292
                val center = Offset(size.width / 2, size.height / 2)
                val letters =
                    listOf("N", "E", "S", "W").map {
                        measurer.measure(
                            it,
                            style.copy(
                                color =
                                    if (it == "N") colors.onBackground else colors.onSurfaceVariant
                            ),
                        )
                    }
                val ticks =
                    Path().apply {
                        for (i in 0 until 72) {
                            val a = Math.toRadians(i * 5.0)
                            val x = sin(a).toFloat() * unit
                            val y = -cos(a).toFloat() * unit
                            val inner = if (i % 6 == 0) 114 else 122
                            moveTo(center.x + x * inner, center.y + y * inner)
                            lineTo(center.x + x * 128, center.y + y * 128)
                        }
                    }
                val top =
                    Path().apply {
                        moveTo(center.x, 2 * unit)
                        lineTo(center.x + 8 * unit, 15 * unit)
                        lineTo(center.x - 8 * unit, 15 * unit)
                        close()
                    }
                val accent = if (aligned) colors.primary else colors.secondary
                onDrawBehind {
                    val turn = -(heading() ?: 0.0)
                    if (aligned) drawCircle(colors.primary.copy(alpha = .18f), 137 * unit)
                    drawCircle(
                        if (aligned) colors.primary else colors.outlineVariant,
                        137 * unit,
                        style = Stroke((if (aligned) 7 else 2) * unit),
                    )
                    rotate(turn.toFloat()) {
                        drawPath(ticks, colors.onSurfaceVariant, style = Stroke(1.5f * unit))
                    }
                    letters.forEachIndexed { i, letter ->
                        val a = Math.toRadians(i * 90 + turn)
                        drawText(
                            letter,
                            topLeft =
                                Offset(
                                    center.x + sin(a).toFloat() * 100 * unit -
                                        letter.size.width / 2,
                                    center.y -
                                        cos(a).toFloat() * 100 * unit -
                                        letter.size.height / 2,
                                ),
                        )
                    }
                    drawPath(top, colors.onBackground)
                    delta()?.let {
                        rotate(it.toFloat()) {
                            drawLine(
                                accent,
                                center,
                                center.copy(y = center.y - 60 * unit),
                                5 * unit,
                                StrokeCap.Round,
                            )
                            val corner = Offset(center.x - 14 * unit, center.y - 88 * unit)
                            val side = Size(28 * unit, 28 * unit)
                            drawRoundRect(accent, corner, side, CornerRadius(3 * unit))
                            drawRect(
                                colors.background,
                                corner.copy(y = corner.y + 8 * unit),
                                side.copy(height = 3 * unit),
                            )
                        }
                    }
                    drawCircle(colors.onBackground, 7 * unit)
                }
            }
    )
}
