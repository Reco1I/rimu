package com.osudroid.data

import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.driver.bundled.BundledSQLiteDriver

internal actual fun osuDatabaseBuilder(path: String?): RoomDatabase.Builder<OsuDatabase> =
    if (path == null) {
        Room.inMemoryDatabaseBuilder { OsuDatabaseConstructor.initialize() }
    } else {
        Room.databaseBuilder(path) { OsuDatabaseConstructor.initialize() }
    }

internal actual fun osuDatabaseDriver(): SQLiteDriver = BundledSQLiteDriver()
