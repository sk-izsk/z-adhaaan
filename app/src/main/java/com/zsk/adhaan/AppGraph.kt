package com.zsk.adhaan

import android.content.Context
import androidx.room.Room

class AppGraph private constructor(private val context: Context) {
    val store = SettingsStore(context.applicationContext)
    private val database =
        Room.databaseBuilder(context.applicationContext, CalendarDb::class.java, "calendars.db")
            .build()
    val repository = PrayerRepository(database.cache())
    val scheduler = ReminderScheduler(context.applicationContext, this)

    fun changed() {
        enqueueRefresh(context.applicationContext)
    }

    companion object {
        @Volatile private var instance: AppGraph? = null

        fun get(context: Context): AppGraph =
            instance ?: synchronized(this) { instance ?: AppGraph(context).also { instance = it } }
    }
}
