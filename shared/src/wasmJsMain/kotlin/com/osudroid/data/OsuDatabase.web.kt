package com.osudroid.data

import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.driver.web.WebWorkerSQLiteDriver
import org.w3c.dom.Worker

// The database on the web is kept in memory, whatever the path: the files of the file store it
// lists are kept in memory too (Platform.fileSystem), lost with the page. The worker can keep it in
// the origin private file system, once the files are kept there as well.
internal actual fun osuDatabaseBuilder(path: String?): RoomDatabase.Builder<OsuDatabase> =
    Room.inMemoryDatabaseBuilder { OsuDatabaseConstructor.initialize() }

// SQLite WASM in a worker, web/sqlite-worker/worker.js, which webpack bundles from the npm package
// :shared depends on.
internal actual fun osuDatabaseDriver(): SQLiteDriver = WebWorkerSQLiteDriver(createWorker())

private fun createWorker(): Worker = js("""new Worker(new URL("rimu-sqlite-worker/worker.js", import.meta.url), { type: "module" })""")
