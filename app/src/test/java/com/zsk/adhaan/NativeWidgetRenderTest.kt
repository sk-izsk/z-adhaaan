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
    fun tallerCompactWidgetsShowTheDaysProgress() {
        fun bars(at: String): List<Int> {
            val s = snapshot().copy(now = Instant.parse(at))
            val view =
                NativeWidgetRenderer.build(context, 42, s, 180, 160)
                    .apply(context, FrameLayout(context))
            val steps = view.findViewById<ViewGroup>(R.id.compact_steps)
            assertEquals(View.VISIBLE, steps.visibility)
            return (0 until steps.childCount).map { (steps.getChildAt(it) as ImageView).imageAlpha }
        }
        // 14:10 in Montreal, during Asr; then 07:20, inside the sunrise precaution.
        assertEquals(listOf(128, 128, 128, 255, 48, 48), bars("2026-12-04T19:10:00Z"))
        assertEquals(listOf(128, 128, 48, 48, 48, 48), bars("2026-12-04T12:20:00Z"))
        assertEquals(
            View.GONE,
            inflate(snapshot()).findViewById<View>(R.id.compact_steps).visibility,
        )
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
            if (child.visibility == View.GONE) continue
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

    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun gridLayoutsKeepTimesVisibleAcrossSizesClockFormatsAndFontScales() {
        val sizes = listOf(110 to 56, 140 to 80, 140 to 140, 300 to 140)
        for (scale in listOf(1f, 1.3f, 1.5f)) {
            RuntimeEnvironment.setFontScale(scale)
            for ((w, h) in sizes) for (mode in listOf("prayer", "ramadan")) for (twelveHour in
                listOf(true, false)) {
                val base = snapshot(mode)
                val s = base.copy(settings = base.settings.copy(twelveHour = twelveHour))
                val view =
                    NativeWidgetRenderer.build(context, 42, s, w, h)
                        .apply(context, FrameLayout(context)) as ViewGroup
                val density = context.resources.displayMetrics.density
                val width = (w * density).toInt()
                val height = (h * density).toInt()
                view.measure(
                    View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
                )
                view.layout(0, 0, width, height)
                val ids =
                    if (mode == "prayer") listOf(R.id.compact_event, R.id.compact_time)
                    else
                        listOf(
                            R.id.compact_sehri_label,
                            R.id.compact_iftar_label,
                            R.id.compact_sehri,
                            R.id.compact_iftar,
                        )
                for (id in ids) {
                    val child = view.findViewById<TextView>(id)
                    val rect = android.graphics.Rect(0, 0, child.width, child.height)
                    view.offsetDescendantRectToMyCoords(child, rect)
                    val label = "$w x $h, $mode, scale $scale, 12h $twelveHour, id $id"
                    assertTrue(
                        "$label outside widget: $rect",
                        rect.left >= 0 &&
                            rect.top >= 0 &&
                            rect.right <= width &&
                            rect.bottom <= height,
                    )
                    assertTrue("$label has no area", child.width > 0 && child.height > 0)
                    val layout = child.layout
                    assertNotNull("$label has no text layout", layout)
                    assertEquals("$label clipped text", 0, layout.getEllipsisCount(0))
                    assertTrue(
                        "$label clipped height ${layout.height} > ${child.height}",
                        layout.height <= child.height,
                    )
                }
                if (scale == 1f && twelveHour && w != 110) {
                    val bitmap =
                        android.graphics.Bitmap.createBitmap(
                            width,
                            height,
                            android.graphics.Bitmap.Config.ARGB_8888,
                        )
                    view.draw(android.graphics.Canvas(bitmap))
                    val file = java.io.File("build/widget-previews/$w-$h-$mode.png")
                    requireNotNull(file.parentFile).mkdirs()
                    file.outputStream().use {
                        bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                    }
                    bitmap.recycle()
                }
            }
        }
        RuntimeEnvironment.setFontScale(1f)
    }

    @Test
    fun pickerDefinesExplicitCellSizesAndLayoutPreviews() {
        val ns = "http://schemas.android.com/apk/res/android"
        for ((resource, width, height) in
            listOf(
                Triple(R.xml.compact_widget, 2, 1),
                Triple(R.xml.square_widget, 2, 2),
                Triple(R.xml.wide_widget, 4, 2),
                Triple(R.xml.large_widget, 5, 5),
                Triple(R.xml.tall_widget, 5, 6),
            )) {
            val parser = context.resources.getXml(resource)
            while (parser.next() != org.xmlpull.v1.XmlPullParser.START_TAG) {}
            assertEquals(width, parser.getAttributeIntValue(ns, "targetCellWidth", 0))
            assertEquals(height, parser.getAttributeIntValue(ns, "targetCellHeight", 0))
            assertTrue(parser.getAttributeResourceValue(ns, "previewLayout", 0) != 0)
            parser.close()
        }
        assertEquals(6, NativeWidgets.providers.size)
    }

    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun largeTimetablesFitPrayerAndRamadanRowsWithoutClipping() {
        val base = snapshot("combined", compact = false)
        val ramadan =
            base.daily!!.copy(
                days =
                    (0L..29L).map {
                        day(date.plusDays(it)).copy(hijriMonth = 9, hijriDay = it.toInt() + 1)
                    }
            )
        val s = base.copy(ramadan = ramadan)
        for (scale in listOf(1f, 1.5f)) {
            RuntimeEnvironment.setFontScale(scale)
            for (h in listOf(400, 500)) {
                val density = context.resources.displayMetrics.density
                val width = (330 * density).toInt()
                val height = (h * density).toInt()
                val view =
                    NativeWidgetRenderer.build(context, 42, s, 330, h)
                        .apply(context, AppWidgetHostView(context)) as ViewGroup
                view.measure(
                    View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
                )
                view.layout(0, 0, width, height)
                val list = view.findViewById<ListView>(R.id.widget_list)
                assertEquals(37, list.adapter.count)
                assertTrue(list.height > 0)
                for (i in 0 until list.adapter.count) {
                    val row = list.adapter.getView(i, null, list) as ViewGroup
                    row.measure(
                        View.MeasureSpec.makeMeasureSpec(list.width, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                    )
                    row.layout(0, 0, row.measuredWidth, row.measuredHeight)
                    for (id in listOf(R.id.row_label, R.id.row_middle, R.id.row_value)) {
                        val child = row.findViewById<TextView>(id)
                        if (child.visibility == View.GONE) continue
                        val rect = android.graphics.Rect(0, 0, child.width, child.height)
                        row.offsetDescendantRectToMyCoords(child, rect)
                        assertTrue(
                            "$h, $scale, row $i: $rect",
                            rect.top >= 0 && rect.bottom <= row.height,
                        )
                        for (line in 0 until child.layout.lineCount) assertEquals(
                            0,
                            child.layout.getEllipsisCount(line),
                        )
                    }
                }
                if (scale == 1f) {
                    val bitmap =
                        android.graphics.Bitmap.createBitmap(
                            width,
                            height,
                            android.graphics.Bitmap.Config.ARGB_8888,
                        )
                    view.draw(android.graphics.Canvas(bitmap))
                    val file = java.io.File("build/widget-previews/330-$h-timetable.png")
                    requireNotNull(file.parentFile).mkdirs()
                    file.outputStream().use {
                        bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                    }
                    bitmap.recycle()
                }
            }
        }
        RuntimeEnvironment.setFontScale(1f)
    }

    @Test
    fun backgroundPreferenceDefaultsOnAndPersistsIndependentlyForEachWidget() =
        kotlinx.coroutines.runBlocking {
            for (id in listOf(810, 811)) widgetPreferences(context, id)
                .edit()
                .clear()
                .putBoolean("native-migrated", true)
                .commit()
            assertTrue(readWidgetOptions(context, 810).background)
            val options = WidgetOptions(p.id, theme = "amoled", background = false)
            saveWidgetOptions(context, 810, options)
            assertEquals(options, readWidgetOptions(context, 810))
            assertTrue(readWidgetOptions(context, 811).background)
            assertEquals(
                options.dataIdentity(p, now),
                options.copy(background = true).dataIdentity(p, now),
            )
        }

    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun transparentWidgetsKeepPanelAndActiveRowsClearAcrossSystemThemes() {
        for (night in listOf("+notnight", "+night")) {
            RuntimeEnvironment.setQualifiers(night)
            for (compact in listOf(true, false)) {
                val base = snapshot(compact = compact)
                val s = base.copy(options = base.options.copy(background = false))
                val view =
                    NativeWidgetRenderer.build(context, 42, s, 330, 400)
                        .apply(
                            context,
                            if (compact) FrameLayout(context) else AppWidgetHostView(context),
                        ) as ViewGroup
                val root = view.findViewById<View>(R.id.widget_root)
                assertEquals(
                    0,
                    android.graphics.Color.alpha(
                        (root.background as android.graphics.drawable.ColorDrawable).color
                    ),
                )
                assertEquals(
                    0xFFF2F8F4.toInt(),
                    view.findViewById<TextView>(R.id.widget_title).currentTextColor,
                )
                assertFalse(root.clipToOutline)
                val density = context.resources.displayMetrics.density
                val width = (330 * density).toInt()
                val height = (400 * density).toInt()
                view.measure(
                    View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
                )
                view.layout(0, 0, width, height)
                val bitmap =
                    android.graphics.Bitmap.createBitmap(
                        width,
                        height,
                        android.graphics.Bitmap.Config.ARGB_8888,
                    )
                view.draw(android.graphics.Canvas(bitmap))
                assertEquals(0, android.graphics.Color.alpha(bitmap.getPixel(width / 2, 2)))
                if (night == "+notnight") {
                    val file =
                        java.io.File(
                            "build/widget-previews/transparent-${if (compact) "compact" else "table"}.png"
                        )
                    requireNotNull(file.parentFile).mkdirs()
                    file.outputStream().use {
                        bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                    }
                }
                bitmap.recycle()
                if (!compact) {
                    val row = nativeWidgetRows(s).first { it.active }
                    val rendered =
                        NativeWidgetRenderer.row(context, row, s, 330, 400)
                            .apply(context, FrameLayout(context))
                    assertEquals(
                        0,
                        android.graphics.Color.alpha(
                            (rendered.findViewById<View>(R.id.widget_row).background
                                    as android.graphics.drawable.ColorDrawable)
                                .color
                        ),
                    )
                }
            }
        }
        val base = snapshot()
        val s = base.copy(options = base.options.copy(background = false, theme = "light"))
        val view =
            NativeWidgetRenderer.build(context, 42, s, 180, 140)
                .apply(context, FrameLayout(context))
        assertEquals(
            0xFF152E29.toInt(),
            view.findViewById<TextView>(R.id.compact_time).currentTextColor,
        )
    }

    @Test
    fun largerCompactWidgetsShowLiveCountdownOnlyWhenAnUpcomingEventExists() {
        val early = Instant.parse("2026-12-04T16:00:00Z")
        for (mode in listOf("prayer", "ramadan")) {
            val s = snapshot(mode).copy(now = early)
            val view =
                NativeWidgetRenderer.build(context, 42, s, 180, 220)
                    .apply(context, FrameLayout(context))
            val clock = view.findViewById<Chronometer>(R.id.compact_countdown)
            assertEquals(View.VISIBLE, clock.visibility)
            assertTrue(clock.isCountDown)
            assertEquals(if (mode == "prayer") "In %s" else "Iftar in %s", clock.format)
            val deadline =
                if (mode == "prayer") s.next!!.at else s.fastingDay!!.instant("Maghrib")!!
            assertEquals(
                Duration.between(early, deadline).toMillis(),
                clock.base - android.os.SystemClock.elapsedRealtime(),
            )
            val small =
                NativeWidgetRenderer.build(context, 42, s, 140, 80)
                    .apply(context, FrameLayout(context))
            assertEquals(View.GONE, small.findViewById<View>(R.id.compact_countdown).visibility)
        }
        val view =
            NativeWidgetRenderer.build(context, 42, snapshot("ramadan"), 180, 220)
                .apply(context, FrameLayout(context))
        assertEquals(View.GONE, view.findViewById<View>(R.id.compact_countdown).visibility)
    }

    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun prayerOnlyRowsUseAvailableHeightAndCombinedModeKeepsRowsCompact() {
        val s = snapshot(compact = false)
        for (h in listOf(400, 500, 600)) {
            val density = context.resources.displayMetrics.density
            val width = (330 * density).toInt()
            val height = (h * density).toInt()
            val view =
                NativeWidgetRenderer.build(context, 42, s, 330, h)
                    .apply(context, AppWidgetHostView(context)) as ViewGroup
            view.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
            )
            view.layout(0, 0, width, height)
            val list = view.findViewById<ListView>(R.id.widget_list)
            var total = 0
            for (i in 0 until list.adapter.count) {
                val row = list.adapter.getView(i, null, list)
                row.measure(
                    View.MeasureSpec.makeMeasureSpec(list.width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                )
                total += row.measuredHeight
            }
            assertTrue(
                "$h dp: rows $total exceed list ${list.height}, scale ${context.resources.configuration.fontScale}, subtitle ${view.findViewById<View>(R.id.widget_subtitle).height}",
                total <= list.height,
            )
            assertTrue("$h dp: unused ${list.height - total}", list.height - total <= 24 * density)
        }
        val row = nativeWidgetRows(s).first()
        fun measuredHeight(snapshot: NativeWidgetSnapshot): Int {
            val view =
                NativeWidgetRenderer.row(context, row, snapshot, 330, 600)
                    .apply(context, FrameLayout(context))
            view.measure(
                View.MeasureSpec.makeMeasureSpec(330, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            )
            return view.measuredHeight
        }
        assertTrue(
            measuredHeight(s.copy(options = s.options.copy(mode = "combined"))) < measuredHeight(s)
        )
    }
}
