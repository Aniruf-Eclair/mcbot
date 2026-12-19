import java.io.File
import java.time.Duration
import net.minecraftforge.gradle.common.util.RunConfig
import net.minecraftforge.gradle.common.util.runs.RunConfigGenerator
import net.minecraftforge.gradle.userdev.UserDevExtension
import net.minecraftforge.gradle.userdev.jarjar.JarJarProjectExtension
import org.gradle.api.tasks.SourceSetContainer
import org.gradle.api.tasks.bundling.Jar
import org.gradle.language.jvm.tasks.ProcessResources

plugins {
    java
    idea
    id("net.minecraftforge.gradle")
}

group = "mcbot"
version = "0.1.0"
base.archivesName.set(rootProject.name)
java.toolchain.languageVersion.set(JavaLanguageVersion.of(17))

tasks.withType<JavaCompile>().configureEach {
    options.compilerArgs.add("-parameters")
}

evaluationDependsOn(":common")
val commonMain = project(":common").extensions.getByType<SourceSetContainer>().getByName("main")

val forgeMain = sourceSets.main.get()
forgeMain.output.dir(commonMain.output)
forgeMain.java.setSrcDirs(listOf(file("src/main/java")))
forgeMain.resources.setSrcDirs(listOf(file("src/main/resources")))

val bundledSourcePaths = listOf(
    ":agent", ":agent-integration", ":mcp", ":lua", ":an-perception", ":an-navigation", ":an-behavior",
    ":workspace", ":an-hook", ":an-experience", ":attention",
    ":platform:api", ":platform:console", ":platform:storage", ":platform:plugin", ":platform:ui", ":ui", ":control",
    ":patch:mac",
)
val bundledSources = bundledSourcePaths.map { path ->
    evaluationDependsOn(path).extensions.getByType<SourceSetContainer>().getByName("main")
}

evaluationDependsOn(":task")
val taskMain = project(":task").extensions.getByType<SourceSetContainer>().getByName("main")
evaluationDependsOn(":aniruf")
val anirufMain = project(":aniruf").extensions.getByType<SourceSetContainer>().getByName("main")
evaluationDependsOn(":an-motion")
val motionMain = project(":an-motion").extensions.getByType<SourceSetContainer>().getByName("main")
evaluationDependsOn(":log")
val logMain = project(":log").extensions.getByType<SourceSetContainer>().getByName("main")
evaluationDependsOn(":plugin:ysm:forge")
val ysmMain = project(":plugin:ysm:forge").extensions.getByType<SourceSetContainer>().getByName("main")
evaluationDependsOn(":third_party:blockui")
val blockuiMain = project(":third_party:blockui").extensions.getByType<SourceSetContainer>().getByName("main")
forgeMain.output.dir(taskMain.output)
forgeMain.output.dir(anirufMain.output)
forgeMain.output.dir(motionMain.output)
forgeMain.output.dir(logMain.output)
forgeMain.output.dir(ysmMain.output)
bundledSources.forEach { forgeMain.output.dir(it.output) }

val openYsmDevJar = rootProject.file("../../ai-study/.data/external/OpenYSM/build/libs/openysm-2.6.5-forge+mc1.20.1-all-dev.jar")
val hasOpenYsmDevJar = openYsmDevJar.isFile
val companionDefaultBundle = rootProject.file("plugin/ysm/forge/dev/芙宁娜_v3.13中文配音.ysm")

fun Project.mcbotDevWorldName(): String =
    (findProperty("mcbotDevWorld") as String?) ?: "mcbot-dev-control"

fun Project.mcbotDevWorldControlAutoHalt(): Boolean {
    val raw = findProperty("mcbot.devWorldControlTest.autoHalt") as String?
    return raw?.equals("true", ignoreCase = true) == true
}

val devControlTestWorldTemplate = file("dev-world-template/mcbot-dev-control")
val devControlTestWorldSave = rootProject.file("run/client/saves/mcbot-dev-control")

val contributionResources = listOf(
    "META-INF/mcbot/tool-contributions.txt",
    "META-INF/services/mcbot.McpBindingProvider",
    "META-INF/services/mcbot.lua.LuaLibraryProvider",
)
extra["contributionResources"] = contributionResources
val contributionModulePaths = bundledSourcePaths + listOf(":task", ":aniruf", ":an-motion")
val contributionOutputs = listOf(taskMain, anirufMain, motionMain) + bundledSources
val contributionRoots = (forgeMain.resources.srcDirs + contributionOutputs.mapNotNull { it.output.resourcesDir })
    .sortedBy { root -> root.relativeTo(rootProject.projectDir).path }
val contributionFiles = contributionResources.associateWith { resource ->
    contributionRoots.map { root -> File(root, resource) }
}

tasks.named<ProcessResources>("processResources") {
    dependsOn(contributionModulePaths.map { path -> "$path:processResources" })
    dependsOn(":plugin:ysm:forge:processResources")
    inputs.files(contributionFiles.values.flatten()).withPathSensitivity(PathSensitivity.RELATIVE)
    exclude(contributionResources)
    doLast {
        contributionFiles.forEach { (resource, sources) ->
            val output = File(destinationDir, resource)
            val entries = sources.filter(File::isFile)
                .flatMap { source -> source.readLines().map { it.substringBefore('#').trim() } }
                .filter(String::isNotEmpty).distinct()
            if (entries.isEmpty()) {
                output.delete()
            } else {
                output.parentFile.mkdirs()
                output.writeText(entries.joinToString("\n", postfix = "\n"))
            }
        }
    }
}

val processPlatformResources = tasks.named<ProcessResources>("processResources")

// SecureJarHandler searches roots in reverse. Append only merged contributions
// so other resources (including access transformers) keep their precedence.
val devContributions = sourceSets.create("devContributions") {
    java.setSrcDirs(emptyList<File>())
    resources.setSrcDirs(listOf(processPlatformResources))
    resources.include(contributionResources)
}

tasks.withType<Jar>().configureEach {
    eachFile {
        if (path in contributionResources && file != File(processPlatformResources.get().destinationDir, path)) exclude()
    }
}

val minecraft = extensions.getByType<UserDevExtension>()
minecraft.apply {
    reobf = true
    accessTransformer(file("src/main/resources/META-INF/accesstransformer.cfg"))
    accessTransformer(rootProject.file("third_party/blockui/src/main/resources/META-INF/accesstransformer.cfg"))
    mappings("official", "1.20.1")
    copyIdeResources.set(true)
    runs.configureEach {
        workingDirectory(rootProject.file("run/$name"))
        ideaModule("${rootProject.name}${project.path.replace(':', '.')}.main")
        mods.maybeCreate("mcbot").sources(
            listOf(forgeMain, commonMain, taskMain, anirufMain, motionMain, logMain, ysmMain) +
                bundledSources + devContributions,
        )
        mods.maybeCreate("blockui").sources(listOf(blockuiMain))
    }
}
minecraft.runs.maybeCreate("client").apply {
    property("mcbot.creativeTestClient", "true")
    args("--quickPlaySingleplayer", project.mcbotDevWorldName())
    args("--mixin.config", "mcbot.ysm.mixins.json", "--mixin.config", "mcbot.aniruf.mixins.json")
    if (hasOpenYsmDevJar) {
        args("--mixin.config", "yes_steve_model.mixins.json")
        property("mixin.env.remapRefMap", "true")
        property(
            "mixin.env.refMapRemappingFile",
            "${rootProject.projectDir}/platform/forge/build/createSrgToMcp/output.srg",
        )
    }
}
minecraft.runs.maybeCreate("clientDevControlTest").apply {
    parent(minecraft.runs.getByName("client"))
    workingDirectory(rootProject.file("run/client"))
    property("mcbot.devWorldControlTest", "true")
    if (mcbotDevWorldControlAutoHalt()) {
        property("mcbot.devWorldControlTest.autoHalt", "true")
    }
}
minecraft.runs.maybeCreate("server").apply {
    args("--nogui", "--mixin.config", "mcbot.ysm.mixins.json", "--mixin.config", "mcbot.aniruf.mixins.json")
}

// Use ForgeGradle's own MOD_CLASSES mapping without launching the game.
abstract class DevModClasses : RunConfigGenerator() {
    companion object {
        fun roots(project: Project, run: RunConfig) =
            mapModClassesToGradle(project, run).toList().joinToString(File.pathSeparator)
    }
}

tasks.named<Test>("test") {
    inputs.files(devContributions.output).withPathSensitivity(PathSensitivity.RELATIVE)
    minecraft.runs.forEach { run ->
        systemProperty("mcbot.modClasses.${run.name}", DevModClasses.roots(project, run))
    }
}

tasks.register<Copy>("syncDevControlTestWorld") {
    description =
        "Copy bundled mcbot-dev-control save template into run/client/saves/mcbot-dev-control (overwrites)."
    from(devControlTestWorldTemplate)
    into(devControlTestWorldSave)
    doFirst {
        if (!devControlTestWorldTemplate.isDirectory) {
            throw GradleException("Missing dev control test world template: $devControlTestWorldTemplate")
        }
        destinationDir.mkdirs()
    }
}

tasks.register<Copy>("syncFurinaYsmConfigClient") {
    description = "Copy bundled default companion YSM model into run/client YSM custom folder."
    from(companionDefaultBundle)
    into(rootProject.file("run/client/config/yes_steve_model/custom"))
    onlyIf { companionDefaultBundle.isFile }
    doFirst { destinationDir.mkdirs() }
}

tasks.register<Copy>("syncFurinaYsmConfigServer") {
    description = "Copy bundled default companion YSM model into run/server YSM custom folder."
    from(companionDefaultBundle)
    into(rootProject.file("run/server/config/yes_steve_model/custom"))
    onlyIf { companionDefaultBundle.isFile }
    doFirst { destinationDir.mkdirs() }
}

afterEvaluate {
    tasks.findByName("runClient")?.dependsOn(
        tasks.named("syncDevControlTestWorld"),
        tasks.named("syncFurinaYsmConfigClient"),
    )
    tasks.findByName("runClientDevControlTest")?.dependsOn(
        tasks.named("syncDevControlTestWorld"),
        tasks.named("syncFurinaYsmConfigClient"),
    )
    tasks.findByName("runServer")?.dependsOn(tasks.named("syncFurinaYsmConfigServer"))
}

val devWorldControlResultFile = rootProject.file("run/client/logs/aniruf-dev-world-control.result")
val devWorldControlPollTimeout = Duration.ofMinutes(20)

tasks.register("devWorldControlTest") {
    group = "verification"
    description =
        "Spawn runClientDevControlTest, poll aniruf-dev-world-control.result (timeout ~20 min). " +
            "Default keep-alive: MC keeps running after PASS/FAIL. " +
            "CI: -Pmcbot.devWorldControlTest.autoHalt=true stops MC client; Gradle waits for JVM exit."
    dependsOn("classes", "syncDevControlTestWorld", "syncFurinaYsmConfigClient")
    doFirst {
        devWorldControlResultFile.parentFile.mkdirs()
        devWorldControlResultFile.delete()
    }
    doLast {
        val autoHalt = mcbotDevWorldControlAutoHalt()
        val gradlewName =
            if (System.getProperty("os.name").lowercase().contains("windows")) "gradlew.bat" else "gradlew"
        val gradlew = rootProject.file(gradlewName)
        val runArgs = mutableListOf(
            gradlew.absolutePath,
            ":platform:forge:runClientDevControlTest",
        )
        if (autoHalt) {
            runArgs.add("-Pmcbot.devWorldControlTest.autoHalt=true")
        }
        logger.lifecycle(
            "devWorldControlTest: launching {} (autoHalt={}); polling {}",
            runArgs.joinToString(" "),
            autoHalt,
            devWorldControlResultFile,
        )
        val clientProcess =
            ProcessBuilder(runArgs)
                .directory(rootProject.projectDir)
                .inheritIO()
                .start()
        val deadlineNanos = System.nanoTime() + devWorldControlPollTimeout.toNanos()
        var resultLine: String? = null
        while (System.nanoTime() < deadlineNanos) {
            if (devWorldControlResultFile.isFile) {
                val text = devWorldControlResultFile.readText().trim()
                if (text.startsWith("PASS") || text.startsWith("FAIL")) {
                    resultLine = text
                    break
                }
            }
            if (!clientProcess.isAlive) {
                break
            }
            Thread.sleep(500)
        }
        if (resultLine == null) {
            if (clientProcess.isAlive) {
                clientProcess.destroyForcibly()
            }
            throw GradleException(
                "Timed out or no harness result after ${devWorldControlPollTimeout.toMinutes()} min: " +
                    devWorldControlResultFile,
            )
        }
        if (!resultLine.startsWith("PASS")) {
            if (autoHalt && clientProcess.isAlive) {
                clientProcess.waitFor()
            }
            throw GradleException("Aniruf dev-world control test failed: $resultLine")
        }
        logger.lifecycle("devWorldControlTest: PASS ($resultLine)")
        if (autoHalt) {
            val exit = clientProcess.waitFor()
            if (exit != 0) {
                throw GradleException("runClientDevControlTest exited with code $exit after PASS")
            }
        } else {
            logger.lifecycle(
                "devWorldControlTest: client still running (pid={}); close Minecraft manually when done.",
                clientProcess.pid(),
            )
        }
    }
}

tasks.matching { it.name == "runClientDevControlTest" }.configureEach {
    if (this is org.gradle.api.tasks.JavaExec) {
        timeout.set(Duration.ofMinutes(20))
    }
}

val jarJarExtension = extensions.getByType<JarJarProjectExtension>()
jarJarExtension.enable()

repositories { mavenCentral() }
dependencies {
    add("minecraft", "net.minecraftforge:forge:1.20.1-47.4.4")
    implementation(project(":common"))
    compileOnly(project(":log"))
    implementation(project(":task"))
    implementation(project(":aniruf"))
    implementation(project(":an-perception"))
    implementation(project(":an-navigation"))
    implementation(project(":an-behavior"))
    implementation(project(":an-motion"))
    implementation(project(":an-hook"))
    implementation(project(":an-experience"))
    implementation(project(":plugin:ysm:forge"))
    implementation(project(":platform:ui"))
    implementation(project(":ui"))
    implementation(project(":control"))
    implementation(project(":agent"))
    implementation(project(":agent-integration"))
    implementation(project(":attention"))
    implementation(project(":workspace"))
    compileOnly(project(":third_party:blockui"))
    if (hasOpenYsmDevJar) {
        implementation(fg.deobf(files(openYsmDevJar)))
    }
    compileOnly(project(":mcp"))
    annotationProcessor("org.spongepowered:mixin:0.8.5:processor")
    compileOnly(project(":lua"))
    compileOnly(project(":patch:mac"))
    implementation(project(":platform:api"))
    implementation(project(":platform:console"))
    implementation(project(":platform:storage"))
    implementation(project(":platform:plugin"))
    compileOnly("org.projectlombok:lombok:1.18.42")
    annotationProcessor("org.projectlombok:lombok:1.18.42")
    testImplementation("junit:junit:4.13.2")
    add("minecraftLibrary", "org.luaj:luaj-jse:3.0.1")
    add("minecraftLibrary", "org.springframework:spring-context:6.2.16") {
        exclude(group = "org.springframework", module = "spring-jcl")
    }
    add("minecraftLibrary", "io.swagger.core.v3:swagger-annotations:2.2.49")
    add("jarJar", "org.luaj:luaj-jse:[3.0.1,3.0.2)") {
        jarJarExtension.pin(this, "3.0.1")
    }
    add("jarJar", "org.springframework:spring-context:[6.2,6.3)") {
        jarJarExtension.pin(this, "6.2.16")
        exclude(group = "org.springframework", module = "spring-jcl")
    }
    add("jarJar", "io.swagger.core.v3:swagger-annotations:[2.2.49,2.3)") {
        jarJarExtension.pin(this, "2.2.49")
    }
}

tasks.named<Jar>("jar") {
    destinationDirectory.set(rootProject.layout.buildDirectory.dir("libs"))
    manifest.attributes("MixinConfigs" to "mcbot.ysm.mixins.json,mcbot.aniruf.mixins.json")
    finalizedBy("reobfJar")
}
tasks.named<Jar>("jarJar") {
    destinationDirectory.set(rootProject.layout.buildDirectory.dir("libs"))
    finalizedBy("reobfJarJar")
}
tasks.named<Delete>("clean") {
    delete(tasks.named<Jar>("jar").get().archiveFile.get().asFile)
    delete(tasks.named<Jar>("jarJar").get().archiveFile.get().asFile)
}
