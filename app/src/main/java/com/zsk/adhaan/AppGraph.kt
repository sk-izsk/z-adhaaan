package com.zsk.adhaan

import android.content.Context
import androidx.room.Room

class AppGraph private constructor(private val application: android.app.Application) {
    val store = SettingsStore(application)
    private val database =
        Room.databaseBuilder(application, CalendarDb::class.java, "calendars.db").build()
    val repository = PrayerRepository(database.cache())
    val scheduler = ReminderScheduler(application, this)

    fun changed(freshCalendars: Boolean = false) {
        requestWidgetRender(application)
        enqueueRefresh(application, freshCalendars)
    }

    companion object {
        @Volatile private var instance: AppGraph? = null

        fun get(context: Context): AppGraph =
            instance
                ?: synchronized(this) {
                    instance
                        ?: AppGraph(context.applicationContext as android.app.Application).also {
                            instance = it
                        }
                }
    }
}
