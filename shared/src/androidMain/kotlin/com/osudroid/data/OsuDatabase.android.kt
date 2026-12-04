package com.osudroid.data

import android.content.Context
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.reco1l.verktex.Verktex

internal actual fun osuDatabaseBuilder(path: String?): RoomDatabase.Builder<OsuDatabase> {
    // The application's context: the host is an activity, which the database outlives.
    val context = (Verktex.host as Context).applicationContext

    return if (path == null) {
        Room.inMemoryDatabaseBuilder(context) { OsuDatabaseConstructor.initialize() }
    } else {
        Room.databaseBuilder(context, path) { OsuDatabaseConstructor.initialize() }
    }
}

internal actual fun osuDatabaseDriver(): SQLiteDriver = BundledSQLiteDriver()
