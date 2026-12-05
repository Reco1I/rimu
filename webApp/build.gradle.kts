import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

// The web application: the entry point of the game in a browser (OsuWeb, and the UI test browser
// with ?uitests), over the wasmJs target of :shared and of Verktex. See docs/web.md.
plugins {
    id("org.jetbrains.kotlin.multiplatform")
}

// The assets every platform packages, served next to the page with the list Verktex's WebAssets
// fetches them by: Verktex's built-in shaders and fonts, the game's own (the default skin, sounds,
// fonts) and its strings, generated from the language pack.
val webAssets = tasks.register("webAssets") {
    val sources = files(
        rootProject.layout.projectDirectory.dir("verktex/shared/assets"),
        rootProject.layout.projectDirectory.dir("shared/assets"),
        project(":shared").layout.buildDirectory.dir("generated/resources/assets"),
    )
    val output = layout.buildDirectory.dir("generated/webAssets")
    dependsOn(":shared:generateStringResources")
    inputs.files(sources)
    outputs.dir(output)

    doLast {
        val root = output.get().asFile.resolve("assets")
        root.deleteRecursively()
        sources.forEach { if (it.isDirectory) it.copyRecursively(root, overwrite = true) }
        val paths = root.walkTopDown().filter { it.isFile }.map { it.relativeTo(root).invariantSeparatorsPath }.sorted().toList()
        root.resolve("assets.txt").writeText(paths.joinToString("\n", postfix = "\n"))
    }
}

kotlin {
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        outputModuleName.set("rimu")
        browser {
            // -PwebUITests opens the UI test browser instead of the game (rimu!: UI Tests (Web)). Read
            // into a local, as the configuration cache stores the webpack configuration's lambda and
            // couldn't keep the project (or the script) it would capture otherwise.
            val webUITests = providers.gradleProperty("webUITests").isPresent
            commonWebpackConfig {
                outputFileName = "rimu.js"

                if (webUITests) {
                    devServer = (devServer ?: org.jetbrains.kotlin.gradle.targets.js.webpack.KotlinWebpackConfig.DevServer()).copy(open = "/?uitests")
                }
            }
        }
        binaries.executable()
    }

    compilerOptions {
        optIn.add("com.reco1l.verktex.VerktexPlatformApi")
    }

    sourceSets {
        getByName("wasmJsMain") {
            resources.srcDir(webAssets)

            dependencies {
                implementation(project(":shared"))
                implementation("com.reco1l.verktex:shared")
            }
        }
    }
}
