package com.zsk.adhaan

import java.time.Instant
import java.time.ZoneId

data class WidgetOptions(
    val placeId: String? = null,
    val mode: String = "prayer",
    val year: Int = 0,
    val theme: String = "app",
    val background: Boolean = true,
) {
    fun resolvedYear(place: Place, now: Instant) =
        if (year in 1900..2100) year else now.atZone(ZoneId.of(place.timezone)).year

    fun dataIdentity(place: Place, now: Instant) =
        "${place.toJson()}/$mode/${resolvedYear(place,now)}/${now.atZone(ZoneId.of(place.timezone)).toLocalDate()}"

    fun effectiveAppearance(app: Appearance): Appearance =
        when (theme) {
            "light" -> Appearance.LIGHT
            "dark" -> Appearance.DARK
            "amoled" -> Appearance.AMOLED
            else -> app
        }

    fun nextMode() =
        copy(
            mode =
                when (mode) {
                    "prayer" -> "ramadan"
                    "ramadan" -> "combined"
                    else -> "prayer"
                }
        )
}

data class WidgetSnapshot(
    val identity: String,
    val daily: CalendarData? = null,
    val ramadan: CalendarData? = null,
    val loading: Boolean = false,
)

fun visibleWidgetSnapshot(snapshot: WidgetSnapshot, identity: String) =
    if (snapshot.identity == identity) snapshot else WidgetSnapshot(identity, loading = true)
