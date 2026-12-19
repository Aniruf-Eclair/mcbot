plugins {
    `java-library`
}

java.toolchain.languageVersion.set(JavaLanguageVersion.of(17))
base.archivesName.set("mcbot-platform-plugin")

tasks.withType<JavaCompile>().configureEach {
    options.compilerArgs.add("-parameters")
}

repositories { mavenCentral() }

dependencies {
    api(project(":common"))
    testImplementation("junit:junit:4.13.2")
}