import java.io.File
import net.minecraftforge.gradle.userdev.UserDevExtension
import org.gradle.api.tasks.SourceSetContainer
import org.gradle.language.jvm.tasks.ProcessResources

plugins {
    java
    idea
    id("net.minecraftforge.gradle")
}

group = "mcbot"
version = "0.1.0"
base.archivesName.set("${rootProject.name}-neoforge")
java.toolchain.languageVersion.set(JavaLanguageVersion.of(17))

tasks.withType<JavaCompile>().configureEach {
    options.compilerArgs.add("-parameters")
}

evaluationDependsOn(":common")
val commonMain = project(":common").extensions.getByType<SourceSetContainer>().getByName("main")

val neoForgeMain = sourceSets.main.get()
neoForgeMain.output.dir(commonMain.output)
neoForgeMain.java.setSrcDirs(listOf(file("src/main/java")))
neoForgeMain.resources.setSrcDirs(listOf(file("src/main/resources")))

val bundledSourcePaths = listOf(
    ":mcp", ":lua", ":platform:api", ":platform:ui", ":ui",
)
val bundledSources = bundledSourcePaths.map { path ->
    evaluationDependsOn(path).extensions.getByType<SourceSetContainer>().getByName("main")
}

evaluationDependsOn(":task")
val taskMain = project(":task").extensions.getByType<SourceSetContainer>().getByName("main")
evaluationDependsOn(":third_party:blockui")
val blockuiMain = project(":third_party:blockui").extensions.getByType<SourceSetContainer>().getByName("main")
neoForgeMain.output.dir(taskMain.output)
bundledSources.forEach { neoForgeMain.output.dir(it.output) }

val contributionResources = listOf(
    "META-INF/mcbot/tool-contributions.txt",
    "META-INF/services/mcbot.McpBindingProvider",
    "META-INF/services/mcbot.lua.LuaLibraryProvider",
)
extra["contributionResources"] = contributionResources
val contributionModulePaths = bundledSourcePaths + listOf(":task")
val contributionOutputs = listOf(taskMain) + bundledSources
val contributionRoots = (neoForgeMain.resources.srcDirs + contributionOutputs.mapNotNull { it.output.resourcesDir })
    .sortedBy { root -> root.relativeTo(rootProject.projectDir).path }
val contributionFiles = contributionResources.associateWith { resource ->
    contributionRoots.map { root -> File(root, resource) }
}

tasks.named<ProcessResources>("processResources") {
    dependsOn(contributionModulePaths.map { path -> "$path:processResources" })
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

val minecraft = extensions.getByType<UserDevExtension>()
minecraft.apply {
    reobf = true
    accessTransformer(file("src/main/resources/META-INF/accesstransformer.cfg"))
    accessTransformer(rootProject.file("third_party/blockui/src/main/resources/META-INF/accesstransformer.cfg"))
    mappings("official", "1.20.1")
    copyIdeResources.set(true)
    runs.configureEach {
        workingDirectory(rootProject.file("run/neoforge-$name"))
        ideaModule("${rootProject.name}${project.path.replace(':', '.')}.main")
        mods.maybeCreate("mcbot").sources(listOf(neoForgeMain, taskMain) + bundledSources)
        mods.maybeCreate("blockui").sources(listOf(blockuiMain))
    }
}

repositories {
    maven { url = uri("https://maven.neoforged.net/releases") }
    mavenCentral()
}

configurations.configureEach {
    exclude(group = "net.minecraftforge", module = "forge")
}

dependencies {
    add("minecraft", "net.neoforged:forge:1.20.1-47.1.106")
    implementation(project(":common"))
    implementation(project(":task"))
    compileOnly(project(":mcp"))
    compileOnly(project(":lua"))
    compileOnly(project(":platform:api")) { isTransitive = false }
    implementation(project(":platform:ui"))
    implementation(project(":ui"))
    compileOnly(project(":third_party:blockui"))
    compileOnly("org.projectlombok:lombok:1.18.42")
    annotationProcessor("org.projectlombok:lombok:1.18.42")
    add("minecraftLibrary", "org.luaj:luaj-jse:3.0.1")
    add("minecraftLibrary", "org.springframework:spring-context:6.2.16") {
        exclude(group = "org.springframework", module = "spring-jcl")
    }
    add("minecraftLibrary", "io.swagger.core.v3:swagger-annotations:2.2.49")
}