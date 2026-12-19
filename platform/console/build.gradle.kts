plugins {
    `java-library`
}

java.toolchain.languageVersion.set(JavaLanguageVersion.of(17))
base.archivesName.set("mcbot-platform-console")

tasks.withType<JavaCompile>().configureEach {
    options.compilerArgs.add("-parameters")
}

repositories { mavenCentral() }

dependencies {
    api(project(":common"))
    compileOnly(project(":mcp"))
    testImplementation(project(":mcp"))
    compileOnly("org.projectlombok:lombok:1.18.42")
    annotationProcessor("org.projectlombok:lombok:1.18.42")
    testImplementation("junit:junit:4.13.2")
}