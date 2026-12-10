import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.w3c.dom.Element

// The game: gameplay, beatmaps, difficulty, mods, scoring and UI, shared by its applications
// (:androidApp, :desktopApp and :webApp), with the targets of Verktex, see docs/multiplatform-game.md
// and docs/web.md.
// commonMain is common Kotlin, which can't depend on Android or the JVM (checkCommonSources checks
// it). androidMain is the Android side of the game (the database, the views, the features only
// Android has), with its resources.
plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("com.android.kotlin.multiplatform.library")
    id("com.google.devtools.ksp") version "2.3.14"
    id("org.jetbrains.kotlin.plugin.serialization")
    // Room's, which gives KSP the folder of the database's schemas (see room3 below). It's applied
    // here, with KSP, so that it sees KSP's tasks.
    id("androidx.room3") version "3.0.3"
}

// The localizations come from the language pack, an Android library. Its resources are read where
// each platform runs: by Android itself, and from these same files on the other platforms. The game
// refers to them through Res, generated from the language pack's names.
val languagePack: Configuration = configurations.create("languagePack") {
    isCanBeConsumed = false
    isTransitive = false
}

dependencies {
    languagePack("com.github.osudroid:language-pack:${providers.gradleProperty("languagePackVersion").get()}@aar")
}

/**
 * Generates Res, the keys of the strings and string arrays of the language pack, and the strings of
 * each of its languages as `strings/<locale>.json` assets, which Verktex's Localization reads.
 */
abstract class GenerateStringResources : DefaultTask() {

    @get:InputFiles
    abstract val languagePack: ConfigurableFileCollection

    /**
     * English resource files with strings that aren't in the language pack yet.
     */
    @get:InputFiles
    abstract val extraStrings: ConfigurableFileCollection

    /**
     * English resource files with strings that replace the language pack's, where it says what
     * rimu! says differently.
     */
    @get:InputFiles
    abstract val overrideStrings: ConfigurableFileCollection

    /**
     * The strings that name the game, in which `osu!droid` is replaced by `rimu!` in every language.
     * The ones naming osu!droid's server, website, folder or star rating keep it.
     */
    @get:Input
    abstract val brandedStrings: SetProperty<String>

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @get:OutputDirectory
    abstract val assetsDirectory: DirectoryProperty

    /**
     * Android resources with the [branded][brandedStrings] strings of each language, which replace
     * the language pack's where Android resolves them (e.g. the manifest's labels).
     */
    @get:OutputDirectory
    abstract val androidResourcesDirectory: DirectoryProperty

    private class Strings {
        val strings = sortedMapOf<String, String>()
        val arrays = sortedMapOf<String, List<String>>()
    }

    @TaskAction
    fun generate() {
        val locales = sortedMapOf<String, Strings>()
        // The qualifier of each locale's resource folder, e.g. "-pt-rBR".
        val qualifiers = mutableMapOf("en" to "")

        fun read(input: java.io.InputStream, into: Strings) {
            val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(input)
            val resources = document.documentElement.childNodes

            for (i in 0 until resources.length) {
                val node = resources.item(i) as? Element ?: continue
                val name = node.getAttribute("name")
                when (node.tagName) {
                    "string" -> into.strings[name] = unescape(node.textContent)
                    "string-array" -> {
                        val items = node.getElementsByTagName("item")
                        into.arrays[name] = List(items.length) { unescape(items.item(it).textContent) }
                    }
                }
            }
        }

        val english = locales.getOrPut("en") { Strings() }

        // The language pack's strings replace the ones not in it yet, as Android resolves them.
        extraStrings.forEach { file -> file.inputStream().use { read(it, english) } }

        ZipFile(languagePack.singleFile).use { zip ->
            val folder = Regex("^res/values(-[^/]+)?/[^/]+\\.xml$")
            for (entry in zip.entries()) {
                val match = folder.matchEntire(entry.name) ?: continue
                val locale = match.groupValues[1].removePrefix("-").ifEmpty { "en" }.replace("-r", "-")
                qualifiers[locale] = match.groupValues[1]
                zip.getInputStream(entry).use { read(it, locales.getOrPut(locale) { Strings() }) }
            }
        }

        val branded = brandedStrings.get()
        for (values in locales.values) {
            for (key in branded) {
                values.strings[key]?.let { values.strings[key] = it.replace("osu!droid", "rimu!") }
            }
        }

        overrideStrings.forEach { file -> file.inputStream().use { read(it, english) } }

        val file = outputDirectory.get().file("com/osudroid/resources/Res.kt").asFile
        file.parentFile.mkdirs()
        file.writeText(buildString {
            appendLine("// Generated from the language pack by :shared:generateStringResources, don't edit.")
            appendLine("package com.osudroid.resources")
            appendLine()
            appendLine("import com.reco1l.verktex.localization.LocalizedString")
            appendLine("import com.reco1l.verktex.localization.LocalizedStringArray")
            appendLine("import kotlin.jvm.JvmField")
            appendLine()
            appendLine("@Suppress(\"ClassName\", \"ObjectPropertyName\", \"SpellCheckingInspection\")")
            appendLine("object Res {")
            appendLine("    object string {")
            english.strings.keys.forEach { appendLine("        @JvmField val `$it` = LocalizedString(\"$it\")") }
            appendLine("    }")
            appendLine()
            appendLine("    object array {")
            english.arrays.keys.forEach { appendLine("        @JvmField val `$it` = LocalizedStringArray(\"$it\")") }
            appendLine("    }")
            appendLine("}")
        })

        val resources = androidResourcesDirectory.get().asFile
        resources.deleteRecursively()
        for ((locale, values) in locales) {
            val keys = branded.filter { it in values.strings }
            if (keys.isEmpty()) continue
            val folder = resources.resolve("values" + qualifiers.getValue(locale)).apply { mkdirs() }
            folder.resolve("strings_rimu.xml").writeText(buildString {
                appendLine("<?xml version=\"1.0\" encoding=\"utf-8\"?>")
                appendLine("<!-- Generated by :shared:generateStringResources, don't edit. -->")
                appendLine("<resources>")
                keys.forEach { appendLine("    <string name=\"$it\">${escape(values.strings.getValue(it))}</string>") }
                appendLine("</resources>")
            })
        }

        val strings = assetsDirectory.get().dir("strings").asFile
        strings.deleteRecursively()
        strings.mkdirs()
        for ((locale, values) in locales) {
            val content = sortedMapOf<String, Any>()
            content.putAll(values.strings)
            content.putAll(values.arrays)
            strings.resolve("$locale.json").writeText(groovy.json.JsonOutput.prettyPrint(groovy.json.JsonOutput.toJson(content)))
        }
    }

    // Writes text as an Android string resource, escaped as unescape reads it.
    private fun escape(text: String) = buildString {
        for (c in text) {
            when (c) {
                '\\', '\'', '"', '@', '?' -> append('\\').append(c)
                '\n' -> append("\\n")
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                else -> append(c)
            }
        }
    }

    // Android's rules for string resources: quotes keep whitespace and aren't shown, whitespace
    // outside them collapses into a space, and backslashes escape characters.
    private fun unescape(text: String) = buildString {
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                c == '"' -> inQuotes = !inQuotes

                c == '\\' && i + 1 < text.length -> {
                    i++
                    when (val next = text[i]) {
                        'n' -> append('\n')
                        't' -> append('\t')
                        'u' -> if (i + 4 < text.length) {
                            append(text.substring(i + 1, i + 5).toInt(16).toChar())
                            i += 4
                        }
                        else -> append(next)
                    }
                }

                c.isWhitespace() && !inQuotes -> if (isNotEmpty() && last() != ' ') append(' ')

                else -> append(c)
            }
            i++
        }
    }.trim(' ')
}

val generateStringResources = tasks.register<GenerateStringResources>("generateStringResources") {
    languagePack.from(configurations.named("languagePack"))
    extraStrings.from(layout.projectDirectory.file("strings/strings_temporary_for_locals.xml"))
    overrideStrings.from(layout.projectDirectory.file("strings/strings_rimu.xml"))
    brandedStrings.set(
        setOf(
            "act_import_beatmap",
            "act_import_file",
            "act_import_replay",
            "act_import_skin",
            "multi_mode_window_alert_message",
            "multiplayer_room_welcome",
            "results_game_version",
        )
    )
    outputDirectory.set(layout.buildDirectory.dir("generated/resources/commonMain/kotlin"))
    assetsDirectory.set(layout.buildDirectory.dir("generated/resources/assets"))
    androidResourcesDirectory.set(layout.buildDirectory.dir("generated/resources/android"))
}

/**
 * Writes the online server the game is built for (com.osudroid.online.OnlineBuildConfig), see OnlineServer.
 */
abstract class GenerateOnlineConfig : DefaultTask() {

    @get:Input
    abstract val serverUrl: Property<String>

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun generate() {
        val url = serverUrl.get().trim()
        require(url.isEmpty() || url.startsWith("http://") || url.startsWith("https://")) {
            "The online server must be an http(s) address, not \"$url\""
        }
        val escaped = url.replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$")

        val file = outputDirectory.get().file("com/osudroid/online/OnlineBuildConfig.kt").asFile
        file.parentFile.mkdirs()
        file.writeText(
            """
            |// Generated by :shared:generateOnlineConfig, don't edit.
            |package com.osudroid.online
            |
            |internal object OnlineBuildConfig {
            |
            |    /**
            |     * The address of the online server the game was built for, osu!droid's when empty.
            |     */
            |    const val SERVER_URL: String = "$escaped"
            |}
            |""".trimMargin()
        )
    }
}

// The online server the game is built for: osu!droid's by default, or another such as the mock server with
// -PonlineServer=http://localhost:3000 (or the RIMU_ONLINE_SERVER environment variable).
val generateOnlineConfig = tasks.register<GenerateOnlineConfig>("generateOnlineConfig") {
    serverUrl.set(
        providers.gradleProperty("onlineServer")
            .orElse(providers.environmentVariable("RIMU_ONLINE_SERVER"))
            .orElse("")
    )
    outputDirectory.set(layout.buildDirectory.dir("generated/online/commonMain/kotlin"))
}

/**
 * Fails when common code uses the JVM. Both targets are JVMs, so the compiler lets commonMain see
 * the JDK; this catches what it doesn't: Java imports and the stdlib members only the JVM has.
 * Comments are skipped, and so are what strings hold.
 */
abstract class CheckCommonSources : DefaultTask() {

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sources: ConfigurableFileCollection

    @get:OutputFile
    abstract val report: RegularFileProperty

    private val forbidden = mapOf(
        Regex("""^\s*import (java|javax)\.""") to "a Java import",
        Regex("""\bjava\.(lang|util|io|text|net|nio|math|time)\.""") to "a Java class",
        Regex("""\bString\.format\b|\.format\(Locale|"\.format\(""") to "String.format, use formatString",
        Regex("""\bSystem\.(currentTimeMillis|nanoTime|getProperty|getenv|exit|arraycopy)\b""") to "System, use kotlin.time or Platform",
        Regex("""\.javaClass\b|::class\.java\b""") to "a Java class reference, use ::class",
        Regex("""\bDispatchers\.IO\b""") to "Dispatchers.IO, which isn't common",
        Regex("""(?<![.\w])Math\.[a-zA-Z]""") to "java.lang.Math, use kotlin.math",
        Regex("""\brunBlocking\b""") to "runBlocking, which isn't common",
        Regex("""\bkotlin\.jvm\.(Volatile|Synchronized|Throws|Strictfp|Transient)\b|@Synchronized\b""") to "a JVM-only annotation",
        Regex("""\bkotlinx\.coroutines\.future\b""") to "CompletableFuture interop",
    )

    // A string on one line, with its escapes.
    private val stringLiteral = Regex(""""(?:[^"\\]|\\.)*"""")

    @TaskAction
    fun check() {
        val problems = mutableListOf<String>()

        sources.asFileTree.matching { include("**/*.kt") }.forEach { file ->
            var inBlockComment = false
            file.readLines().forEachIndexed { index, raw ->
                var line = raw
                if (inBlockComment) {
                    val end = line.indexOf("*/")
                    if (end < 0) return@forEachIndexed
                    line = line.substring(end + 2)
                    inBlockComment = false
                }
                // What strings hold is data (such as the names of Java classes a format reads), not
                // code: they're emptied, which keeps "".format( visible.
                line = line.replace(stringLiteral, "\"\"")
                val blockStart = line.indexOf("/*")
                if (blockStart >= 0) {
                    inBlockComment = line.indexOf("*/", blockStart + 2) < 0
                    line = line.substring(0, blockStart)
                }
                line = line.substringBefore("//")

                for ((pattern, reason) in forbidden) {
                    if (pattern.containsMatchIn(line)) {
                        problems += "${file.path}:${index + 1}: $reason: ${raw.trim()}"
                    }
                }
            }
        }

        report.get().asFile.writeText(problems.joinToString("\n"))
        if (problems.isNotEmpty()) {
            throw GradleException("commonMain uses the JVM:\n" + problems.joinToString("\n"))
        }
    }
}

val checkCommonSources = tasks.register<CheckCommonSources>("checkCommonSources") {
    sources.from(layout.projectDirectory.dir("src/commonMain/kotlin"))
    report.set(layout.buildDirectory.file("reports/checkCommonSources.txt"))
}

tasks.matching { it.name == "check" || it.name == "desktopTest" }.configureEach {
    dependsOn(checkCommonSources)
}

val roomVersion = "3.0.3"

// SQLite's drivers: the bundled SQLite on Android and desktop (it has no wasm artifact), and on the
// web a worker running SQLite WASM (web/sqlite-worker/).
val sqliteVersion = "2.7.1"

// cryptography-kotlin: its core, the JDK's provider on Android and desktop, WebCrypto's on the web.
val cryptographyVersion = "0.6.0"

kotlin {
    android {
        // The namespace of the resources (R). The application has its own, and its id.
        namespace = "com.osudroid"
        compileSdk {
            version = release(36) { minorApiLevel = 1 }
        }
        minSdk = 24

        // Java sources are allowed in androidMain/java.
        withJava()

        androidResources {
            enable = true
        }

        lint {
            abortOnError = true
            disable += listOf("MissingTranslation", "ExpiredTargetSdkVersion", "ProtectedPermissions", "AppLinkUrlError")
            ignoreWarnings = true
        }

        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
            freeCompilerArgs.add("-jvm-default=no-compatibility")
        }
    }

    jvm("desktop") {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    // Browsers, through Kotlin/Wasm, see docs/web.md.
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        browser()
    }

    compilerOptions {
        // Room generates the expect/actual constructor of the database (OsuDatabaseConstructor).
        freeCompilerArgs.add("-Xexpect-actual-classes")
        optIn.add("kotlin.uuid.ExperimentalUuidApi")
        optIn.add("kotlin.concurrent.atomics.ExperimentalAtomicApi")
        optIn.add("kotlin.time.ExperimentalTime")
    }

    sourceSets {
        commonMain {
            kotlin.srcDir(generateStringResources.map { it.outputDirectory })
            kotlin.srcDir(generateOnlineConfig.map { it.outputDirectory })
        }

        commonMain.dependencies {
            api("com.reco1l.verktex:shared")
            api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.1")
            api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.0")

            // Response bodies read as @Serializable classes, see com.osudroid.online.httpClient.
            implementation("io.ktor:ktor-client-content-negotiation:3.1.3")
            implementation("io.ktor:ktor-serialization-kotlinx-json:3.1.3")

            // Upstream's replays, written with Java's object serialization, see LegacyReplay: the
            // library is github.com/Reco1I/java-serialization-kotlinx, published with JitPack.
            implementation("com.github.Reco1I.java-serialization-kotlinx:java-serialization-kotlinx:0.2.0")

            // Skins' skin.ini, read as @Serializable classes, see LegacySkinIni: the library is
            // github.com/Reco1I/ini-serialization-kotlinx, published with JitPack.
            implementation("com.github.Reco1I.ini-serialization-kotlinx:ini-serialization-kotlinx:0.2.0")

            // Files, streams and hashing.
            api("com.squareup.okio:okio:3.16.4")

            // The online session's ECDSA key, see com.osudroid.online.auth. Each platform adds its provider.
            implementation("dev.whyoleg.cryptography:cryptography-core:$cryptographyVersion")

            // Multiplatform locks and atomics.
            api("org.jetbrains.kotlinx:atomicfu:0.33.0")

            // Dates and times in a time zone, and their formats.
            api("org.jetbrains.kotlinx:kotlinx-datetime:0.7.1")

            // The database, the same on every platform: Room, see com.osudroid.data.OsuDatabase.
            // KSP generates its implementation for each target. Its driver is each platform's, see
            // osuDatabaseDriver().
            api("androidx.room3:room3-runtime:$roomVersion")
        }

        androidMain.dependencies {
            implementation("dev.whyoleg.cryptography:cryptography-provider-jdk:$cryptographyVersion")

            // The database's driver, see osuDatabaseDriver().
            implementation("androidx.sqlite:sqlite-bundled:$sqliteVersion")

            // The parent of the activities' theme (res/values/styles.xml).
            implementation("androidx.appcompat:appcompat:1.7.1")

            // Localizations
            implementation("com.github.osudroid:language-pack:${providers.gradleProperty("languagePackVersion").get()}")
        }

        getByName("desktopMain").dependencies {
            implementation("dev.whyoleg.cryptography:cryptography-provider-jdk:$cryptographyVersion")

            // The database's driver, see osuDatabaseDriver().
            implementation("androidx.sqlite:sqlite-bundled:$sqliteVersion")
        }

        getByName("wasmJsMain").dependencies {
            implementation("dev.whyoleg.cryptography:cryptography-provider-webcrypto:$cryptographyVersion")

            // The database's driver, over the worker of web/sqlite-worker/, see osuDatabaseDriver().
            implementation("androidx.sqlite:sqlite-web:$sqliteVersion")
            implementation(npm("rimu-sqlite-worker", layout.projectDirectory.dir("web/sqlite-worker").asFile))
            implementation("org.jetbrains.kotlinx:kotlinx-browser:0.6.1")
        }

        getByName("desktopTest").dependencies {
            implementation("junit:junit:4.13.2")

            // An HTTP engine for the tests that connect, see KtorRoomSocketTest.
            implementation("io.ktor:ktor-client-okhttp:3.1.3")

            // Canned responses for the HTTP client's tests.
            implementation("io.ktor:ktor-client-mock:3.1.3")
        }
    }
}

// KtorRoomSocketTest connects to the Socket.IO server at this URL, and is skipped without one:
// ./gradlew :shared:desktopTest -PsocketIoTestUrl=http://localhost:3000
// OnlineServerTest plays a session against the mock server (rimu-mock-server) at mockServerUrl, likewise.
tasks.withType<Test>().configureEach {
    providers.gradleProperty("socketIoTestUrl").orNull?.let { systemProperty("socketIoTestUrl", it) }
    providers.gradleProperty("mockServerUrl").orNull?.let { systemProperty("mockServerUrl", it) }
}

// Verktex's :shared builds a shared-desktop.jar too: the desktop distribution's lib/ would have two.
tasks.named<Jar>("desktopJar") {
    archiveBaseName.set("rimu-shared")
}

dependencies {
    add("kspAndroid", "androidx.room3:room3-compiler:$roomVersion")
    add("kspDesktop", "androidx.room3:room3-compiler:$roomVersion")
    add("kspWasmJs", "androidx.room3:room3-compiler:$roomVersion")
}

room3 {
    // Each version's schema, kept in git: the migrations of the database are made from them, see
    // DATABASE_VERSION in com/osudroid/data/DatabaseManager.kt.
    schemaDirectory(layout.projectDirectory.dir("schemas"))
}

androidComponents {
    onVariants { variant ->
        // The game's assets (the default skin, sounds, fonts) and its strings.
        variant.sources.assets?.addStaticSourceDirectory(layout.projectDirectory.dir("assets").asFile.path)
        variant.sources.assets?.addGeneratedSourceDirectory(generateStringResources, GenerateStringResources::assetsDirectory)
        // The rebranded strings, which replace the language pack's.
        variant.sources.res?.addGeneratedSourceDirectory(generateStringResources, GenerateStringResources::androidResourcesDirectory)
    }
}
