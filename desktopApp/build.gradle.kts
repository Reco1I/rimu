import java.lang.module.ModuleFinder
import java.net.URI
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// The desktop application: the entry points of the game on desktop (OsuDesktop, the UI test browser),
// over the desktop target of :shared and of Verktex. See docs/multiplatform-game.md.
plugins {
    id("org.jetbrains.kotlin.jvm")
    application
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
        optIn.add("com.reco1l.verktex.VerktexPlatformApi")
    }
}

dependencies {
    implementation(project(":shared"))
    implementation("com.reco1l.verktex:shared")
}

// The game's assets (the default skin, sounds, fonts) and its strings, generated from the language
// pack, which Android packages as its assets, load from the classpath.
sourceSets.main {
    resources.srcDir(files(project(":shared").layout.buildDirectory.dir("generated/resources/assets")).builtBy(":shared:generateStringResources"))
    resources.srcDir(rootProject.layout.projectDirectory.dir("shared/assets"))
}

// The version and build type OsuDesktop reads (DESKTOP_APPLICATION): a debug build without a version
// unless built with -PdesktopVersion and -PdesktopBuildType=release, as the release workflow does.
val generateApplicationProperties = tasks.register<WriteProperties>("generateApplicationProperties") {
    destinationFile.set(layout.buildDirectory.file("generated/application/rimu-desktop.properties"))
    property("versionName", providers.gradleProperty("desktopVersion").orElse("desktop"))
    property("buildType", providers.gradleProperty("desktopBuildType").orElse("debug"))
}

sourceSets.main {
    resources.srcDir(files(layout.buildDirectory.dir("generated/application")).builtBy(generateApplicationProperties))
}

application {
    mainClass.set("com.osudroid.desktop.OsuDesktopKt")
    // The name of the distributions and of their start scripts (bin/rimu).
    applicationName = "rimu"

    // GLFW has to run on the first thread on macOS.
    if (System.getProperty("os.name").lowercase().contains("mac")) {
        applicationDefaultJvmArgs = listOf("-XstartOnFirstThread")
    }
}

// FFmpeg's libraries for videos, downloaded by Verktex's desktop platform.
val ffmpegDirectory = rootProject.layout.projectDirectory.dir("verktex/shared/build/ffmpeg").asFile.absolutePath

tasks.named<JavaExec>("run") {
    // Relative paths given in --args, e.g. --screenshot, resolve against where Gradle was started.
    workingDir = rootProject.projectDir

    dependsOn(gradle.includedBuild("verktex").task(":shared:prepareFFmpeg"))
    systemProperty("verktex.ffmpeg.path", ffmpegDirectory)
}

// The UI test browser of rimu!, with Verktex's suites too.
tasks.register<JavaExec>("runUITests") {
    group = "application"
    description = "Runs the UI test browser of rimu! on desktop."
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("com.osudroid.desktop.OsuUITestsDesktopKt")
    jvmArgs = application.applicationDefaultJvmArgs.toList()
    workingDir = rootProject.projectDir

    dependsOn(gradle.includedBuild("verktex").task(":shared:prepareFFmpeg"))
    systemProperty("verktex.ffmpeg.path", ffmpegDirectory)
}

// Distributions (installDist, distZip, distTar) bundle FFmpeg's libraries for the platform they're
// built on in ffmpeg/, where OsuDesktop finds them. They need a Java 17 runtime to run.
distributions.main {
    contents {
        from(ffmpegDirectory) {
            into("ffmpeg")
        }
    }
}

for (task in listOf("installDist", "distZip", "distTar")) {
    tasks.named(task) {
        dependsOn(gradle.includedBuild("verktex").task(":shared:prepareFFmpeg"))
    }
}

// Packages that run out of the box, with a Java runtime of their own (jlink'd by jpackage, from the
// JDK running Gradle): an AppImage on Linux (rimu-x86_64.AppImage) and, on Windows, a zip of a folder
// with rimu.exe (rimu-windows-x64.zip), built in build/packages/ for the platform they're built on,
// with FFmpeg's libraries for it. The release workflow builds them with -PdesktopVersion and
// -PdesktopBuildType=release.
val packageDesktop = tasks.register("packageDesktop") {
    group = "distribution"
    description = "Builds a package of the game with its own Java runtime: an AppImage on Linux, a zip with rimu.exe on Windows."

    val osName = System.getProperty("os.name").lowercase()
    val platform = when {
        osName.contains("linux") -> "linux"
        osName.contains("windows") -> "windows"
        else -> null
    }
    onlyIf("Packages are only built on Linux and Windows") { platform != null }
    dependsOn("installDist")

    // Plain values, the task can't refer to the script with the configuration cache.
    val installation = layout.buildDirectory.dir("install/rimu").get().asFile
    val output = layout.buildDirectory.dir("packages").get().asFile
    val icon = rootProject.layout.projectDirectory.file("shared/src/androidMain/res/drawable-xxxhdpi/ic_launcher.png").asFile
    val javaHome = File(System.getProperty("java.home"))
    val mainClass = application.mainClass.get()
    // jpackage takes versions of numbers alone.
    val version = providers.gradleProperty("desktopVersion").orElse("1.0.0").get()
    val cache = gradle.gradleUserHomeDir.resolve("caches/rimu-appimage")

    inputs.dir(installation)
    inputs.file(icon)
    inputs.property("version", version)
    outputs.dir(output)

    doLast {
        val work = temporaryDir
        work.deleteRecursively()
        work.mkdirs()

        fun run(vararg command: String, environment: Map<String, String> = emptyMap()) {
            val process = ProcessBuilder(*command).inheritIO().apply { environment().putAll(environment) }.start()
            check(process.waitFor() == 0) { "${command.first()} failed." }
        }

        // The jars, but the natives of LWJGL for other platforms.
        val input = work.resolve("input")
        input.mkdirs()
        for (jar in installation.resolve("lib").listFiles()!!) {
            val natives = jar.name.substringAfter("-natives-", "").removeSuffix(".jar")
            if (natives.isEmpty() || natives == platform) {
                jar.copyTo(input.resolve(jar.name))
            }
        }

        // What jdeps finds the game uses (jdeps --print-module-deps on the distribution's lib/), and
        // the elliptic curves TLS needs, in their own module on Java 17 and in java.base on newer ones.
        val modules = listOf(
            "java.base", "java.desktop", "java.instrument", "java.logging", "java.prefs", "jdk.management",
            "jdk.unsupported", "jdk.crypto.ec",
        ).filter { ModuleFinder.ofSystem().find(it).isPresent }

        val iconFile = if (platform == "windows") {
            // An .ico holding the PNG as it is, as Windows reads them since Vista.
            val png = icon.readBytes()
            val ico = work.resolve("rimu.ico")
            ico.outputStream().use { out ->
                fun short(value: Int) { out.write(value and 0xFF); out.write(value shr 8 and 0xFF) }
                fun int(value: Int) { short(value and 0xFFFF); short(value ushr 16) }
                short(0); short(1); short(1)
                out.write(192); out.write(192); out.write(0); out.write(0)
                short(1); short(32); int(png.size); int(22)
                out.write(png)
            }
            ico
        } else {
            icon
        }

        val images = work.resolve("image")
        run(
            javaHome.resolve(if (platform == "windows") "bin/jpackage.exe" else "bin/jpackage").absolutePath,
            "--type", "app-image",
            "--name", "rimu",
            "--app-version", version,
            "--input", input.absolutePath,
            "--main-jar", "desktopApp.jar",
            "--main-class", mainClass,
            "--add-modules", modules.joinToString(","),
            "--icon", iconFile.absolutePath,
            "--dest", images.absolutePath,
        )
        val image = images.resolve("rimu")

        // FFmpeg next to the folder of the jars, where OsuDesktop finds it as in the distributions:
        // lib/ffmpeg on Linux (lib/app/), ffmpeg on Windows (app/).
        val jars = if (platform == "windows") image.resolve("app") else image.resolve("lib/app")
        installation.resolve("ffmpeg").copyRecursively(jars.parentFile.resolve("ffmpeg"))

        output.deleteRecursively()
        output.mkdirs()

        if (platform == "windows") {
            ZipOutputStream(output.resolve("rimu-windows-x64.zip").outputStream()).use { zip ->
                image.walkTopDown().filter { it.isFile }.forEach { file ->
                    zip.putNextEntry(ZipEntry("rimu/" + file.relativeTo(image).invariantSeparatorsPath))
                    file.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
            return@doLast
        }

        // The AppImage: the image in an AppDir, started by its AppRun, with the desktop entry and the
        // icon at its root, made by appimagetool with AppImage's runtime, both pinned and kept out of
        // build/ so that a clean doesn't download them again.
        fun download(url: String, checksum: String): File {
            val file = cache.resolve(url.substringAfterLast('/'))
            fun sha256() = MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }
            if (!file.exists() || sha256() != checksum) {
                cache.mkdirs()
                logger.lifecycle("Downloading $url")
                URI(url).toURL().openStream().use { input -> file.outputStream().use { input.copyTo(it) } }
                check(sha256() == checksum) { "The checksum of ${file.name} doesn't match the pinned one." }
            }
            file.setExecutable(true)
            return file
        }
        val appimagetool = download("https://github.com/AppImage/appimagetool/releases/download/1.9.1/appimagetool-x86_64.AppImage", "ed4ce84f0d9caff66f50bcca6ff6f35aae54ce8135408b3fa33abfc3cb384eb0")
        val runtime = download("https://github.com/AppImage/type2-runtime/releases/download/20251108/runtime-x86_64", "2fca8b443c92510f1483a883f60061ad09b46b978b2631c807cd873a47ec260d")

        val appDir = work.resolve("rimu.AppDir")
        // copyRecursively doesn't keep the files' permissions, a move does.
        appDir.resolve("usr/lib").mkdirs()
        check(image.renameTo(appDir.resolve("usr/lib/rimu")))
        appDir.resolve("AppRun").apply {
            writeText("#!/bin/sh\nHERE=\"$(dirname \"$(readlink -f \"$0\")\")\"\nexec \"\$HERE/usr/lib/rimu/bin/rimu\" \"\$@\"\n")
            setExecutable(true)
        }
        appDir.resolve("rimu.desktop").writeText(
            "[Desktop Entry]\nType=Application\nName=rimu!\nExec=rimu\nIcon=rimu\nCategories=Game;\nTerminal=false\n"
        )
        icon.copyTo(appDir.resolve("rimu.png"))
        icon.copyTo(appDir.resolve(".DirIcon"))

        run(
            appimagetool.absolutePath, "--no-appstream", "--runtime-file", runtime.absolutePath,
            appDir.absolutePath, output.resolve("rimu-x86_64.AppImage").absolutePath,
            // Without FUSE, as on CI.
            environment = mapOf("APPIMAGE_EXTRACT_AND_RUN" to "1", "ARCH" to "x86_64"),
        )
    }
}
