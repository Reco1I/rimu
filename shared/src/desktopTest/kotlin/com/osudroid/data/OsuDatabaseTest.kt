package com.osudroid.data

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class OsuDatabaseTest {

    private lateinit var directory: File

    private val file
        get() = File(directory, "databases/osu.db")

    @Before
    fun setUp() {
        directory = Files.createTempDirectory("osu-database").toFile()
    }

    @After
    fun tearDown() {
        directory.deleteRecursively()
    }

    private fun open(): OsuDatabase {
        DatabaseManager.open(file.path)
        return DatabaseManager.database
    }

    private fun openInMemory(): OsuDatabase {
        DatabaseManager.openInMemory()
        return DatabaseManager.database
    }

    private fun preset() = ModPreset(name = "Preset", serializedMods = "[]")

    @Test
    fun `a database file keeps its rows once reopened`() = runBlocking {
        open().apply { getModPresetTable().insert(preset()) }.close()
        assertTrue(file.exists())

        val database = open()
        assertEquals(listOf("Preset"), database.getModPresetTable().getAll().map { it.name })
        database.close()
    }

    @Test
    fun `a database from before the migrations is recreated`() = runBlocking {
        open().apply { getModPresetTable().insert(preset()) }.close()

        BundledSQLiteDriver().open(file.path).apply { execSQL("PRAGMA user_version = ${FIRST_MIGRATED_VERSION - 1}") }.close()

        val database = open()
        assertTrue(database.getModPresetTable().getAll().isEmpty())
        database.close()
    }

    @Test
    fun `a database of version 7 keeps its beatmaps once migrated`() = runBlocking {
        val schema = Json.parseToJsonElement(File("schemas/com.osudroid.data.OsuDatabase/7.json").readText())
            .jsonObject.getValue("database").jsonObject
        file.parentFile.mkdirs()

        BundledSQLiteDriver().open(file.path).apply {
            for (entity in schema.getValue("entities").jsonArray.map { it.jsonObject }) {
                val table = entity.getValue("tableName").jsonPrimitive.content
                fun create(sql: JsonObject) = execSQL(sql.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", table))

                create(entity)
                entity["indices"]?.jsonArray?.forEach { create(it.jsonObject) }
            }
            schema.getValue("setupQueries").jsonArray.forEach { execSQL(it.jsonPrimitive.content) }

            // A beatmap with a value in each of its columns.
            val fields = schema.getValue("entities").jsonArray.map { it.jsonObject }
                .first { it.getValue("tableName").jsonPrimitive.content == "BeatmapInfo" }
                .getValue("fields").jsonArray.map { it.jsonObject.getValue("columnName").jsonPrimitive.content }
            execSQL("INSERT INTO BeatmapInfo (${fields.joinToString { "`$it`" }}) VALUES (${fields.joinToString { if (it == "md5") "'hash'" else "1" }})")
            execSQL("PRAGMA user_version = 7")
        }.close()

        val database = open()
        assertEquals(listOf("hash"), database.getBeatmapInfoTable().getBeatmapSetList().flatMap { it.beatmaps }.map { it.md5 })
        assertTrue(database.getBeatmapStatusTable().get(listOf("hash")).isEmpty())
        database.close()
    }

    @Test
    fun `a database in memory starts empty and is never written`() = runBlocking {
        val database = openInMemory()
        database.getModPresetTable().insert(preset())
        assertEquals(1, database.getModPresetTable().getAll().size)
        database.close()

        val another = openInMemory()
        assertTrue(another.getModPresetTable().getAll().isEmpty())
        another.close()
        assertTrue(directory.listFiles().isNullOrEmpty())
    }
}
