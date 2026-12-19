plugins {
    `java-library`
}

java.toolchain.languageVersion.set(JavaLanguageVersion.of(17))
base.archivesName.set("mcbot-ui")

tasks.withType<JavaCompile>().configureEach {
    options.compilerArgs.add("-parameters")
}

repositories { mavenCentral() }

dependencies {
    implementation(project(":platform:ui"))
}