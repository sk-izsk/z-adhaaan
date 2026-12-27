package com.zsk.adhaan

import android.R.color as system
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import java.time.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WallpaperTest {
    private val context
        get() = RuntimeEnvironment.getApplication()

    private val day =
        PrayerDay(
            LocalDate.of(2026, 12, 4),
            "America/Toronto",
            AppFixture.montrealTimes.mapValues { LocalTime.parse(it.value) },
            1448,
            6,
            25,
            "",
        )

    @Test
    fun whiteTextStaysReadableOnEveryTintedSky() {
        val accents =
            listOf(Color.Red, Color.Green, Color.Blue, Color.Yellow, Color.Magenta, Color.Cyan) +
                listOf(Color.White, Color.Gray, Color(0xFFFF8800), Color(0xFF8A5CF5))
        for (minute in listOf(0, 330, 400, 720, 900, 1000)) for (accent in accents) {
            val sky = skyAt(day, minute).towards(accent)
            for (color in listOf(sky.top, sky.bottom)) {
                val contrast = ColorUtils.calculateContrast(Color.White.toArgb(), color.toArgb())
                assertTrue("$minute $accent $contrast", contrast >= 4.5)
            }
        }
        assertEquals(skyAt(day, 720), skyAt(day, 720).towards(null))
    }

    private fun widget(settings: Settings, options: WidgetOptions = WidgetOptions("montreal")) =
        NativeWidgetRenderer.build(
            context,
            7,
            NativeWidgetSnapshot(
                options,
                settings,
                AppFixture.montreal,
                CalendarData(listOf(day), Instant.EPOCH, "test"),
                null,
                true,
                Instant.parse("2026-12-04T17:30:00Z"),
            ),
            180,
            160,
        )

    private fun View.time() = findViewById<TextView>(R.id.compact_time).currentTextColor

    private fun View.panel() = findViewById<View>(R.id.widget_root).backgroundTintList?.defaultColor

    @Test
    fun widgetsTakeWallpaperColoursAndGiveThemBack() {
        val own = Settings(listOf(AppFixture.montreal))
        val wall = own.copy(wallpaper = true)
        // One view throughout, as the home screen reuses it between updates.
        val view = widget(own).apply(context, FrameLayout(context))
        val before = view.time()
        assertNull(view.panel())

        fun check(settings: Settings, options: WidgetOptions, text: Int, panel: Int?) {
            widget(settings, options).reapply(context, view)
            assertEquals(context.getColor(text), view.time())
            assertEquals(panel?.let(context::getColor), view.panel())
        }
        val app = WidgetOptions("montreal")
        check(wall, app, system.system_neutral1_900, system.system_neutral1_50)
        check(
            wall,
            app.copy(theme = "dark"),
            system.system_neutral1_50,
            system.system_neutral1_900,
        )
        check(wall, app.copy(theme = "amoled"), system.system_neutral1_50, null)

        widget(wall, app.copy(background = false)).reapply(context, view)
        assertNull(view.panel())
        assertEquals(
            android.graphics.Color.TRANSPARENT,
            (view.findViewById<View>(R.id.widget_root).background as ColorDrawable).color,
        )
        widget(own).reapply(context, view)
        assertEquals(before, view.time())
        assertNull(view.panel())
    }

    @Test
    @Config(qualifiers = "night")
    fun automaticWidgetsUseTheDarkWallpaperColoursAtNight() {
        val view =
            widget(Settings(listOf(AppFixture.montreal), wallpaper = true))
                .apply(context, FrameLayout(context))
        assertEquals(context.getColor(system.system_neutral1_50), view.time())
        assertEquals(context.getColor(system.system_neutral1_900), view.panel())
    }
}
