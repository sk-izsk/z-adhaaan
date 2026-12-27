package com.zsk.adhaan

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.*

data class Sky(val top: Color, val bottom: Color)

private val Night = Sky(Color(0xFF06151C), Color(0xFF12333B))
private val Dawn = Sky(Color(0xFF13294A), Color(0xFF4D5A7C))
private val Day = Sky(Color(0xFF125069), Color(0xFF22707F))
private val Afternoon = Sky(Color(0xFF24566A), Color(0xFF7D6433))
private val Dusk = Sky(Color(0xFF35274B), Color(0xFF94483C))
private val BlackSky = Sky(Color.Black, Color.Black)

/** Takes on the hue of [accent] at unchanged brightness, so white text stays readable. */
fun Sky.towards(accent: Color?): Sky {
    if (accent == null) return this
    val target = DoubleArray(3).also { ColorUtils.colorToLAB(accent.toArgb(), it) }
    fun shift(color: Color): Color {
        val lab = DoubleArray(3).also { ColorUtils.colorToLAB(color.toArgb(), it) }
        fun mix(i: Int) = lab[i] * .3 + target[i] * .4
        return Color(ColorUtils.LABToColor(lab[0], mix(1), mix(2)))
    }
    return Sky(shift(top), shift(bottom))
}

fun minuteOfDay(time: LocalTime) = time.hour * 60 + time.minute

/** Header colours for the time of day. Dark enough throughout for white text. */
fun skyAt(day: PrayerDay?, minute: Int): Sky {
    fun at(name: String) = day?.times?.get(name)?.let(::minuteOfDay)
    val fajr = at("Fajr") ?: return Night
    val sunrise = at("Sunrise") ?: return Night
    val asr = at("Asr") ?: return Night
    val sunset = at("Maghrib") ?: return Night
    val isha = at("Isha") ?: return Night
    val dawn = fajr - 20
    // Far north in summer, Isha falls after midnight and the night is only a few hours long.
    val night = if (isha > fajr) minute >= isha || minute < dawn else minute in isha until dawn
    return when {
        night -> Night
        minute < dawn || minute >= sunset - 25 -> Dusk
        minute < sunrise -> Dawn
        minute < asr -> Day
        else -> Afternoon
    }
}

/**
 * Height of the sun on the header curve: 1 at midday, 0 at sunrise and sunset, negative at night.
 */
fun sunHeight(minute: Float, sunrise: Int, sunset: Int): Float {
    val daylight = Math.floorMod(sunset - sunrise, 1440).coerceIn(1, 1439)
    val sinceSunrise = (minute - sunrise).mod(1440f)
    return if (sinceSunrise <= daylight) sin(PI.toFloat() * sinceSunrise / daylight)
    else -.62f * sin(PI.toFloat() * (sinceSunrise - daylight) / (1440 - daylight))
}

/** Lets the bar and the pages paint one shared sky that blends between places during a swipe. */
@Stable
class SkyBlend(private val pager: PagerState) {
    var placeIds = emptyList<String>()
    var black by mutableStateOf(false)
    /** The sun glides into position once, the first time the app is opened. */
    var glided = false
    private val skies = mutableStateMapOf<String, Pair<State<Color>, State<Color>>>()

    fun set(place: String, top: State<Color>, bottom: State<Color>) {
        skies[place] = top to bottom
    }

    fun remove(place: String) {
        skies.remove(place)
    }

    private fun page(index: Int): Sky =
        skies[placeIds.getOrNull(index)]?.let { Sky(it.first.value, it.second.value) } ?: Night

    /** Read while drawing only: it changes on every frame of a swipe. */
    fun current(): Sky {
        if (black) return BlackSky
        val position = pager.currentPage + pager.currentPageOffsetFraction
        val left = floor(position).toInt()
        val from = page(left)
        val part = position - left
        if (part == 0f) return from
        val to = page(left + 1)
        return Sky(lerp(from.top, to.top, part), lerp(from.bottom, to.bottom, part))
    }
}

/** Minutes of the local day that shape the curve and mark it. */
data class SunTimes(
    val sunrise: Int,
    val sunset: Int,
    val prayers: List<Int>,
    val avoid: List<IntRange>,
)

fun sunTimes(day: PrayerDay, windows: List<TimeWindow>): SunTimes? {
    val zone = ZoneId.of(day.timezone)
    fun minute(at: Instant) = minuteOfDay(at.atZone(zone).toLocalTime())
    return SunTimes(
        minuteOfDay(day.times["Sunrise"] ?: return null),
        minuteOfDay(day.times["Sunset"] ?: day.times["Maghrib"] ?: return null),
        prayerNames.mapNotNull { day.times[it]?.let(::minuteOfDay) },
        windows.map { minute(it.start)..minute(it.end) },
    )
}

@Composable
fun SunPath(sun: SunTimes?, minute: Int, amber: Color, glide: () -> Float, modifier: Modifier) {
    Spacer(
        modifier
            .semantics { contentDescription = "Path of the sun today with prayer times marked" }
            .drawWithCache {
                val horizon = size.height * .55f
                fun point(m: Float, sun: SunTimes) =
                    Offset(
                        m / 1440 * size.width,
                        horizon - sunHeight(m, sun.sunrise, sun.sunset) * size.height * .42f,
                    )
                fun curve(from: Int, to: Int, step: Int, sun: SunTimes) =
                    Path().apply {
                        for (m in from..to step step) {
                            val at = point(m.toFloat(), sun)
                            if (m == from) moveTo(at.x, at.y) else lineTo(at.x, at.y)
                        }
                    }
                val whole = sun?.let { curve(0, 1440, 12, it) }
                val avoid = sun?.avoid.orEmpty().map { curve(it.first, it.last, 1, sun!!) }
                val line = Stroke(1.8.dp.toPx())
                val thick = Stroke(5.dp.toPx(), cap = StrokeCap.Round)
                val ring = Stroke(1.6.dp.toPx())
                onDrawBehind {
                    drawLine(
                        Color.White.copy(alpha = .28f),
                        Offset(0f, horizon),
                        Offset(size.width, horizon),
                    )
                    if (sun == null || whole == null) return@onDrawBehind
                    drawPath(whole, Color.White.copy(alpha = .6f), style = line)
                    avoid.forEach { drawPath(it, amber, style = thick) }
                    sun.prayers.forEach { m ->
                        val at = point(m.toFloat(), sun)
                        if (m <= minute) drawCircle(Color.White, 4.dp.toPx(), at)
                        else drawCircle(Color.White, 3.6.dp.toPx(), at, style = ring)
                    }
                    val shown = (minute - 300 * (1 - glide())).coerceAtLeast(0f)
                    val at = point(shown, sun)
                    val edge = 12.dp.toPx()
                    val center = at.copy(x = at.x.coerceIn(edge, size.width - edge))
                    val up = sunHeight(shown, sun.sunrise, sun.sunset) >= 0
                    val color = if (up) Color(0xFFFFE3A6) else Color(0xFFDFF3EE)
                    drawCircle(color.copy(alpha = .2f), 16.dp.toPx(), center)
                    drawCircle(color, 10.dp.toPx(), center)
                }
            }
    )
}
