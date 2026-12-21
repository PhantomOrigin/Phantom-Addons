import java.util.zip.ZipFile

plugins {
    id("net.fabricmc.fabric-loom") version "1.20.2"
    id("maven-publish")
}

version = property("mod.version") as String
group = property("mod.group") as String

base {
    archivesName = property("mod.archives_base_name") as String
}

repositories {
    mavenCentral()
    maven("https://repo.hypixel.net/repository/Hypixel/") { content { includeGroup("net.hypixel") } }
    maven("https://api.modrinth.com/maven") { content { includeGroup("maven.modrinth") } }
}

// DEV FEATURE TOGGLE
val devBuild = (project.findProperty("dev") as String?)?.toBoolean() ?: false

dependencies {
    minecraft("com.mojang:minecraft:${sc.current.version}")
    implementation("net.fabricmc:fabric-loader:${property("deps.fabric_loader")}")
    implementation("net.fabricmc.fabric-api:fabric-api:${property("deps.fabric_api")}")
    compileOnly(fileTree(rootProject.file("libs")) { include("*.jar") })
    // Hypixel's mod API is a separate mod the player installs (listed in fabric.mod.json), so it is only compiled against
    compileOnly("net.hypixel:mod-api:1.0.3")
    // and put on the dev client's classpath so the game can be run from the IDE
    localRuntime("maven.modrinth:hypixel-mod-api:1.0.3+build.1+mc26.1")
}

loom {
    mods {
        create("phantomaddons") {
            sourceSet(sourceSets.main.get())
        }
    }
}

data class Edition(val label: String, val suffix: String)

val editionKey = (project.findProperty("edition") as String? ?: "standard").lowercase()
val editions = mapOf(
    "full" to Edition("FULL", "full"),
    "noauto" to Edition("FULL_NO_AUTO_UPDATE", "full-noautoupdate"),
    "standard" to Edition("STANDARD", ""),
)
val edition = editions[editionKey]
    ?: throw GradleException("Unknown edition '$editionKey' — expected one of: ${editions.keys}")

if (editionKey != "full") {
    sourceSets.main {
        java {
            exclude("com/phantomaddons/UpdateInstaller.java")
        }
    }
}

if (!devBuild) {
    sourceSets.main {
        java {
            exclude("com/phantomaddons/data/tentacle/TentacleHighlightRenderer.java")
            exclude("com/phantomaddons/data/tentacle/TentacleCancelLog.java")
            exclude("com/phantomaddons/mixin/TentacleLogPacketMixin.java")
            exclude("com/phantomaddons/mixin/TentacleLogPingMixin.java")
        }
    }
}

if (editionKey == "standard") {
    sourceSets.main {
        java {
            exclude("com/phantomaddons/features/boss/BossJumpBlocker.java")
        }
    }
}

val isLegacyRendering = sc.current.parsed < "26.2"
// 26.3 reworked first-person rendering, so the held item mixins come in two versions.
val usesNewFirstPerson = sc.current.parsed >= "26.3"
// The smooth GUI fill reaches vanilla's pipeline list through an accessor, which 26.4 doesn't have (or need).
val needsPipelineAccessor = sc.current.parsed < "26.4"
val usesSlotWidgets = sc.current.parsed >= "26.4"

sourceSets.main {
    java {
        if (isLegacyRendering) {
            exclude("com/phantomaddons/LevelRenderDispatch.java")
            exclude("com/phantomaddons/utils/AlwaysOnTopRenderTypes.java")
            exclude("com/phantomaddons/utils/WorldRenderCollector.java")
            exclude("com/phantomaddons/utils/ImmediateDraw.java")
        } else {
            exclude("com/phantomaddons/mixin/WorldRendererMixin.java")
        }
        // 26.4 rebuilt container screens around slot widgets, so it has its own copy of the container screen mixin.
        if (usesSlotWidgets) exclude("com/phantomaddons/mixin/HandledScreenMixin.java")
        else exclude("com/phantomaddons/mixin/HandledScreenMixin264.java")
        if (!needsPipelineAccessor) exclude("com/phantomaddons/mixin/RenderPipelinesAccessor.java")
        if (usesNewFirstPerson) {
            exclude("com/phantomaddons/mixin/HeldItemRendererMixin.java")
            exclude("com/phantomaddons/mixin/ItemRendererScaleMixin.java")
        } else {
            exclude("com/phantomaddons/mixin/FirstPersonHandsMixin.java")
            exclude("com/phantomaddons/mixin/FirstPersonHandsStateMixin.java")
            exclude("com/phantomaddons/mixin/SubmitNodeCollectionMixin.java")
            exclude("com/phantomaddons/utils/RecordedVertices.java")
        }
    }
}

val modVersion = version.toString()
val editionLabel = edition.label
val minecraftCompat = property("mod.mc_compat") as String

tasks.processResources {
    from(rootProject.file("changelog.json")) { into("assets/phantomaddons") }
    inputs.property("version", modVersion)
    inputs.property("edition", editionLabel)
    inputs.property("legacyRendering", isLegacyRendering)
    inputs.property("devBuild", devBuild)
    inputs.property("pipelineAccessor", needsPipelineAccessor)
    inputs.property("slotWidgets", usesSlotWidgets)
    inputs.property("minecraftCompat", minecraftCompat)
    filesMatching("fabric.mod.json") {
        expand("version" to modVersion, "minecraft_compat" to minecraftCompat)
    }
    filesMatching("edition.properties") {
        expand("edition" to editionLabel)
    }
    if (isLegacyRendering) {
        filesMatching("phantomaddons.mixins.json") {
            filter { line -> line.replace("\"FontDrawMixin\",", "\"FontDrawMixin\",\n        \"WorldRendererMixin\",") }
        }
    }
    if (devBuild) {
        filesMatching("phantomaddons.mixins.json") {
            filter { line -> line.replace("\"UseItemMixin\",", "\"UseItemMixin\",\n    \"TentacleLogPacketMixin\",\n    \"TentacleLogPingMixin\",") }
        }
    }
    if (!needsPipelineAccessor) {
        filesMatching("phantomaddons.mixins.json") {
            filter { line ->
                when {
                    line.contains("\"GuiSmoothMixin\"") -> "    \"GuiSmoothMixin\""
                    line.contains("\"RenderPipelinesAccessor\"") -> ""
                    else -> line
                }
            }
        }
    }
    if (usesSlotWidgets) {
        filesMatching("phantomaddons.mixins.json") {
            filter { line -> line.replace("\"HandledScreenMixin\"", "\"HandledScreenMixin264\"") }
        }
    }
    if (usesNewFirstPerson) {
        filesMatching("phantomaddons.mixins.json") {
            filter { line ->
                when {
                    line.contains("\"HeldItemRendererMixin\"") ->
                        "    \"FirstPersonHandsMixin\",\n    \"FirstPersonHandsStateMixin\",\n    \"SubmitNodeCollectionMixin\","
                    line.contains("\"ItemRendererScaleMixin\"") -> ""
                    else -> line
                }
            }
        }
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(25)
}

java {
    sourceCompatibility = JavaVersion.VERSION_25
    targetCompatibility = JavaVersion.VERSION_25
}

val archivesBaseName = base.archivesName.get()

tasks.jar {
    archiveClassifier.set(edition.suffix)
    from(rootProject.file("LICENSE")) {
        rename { "${it}_$archivesBaseName" }
    }
}

val rootDir = rootProject.projectDir
val collectedDir = rootProject.layout.buildDirectory.dir("libs/all-editions")

if (project.name == "26.2.x") tasks.register("buildAllEditions") {
    group = "build"
    description = "Builds the full, noauto, and standard edition jars (every MC version) in one command."
    doLast {
        val isWindows = System.getProperty("os.name").lowercase().contains("windows")
        val outDir = File(collectedDir.get().asFile, modVersion)
        outDir.deleteRecursively()
        outDir.mkdirs()

        val wrapper = File(rootDir, if (isWindows) "gradlew.bat" else "gradlew").absolutePath
        fun runGradle(vararg args: String) {
            val command = if (isWindows) listOf("cmd", "/c", wrapper) + args else listOf(wrapper) + args
            val process = ProcessBuilder(command)
                .directory(rootDir)
                .redirectErrorStream(true)
                .start()
            process.inputStream.bufferedReader().forEachLine { println(it) }
            val exitCode = process.waitFor()
            if (exitCode != 0) {
                throw GradleException("'gradlew ${args.joinToString(" ")}' failed with exit code $exitCode")
            }
        }

        // A jar has once come out of this build with some of its textures missing (rounded corners drew as missing
        // textures in game), so every jar is checked against src/main/resources before it is collected.
        val resourcesDir = File(rootDir, "src/main/resources")
        val expectedResources = resourcesDir.walkTopDown().filter { it.isFile }
            .map { it.relativeTo(resourcesDir).invariantSeparatorsPath }.toList()
        fun verifyResources(jar: File) {
            ZipFile(jar).use { zip ->
                val missing = expectedResources.filter { zip.getEntry(it) == null }
                if (missing.isNotEmpty()) {
                    throw GradleException("${jar.path} is missing ${missing.size} resource file(s), e.g. " +
                            "${missing.take(5)}. Run buildAllEditions again.")
                }
            }
        }

        listOf("full", "noauto", "standard").forEach { ed ->
            runGradle("clean")
            runGradle("build", "-Pedition=$ed", "-Pdev=$devBuild")

            File(rootDir, "versions").listFiles { f -> f.isDirectory }?.forEach { versionDir ->
                val versionOutDir = File(outDir, versionDir.name)
                versionOutDir.mkdirs()
                File(versionDir, "build/libs").listFiles { f -> f.extension == "jar" }?.forEach { jar ->
                    verifyResources(jar)
                    jar.copyTo(File(versionOutDir, "${versionDir.name}-${jar.name}"), overwrite = true)
                }
            }
        }

        println("All editions collected in: ${outDir.absolutePath}")
    }
}
