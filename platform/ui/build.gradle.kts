plugins {
    `java-library`
}

java.toolchain.languageVersion.set(JavaLanguageVersion.of(17))
base.archivesName.set("mcbot-platform-ui")

tasks.withType<JavaCompile>().configureEach {
    options.compilerArgs.add("-parameters")
}

repositories { mavenCentral() }

dependencies {
    compileOnly("org.slf4j:slf4j-api:2.0.16")
    testImplementation("junit:junit:4.13.2")
}