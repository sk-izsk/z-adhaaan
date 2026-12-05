package com.zsk.adhaan

import android.appwidget.AppWidgetHostView
import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.*
import java.time.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NativeWidgetRenderTest {
    private val context: Context
        get() = RuntimeEnvironment.getApplication()

    private val date = LocalDate.of(2026, 12, 4)
    private val now = Instant.parse("2026-12-04T23:54:00Z")
    private val p =
        Place(
            id = "montreal",
            name = "Montreal",
            latitude = 45.5,
            longitude = -73.56,
            timezone = "America/Toronto",
        )

    private fun day(date: LocalDate) =
        PrayerDay(
            date,
            p.timezone,
            mapOf(
                "Fajr" to LocalTime.of(5, 49),
                "Sunrise" to LocalTime.of(7, 17),
                "Dhuhr" to LocalTime.of(11, 45),
                "Asr" to LocalTime.of(13, 54),
                "Maghrib" to LocalTime.of(16, 11),
                "Isha" to LocalTime.of(17, 40),
            ),
            1448,
            6,
            25,
            "25 Jumada 1448",
        )

    private fun snapshot(mode: String = "prayer", compact: Boolean = true) =
        NativeWidgetSnapshot(
            WidgetOptions(p.id, mode),
            Settings(listOf(p)),
            p,
            CalendarData(
                listOf(
                    day(date),
                    day(date.plusDays(1))
                        .copy(times = day(date).times + ("Fajr" to LocalTime.of(5, 50))),
                ),
                now,
                "test",
            ),
            null,
            compact,
            now,
        )

    private fun inflate(s: NativeWidgetSnapshot) =
        NativeWidgetRenderer.build(context, 42, s, 180, 140)
            .apply(context, if (s.compact) FrameLayout(context) else AppWidgetHostView(context))

    private fun hasSpinner(view: View): Boolean =
        view is ProgressBar ||
            (view is ViewGroup && (0 until view.childCount).any { hasSpinner(view.getChildAt(it)) })

    @Test
    fun compactShowsTomorrowsNextPrayerFromCacheWithoutLoading() {
        val view = inflate(snapshot())
        assertEquals("Next Fajr", view.findViewById<TextView>(R.id.compact_event).text.toString())
        assertEquals("5:50 AM", view.findViewById<TextView>(R.id.compact_time).text.toString())
        assertEquals("Tomorrow", view.findViewById<TextView>(R.id.widget_status).text.toString())
        assertFalse(hasSpinner(view))
    }

    @Test
    fun compactFastingShowsTodayAndNeverRequiresAnnualCalendar() {
        val s = snapshot("ramadan")
        assertNull(s.ramadan)
        val view = inflate(s)
        assertEquals(View.VISIBLE, view.findViewById<View>(R.id.compact_fasting).visibility)
        assertEquals("5:49 AM", view.findViewById<TextView>(R.id.compact_sehri).text.toString())
        assertEquals("4:11 PM", view.findViewById<TextView>(R.id.compact_iftar).text.toString())
        assertEquals(
            "Today's fasting times",
            view.findViewById<TextView>(R.id.widget_status).text.toString(),
        )
        assertFalse(s.needsFetch)
    }

    @Test
    fun missingDataShowsExplicitRetryInsteadOfSpinnerOrYesterday() {
        val s = snapshot().copy(daily = null, error = "Refresh unavailable")
        val view = inflate(s)
        assertEquals("—", view.findViewById<TextView>(R.id.compact_time).text.toString())
        assertEquals(
            "No saved time · tap refresh",
            view.findViewById<TextView>(R.id.widget_status).text.toString(),
        )
        assertFalse(hasSpinner(view))
        assertTrue(s.needsFetch)
    }

    @Test
    fun changingSehriCutoffAndClockFormatAffectsRenderedValues() {
        val base = snapshot("ramadan")
        val d = day(date).copy(times = day(date).times + ("Imsak" to LocalTime.of(5, 39)))
        val s =
            base.copy(
                place = p.copy(sehriUsesImsak = true),
                settings = base.settings.copy(twelveHour = false),
                daily = base.daily!!.copy(days = listOf(d)),
            )
        val view = inflate(s)
        assertEquals("Imsak", view.findViewById<TextView>(R.id.compact_sehri_label).text.toString())
        assertEquals("05:39", view.findViewById<TextView>(R.id.compact_sehri).text.toString())
        assertEquals("16:11", view.findViewById<TextView>(R.id.compact_iftar).text.toString())
    }

    @Test
    fun fullTablePassesRowsDirectlyToLauncherOnModernAndroid() {
        val s = snapshot(compact = false)
        val view = inflate(s)
        val list = view.findViewById<ListView>(R.id.widget_list)
        assertNotNull(list.adapter)
        assertEquals(6, list.adapter.count)
        assertFalse(hasSpinner(view))
        val row = list.adapter.getView(0, null, list)
        assertEquals("Fajr", row.findViewById<TextView>(R.id.row_label).text.toString())
    }

    @Test
    fun expiredOrFutureDatedFetchCannotBlockRetry() {
        assertTrue(refreshRequestActive(1000, 2000))
        assertFalse(refreshRequestActive(1000, 46000))
        assertFalse(refreshRequestActive(3000, 2000))
    }

    private fun assertSmallFits(mode: String) {
        val view =
            NativeWidgetRenderer.build(context, 42, snapshot(mode), 140, 80)
                .apply(context, FrameLayout(context)) as ViewGroup
        val density = context.resources.displayMetrics.density
        val width = (140 * density).toInt()
        val height = (80 * density).toInt()
        view.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, width, height)
        assertEquals(View.GONE, view.findViewById<View>(R.id.compact_header).visibility)
        for (id in
            if (mode == "prayer") listOf(R.id.compact_event, R.id.compact_time, R.id.widget_status)
            else listOf(R.id.compact_sehri, R.id.compact_iftar, R.id.widget_status)) {
            val child = view.findViewById<View>(id)
            val rect = android.graphics.Rect(0, 0, child.width, child.height)
            view.offsetDescendantRectToMyCoords(child, rect)
            assertTrue("$id bottom ${rect.bottom} exceeds $height", rect.bottom <= height)
            assertTrue("$id has no measured width", child.width > 0)
        }
        assertFalse(hasSpinner(view))
    }

    @Test
    fun smallNextPrayerFitsAtMinimumSize() {
        assertSmallFits("prayer")
    }

    @Test
    fun smallFastingTimesFitAtMinimumSize() {
        assertSmallFits("ramadan")
    }

    @Test
    fun systemThemeCanReapplyDayNightColorsWithoutFetching() {
        RuntimeEnvironment.setQualifiers("+notnight")
        val remote = NativeWidgetRenderer.build(context, 42, snapshot(), 180, 140)
        val day = remote.apply(context, FrameLayout(context))
        assertEquals(
            0xFF006B50.toInt(),
            day.findViewById<TextView>(R.id.compact_event).currentTextColor,
        )
        RuntimeEnvironment.setQualifiers("+night")
        val night = remote.apply(context, FrameLayout(context))
        assertEquals(
            0xFF70E2C3.toInt(),
            night.findViewById<TextView>(R.id.compact_event).currentTextColor,
        )
    }

    @Test
    fun uncachedRamadanShowsRetryRowInsteadOfAnEmptyLoadingTable() {
        val s = snapshot("ramadan", compact = false)
        val view = inflate(s)
        val list = view.findViewById<ListView>(R.id.widget_list)
        assertEquals(2, list.adapter.count)
        val message = list.adapter.getView(1, null, list)
        assertEquals(
            "No saved Ramadan times · tap refresh",
            message.findViewById<TextView>(R.id.row_label).text.toString(),
        )
        assertEquals(View.GONE, message.findViewById<View>(R.id.row_value).visibility)
        assertFalse(hasSpinner(view))
    }

    @Test
    fun unavailableLocalSettingsStillRenderAClearView() {
        val s =
            snapshot().copy(place = null, daily = null, error = "Open app to refresh saved times")
        val view = inflate(s)
        assertEquals(
            "Open app to refresh saved times",
            view.findViewById<TextView>(R.id.widget_status).text.toString(),
        )
        assertFalse(hasSpinner(view))
    }

    @Test
    fun missingTomorrowAtDayBoundaryShowsRetryNotAnInventedTime() {
        val base = snapshot()
        val s = base.copy(daily = base.daily!!.copy(days = listOf(day(date))))
        val view =
            NativeWidgetRenderer.build(context, 42, s, 140, 80).apply(context, FrameLayout(context))
        assertEquals("—", view.findViewById<TextView>(R.id.compact_time).text.toString())
        assertEquals(
            "Tap to open app",
            view.findViewById<TextView>(R.id.widget_status).text.toString(),
        )
        assertTrue(s.needsFetch)
    }

    @Test
    fun compactUsesActualLauncherSizesRatherThanSmallestHeightForEveryOrientation() {
        val options =
            android.os.Bundle().apply {
                putInt(android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 80)
                putParcelableArrayList(
                    android.appwidget.AppWidgetManager.OPTION_APPWIDGET_SIZES,
                    arrayListOf(android.util.SizeF(140f, 160f), android.util.SizeF(220f, 80f)),
                )
            }
        assertEquals(
            listOf(android.util.SizeF(140f, 160f), android.util.SizeF(220f, 80f)),
            widgetSizes(options, true),
        )
        NativeWidgetRenderer.forOptions(context, 42, snapshot(), options)
    }
}
