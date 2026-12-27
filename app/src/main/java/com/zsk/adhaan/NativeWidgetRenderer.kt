package com.zsk.adhaan

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.*
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.ColorRes
import androidx.annotation.RequiresApi
import com.zsk.adhaan.WidgetColors.Accent
import com.zsk.adhaan.WidgetColors.Active
import com.zsk.adhaan.WidgetColors.Divider
import com.zsk.adhaan.WidgetColors.Ink
import com.zsk.adhaan.WidgetColors.Muted
import com.zsk.adhaan.WidgetColors.Panel
import java.time.*
import kotlinx.coroutines.*

object NativeWidgets {
    val providers =
        listOf(
            PrayerWidgetReceiver::class.java,
            CompactWidgetReceiver::class.java,
            SquareWidgetReceiver::class.java,
            WideWidgetReceiver::class.java,
            LargeWidgetReceiver::class.java,
            TallWidgetReceiver::class.java,
        )

    fun ids(context: Context): List<Int> {
        val manager = AppWidgetManager.getInstance(context)
        return providers.flatMap {
            manager.getAppWidgetIds(ComponentName(context, it)).toList()
        }
    }

    fun exists(context: Context, id: Int): Boolean {
        val name =
            AppWidgetManager.getInstance(context).getAppWidgetInfo(id)?.provider?.className
                ?: return false
        return name in providers.map { it.name }.toSet()
    }

    fun isCompact(context: Context, id: Int): Boolean {
        val name =
            AppWidgetManager.getInstance(context).getAppWidgetInfo(id)?.provider?.className
                ?: return false
        return listOf(
                CompactWidgetReceiver::class.java,
                SquareWidgetReceiver::class.java,
                WideWidgetReceiver::class.java,
            )
            .any { it.name == name }
    }

    suspend fun cached(context: Context, id: Int): NativeWidgetSnapshot {
        val graph = AppGraph.get(context)
        val settings = graph.store.current()
        val options = readWidgetOptions(context, id)
        return readCachedWidget(
            graph.repository,
            options,
            settings,
            isCompact(context, id),
            Instant.now(),
            widgetPreferences(context, id).getString("native-error", null),
        )
    }

    suspend fun render(context: Context, id: Int, allowFetch: Boolean = true) {
        if (!exists(context, id)) return
        // Bound local reads. No Glance session, rendering worker, HTTP call, or spinner is
        // involved.
        val snapshot =
            try {
                withTimeoutOrNull(2000) { cached(context, id) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
        val manager = AppWidgetManager.getInstance(context)
        val size = manager.getAppWidgetOptions(id)
        val resolved =
            snapshot
                ?: NativeWidgetSnapshot(
                    WidgetOptions(),
                    Settings(),
                    null,
                    null,
                    null,
                    isCompact(context, id),
                    Instant.now(),
                    "Open app to refresh saved times",
                )
        val views = NativeWidgetRenderer.forOptions(context, id, resolved, size)
        manager.updateAppWidget(id, views)
        if (Build.VERSION.SDK_INT < 31 && !resolved.compact) {
            @Suppress("DEPRECATION") manager.notifyAppWidgetViewDataChanged(id, R.id.widget_list)
        }
        resolved.place?.let { p ->
            val times =
                resolved.daily
                    ?.days
                    .orEmpty()
                    .flatMap { d ->
                        displayNames.mapNotNull { d.instant(it) } +
                            listOfNotNull(d.instant("Imsak"))
                    }
                    .filter { it > resolved.now }
            scheduleWidgetBoundary(
                context,
                id,
                (times + resolved.today.plusDays(1).atStartOfDay(ZoneId.of(p.timezone)).toInstant())
                    .min(),
            )
        }
        if (allowFetch && resolved.needsFetch) enqueueWidgetRefresh(context, id)
    }
}

data class NativeWidgetPalette(
    val text: Int,
    val muted: Int,
    val accent: Int,
    val highlight: Int,
    val divider: Int,
    val background: Int,
)

fun nativeWidgetPalette(
    context: Context,
    options: WidgetOptions,
    settings: Settings,
): NativeWidgetPalette {
    if (!options.background) {
        val lightWallpaper = options.theme == "light"
        return NativeWidgetPalette(
            if (lightWallpaper) 0xFF152E29.toInt() else 0xFFF2F8F4.toInt(),
            if (lightWallpaper) 0xFF334E45.toInt() else 0xFFD8E8E2.toInt(),
            if (lightWallpaper) 0xFF006B50.toInt() else 0xFF70E2C3.toInt(),
            android.R.color.transparent,
            if (lightWallpaper) 0x33243C34 else 0x33FFFFFF,
            android.R.color.transparent,
        )
    }
    val appearance = options.effectiveAppearance(settings.appearance)
    val dark =
        appearance == Appearance.DARK ||
            appearance == Appearance.AMOLED ||
            (appearance == Appearance.SYSTEM &&
                context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
                    Configuration.UI_MODE_NIGHT_YES)
    return if (dark)
        NativeWidgetPalette(
            0xFFF2F8F4.toInt(),
            0xFFB5CCC5.toInt(),
            0xFF70E2C3.toInt(),
            R.drawable.widget_row_active_dark,
            0xFF183038.toInt(),
            if (appearance == Appearance.AMOLED) R.drawable.widget_background_amoled
            else R.drawable.widget_background_dark,
        )
    else
        NativeWidgetPalette(
            0xFF152E29.toInt(),
            0xFF46645A.toInt(),
            0xFF006B50.toInt(),
            R.drawable.widget_row_active_light,
            0xFFE8F2EC.toInt(),
            R.drawable.widget_background_light,
        )
}

/** One colour role: the app's own day and night values, and the wallpaper colours for each. */
private class WidgetColor(
    val day: Int,
    val night: Int,
    @ColorRes val wallpaper: Int,
    @ColorRes val wallpaperDay: Int,
    @ColorRes val wallpaperNight: Int,
)

@RequiresApi(31)
private object WidgetColors {
    val Ink =
        WidgetColor(
            0xFF152E29.toInt(),
            0xFFF2F8F4.toInt(),
            R.color.widget_text,
            android.R.color.system_neutral1_900,
            android.R.color.system_neutral1_50,
        )
    val Muted =
        WidgetColor(
            0xFF46645A.toInt(),
            0xFFB5CCC5.toInt(),
            R.color.widget_muted,
            android.R.color.system_neutral2_700,
            android.R.color.system_neutral2_200,
        )
    val Accent =
        WidgetColor(
            0xFF006B50.toInt(),
            0xFF70E2C3.toInt(),
            R.color.widget_accent,
            android.R.color.system_accent1_600,
            android.R.color.system_accent1_200,
        )
    val Divider =
        WidgetColor(
            0xFFE8F2EC.toInt(),
            0xFF183038.toInt(),
            R.color.widget_divider,
            android.R.color.system_neutral2_100,
            android.R.color.system_neutral2_800,
        )
    val Panel =
        WidgetColor(
            0xFFF3F9F6.toInt(),
            0xFF0D2026.toInt(),
            R.color.widget_panel,
            android.R.color.system_neutral1_50,
            android.R.color.system_neutral1_900,
        )
    val Active =
        WidgetColor(
            0xFFD5EFE3.toInt(),
            0xFF163E34.toInt(),
            R.color.widget_active,
            android.R.color.system_accent1_100,
            android.R.color.system_accent1_700,
        )
}

private val NativeWidgetSnapshot.appearance
    get() = options.effectiveAppearance(settings.appearance)

/** The wallpaper version of [color] for this widget's light, dark or automatic look. */
private fun NativeWidgetSnapshot.wallpaperColor(color: WidgetColor) =
    when (appearance) {
        Appearance.SYSTEM -> color.wallpaper
        Appearance.LIGHT -> color.wallpaperDay
        else -> color.wallpaperNight
    }

@RequiresApi(31)
private fun RemoteViews.paint(
    view: Int,
    method: String,
    color: WidgetColor,
    s: NativeWidgetSnapshot,
) {
    if (s.settings.wallpaper) setColor(view, method, s.wallpaperColor(color))
    else if (s.appearance == Appearance.SYSTEM) setColorInt(view, method, color.day, color.night)
}

/** Recolours the rounded background, or clears an earlier tint. True black stays black. */
@RequiresApi(31)
private fun RemoteViews.tintBackground(view: Int, color: WidgetColor?, s: NativeWidgetSnapshot) {
    val black = view == R.id.widget_root && s.appearance == Appearance.AMOLED
    if (color != null && s.settings.wallpaper && s.options.background && !black)
        setColorStateList(view, "setBackgroundTintList", s.wallpaperColor(color))
    else setColorStateList(view, "setBackgroundTintList", null as ColorStateList?)
}

private val stepViews =
    listOf(
        R.id.compact_step_1,
        R.id.compact_step_2,
        R.id.compact_step_3,
        R.id.compact_step_4,
        R.id.compact_step_5,
        R.id.compact_step_6,
    )

object NativeWidgetRenderer {
    fun forOptions(
        context: Context,
        id: Int,
        s: NativeWidgetSnapshot,
        options: android.os.Bundle,
    ): RemoteViews {
        val sizes = widgetSizes(options, s.compact)
        if (Build.VERSION.SDK_INT >= 31) {
            val variants = sizes.associateWith { size ->
                build(context, id, s, size.width.toInt(), size.height.toInt())
            }
            return if (variants.size == 1) variants.values.first() else RemoteViews(variants)
        }
        return RemoteViews(
            build(context, id, s, sizes.last().width.toInt(), sizes.last().height.toInt()),
            build(context, id, s, sizes.first().width.toInt(), sizes.first().height.toInt()),
        )
    }

    fun build(
        context: Context,
        id: Int,
        s: NativeWidgetSnapshot,
        width: Int,
        height: Int,
    ): RemoteViews {
        val views =
            RemoteViews(
                context.packageName,
                if (s.compact && height < 116) R.layout.widget_compact_small
                else if (s.compact && width >= 260) R.layout.widget_compact_wide
                else if (s.compact) R.layout.widget_compact else R.layout.widget_table,
            )
        val colors = nativeWidgetPalette(context, s.options, s.settings)
        views.setInt(R.id.widget_root, "setBackgroundResource", colors.background)
        views.setBoolean(R.id.widget_root, "setClipToOutline", s.options.background)
        views.setTextViewText(R.id.widget_title, s.place?.name?.substringBefore(",") ?: "Z Azan")
        views.setTextColor(R.id.widget_title, colors.text)
        views.setInt(R.id.widget_refresh, "setColorFilter", colors.muted)
        views.setInt(R.id.widget_settings, "setColorFilter", colors.muted)
        views.setOnClickPendingIntent(R.id.widget_refresh, widgetAction(context, id, "refresh"))
        views.setOnClickPendingIntent(
            R.id.widget_settings,
            PendingIntent.getActivity(
                context,
                id,
                configIntent(context, id),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ),
        )
        views.setTextColor(R.id.widget_status, colors.muted)
        val p = s.place
        if (s.compact) {
            val fasting = s.options.mode == "ramadan"
            // One-row widgets dedicate their entire area to the event and its time.
            views.setViewVisibility(
                R.id.widget_status,
                if (height < 88) View.GONE else View.VISIBLE,
            )
            if (width < 200 && height >= 116) {
                views.setViewVisibility(R.id.widget_refresh, View.GONE)
                views.setViewVisibility(R.id.widget_settings, View.GONE)
            }
            views.setViewVisibility(R.id.compact_prayer, if (fasting) View.GONE else View.VISIBLE)
            views.setViewVisibility(R.id.compact_fasting, if (fasting) View.VISIBLE else View.GONE)
            views.setTextColor(R.id.compact_event, colors.accent)
            views.setTextColor(R.id.compact_time, colors.text)
            views.setTextColor(R.id.compact_sehri_label, colors.muted)
            views.setTextColor(R.id.compact_iftar_label, colors.muted)
            views.setTextColor(R.id.compact_sehri, colors.text)
            views.setTextColor(R.id.compact_iftar, colors.accent)
            if (fasting) {
                val d = s.fastingDay
                views.setTextViewText(
                    R.id.compact_sehri_label,
                    if (p?.sehriUsesImsak == true) "Imsak" else "Sehri",
                )
                views.setTextViewText(
                    R.id.compact_sehri,
                    formatTime(
                        d?.times?.get(if (p?.sehriUsesImsak == true) "Imsak" else "Fajr"),
                        s.settings.twelveHour,
                    ),
                )
                views.setTextViewText(
                    R.id.compact_iftar,
                    formatTime(d?.times?.get("Maghrib"), s.settings.twelveHour),
                )
                views.setTextViewText(
                    R.id.widget_status,
                    if (p == null) s.error ?: "Choose a place"
                    else if (d == null) "No saved times · tap refresh"
                    else if (s.saved) "Saved · ${compactFastingCaption(s)}"
                    else compactFastingCaption(s),
                )
            } else {
                val next = s.next
                views.setTextViewText(
                    R.id.compact_event,
                    next?.let { "Next ${it.name}" } ?: "Next prayer",
                )
                views.setTextViewText(
                    R.id.compact_time,
                    formatTime(
                        next?.at?.atZone(ZoneId.of(p?.timezone ?: "UTC"))?.toLocalTime(),
                        s.settings.twelveHour,
                    ),
                )
                views.setTextViewText(
                    R.id.widget_status,
                    when {
                        p == null -> s.error ?: "Choose a place"
                        next == null -> "No saved time · tap refresh"
                        s.saved -> "Saved timetable"
                        next.date != s.today -> "Tomorrow"
                        else -> "Today"
                    },
                )
            }
            val fastingDeadline =
                s.fastingDay?.let { d ->
                    val sehri = d.instant(if (p?.sehriUsesImsak == true) "Imsak" else "Fajr")
                    val iftar = d.instant("Maghrib")
                    when {
                        sehri != null && sehri > s.now -> "Sehri" to sehri
                        iftar != null && iftar > s.now -> "Iftar" to iftar
                        else -> null
                    }
                }
            val deadline = if (fasting) fastingDeadline?.second else s.next?.at
            val showCountdown = height >= 180 && deadline != null
            views.setViewVisibility(
                R.id.compact_countdown,
                if (showCountdown) View.VISIBLE else View.GONE,
            )
            views.setTextColor(R.id.compact_countdown, colors.muted)
            if (showCountdown) {
                views.setChronometerCountDown(R.id.compact_countdown, true)
                views.setChronometer(
                    R.id.compact_countdown,
                    android.os.SystemClock.elapsedRealtime() +
                        Duration.between(s.now, deadline).toMillis(),
                    if (fasting) "${fastingDeadline!!.first} in %s" else "In %s",
                    true,
                )
            }
            views.setOnClickPendingIntent(
                R.id.widget_root,
                if (p == null)
                    PendingIntent.getActivity(
                        context,
                        id,
                        configIntent(context, id),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    )
                else
                    PendingIntent.getActivity(
                        context,
                        id,
                        openIntent(
                            context,
                            p.id,
                            "today",
                            date = (if (fasting) s.today else s.next?.date ?: s.today).toString(),
                        ),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    ),
            )
            if (
                height < 116 &&
                    p != null &&
                    !s.saved &&
                    ((fasting && s.fastingDay != null) || (!fasting && s.next != null))
            )
                views.setTextViewText(
                    R.id.widget_status,
                    "${p.name.substringBefore(",")} · ${if(fasting || s.next?.date==s.today) "Today" else "Tomorrow"}",
                )
            if (
                height < 116 &&
                    p != null &&
                    ((fasting && s.fastingDay == null) || (!fasting && s.next == null))
            )
                views.setTextViewText(R.id.widget_status, "Tap to open app")
            if (!fasting && height >= 150) showSteps(views, s, colors.accent)
            followSystemColors(views, s, true)
            return views
        }
        val year = p?.let { s.options.resolvedYear(it, s.now) } ?: s.now.atZone(ZoneOffset.UTC).year
        views.setTextViewText(
            R.id.widget_subtitle,
            if (s.options.mode == "ramadan") "Ramadan $year"
            else
                s.next?.let {
                    "Next ${it.name} · ${formatTime(it.at.atZone(ZoneId.of(p!!.timezone)).toLocalTime(),s.settings.twelveHour)}"
                } ?: "Prayer times",
        )
        views.setTextColor(R.id.widget_subtitle, colors.accent)
        views.setTextViewText(
            R.id.widget_empty,
            if (p == null) s.error ?: "Choose a place in widget settings"
            else "No saved times. Tap refresh.",
        )
        views.setTextColor(R.id.widget_empty, colors.muted)
        views.setEmptyView(R.id.widget_list, R.id.widget_empty)
        val openApp =
            PendingIntent.getActivity(
                context,
                id,
                Intent(context, MainActivity::class.java).putExtra("place", p?.id),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        views.setOnClickPendingIntent(R.id.widget_title, openApp)
        views.setOnClickPendingIntent(R.id.widget_empty, openApp)
        val rows = nativeWidgetRows(s)
        if (Build.VERSION.SDK_INT >= 31) {
            val items =
                RemoteViews.RemoteCollectionItems.Builder()
                    .setHasStableIds(true)
                    .setViewTypeCount(1)
            rows.forEach { row -> items.addItem(row.id, row(context, row, s, width, height)) }
            views.setRemoteAdapter(R.id.widget_list, items.build())
        } else {
            @Suppress("DEPRECATION")
            views.setRemoteAdapter(
                R.id.widget_list,
                Intent(context, WidgetTableService::class.java)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                    .putExtra("width", width)
                    .putExtra("height", height)
                    .setData(
                        Uri.parse("zadhaan://table/$id/${s.identity.hashCode()}/$width/$height")
                    ),
            )
        }
        val template =
            Intent(context, MainActivity::class.java)
                .putExtra("place", p?.id)
                .putExtra("year", year)
                .setData(Uri.parse("zadhaan://row/$id"))
        views.setPendingIntentTemplate(
            R.id.widget_list,
            PendingIntent.getActivity(
                context,
                id,
                template,
                PendingIntent.FLAG_UPDATE_CURRENT or
                    if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0,
            ),
        )
        views.setTextViewText(
            R.id.widget_mode,
            when (s.options.mode) {
                "ramadan" -> "Ramadan"
                "combined" -> "Both tables"
                else -> "Prayers"
            },
        )
        views.setTextColor(R.id.widget_mode, colors.muted)
        views.setOnClickPendingIntent(R.id.widget_mode, widgetAction(context, id, "mode"))
        for ((view, action) in
            listOf(R.id.widget_previous to "previous", R.id.widget_next to "next")) {
            views.setInt(view, "setColorFilter", colors.muted)
            views.setOnClickPendingIntent(view, widgetAction(context, id, action))
        }
        views.setViewVisibility(R.id.widget_previous, if (width < 220) View.GONE else View.VISIBLE)
        views.setViewVisibility(R.id.widget_status, if (s.saved) View.VISIBLE else View.GONE)
        views.setTextViewText(R.id.widget_status, s.error ?: "Saved timetable · tap refresh")
        followSystemColors(views, s, false)
        return views
    }

    /** The day's six times as bars: brightest now, half-bright when passed, faint when ahead. */
    private fun showSteps(views: RemoteViews, s: NativeWidgetSnapshot, accent: Int) {
        val p = s.place ?: return
        val day = s.fastingDay ?: return
        val current = currentPrayer(day, s.daily!!.days, p, s.now)
        views.setViewVisibility(R.id.compact_steps, View.VISIBLE)
        displayNames.zip(stepViews).forEach { (name, view) ->
            val passed = day.instant(name)?.let { it <= s.now } ?: false
            views.setInt(view, "setColorFilter", accent)
            views.setInt(
                view,
                "setImageAlpha",
                if (name == current) 255 else if (passed) 128 else 48,
            )
        }
    }

    /** Colours the home screen resolves itself: day or night, and the wallpaper's. */
    private fun followSystemColors(views: RemoteViews, s: NativeWidgetSnapshot, compact: Boolean) {
        if (Build.VERSION.SDK_INT < 31) return
        views.tintBackground(R.id.widget_root, Panel, s)
        if (!s.options.background) return
        if (!s.settings.wallpaper && s.appearance == Appearance.SYSTEM)
            views.setInt(
                R.id.widget_root,
                "setBackgroundResource",
                R.drawable.widget_background_system,
            )
        val text =
            if (compact) listOf(R.id.widget_title, R.id.compact_time, R.id.compact_sehri)
            else listOf(R.id.widget_title)
        val muted =
            if (compact)
                listOf(
                    R.id.widget_status,
                    R.id.compact_sehri_label,
                    R.id.compact_iftar_label,
                    R.id.compact_countdown,
                )
            else listOf(R.id.widget_mode, R.id.widget_status, R.id.widget_empty)
        val accent =
            if (compact) listOf(R.id.compact_event, R.id.compact_iftar)
            else listOf(R.id.widget_subtitle)
        val icons =
            if (compact) listOf(R.id.widget_refresh, R.id.widget_settings)
            else
                listOf(
                    R.id.widget_refresh,
                    R.id.widget_settings,
                    R.id.widget_previous,
                    R.id.widget_next,
                )
        text.forEach { views.paint(it, "setTextColor", Ink, s) }
        muted.forEach { views.paint(it, "setTextColor", Muted, s) }
        accent.forEach { views.paint(it, "setTextColor", Accent, s) }
        icons.forEach { views.paint(it, "setColorFilter", Muted, s) }
        if (compact) stepViews.forEach { views.paint(it, "setColorFilter", Accent, s) }
    }

    fun row(
        context: Context,
        row: WidgetTableRow,
        s: NativeWidgetSnapshot,
        width: Int,
        height: Int,
    ): RemoteViews {
        val colors = nativeWidgetPalette(context, s.options, s.settings)
        return RemoteViews(context.packageName, R.layout.widget_row).apply {
            setTextViewText(R.id.row_label, row.label)
            setTextViewText(R.id.row_middle, row.middle)
            setTextViewText(R.id.row_value, row.value)
            setViewVisibility(R.id.row_value, if (row.value.isEmpty()) View.GONE else View.VISIBLE)
            setViewVisibility(
                R.id.row_middle,
                if (row.middle.isEmpty()) View.GONE else View.VISIBLE,
            )
            val color =
                if (row.active) colors.accent else if (row.heading) colors.muted else colors.text
            listOf(R.id.row_label, R.id.row_middle, R.id.row_value).forEach { view ->
                setTextColor(view, color)
                setTextViewTextSize(
                    view,
                    TypedValue.COMPLEX_UNIT_SP,
                    if (row.heading) 14f
                    else if (view == R.id.row_label) {
                        if (width >= 300 && height >= 400) 17f else 15f
                    } else if (width >= 300 && height >= 400) 20f
                    else if (width < 240) 16f else 18f,
                )
                setInt(
                    view,
                    "setPaintFlags",
                    if (row.active)
                        android.graphics.Paint.FAKE_BOLD_TEXT_FLAG or
                            android.graphics.Paint.ANTI_ALIAS_FLAG
                    else android.graphics.Paint.ANTI_ALIAS_FLAG,
                )
            }
            setInt(
                R.id.widget_row,
                "setBackgroundResource",
                if (row.active) colors.highlight else android.R.color.transparent,
            )
            setInt(R.id.row_divider, "setBackgroundColor", colors.divider)
            if (Build.VERSION.SDK_INT >= 31 && row.screen == "today" && !row.heading)
                setViewLayoutHeight(
                    R.id.widget_row_content,
                    (if (s.options.mode == "prayer")
                            ((height -
                                    122f -
                                    18f * context.resources.configuration.fontScale -
                                    if (s.saved) 32f * context.resources.configuration.fontScale
                                    else 0f) / 6f)
                                .coerceAtLeast(36f)
                        else 40f)
                        .coerceAtLeast(24f * context.resources.configuration.fontScale + 16f),
                    TypedValue.COMPLEX_UNIT_DIP,
                )
            if (Build.VERSION.SDK_INT >= 31) {
                // Rows are reused, so an inactive one must also drop its old tint.
                tintBackground(R.id.widget_row, Active.takeIf { row.active }, s)
                if (s.options.background) {
                    val ink = if (row.active) Accent else if (row.heading) Muted else Ink
                    for (view in listOf(R.id.row_label, R.id.row_middle, R.id.row_value)) paint(
                        view,
                        "setTextColor",
                        ink,
                        s,
                    )
                    if (row.active && !s.settings.wallpaper && s.appearance == Appearance.SYSTEM)
                        setInt(
                            R.id.widget_row,
                            "setBackgroundResource",
                            R.drawable.widget_row_active_system,
                        )
                    paint(R.id.row_divider, "setBackgroundColor", Divider, s)
                }
            }
            if (!row.heading)
                setOnClickFillInIntent(
                    R.id.widget_row,
                    Intent().putExtra("date", row.date?.toString()).putExtra("screen", row.screen),
                )
        }
    }
}

fun configIntent(context: Context, id: Int) =
    Intent(context, WidgetConfigActivity::class.java)
        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        .setData(Uri.parse("zadhaan://widget/$id"))

fun openIntent(
    context: Context,
    place: String,
    mode: String,
    year: Int? = null,
    date: String? = null,
) =
    Intent(context, MainActivity::class.java)
        .putExtra("place", place)
        .putExtra("screen", if (mode == "ramadan") "ramadan" else "today")
        .putExtra("year", year ?: 0)
        .putExtra("date", date)
        .setData(Uri.parse("zadhaan://open/$place/$mode/${year ?: 0}/${date ?: "today"}"))

private fun widgetAction(context: Context, id: Int, action: String) =
    PendingIntent.getBroadcast(
        context,
        id,
        Intent(context, WidgetActionReceiver::class.java)
            .putExtra("widget", id)
            .putExtra("action", action)
            .setData(Uri.parse("zadhaan://action/$id/$action")),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

fun widgetSizes(options: android.os.Bundle, compact: Boolean): List<android.util.SizeF> {
    if (Build.VERSION.SDK_INT >= 31) {
        @Suppress("DEPRECATION")
        val actual =
            options
                .getParcelableArrayList<android.util.SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
                .orEmpty()
                .filter {
                    it.width.isFinite() && it.height.isFinite() && it.width > 0 && it.height > 0
                }
                .distinct()
                .take(4)
        if (actual.isNotEmpty()) return actual
    }
    val minW =
        options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, if (compact) 140 else 250)
    val minH =
        options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, if (compact) 90 else 300)
    val maxW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, minW)
    val maxH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, minH)
    return listOf(
            android.util.SizeF(minW.toFloat(), maxH.toFloat()),
            android.util.SizeF(maxW.toFloat(), minH.toFloat()),
        )
        .distinct()
}
